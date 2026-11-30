package top.aryun.botclient.data.gateway

import org.json.JSONObject
import top.aryun.botclient.data.ChatRecordParser
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 网关 `op:0` Dispatch 的解码器。
 *
 * 行为已用离线样例自检覆盖（见工程外 `m1-gateway.mjs --selftest`，6/6 通过），
 * 覆盖：群@、群消息本体、单聊、语音附件、成员移除通知、未知事件。
 */
internal object EventCodec {

    /** QQ 客户端发来的表情标签（带 base64 ext，直接显示就是乱码）。 */
    private val FACE_TAG = Regex("<faceType[^>]*>")

    /** 其他富文本标签兜底（别误伤我们自己生成的 <@openid>）。 */
    private val GENERIC_TAG = Regex("<(?!@)[A-Za-z][^<>]{0,200}>")

    /** 内容里的 `<@openid>` / `<@all>` 标记。 */
    private val MENTION_PATTERN = Regex("""<@([A-Za-z0-9_\-]+)>""")

    private val NOTICE_EVENTS = mapOf(
        "GROUP_ADD_ROBOT" to "BotJoinedGroup",
        "GROUP_DEL_ROBOT" to "BotLeftGroup",
        "GROUP_MEMBER_ADD" to "MemberJoined",
        "GROUP_MEMBER_REMOVE" to "MemberRemoved",
        "GROUP_JOIN_REQUEST" to "JoinRequest",
        "FRIEND_ADD" to "FriendAdded",
    )

    fun decode(eventName: String, data: JSONObject): GatewayDispatch = when (eventName) {
        // 文档里群消息有两个事件名：@ 机器人触发 GROUP_AT_MESSAGE_CREATE，
        // 群消息本体是 GROUP_MESSAGE_CREATE。只认前一个会把后者整条丢掉。
        "GROUP_AT_MESSAGE_CREATE", "GROUP_MESSAGE_CREATE" ->
            GatewayDispatch.Message(
                message(TargetKind.Group, data) { body, _ -> body.optString("group_openid") }
                    // GROUP_MESSAGE_CREATE 只在群开启「接收所有消息」后才推，据此标记全量授权。
                    .copy(fullMessage = eventName == "GROUP_MESSAGE_CREATE"),
            )

        "C2C_MESSAGE_CREATE" ->
            GatewayDispatch.Message(message(TargetKind.C2c, data) { _, author ->
                // 单聊没有独立会话 ID，会话目标就是发送者本人的 user_openid。
                author.optString("user_openid").ifBlank { author.optString("id") }
            })

        else -> {
            val kind = NOTICE_EVENTS[eventName]
            if (kind == null) {
                GatewayDispatch.Other(eventName)
            } else {
                GatewayDispatch.Noticed(
                    eventName = eventName,
                    kind = kind,
                    groupId = data.optString("group_openid"),
                    memberId = data.firstNonBlank("op_member_openid", "member_openid", "user_openid", "openid"),
                    at = parseTimestamp(data.optString("timestamp")),
                )
            }
        }
    }

    private fun message(
        kind: TargetKind,
        data: JSONObject,
        target: (body: JSONObject, author: JSONObject) -> String,
    ): IncomingMessage {
        val author = data.optJSONObject("author") ?: JSONObject()
        val members = parseReferencedMembers(data).toMap()
        return IncomingMessage(
            eventId = data.optString("id"),
            kind = kind,
            targetId = target(data, author),
            authorId = author.openidOf(),
            authorName = author.optString("username"),
            // 平台把 @ 替换成 `<@member_openid>`，直接显示就是一串乱码，
            // 所以用 mentions[] 里的昵称还原成 `@昵称`。
            text = sanitizeFaceTags(renderMentions(data.optString("content"), members)),
            attachments = parseAttachments(data),
            at = parseTimestamp(data.optString("timestamp")),
            // 同一 msg_id 会被重复推送，按事件 id 去重。
            dedupKey = data.optString("id"),
            // 引用回复要填 message_reference.message_id。全量模式的群消息常常**没有 msg_idx**，
            // 这时退回事件 id（实测平台认 id 也能显示引用），否则全量群里根本引用不了。
            quoteRefIdx = sceneExt(data, "msg_idx") ?: data.optString("id").ifBlank { null },
            quotedRefIdx = sceneExt(data, "ref_msg_idx"),
            quotedPreview = parseQuotedPreview(data),
            referencedMembers = members.toList(),
            authorAvatar = author.optString("avatar").takeIf { it.isNotBlank() },
            authorUserOpenId = author.optString("id").ifBlank { author.optString("user_openid") }
                .takeIf { it.isNotBlank() },
            authorIsBot = author.optBoolean("bot", false),
            // 群角色三级：群主 / 管理员 / 群成员。字段名先按官方最可能的名字挨个兜。
            authorRole = listOf("member_role", "role", "member_type", "role_type")
                .firstNotNullOfOrNull { key ->
                    author.optString(key).takeIf { it.isNotBlank() }
                },
            // 整个 author 原样留下：一次就能看出角色字段叫什么、有没有值。
            authorJson = author.toString(),
            arkJson = parseArk(data),
        )
    }

    /**
     * 把内容里的 `<@openid>` / `<@all>` 换成可读的 `@昵称` / `@全体成员`。
     *
     * 官方文档：消息里 @ 某成员会被替换成 `<@member_openid>`，@全体成员是 `<@all>`。
     * 拿不到昵称时退化成 `@成员`，总比一串 openid 强。
     */
    private fun renderMentions(text: String, members: Map<String, String>): String {
        if (!text.contains("<@")) return text
        return MENTION_PATTERN.replace(text) { match ->
            val id = match.groupValues[1]
            when {
                id.equals("all", ignoreCase = true) -> "@全体成员"
                else -> members[id]?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "@成员"
            }
        }
    }

    /**
     * 清掉 QQ 的表情/富文本标签。
     *
     * 别的客户端发来的表情会以 `<faceType=1,faceId="312",ext="eyJ0ZXh0...">` 的形式混在正文里，
     * 直接显示就是一大串 base64 乱码。拿不到表情图片映射，所以统一替换成 `[表情]`。
     */
    private fun sanitizeFaceTags(text: String): String {
        if (!text.contains('<')) return text
        var out = FACE_TAG.replace(text, "[表情]")
        out = GENERIC_TAG.replace(out, "")
        return out.trim()
    }

    /**
     * 结构化卡片：**只取顶层 `ark_data`**。
     *
     * 曾经也从 `msg_elements[].ark_data` 兜底，结果踩了个大坑：一条「引用卡片 + 正文 1」的消息，
     * msg_elements 里放的是**被引用的那张卡片**，兜底一取就把整条消息渲染成了卡片，
     * 用户发的正文「1」直接消失。`msg_elements` 是引用内容的容器，不是本条消息的内容。
     */
    private fun parseArk(data: JSONObject): String? {
        data.optJSONObject("ark_data")?.let { return it.toString() }
        return null
    }

    /** 群成员用 `member_openid`，单聊用户用 `user_openid`，兜底 `id`。 */
    private fun JSONObject.openidOf(): String =
        optString("member_openid")
            .ifBlank { optString("user_openid") }
            .ifBlank { optString("id") }

    private fun JSONObject.firstNonBlank(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key -> optString(key).takeIf { it.isNotBlank() } }.orEmpty()

    private fun parseAttachments(data: JSONObject): List<Attachment> {
        val array = data.optJSONArray("attachments") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url").ifBlank { item.optString("file_url") }
            if (url.isBlank()) {
                null
            } else {
                Attachment(
                    url = url,
                    contentType = item.optString("content_type"),
                    fileName = item.optString("filename").ifBlank { null },
                    width = item.optInt("width").takeIf { it > 0 },
                    height = item.optInt("height").takeIf { it > 0 },
                    voiceWavUrl = item.optString("voice_wav_url").ifBlank { null },
                    asrText = item.optString("asr_refer_text").ifBlank { null },
                    size = item.optLong("size").takeIf { it > 0 }
                        ?: item.optLong("file_size").takeIf { it > 0 },
                )
            }
        }
    }

    /**
     * `message_scene.ext` 是 `[]string`，元素形如 `"msg_idx=REFIDX_xxx=="`，不是对象。
     * 官方示例：`"ext": ["ref_msg_idx=REFIDX_aaa==", "msg_idx=REFIDX_zzz=="]`
     */
    private fun sceneExt(data: JSONObject, key: String): String? {
        val array = data.optJSONObject("message_scene")?.optJSONArray("ext") ?: return null
        return (0 until array.length())
            .mapNotNull { array.optString(it).takeIf { entry -> entry.isNotBlank() } }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * 引用消息里被引用那条的「作者：内容」。
     * 平台不会把被引用的消息单独推一条事件，只嵌在 `msg_elements` 里（还可能嵌套）。
     */
    private fun parseQuotedPreview(data: JSONObject): String? {
        val elements = data.optJSONArray("msg_elements") ?: return null
        val candidates = (0 until elements.length()).mapNotNull { elements.optJSONObject(it) }
        if (candidates.isEmpty()) return null

        val wanted = sceneExt(data, "ref_msg_idx")
        val element = candidates.firstOrNull { wanted != null && it.optString("msg_idx") == wanted }
            ?: candidates.first()

        val author = element.optJSONObject("author")
        val name = author?.optString("username").orEmpty()
            .ifBlank { author?.openidOf().orEmpty().take(8) }
        val raw = sanitizeFaceTags(element.optString("content"))
        // 被引用的如果是一份「合并转发聊天记录」，原文是 `=== 消息 1 ===` + `[消息内容]` 这种格式，
        // 直接塞进小引用条就是一串标记（用户明确说「这些不需要」），换成 `[聊天记录] N 条`。
        // 普通文本仍然原样显示（正文 + 上面的发送者昵称）。
        val body = ChatRecordParser.previewOf(raw) ?: raw.ifBlank {
            val att = element.optJSONArray("attachments")?.optJSONObject(0)
            val type = att?.optString("content_type").orEmpty()
            when {
                att == null -> "[消息]"
                type.startsWith("image") -> "[图片]"
                type.startsWith("video") -> "[视频]"
                type.startsWith("audio") || att.optString("voice_wav_url").isNotBlank() -> "[语音]"
                else -> "[附件]"
            }
        }
        return if (name.isBlank()) body else "$name：$body"
    }

    /** 事件里能顺手学到的成员：`mentions[]` 与 `msg_elements[].author`。 */
    private fun parseReferencedMembers(data: JSONObject): List<Pair<String, String>> {
        val found = linkedMapOf<String, String>()

        fun harvest(element: JSONObject) {
            val source = element.optJSONObject("author") ?: element
            val openid = source.openidOf()
            val name = source.optString("username")
                .ifBlank { source.optString("name") }
                .ifBlank { source.optString("nickname") }
            // 宁可漏收，也不能把 id 当名字记下来。
            if (openid.isNotBlank() && name.isNotBlank()) found[openid] = name
        }

        data.optJSONArray("mentions")?.let { mentions ->
            (0 until mentions.length()).forEach { index -> mentions.optJSONObject(index)?.let(::harvest) }
        }
        data.optJSONArray("msg_elements")?.let { elements ->
            (0 until elements.length()).forEach { index ->
                val element = elements.optJSONObject(index) ?: return@forEach
                harvest(element)
                // 引用消息里还能再嵌一层引用。
                element.optJSONArray("msg_elements")?.let { nested ->
                    (0 until nested.length()).forEach { inner -> nested.optJSONObject(inner)?.let(::harvest) }
                }
            }
        }

        return found.map { (id, name) -> id to name }
    }

    /**
     * 部分事件给 Unix 秒（如 GROUP_ADD_ROBOT），消息事件给 RFC3339。
     * minSdk 24 上 `java.time` 需要脱糖，这里用 SimpleDateFormat 并容忍解析失败。
     */
    fun parseTimestamp(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()

        raw.toLongOrNull()?.let { seconds ->
            return if (seconds < 100_000_000_000L) seconds * 1000L else seconds
        }

        return runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(raw)?.time }
            .getOrNull()
            ?: runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(raw)?.time }.getOrNull()
            ?: System.currentTimeMillis()
    }
}
