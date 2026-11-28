package top.aryun.botclient.data.gateway

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.aryun.botclient.data.api.ApiResult
import top.aryun.botclient.data.api.QqBotApi
import top.aryun.botclient.data.auth.CredentialStore

/**
 * 连接的唯一持有者。
 *
 * 为什么需要它：`GatewayClient.start()` 的回调是「最后一次调用者胜」，如果 Service 与
 * ViewModel 各自 start 一次，后者的回调会把前者的覆盖掉，界面上表现为"状态不动了"。
 * 所以回调只注册一次，对外暴露 Flow，谁想看谁订阅。
 */
class GatewayHub(
    private val api: QqBotApi,
    private val credentials: CredentialStore,
    private val gateway: GatewayClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<GatewayState>(GatewayState.Idle)
    val state: StateFlow<GatewayState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<GatewayDispatch>(extraBufferCapacity = 128)
    val events: SharedFlow<GatewayDispatch> = _events.asSharedFlow()

    @Volatile
    private var starting = false

    /** 幂等：已在运行时什么都不做，符合看门狗「在线时空转」的要求。 */
    fun ensureStarted() {
        val current = _state.value
        if (current is GatewayState.Online || current is GatewayState.Connecting || starting) return
        start()
    }

    fun start() {
        val appId = credentials.appId
        val secret = credentials.appSecret
        if (appId.isNullOrBlank() || secret.isNullOrBlank()) {
            _state.value = GatewayState.Failed("还没有填写 AppID / AppSecret")
            return
        }
        if (starting) return
        starting = true

        scope.launch {
            _state.value = GatewayState.Connecting
            when (val token = api.fetchAccessToken(appId, secret)) {
                is ApiResult.Ok -> {
                    starting = false
                    gateway.start(
                        baseUrl = QqBotApi.DEFAULT_BASE_URL,
                        accessToken = token.value.token,
                        requestedIntents = Intents.GROUP,
                        restoredSession = credentials.sessionId to credentials.seqOrNull,
                        onState = { _state.value = it },
                        onDispatch = { event -> _events.tryEmit(event) },
                        onSession = { sessionId, seq ->
                            // 每次变化都落盘：进程被杀后靠它 resume。
                            credentials.saveSession(sessionId, seq)
                        },
                    )
                }

                is ApiResult.Err -> {
                    starting = false
                    _state.value = GatewayState.Failed("取 AccessToken 失败：[${token.code}] ${token.message}")
                }

                is ApiResult.Net -> {
                    starting = false
                    _state.value = GatewayState.Failed("取 AccessToken 失败：${token.message}")
                }
            }
        }
    }

    fun stop() {
        starting = false
        gateway.stop()
        _state.value = GatewayState.Idle
    }
}
