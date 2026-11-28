package top.aryun.botclient.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 发送方式（决策 A+C 的落地）。
 *
 * 背景：带 `msg_id` 发出的消息在 QQ 里表现为"回复那条消息"，平台会自动 @ 原消息作者。
 * 所以默认必须是「普通消息」，只有被拒绝时才降级成引用回复。
 */
enum class SendMode(val label: String, val description: String) {
    /** 普通消息优先；被拒时自动降级为被动回复。 */
    Auto("自动（推荐）", "先发普通消息，不引用不 @；被平台拒绝时改用引用回复"),

    /** 只发普通消息，不引用、不 @ 任何人。 */
    Active("仅普通消息", "不引用不 @；若对方关闭了主动消息会发送失败"),

    /** 被动回复 + 引用：满足配额的同时显示为引用某条消息。 */
    Passive("仅引用回复", "带引用发出（显示为回复某条消息）；4~5 次后需对方再发消息"),
}

/**
 * 本机设置。
 *
 * 除了发送方式，还存两类「平台不给、只能用户手填」的标识：
 *  - 群号：机器人接口只给 `group_openid`，拿不到真群号，也就拼不出群头像；
 *  - 成员 QQ 号：只给 `openid`，同样拼不出头像。
 *
 * 两者都只存本机、只用于拼头像 URL，不参与任何接口调用、不上传。
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var sendMode: SendMode
        get() = runCatching {
            SendMode.valueOf(prefs.getString(KEY_SEND_MODE, SendMode.Auto.name) ?: SendMode.Auto.name)
        }.getOrDefault(SendMode.Auto)
        set(value) = prefs.edit().putString(KEY_SEND_MODE, value.name).apply()

    /**
     * 用户手动退出过登录吗。
     *
     * 快捷登录（构建期注入凭证）必须能被关掉，否则用户退出后会立刻被重新登进去，
     * 变成一个「退不出去」的死循环。退出一次就永久关掉，直到清数据重装。
     */
    var quickLoginDisabled: Boolean
        get() = prefs.getBoolean(KEY_QUICK_LOGIN_DISABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_QUICK_LOGIN_DISABLED, value).apply()

    // ---- 群号（按会话 key 存） ----

    fun groupNumbers(): Map<String, String> = mapByPrefix(PREFIX_GROUP_NO)

    fun groupNumber(conversationKey: String): String? =
        prefs.getString(PREFIX_GROUP_NO + conversationKey, null)?.takeIf { it.isNotBlank() }

    fun setGroupNumber(conversationKey: String, number: String) {
        val clean = number.filter { it.isDigit() }
        prefs.edit().apply {
            if (clean.isBlank()) remove(PREFIX_GROUP_NO + conversationKey)
            else putString(PREFIX_GROUP_NO + conversationKey, clean)
        }.apply()
    }

    // ---- 成员 QQ 号（按 openid 存） ----

    fun contactQqs(): Map<String, String> = mapByPrefix(PREFIX_QQ)

    fun contactQq(authorId: String): String? =
        prefs.getString(PREFIX_QQ + authorId, null)?.takeIf { it.isNotBlank() }

    fun setContactQq(authorId: String, qq: String) {
        if (authorId.isBlank()) return
        val clean = qq.filter { it.isDigit() }
        prefs.edit().apply {
            if (clean.isBlank()) remove(PREFIX_QQ + authorId)
            else putString(PREFIX_QQ + authorId, clean)
        }.apply()
    }

    private fun mapByPrefix(prefix: String): Map<String, String> = prefs.all.entries
        .mapNotNull { entry ->
            val raw = entry.value as? String ?: return@mapNotNull null
            if (!entry.key.startsWith(prefix) || raw.isBlank()) return@mapNotNull null
            entry.key.removePrefix(prefix) to raw
        }
        .toMap()

    // ---- 平台直接给的头像（author.avatar，有值就优先用） ----

    fun memberAvatars(): Map<String, String> = mapByPrefix(PREFIX_AVATAR)

    fun memberAvatar(authorId: String): String? =
        prefs.getString(PREFIX_AVATAR + authorId, null)?.takeIf { it.isNotBlank() }

    fun setMemberAvatar(authorId: String, url: String) {
        if (authorId.isBlank() || url.isBlank()) return
        if (prefs.getString(PREFIX_AVATAR + authorId, null) == url) return
        prefs.edit().putString(PREFIX_AVATAR + authorId, url).apply()
    }

    // ---- 置顶会话 ----

    fun pinnedKeys(): Set<String> = prefs.getStringSet(KEY_PINNED, emptySet())?.toSet().orEmpty()

    fun setPinned(conversationKey: String, pinned: Boolean) {
        val current = pinnedKeys()
        val next = if (pinned) current + conversationKey else current - conversationKey
        prefs.edit().putStringSet(KEY_PINNED, next).apply()
    }

    // ---- 哪些群已经确认开了「全量消息」 ----
    // 平台没有查询接口，只有收到 GROUP_MESSAGE_CREATE 才能确认，所以记在本机。

    fun fullMessageGroups(): Set<String> =
        prefs.getStringSet(KEY_FULL_GROUPS, emptySet())?.toSet().orEmpty()

    fun markFullMessage(conversationKey: String) {
        val current = fullMessageGroups()
        if (conversationKey in current) return
        prefs.edit().putStringSet(KEY_FULL_GROUPS, current + conversationKey).apply()
    }

    // ---- 服务器消息同步（可选）----
    // 平台不推送机器人自己发的消息，所以服务器上自动回复的内容只能靠服务器回传。

    var outboxUrl: String
        // 个人版把地址预置在 BuildConfig 里（正式版为空），装完即用。
        get() = prefs.getString(KEY_OUTBOX_URL, null)?.takeIf { it.isNotBlank() }
            ?: top.aryun.botclient.BuildConfig.OUTBOX_URL
        set(value) = prefs.edit().putString(KEY_OUTBOX_URL, value.trim()).apply()

    var outboxToken: String
        get() = prefs.getString(KEY_OUTBOX_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: top.aryun.botclient.BuildConfig.OUTBOX_TOKEN
        set(value) = prefs.edit().putString(KEY_OUTBOX_TOKEN, value.trim()).apply()

    /** 上次拉到的位置（Unix 毫秒），服务端按 `at > since` 返回。 */
    var outboxSince: Long
        get() = prefs.getLong(KEY_OUTBOX_SINCE, 0L)
        set(value) = prefs.edit().putLong(KEY_OUTBOX_SINCE, value).apply()

    private companion object {
        const val PREFS = "guanji.settings"
        const val KEY_SEND_MODE = "send_mode"
        const val KEY_QUICK_LOGIN_DISABLED = "quick_login_disabled"
        const val KEY_FULL_GROUPS = "full_groups"
        const val KEY_PINNED = "pinned"
        const val KEY_OUTBOX_URL = "outbox_url"
        const val KEY_OUTBOX_TOKEN = "outbox_token"
        const val KEY_OUTBOX_SINCE = "outbox_since"
        const val PREFIX_GROUP_NO = "group_no:"
        const val PREFIX_QQ = "qq:"
        const val PREFIX_AVATAR = "avatar:"
    }
}

/** 头像 URL 拼装。平台不给头像字段，只能靠用户手填的号码去公开图床取。 */
object AvatarUrls {
    /** 群头像：`https://p.qlogo.cn/gh/{群号}/{群号}/` */
    fun group(groupNumber: String): String? =
        groupNumber.takeIf { it.isNotBlank() }?.let { "https://p.qlogo.cn/gh/$it/$it/" }

    /** 用户头像：`https://q1.qlogo.cn/g?b=qq&nk={QQ}&src_uin=www.jlwz.cn&s=0` */
    fun user(qq: String): String? =
        qq.takeIf { it.isNotBlank() }?.let { "https://q1.qlogo.cn/g?b=qq&nk=$it&src_uin=www.jlwz.cn&s=0" }
}
