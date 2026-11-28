package top.aryun.botclient.data.media

import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import top.aryun.botclient.data.api.ApiResult
import top.aryun.botclient.data.gateway.TargetKind
import java.util.concurrent.TimeUnit

/** 平台的文件类型编号：1=图片 2=视频 3=语音 4=文件。 */
enum class MediaKind(val fileType: Int, val label: String) {
    Image(1, "图片"),
    Video(2, "视频"),
    Voice(3, "语音"),
    File(4, "文件"),
}

data class UploadPart(val index: Int, val blockSize: Long, val presignedUrl: String)

data class UploadTicket(
    val uploadId: String,
    val blockSize: Long,
    val parts: List<UploadPart>,
)

data class UploadedFile(val fileInfo: String, val ttlSeconds: Long)

/**
 * 富媒体上传（规格核实版）。
 *
 * 四步，缺一不可：
 *  1. `POST .../upload_prepare` → `upload_id` + `block_size` + `parts[].presigned_url`
 *  2. 逐片 **PUT 到预签名 URL**（COS 域名，不带 QQBot 鉴权头）
 *  3. 每片 PUT 成功后 `POST .../upload_part_finish`
 *  4. `POST .../files` 带 `upload_id` 合并 → 拿 `file_info`
 *
 * 两个踩过的坑（都写进实现里）：
 *  - **偏移必须按位置递推**，不能用 `index * block_size`：平台返回的 index 不一定从 0 起，
 *    一旦不是 0 起，第一个分片会算到文件尾巴之外，整片被静默跳过，最后合并报参数错误。
 *  - **没有 base64 直传**，也没有独立 merge 端点，合并就是 `/files` + `upload_id`。
 */
class MediaUploader(
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun upload(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        bytes: ByteArray,
        fileName: String,
        mediaKind: MediaKind,
        onProgress: (String) -> Unit = {},
    ): ApiResult<UploadedFile> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext ApiResult.Net("文件内容为空")

        val digests = digestsOf(bytes)
        onProgress("申请上传（${bytes.size / 1024}KB）")

        val ticket = when (
            val r = prepare(baseUrl, token, kind, targetId, mediaKind, fileName, bytes.size.toLong(), digests)
        ) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> return@withContext r
            is ApiResult.Net -> return@withContext r
        }

        val chunkSize = ticket.blockSize.takeIf { it > 0L }
            ?: ticket.parts.firstOrNull()?.blockSize
            ?: 0L
        if (chunkSize <= 0L) return@withContext ApiResult.Net("预上传没有返回分块大小")

        // 按位置递推偏移，index 只用于回显给 upload_part_finish。
        var cursor = 0L
        val slices = ticket.parts.sortedBy { it.index }.mapNotNull { part ->
            if (cursor >= bytes.size) return@mapNotNull null
            val declared = part.blockSize.takeIf { it > 0L } ?: chunkSize
            val size = minOf(declared, bytes.size - cursor).toInt()
            if (size <= 0) return@mapNotNull null
            Triple(part, cursor, size).also { cursor += size }
        }
        if (slices.isEmpty()) return@withContext ApiResult.Net("没有可用的上传分片")
        if (cursor != bytes.size.toLong()) {
            return@withContext ApiResult.Net("分片只覆盖 $cursor/${bytes.size} 字节，已中止")
        }

        slices.forEachIndexed { position, (part, offset, size) ->
            val chunk = bytes.copyOfRange(offset.toInt(), offset.toInt() + size)
            onProgress("上传分片 ${position + 1}/${slices.size}")

            when (val put = putPart(part.presignedUrl, chunk)) {
                is ApiResult.Ok -> Unit
                is ApiResult.Err -> return@withContext put
                is ApiResult.Net -> return@withContext put
            }
            when (
                val finish = partFinish(baseUrl, token, kind, targetId, ticket.uploadId, part.index, size.toLong(), md5Hex(chunk))
            ) {
                is ApiResult.Ok -> Unit
                is ApiResult.Err -> return@withContext finish
                is ApiResult.Net -> return@withContext finish
            }
        }

        onProgress("合并文件")
        merge(baseUrl, token, kind, targetId, ticket.uploadId, mediaKind, fileName)
    }

    private fun prepare(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        mediaKind: MediaKind,
        fileName: String,
        fileSize: Long,
        digests: Digests,
    ): ApiResult<UploadTicket> {
        val body = JSONObject()
            .put("file_type", mediaKind.fileType)
            .put("file_name", fileName)
            .put("file_size", fileSize)
            .put("md5", digests.md5)
            .put("sha1", digests.sha1)
            .put("md5_10m", digests.md5First10m)

        return json("$baseUrl${scopePath(kind, targetId)}/upload_prepare", token, body) { json ->
            val uploadId = json.optString("upload_id")
            if (uploadId.isBlank()) error("没有返回 upload_id")
            val parts = json.optJSONArray("parts")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val p = arr.optJSONObject(i) ?: return@mapNotNull null
                    UploadPart(
                        index = p.optInt("index", i),
                        blockSize = p.optLong("block_size", 0L),
                        presignedUrl = p.optString("presigned_url"),
                    )
                }
            }.orEmpty()
            UploadTicket(
                uploadId = uploadId,
                blockSize = json.optLong("block_size", 0L),
                parts = parts,
            )
        }
    }

    private fun partFinish(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        uploadId: String,
        partIndex: Int,
        blockSize: Long,
        md5: String,
    ): ApiResult<Unit> {
        val body = JSONObject()
            .put("upload_id", uploadId)
            .put("part_index", partIndex)
            .put("block_size", blockSize)
            .put("md5", md5)
        return json("$baseUrl${scopePath(kind, targetId)}/upload_part_finish", token, body) { Unit }
    }

    private fun merge(
        baseUrl: String,
        token: String,
        kind: TargetKind,
        targetId: String,
        uploadId: String,
        mediaKind: MediaKind,
        fileName: String,
    ): ApiResult<UploadedFile> {
        // 合并就是 /files + upload_id（没有独立 merge 端点）；带上 file_type 才会返回 raw_url。
        val body = JSONObject()
            .put("file_type", mediaKind.fileType)
            .put("file_name", fileName)
            .put("srv_send_msg", false)
            .put("upload_id", uploadId)

        return json("$baseUrl${scopePath(kind, targetId)}/files", token, body) { json ->
            val fileInfo = json.optString("file_info")
            if (fileInfo.isBlank()) error("没有返回 file_info")
            UploadedFile(fileInfo = fileInfo, ttlSeconds = json.optLong("ttl", 0L))
        }
    }

    /** PUT 到预签名 URL：**不要带 QQBot 鉴权头**，那是 COS 的地址。 */
    private fun putPart(url: String, chunk: ByteArray): ApiResult<Unit> = try {
        val request = Request.Builder()
            .url(url)
            .put(chunk.toRequestBody(OCTET))
            .build()
        client.newCall(request).execute().use { res ->
            if (res.isSuccessful) ApiResult.Ok(Unit) else ApiResult.Err(res.code, "分片上传失败 HTTP ${res.code}")
        }
    } catch (e: Exception) {
        ApiResult.Net(e.message ?: "分片上传失败")
    }

    private fun <T> json(url: String, token: String, body: JSONObject, parse: (JSONObject) -> T): ApiResult<T> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "QQBot $token")
                .post(body.toString().toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    return ApiResult.Err(
                        code = json?.optInt("code", res.code) ?: res.code,
                        message = json?.optString("message").orEmpty().ifBlank { "HTTP ${res.code}" },
                        traceId = res.header("X-Tps-trace-ID"),
                    )
                }
                if (json == null) return ApiResult.Net("响应不是有效 JSON")
                runCatching { ApiResult.Ok(parse(json)) }
                    .getOrElse { ApiResult.Net(it.message ?: "响应解析失败") }
            }
        } catch (e: Exception) {
            ApiResult.Net(e.message ?: "请求失败")
        }
    }

    /**
     * 规格把预上传与分片完成的 path 参数写成 `{user_id}` / `{group_id}`，
     * 而描述里说是 OpenID（规格自标 Unresolved）。这里统一按 OpenID 拼，
     * 与 `/files` 保持一致；若平台改口径，只需改这一处。
     */
    private fun scopePath(kind: TargetKind, targetId: String): String = when (kind) {
        TargetKind.Group -> "/v2/groups/$targetId"
        TargetKind.C2c -> "/v2/users/$targetId"
    }

    private data class Digests(val md5: String, val sha1: String, val md5First10m: String)

    private fun digestsOf(bytes: ByteArray): Digests = Digests(
        md5 = md5Hex(bytes),
        sha1 = sha1Hex(bytes),
        // md5_10m：前 10002432 字节的 MD5，平台用于秒传判断。
        md5First10m = md5Hex(bytes.copyOfRange(0, minOf(bytes.size, 10_002_432))),
    )

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val OCTET = "application/octet-stream".toMediaType()

        fun md5Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

        fun sha1Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            // 分片上传可能较慢，读超时给足。
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
