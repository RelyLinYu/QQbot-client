package top.aryun.botclient.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import top.aryun.botclient.data.gateway.TargetKind
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 接口结果的统一形状。**平台错误码必须原样保留**，否则前端只能显示"网络异常"。 */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val code: Int, val message: String, val traceId: String? = null) : ApiResult<Nothing>
    data class Net(val message: String) : ApiResult<Nothing>
}

inline fun <T> ApiResult<T>.valueOrNull(): T? = (this as? ApiResult.Ok<T>)?.value

/**
 * QQ 机器人开放平台 HTTP 客户端。
 *
 * 只做三件事：换 AccessToken、取网关地址、发消息。刻意保持薄，
 * 因为凭证与鉴权头一旦分散到多处，排查 401 会非常痛苦。
 */
class QqBotApi(
    private val client: OkHttpClient = defaultClient(),
) {
    /**
     * AppID + AppSecret → AccessToken。
     * 注意 base 是 `bots.qq.com`，不是 `api.sgroup.qq.com`，两套域名极易写混。
     */
    suspend fun fetchAccessToken(appId: String, clientSecret: String): ApiResult<TokenBundle> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("appId", appId)
                .put("clientSecret", clientSecret)
                .toString()
                .toRequestBody(JSON)

            val request = Request.Builder()
                .url(TOKEN_URL)
                .post(body)
                .build()

            execute(request) { json ->
                val token = json.optString("access_token")
                if (token.isBlank()) error("响应里没有 access_token")
                val expiresIn = json.optLong("expires_in", 7200L)
                TokenBundle(token = token, expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000)
            }
        }

    /** 取 WebSocket 网关地址。**限 2 QPM**，调用方必须自己缓存。 */
    suspend fun gatewayUrl(baseUrl: String, token: String): ApiResult<String> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$baseUrl/gateway")
                .header("Authorization", "QQBot $token")
                .get()
                .build()

            execute(request) { json ->
                json.optString("url").ifBlank { error("响应里没有 url") }
            }
        }

    /**
     * 发消息。
     *
     * 三个字段各管一件事，不能互相替代（规格核实结论）：
     *  - [replyToMsgId] → `msg_id`：**只满足被动回复配额**，不会产生引用气泡；
     *  - [quoteMessageId] → `message_reference.message_id`：**只有带它才会显示成引用**，
     *    取值是 `message_scene.ext[]` 里的 `msg_idx`（不是事件 id）；
     *  - [msgSeq]：同一 `msg_id` 下的第几次回复，不填默认 1，**重复的 msg_id+msg_seq 会直接失败**。
     *
     * 三样都不带 → 主动消息（受「用户可关闭 + 1000 条/天」限制）。
     */
    suspend fun sendMessage(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        content: String,
        replyToMsgId: String? = null,
        msgSeq: Int? = null,
        quoteMessageId: String? = null,
        markdown: Boolean = false,
    ): ApiResult<SentMessage> = withContext(Dispatchers.IO) {
        val path = when (kind) {
            TargetKind.Group -> "/v2/groups/$targetId/messages"
            TargetKind.C2c -> "/v2/users/$targetId/messages"
        }

        val payload = JSONObject().apply {
            if (markdown) {
                // Markdown 全量开放（2026-04-23 起），但仍走 msg_type=2 + markdown 字段。
                put("msg_type", 2)
                put("markdown", JSONObject().put("content", content))
            } else {
                put("msg_type", 0)
                put("content", content)
            }
            if (replyToMsgId != null) put("msg_id", replyToMsgId)
            if (msgSeq != null) put("msg_seq", msgSeq)
            if (quoteMessageId != null) {
                put("message_reference", JSONObject().put("message_id", quoteMessageId))
            }
        }

        val request = Request.Builder()
            .url("$baseUrl$path")
            .header("Authorization", "QQBot $token")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        execute(request) { json ->
            // 回复自己的消息时，下次引用要用自己这条的 ref_idx（规格写明）。
            val refIdx = json.optJSONObject("ext_info")?.optString("ref_idx").orEmpty()
            SentMessage(
                id = json.optString("id"),
                timestamp = json.optString("timestamp"),
                refIdx = refIdx.ifBlank { null },
            )
        }
    }

    /** 机器人自身信息（名字与头像只读；改不了，只能去开放平台管理端改）。 */
    suspend fun fetchMe(baseUrl: String, token: String): ApiResult<BotSelf> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/users/@me")
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            BotSelf(
                id = json.optString("id"),
                username = json.optString("username"),
                avatar = json.optString("avatar").ifBlank { null },
            )
        }
    }

    /**
     * 用户基本信息：`GET /v2/users/{user_openid}/info`。
     *
     * 平台**没有「好友列表」接口**，只能拿已知 openid 反查资料；
     * 部分号码会挂 11253（白名单），失败时调用方回退本地昵称即可。
     */
    suspend fun fetchUserInfo(
        baseUrl: String,
        token: String,
        userOpenid: String,
    ): ApiResult<PeerInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v2/users/$userOpenid/info")
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            PeerInfo(
                id = json.optString("id").ifBlank { userOpenid },
                name = json.optString("username").ifBlank { json.optString("nickname") },
                avatar = json.optString("avatar").ifBlank { null },
            )
        }
    }

    /**
     * 群基本信息：`GET /v2/groups/{group_openid}/info`。
     *
     * 平台**没有「机器人群列表」接口**，群只能从消息或手动输入里得知 openid。
     */
    suspend fun fetchGroupInfo(
        baseUrl: String,
        token: String,
        groupOpenid: String,
    ): ApiResult<PeerInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/info")
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            PeerInfo(
                id = json.optString("group_openid").ifBlank { groupOpenid },
                name = json.optString("group_name").ifBlank { json.optString("name") },
                avatar = json.optString("avatar").ifBlank { json.optString("group_avatar") }.ifBlank { null },
            )
        }
    }

    /**
     * 发富媒体：`msg_type=7` + `media.file_info`（`MediaInfo` 只有 file_info 一个字段）。
     *
     * [fileInfo] 来自 [top.aryun.botclient.data.media.MediaUploader] 的上传结果，是不透明串，原样透传。
     */
    suspend fun sendMedia(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        fileInfo: String,
        replyToMsgId: String? = null,
        msgSeq: Int? = null,
        quoteMessageId: String? = null,
    ): ApiResult<SentMessage> = withContext(Dispatchers.IO) {
        val path = when (kind) {
            TargetKind.Group -> "/v2/groups/$targetId/messages"
            TargetKind.C2c -> "/v2/users/$targetId/messages"
        }

        val payload = JSONObject().apply {
            put("msg_type", 7)
            put("media", JSONObject().put("file_info", fileInfo))
            if (replyToMsgId != null) put("msg_id", replyToMsgId)
            if (msgSeq != null) put("msg_seq", msgSeq)
            if (quoteMessageId != null) {
                put("message_reference", JSONObject().put("message_id", quoteMessageId))
            }
        }

        val request = Request.Builder()
            .url("$baseUrl$path")
            .header("Authorization", "QQBot $token")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        execute(request) { json ->
            SentMessage(
                id = json.optString("id"),
                timestamp = json.optString("timestamp"),
                refIdx = json.optJSONObject("ext_info")?.optString("ref_idx")?.ifBlank { null },
            )
        }
    }

    /**
     * 撤回群消息：`DELETE /v2/groups/{group_openid}/messages/{message_id}`（10 QPS）。
     *
     * 限制：只能撤 2 分钟内的；机器人是群管理员时可撤**他人**消息，否则只能撤自己发的。
     */
    suspend fun recallGroupMessage(
        baseUrl: String,
        token: String,
        groupOpenid: String,
        messageId: String,
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/messages/$messageId")
            .header("Authorization", "QQBot $token")
            .delete()
            .build()

        execute(request) { Unit }
    }

    /**
     * 查群机器人自身状态：`GET /v2/groups/{group_openid}/bot_state`。
     *
     * `member_role` 是唯一可靠的「我是不是群管理员」判断依据——不要靠调用管理接口试探，
     * 那样会在真机上留下一串必然失败的请求和误导性报错。`recv_msg_setting = all`
     * 表示机器人能收到群内全部消息（客户端据此点亮「全量」标识，与这里的判断互不干扰）。
     */
    suspend fun fetchBotState(
        baseUrl: String,
        token: String,
        groupOpenid: String,
    ): ApiResult<BotGroupState> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/bot_state")
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            BotGroupState(
                memberRole = json.optString("member_role"),
                recvMsgSetting = json.optString("recv_msg_setting"),
            )
        }
    }

    /**
     * 设置成员禁言：`POST /v2/groups/{group_openid}/restrict_chat_setting`。
     *
     * [op] 三个值各管一件事，不能互相替代：
     *  - `add`    给**尚未禁言**的人加禁言；
     *  - `update` 改**已在禁言**的人的到期时间；
     *  - `del`    解除禁言（此时 [muteExpireAt] 传空串）。
     *
     * [muteExpireAt] 必须是 **RFC3339 带 +08:00 的绝对时间**，不是时长——平台不认 `10m`。
     * 上限 30 天，超了平台直接报错，调用方要先夹住。
     */
    suspend fun restrictChatSetting(
        baseUrl: String,
        token: String,
        groupOpenid: String,
        memberOpenid: String,
        op: String,
        muteExpireAt: String,
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val payload = JSONObject().put(
            "members",
            org.json.JSONArray().put(
                JSONObject()
                    .put("op", op)
                    .put("member_openid", memberOpenid)
                    .put("mute_expire_at", muteExpireAt),
            ),
        )

        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/restrict_chat_setting")
            .header("Authorization", "QQBot $token")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        executeUnit(request)
    }

    /**
     * 查群禁言名单：`GET /v2/groups/{group_openid}/restrict_chat_setting`。
     *
     * 解禁前先查一次，才能回答「他本来就没被禁言」这种明确失败；
     * 查不动（权限/网络）时调用方应退化成直接 `del`，别把「查不到」当成「没禁言」。
     */
    suspend fun getRestrictChatSetting(
        baseUrl: String,
        token: String,
        groupOpenid: String,
    ): ApiResult<List<MutedMember>> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/restrict_chat_setting")
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            val array = json.optJSONArray("members")
            (0 until (array?.length() ?: 0)).mapNotNull { index ->
                val item = array?.optJSONObject(index) ?: return@mapNotNull null
                val openid = item.optString("member_openid")
                if (openid.isBlank()) null
                else MutedMember(openid, parseRfc3339(item.optString("mute_expire_at")))
            }
        }
    }

    /**
     * 批量移出群成员：`POST /v2/groups/{group_openid}/batch_remove_members`（单次 ≤20、30 QPM）。
     *
     * 需要平台侧「移除群成员」权限。开通位置有两处，缺一处都会失败，
     * 而且两处的错误码不同（40103012 群内没开 / 40103011 WEB 端没开），别笼统提示「没权限」。
     */
    suspend fun batchRemoveMembers(
        baseUrl: String,
        token: String,
        groupOpenid: String,
        memberOpenids: List<String>,
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val array = org.json.JSONArray()
        memberOpenids.filter { it.isNotBlank() }.take(20).forEach { array.put(it) }

        // 字段名是 `member_openids`（复数、带 openids），不是 `members`——
        // 和禁言接口的 `members[]` 长得像但不一样，写错会被平台当空数组处理。
        val payload = JSONObject().put("member_openids", array)

        val request = Request.Builder()
            .url("$baseUrl/v2/groups/$groupOpenid/batch_remove_members")
            .header("Authorization", "QQBot $token")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        executeUnit(request)
    }

    /**
     * 成功即可、不解析正文的接口。
     *
     * 这类接口经常回 `204` 或空 body，直接走 [execute] 会被判成「响应不是有效 JSON」，
     * 于是明明踢成功了却报失败——比功能缺失更误导人。
     */
    private fun executeUnit(request: Request): ApiResult<Unit> {
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val json = runCatching { JSONObject(text) }.getOrNull()
                    return ApiResult.Err(
                        code = json?.optInt("code", response.code) ?: response.code,
                        message = json?.optString("message").orEmpty().ifBlank { "HTTP ${response.code}" },
                        traceId = response.header("X-Tps-trace-ID") ?: json?.optString("trace_id"),
                    )
                }
                ApiResult.Ok(Unit)
            }
        } catch (e: IOException) {
            ApiResult.Net(e.message ?: "连接失败")
        } catch (e: Exception) {
            ApiResult.Net(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * 群成员列表：`GET /v2/groups/{group_openid}/members`（60 QPM，单页 ≤30，用 cursor 翻页）。
     *
     * 平台限制（别在 UI 上骗人）：
     *  - 这个端点同样挂 11253「该接口仅白名单机器人可用」，且当前标着「内邀接入中」；
     *  - 字段只有 `member_openid` / `username` / `member_role` / `bot` / `joined_at`，
     *    **没有头像、没有禁言状态**——所以列表里只能显示首字方块。
     */
    suspend fun fetchGroupMembers(
        baseUrl: String,
        token: String,
        groupOpenid: String,
        cursor: String? = null,
        limit: Int = 30,
    ): ApiResult<GroupMembersPage> = withContext(Dispatchers.IO) {
        val url = buildString {
            append("$baseUrl/v2/groups/$groupOpenid/members?limit=${limit.coerceIn(1, 30)}")
            // cursor 是不透明串，可能带 URL 保留字符，必须编码。
            if (!cursor.isNullOrBlank()) {
                append("&cursor=").append(java.net.URLEncoder.encode(cursor, "UTF-8"))
            }
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "QQBot $token")
            .get()
            .build()

        execute(request) { json ->
            val array = json.optJSONArray("data")
            val members = (0 until (array?.length() ?: 0)).mapNotNull { index ->
                val item = array?.optJSONObject(index) ?: return@mapNotNull null
                val openid = item.optString("member_openid").ifBlank { item.optString("openid") }
                if (openid.isBlank()) {
                    null
                } else {
                    GroupMember(
                        openid = openid,
                        name = item.optString("username").ifBlank { item.optString("nick") },
                        role = item.optString("member_role"),
                        isBot = item.optBoolean("bot", false),
                    )
                }
            }
            GroupMembersPage(
                members = members,
                nextCursor = json.optString("next_cursor").takeIf { it.isNotBlank() },
            )
        }
    }

    private fun <T> execute(request: Request, parse: (JSONObject) -> T): ApiResult<T> {
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()

                if (!response.isSuccessful) {
                    return ApiResult.Err(
                        code = json?.optInt("code", response.code) ?: response.code,
                        // 平台正文里常有可直接展示的中文 message。
                        message = json?.optString("message").orEmpty().ifBlank { "HTTP ${response.code}" },
                        traceId = response.header("X-Tps-trace-ID") ?: json?.optString("trace_id"),
                    )
                }

                if (json == null) return ApiResult.Net("响应不是有效 JSON")
                runCatching { ApiResult.Ok(parse(json)) }
                    .getOrElse { ApiResult.Net("响应解析失败：${it.message}") }
            }
        } catch (e: IOException) {
            ApiResult.Net(e.message ?: "连接失败")
        } catch (e: Exception) {
            ApiResult.Net(e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.sgroup.qq.com"
        const val TOKEN_URL = "https://bots.qq.com/app/getAppAccessToken"

        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

/** AccessToken 及其失效时刻；提前 60 秒刷新，避免边界上刚好过期。 */
data class TokenBundle(val token: String, val expiresAtMillis: Long) {
    fun isExpiringSoon(now: Long = System.currentTimeMillis()): Boolean = now >= expiresAtMillis - 60_000L
}

data class SentMessage(
    val id: String,
    val timestamp: String,
    /** 机器人自己这条消息的引用凭证（`ext_info.ref_idx`），下次引用它时用这个。 */
    val refIdx: String? = null,
)

/** 机器人自身信息（只读）。 */
data class BotSelf(val id: String, val username: String, val avatar: String?)

/** 反查到的对端资料（用户或群），字段名两边不一样，统一成一个形状。 */
data class PeerInfo(val id: String, val name: String, val avatar: String?)

/**
 * 机器人在群内的身份状态。
 *
 * 只有 `admin` / `owner` 能调禁言与踢人；`member` 时管理入口应当直接隐藏，
 * 而不是让用户点了再看一串失败提示。
 */
data class BotGroupState(val memberRole: String, val recvMsgSetting: String) {
    val isAdmin: Boolean get() = memberRole == "admin" || memberRole == "owner"
    /** 能收到群内全部消息（而非仅 @ 机器人的消息）。 */
    val receivesAll: Boolean get() = recvMsgSetting == "all"
}

/** 禁言名单里的一条。 */
data class MutedMember(val memberOpenid: String, val expireAtMillis: Long)

/** 群成员列表里的一条。平台不给头像，也不给禁言状态。 */
data class GroupMember(
    val openid: String,
    val name: String,
    /** `member` / `admin` / `owner`。 */
    val role: String,
    val isBot: Boolean,
) {
    /** 展示优先级：群主 → 管理员 → 普通成员。 */
    val roleWeight: Int
        get() = when (role) {
            "owner" -> 0
            "admin" -> 1
            else -> 2
        }

    /** 角色标签，普通成员不显示标签（满屏「成员」是噪音）。 */
    val roleLabel: String?
        get() = when {
            isBot -> "机器人"
            role == "owner" -> "群主"
            role == "admin" -> "管理员"
            else -> null
        }
}

/** 一页群成员 + 下一页游标（null = 没有下一页了）。 */
data class GroupMembersPage(val members: List<GroupMember>, val nextCursor: String?)

/**
 * 平台要绝对时间、不要时长，且服务器时区不可靠——固定按 +08:00 拼，别用 `toISOString()`。
 *
 * 用 [java.text.SimpleDateFormat] 而不是 `java.time`：本工程 minSdk 26 虽然够，
 * 但既有解析代码统一用 SimpleDateFormat，保持一致免得两套时间格式在边界上打架。
 */
fun rfc3339Cst(millis: Long): String {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US)
    fmt.timeZone = java.util.TimeZone.getTimeZone("GMT+08:00")
    return fmt.format(java.util.Date(millis))
}

/** 解析平台返回的 RFC3339；带时区与不带时区两种都试，失败给 0（=未知到期）。 */
private fun parseRfc3339(raw: String): Long {
    if (raw.isBlank()) return 0L
    val patterns = listOf("yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss")
    for (pattern in patterns) {
        val fmt = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
        if (pattern.contains("XXX")) {
            // 显式带时区的串自己解析时区，这里只需去掉默认，避免被本地时区污染。
        } else {
            fmt.timeZone = java.util.TimeZone.getTimeZone("GMT+08:00")
        }
        runCatching { fmt.parse(raw)?.time }.getOrNull()?.let { return it }
    }
    return 0L
}
