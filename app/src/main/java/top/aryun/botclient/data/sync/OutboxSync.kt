package top.aryun.botclient.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 服务器回传的一条「机器人已发消息」。 */
data class OutboxItem(
    val id: String?,
    /** `group:<openid>` 或 `c2c:<openid>`。 */
    val conversationKey: String,
    val text: String,
    val at: Long,
    /** 富媒体的可访问地址（服务器上传后返回或自建静态目录）。 */
    val mediaUrl: String? = null,
    /** image / video / voice / file。 */
    val mediaKind: String? = null,
)

/**
 * 拉取服务器 outbox。
 *
 * 背景：平台**不推送机器人自己发的消息**（实测：以 bot 身份发一条，监听端 0 事件），
 * 也没有历史消息接口。所以服务器上自动回复的内容，客户端只能靠服务器主动回传。
 *
 * 这个类只负责「拉」，合并与去重由 ViewModel 处理。
 */
object OutboxSync {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(baseUrl: String, token: String, since: Long): Result<List<OutboxItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = baseUrl.trimEnd('/') + "/outbox?since=" + since
                val request = Request.Builder()
                    .url(url)
                    .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
                    .get()
                    .build()

                client.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    val text = res.body?.string().orEmpty()
                    val root = JSONObject(text)
                    val array = root.optJSONArray("items") ?: return@use emptyList()
                    (0 until array.length()).mapNotNull { i ->
                        val o = array.optJSONObject(i) ?: return@mapNotNull null
                        val key = o.optString("conversationKey")
                        val body = o.optString("text")
                        if (key.isBlank() || body.isBlank()) return@mapNotNull null
                        val media = o.optJSONObject("media")
                        OutboxItem(
                            id = o.optString("id").ifBlank { null },
                            conversationKey = key,
                            text = body,
                            at = o.optLong("at", 0L).takeIf { it > 0 } ?: System.currentTimeMillis(),
                            mediaUrl = media?.optString("url")?.takeIf { it.isNotBlank() },
                            mediaKind = media?.optString("kind")?.takeIf { it.isNotBlank() },
                        )
                    }
                }
            }
        }
}
