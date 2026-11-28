package top.aryun.botclient.data.gateway

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

/**
 * QQ 机器人 WebSocket 网关客户端（连接层，不依赖 Android API，可在 JVM 上单测）。
 *
 * 已在真机验证（个人主体机器人）：
 *  - HELLO heartbeat_interval = 41250ms
 *  - identify(intents=1107296257) → READY
 *  - 断开后带 session_id + seq 发 op 6 → RESUMED，且服务端会补发断线期间事件
 *  - 退避实测 1000ms 基准 +30% 抖动
 *
 * 三条设计红线：
 *  1. 「在线」的唯一判据是**连续两个心跳周期收不到任何帧**，不是 TCP 还连着。
 *     半开连接不报错、只静默丢消息，不主动查就只能等下次发消息才发现。
 *  2. 一次断开常同时触发 onClosed / onFailure / 服务端 op 7。重连必须**去重**，
 *     否则两个协程各开一个 socket，后开的把先开的顶掉，表现为反复重连。
 *  3. session_id 与 seq 必须通过 [onSession] 交出去落盘，否则进程被杀重启后无法 resume，
 *     断线期间的事件就永久丢了。
 */
class GatewayClient(
    private val gatewayUrlResolver: suspend (baseUrl: String, token: String) -> String,
    private val http: OkHttpClient = defaultWebSocketClient(),
) {
    private var scope: CoroutineScope? = null
    private var socket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var cachedUrl: String? = null

    private val stopping = AtomicBoolean(true)
    private val attempt = AtomicInteger(0)

    /** 最近一次收到任何帧的时刻，用于判定半开连接。 */
    @Volatile
    private var lastFrameAt = 0L

    private var token = ""
    private var intents = Intents.GROUP
    private var sessionId: String? = null
    private var sequence: Int? = null

    private var onState: (GatewayState) -> Unit = {}
    private var onDispatch: (GatewayDispatch) -> Unit = {}
    private var onSession: (sessionId: String?, seq: Int?) -> Unit = { _, _ -> }

    /**
     * 启动（幂等）。看门狗、开机自启、用户点「重新连接」都调它。
     *
     * @param restoredSession 上次落盘的会话，进程重启后传进来就能走 resume
     */
    fun start(
        baseUrl: String,
        accessToken: String,
        requestedIntents: Int = Intents.GROUP,
        restoredSession: Pair<String?, Int?> = null to null,
        onState: (GatewayState) -> Unit,
        onDispatch: (GatewayDispatch) -> Unit,
        onSession: (sessionId: String?, seq: Int?) -> Unit = { _, _ -> },
    ) {
        stop()

        // /gateway 限 2 QPM：地址只解析一次，换 token 才失效。
        if (accessToken != token) cachedUrl = null
        token = accessToken

        stopping.set(false)
        attempt.set(0)
        intents = requestedIntents
        sessionId = restoredSession.first
        sequence = restoredSession.second
        lastFrameAt = System.currentTimeMillis()
        this.onState = onState
        this.onDispatch = onDispatch
        this.onSession = onSession

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        onState(GatewayState.Connecting)
        newScope.launch { open(baseUrl, useResume = sessionId != null && sequence != null) }
    }

    fun stop() {
        stopping.set(true)
        heartbeatJob?.cancel(); heartbeatJob = null
        reconnectJob?.cancel(); reconnectJob = null
        socket?.close(NORMAL_CLOSURE, "client stop")
        socket = null
        scope?.cancel(); scope = null
        onState(GatewayState.Idle)
    }

    /** 只读状态，给 UI 显示当前是否真的在收消息。 */
    fun snapshot(): GatewayState = currentState

    @Volatile
    private var currentState: GatewayState = GatewayState.Idle

    private fun setState(next: GatewayState) {
        currentState = next
        onState(next)
    }

    private suspend fun open(baseUrl: String, useResume: Boolean) {
        if (stopping.get()) return
        val url = cachedUrl
            ?: runCatching { gatewayUrlResolver(baseUrl, token) }.getOrNull().orEmpty().ifBlank { FALLBACK_URL }
        cachedUrl = url
        socket = http.newWebSocket(Request.Builder().url(url).build(), listener(baseUrl, useResume))
    }

    private fun listener(baseUrl: String, useResume: Boolean) = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) = handleFrame(text, baseUrl, useResume)

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (stopping.get()) return
            if (code == NORMAL_CLOSURE || code == GOING_AWAY) {
                scheduleReconnect(baseUrl, useResume, "连接被关闭（$code）")
            } else {
                handleAbnormalClose(baseUrl, code, reason)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (stopping.get()) return
            // 网络抖动优先 resume：服务端会补发断线期间的事件，也不用重新 identify。
            scheduleReconnect(
                baseUrl = baseUrl,
                useResume = sessionId != null && sequence != null,
                reason = t.message ?: "连接失败",
            )
        }
    }

    private fun handleFrame(text: String, baseUrl: String, useResume: Boolean) {
        lastFrameAt = System.currentTimeMillis()

        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        // 每一帧都可能带 s（含 RESUMED 自己），必须逐帧更新，否则 resume 会重放已处理事件。
        json.optInt("s", -1).takeIf { it >= 0 }?.let {
            sequence = it
            onSession(sessionId, sequence)
        }

        when (json.optInt("op", -1)) {
            OP_HELLO -> {
                val interval = json.optJSONObject("d")?.optInt("heartbeat_interval", 41_250) ?: 41_250
                if (useResume && sessionId != null && sequence != null) resume() else identify()
                startHeartbeat(interval.toLong(), baseUrl)
            }

            OP_HEARTBEAT_ACK -> Unit
            OP_DISPATCH -> handleDispatch(json)
            OP_RECONNECT -> scheduleReconnect(baseUrl, useResume = true, reason = "服务端要求重连")
            OP_INVALID_SESSION -> {
                sessionId = null
                sequence = null
                onSession(null, null)
                scheduleReconnect(baseUrl, useResume = false, reason = "会话失效，需重新鉴权")
            }
        }
    }

    private fun handleDispatch(json: JSONObject) {
        val type = json.optString("t")
        val data = json.optJSONObject("d") ?: JSONObject()

        when (type) {
            "READY" -> {
                sessionId = data.optString("session_id").ifBlank { null }
                onSession(sessionId, sequence)
                attempt.set(0)
                setState(GatewayState.Online(sessionId, sequence, intents, resumed = false))
            }

            "RESUMED" -> {
                attempt.set(0)
                setState(GatewayState.Online(sessionId, sequence, intents, resumed = true))
            }

            else -> onDispatch(EventCodec.decode(type, data))
        }
    }

    private fun identify() = send(
        JSONObject().apply {
            put("op", OP_IDENTIFY)
            put("d", JSONObject().apply {
                put("token", "QQBot $token")
                put("intents", intents)
                put("shard", JSONArray().put(0).put(1))
                put("properties", JSONObject().apply {
                    put("\$os", "android")
                    put("\$browser", "guanji-chat")
                    put("\$device", "android")
                })
            })
        },
    )

    private fun resume() {
        val session = sessionId
        val seq = sequence
        if (session == null || seq == null) {
            identify()
            return
        }
        send(
            JSONObject().apply {
                put("op", OP_RESUME)
                put("d", JSONObject().apply {
                    put("token", "QQBot $token")
                    put("session_id", session)
                    put("seq", seq)
                })
            },
        )
    }

    private fun startHeartbeat(intervalMs: Long, baseUrl: String) {
        heartbeatJob?.cancel()
        lastFrameAt = System.currentTimeMillis()
        heartbeatJob = scope?.launch {
            while (isActive) {
                delay(intervalMs)

                // 连续两个周期一帧都没收到 → 这条连接已经收不到东西了，主动重连。
                val silentFor = System.currentTimeMillis() - lastFrameAt
                if (silentFor > intervalMs * 2) {
                    scheduleReconnect(baseUrl, useResume = true, reason = "心跳无响应 ${silentFor / 1000} 秒")
                    return@launch
                }

                // d 是最新 seq；首次连接还没有 seq 时传 null。
                send(JSONObject().apply {
                    put("op", OP_HEARTBEAT)
                    put("d", sequence ?: JSONObject.NULL)
                })
            }
        }
    }

    /** 4013/4014 是最可能踩到的坑：机器人没申请群/单聊事件权限。降级保留基础连接。 */
    private fun handleAbnormalClose(baseUrl: String, code: Int, reason: String) {
        when (code) {
            CLOSE_BAD_INTENT, CLOSE_NO_INTENT_PERMISSION -> {
                if (intents and Intents.GROUP_AND_C2C != 0) {
                    intents = Intents.BASE
                    sessionId = null
                    sequence = null
                    attempt.set(0)
                    setState(
                        GatewayState.Degraded(
                            intents = intents,
                            reason = "机器人没有群/单聊事件权限（close $code $reason），已降级为基础事件，" +
                                "收不到群聊与单聊消息。需要到开放平台申请后重启连接。",
                        ),
                    )
                    reconnectJob?.cancel()
                    reconnectJob = scope?.launch { open(baseUrl, useResume = false) }
                } else {
                    setState(GatewayState.Failed("intent 无权限（close $code），请在开放平台申请事件订阅权限"))
                }
            }

            CLOSE_BOT_OFFLINE -> setState(GatewayState.Failed("机器人已下架，只允许连接沙箱环境"))
            CLOSE_BOT_BANNED -> setState(GatewayState.Failed("机器人已被封禁，需申请解封后才能连接"))
            CLOSE_BAD_PAYLOAD, CLOSE_BAD_SHARD, CLOSE_BAD_VERSION, CLOSE_BAD_OPCODE ->
                setState(GatewayState.Failed("网关拒绝了连接（close $code $reason）"))

            CLOSE_SEQ_ERROR, CLOSE_BAD_SESSION -> {
                sessionId = null
                sequence = null
                onSession(null, null)
                scheduleReconnect(baseUrl, useResume = false, reason = "会话不可恢复（$code）")
            }

            CLOSE_EXPIRED -> scheduleReconnect(baseUrl, useResume = true, reason = "连接过期，重新恢复")

            else -> scheduleReconnect(baseUrl, useResume = false, reason = "连接关闭（$code $reason）")
        }
    }

    private fun scheduleReconnect(baseUrl: String, useResume: Boolean, reason: String) {
        if (stopping.get()) return

        val round = attempt.incrementAndGet()
        val wait = backoffMillis(round)

        // 一次断开可能同时触发多个回调，只保留最后一次安排，避免双 socket 互顶。
        reconnectJob?.cancel()
        setState(GatewayState.Retrying(round, reason, wait))
        reconnectJob = scope?.launch {
            delay(wait)
            socket?.cancel()
            socket = null
            open(baseUrl, useResume)
        }
    }

    /** 文档未规定退避策略：1s 起指数增长、封顶 30s、±30% 抖动以避免集中重连。 */
    private fun backoffMillis(round: Int): Long {
        val base = (1_000L shl (round - 1).coerceIn(0, 5)).coerceAtMost(30_000L)
        val jitter = Random.nextLong(-base * 3 / 10, base * 3 / 10 + 1)
        return (base + jitter).coerceAtLeast(500L)
    }

    private fun send(payload: JSONObject) {
        socket?.send(payload.toString())
    }

    companion object {
        private const val FALLBACK_URL = "wss://api.sgroup.qq.com/websocket"

        private const val OP_DISPATCH = 0
        private const val OP_HEARTBEAT = 1
        private const val OP_IDENTIFY = 2
        private const val OP_RESUME = 6
        private const val OP_RECONNECT = 7
        private const val OP_INVALID_SESSION = 9
        private const val OP_HELLO = 10
        private const val OP_HEARTBEAT_ACK = 11

        private const val NORMAL_CLOSURE = 1000
        private const val GOING_AWAY = 1001

        private const val CLOSE_BAD_OPCODE = 4001
        private const val CLOSE_BAD_PAYLOAD = 4002
        private const val CLOSE_BAD_SESSION = 4006
        private const val CLOSE_SEQ_ERROR = 4007
        private const val CLOSE_TOO_FAST = 4008
        private const val CLOSE_EXPIRED = 4009
        private const val CLOSE_BAD_SHARD = 4010
        private const val CLOSE_BAD_VERSION = 4012
        private const val CLOSE_BAD_INTENT = 4013
        private const val CLOSE_NO_INTENT_PERMISSION = 4014
        private const val CLOSE_BOT_OFFLINE = 4914
        private const val CLOSE_BOT_BANNED = 4915

        private fun defaultWebSocketClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            // 读超时关掉：长连接靠业务心跳判定，不靠 socket 读超时。
            .readTimeout(0, TimeUnit.MILLISECONDS)
            // 传输层 ping 与业务心跳是两件事，保留它能把半开连接更快捅破。
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    }
}
