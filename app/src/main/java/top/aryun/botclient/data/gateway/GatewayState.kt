package top.aryun.botclient.data.gateway

/**
 * 网关事件订阅位。
 *
 * 实测（真机，个人主体机器人）：`GUILDS | PUBLIC_GUILD_MESSAGES | GROUP_AND_C2C`
 * = 1107296257 被服务端接受，READY 正常。
 * 只传 `GROUP_AND_C2C`（33554432）也能收到群聊/单聊，但拿不到基础事件，不推荐。
 *
 * 注意：传了没有权限的 intents，网关会直接 close（4013/4014），因此保留降级路径。
 */
object Intents {
    const val GUILDS = 1 shl 0
    const val GUILD_MEMBERS = 1 shl 1
    const val GUILD_MESSAGES = 1 shl 9
    const val GROUP_AND_C2C = 1 shl 25
    const val PUBLIC_GUILD_MESSAGES = 1 shl 30

    /** 默认有权限、无需申请的基础事件。 */
    const val BASE = GUILDS or PUBLIC_GUILD_MESSAGES

    /** 收群聊/单聊消息必需的位（需在开放平台申请事件订阅）。 */
    const val GROUP = BASE or GROUP_AND_C2C

    fun describe(value: Int): String = buildList {
        if (value and GUILDS != 0) add("GUILDS")
        if (value and GUILD_MEMBERS != 0) add("GUILD_MEMBERS")
        if (value and GUILD_MESSAGES != 0) add("GUILD_MESSAGES")
        if (value and GROUP_AND_C2C != 0) add("GROUP_AND_C2C_EVENT")
        if (value and PUBLIC_GUILD_MESSAGES != 0) add("PUBLIC_GUILD_MESSAGES")
    }.joinToString(" + ").ifBlank { "0" }
}

/**
 * 连接层状态机。
 *
 * UI 必须把这些状态如实透出（尤其是 [Retrying] 的 attempt 与 [Degraded] 的原因），
 * 否则用户只会看到"没反应"，而不知道是掉线、限流还是权限不足。
 */
sealed interface GatewayState {
    /** 未启动或已主动停止。 */
    data object Idle : GatewayState

    /** 已建 socket，等待 HELLO。 */
    data object Connecting : GatewayState

    /** 已 READY 或 RESUMED。 */
    data class Online(
        val sessionId: String?,
        val seq: Int?,
        val intents: Int,
        /** true 表示这次是 resume 恢复的，断线期间的事件已补发。 */
        val resumed: Boolean,
    ) : GatewayState

    /** 退避重连中。 */
    data class Retrying(val attempt: Int, val reason: String, val delayMs: Long) : GatewayState

    /** 连接还在，但群/单聊事件权限不足，收不到消息。 */
    data class Degraded(val intents: Int, val reason: String) : GatewayState

    /** 不可自愈（如机器人被封禁、被下架）。 */
    data class Failed(val reason: String) : GatewayState
}

/** 网关 `op:0` Dispatch 解码后的结果。 */
sealed interface GatewayDispatch {
    /** 一条聊天消息。 */
    data class Message(val message: IncomingMessage) : GatewayDispatch

    /** 通知类事件（入群/退群/成员增减/好友添加/入群申请），不建会话。 */
    data class Noticed(val eventName: String, val kind: String, val groupId: String, val memberId: String, val at: Long) :
        GatewayDispatch

    /** 未归类事件，原样上报便于排查。 */
    data class Other(val eventName: String) : GatewayDispatch
}

enum class TargetKind { Group, C2c }

data class Attachment(
    val url: String,
    val contentType: String,
    val fileName: String?,
    val width: Int?,
    val height: Int?,
    /** 语音：WAV 播放地址。 */
    val voiceWavUrl: String?,
    /** 语音：平台提供的 ASR 文本。 */
    val asrText: String?,
    /** 文件大小（字节）。平台不一定给，没有就是 null。 */
    val size: Long? = null,
)

/**
 * 收到的消息。
 *
 * [dedupKey] 用事件里的 `id`：平台会重复推送同一事件，落库必须靠它去重。
 * [quoteRefIdx] 是「我要引用它」时回填给 `message_reference.message_id` 的值，
 * 来自 `message_scene.ext` 里的 `msg_idx=`，**不是** `id`。
 */
data class IncomingMessage(
    val eventId: String,
    val kind: TargetKind,
    /** 群聊=group_openid；单聊=发送者 user_openid。 */
    val targetId: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val attachments: List<Attachment>,
    val at: Long,
    val dedupKey: String,
    val quoteRefIdx: String?,
    /** 这条消息本身引用了别人（引用预览可能为空）。 */
    val quotedRefIdx: String?,
    /** 被引用那条的「作者：内容」，从 msg_elements 里挖，可能为空。 */
    val quotedPreview: String?,
    /** 事件里顺带出现的成员（mentions / 被引用作者），可用于补全 @ 显示名。 */
    val referencedMembers: List<Pair<String, String>>,
    /**
     * 是否由「全量模式」推来（GROUP_MESSAGE_CREATE）。
     * 只有群里开了「接收所有消息」才会推这种事件；平台没有任何查询接口，
     * 所以收到它本身就是「全量已授权」的唯一证据。
     */
    val fullMessage: Boolean = false,
    /**
     * 事件里 `author.avatar`。官方文档把它列在 GroupUser 里，
     * 有值就是能直接用的头像 URL——比让用户手填 QQ 号靠谱，所以优先用它。
     */
    val authorAvatar: String? = null,
    /**
     * 发送者自己的用户 openid（群消息里是 `author.id`，与群内的 `member_openid` 不是一回事）。
     * 想给群成员发私聊时用的是这个，不是 member_openid。
     */
    val authorUserOpenId: String? = null,
    /** 发送者是不是机器人（`author.bot`），用来在昵称后标 Bot。 */
    val authorIsBot: Boolean = false,
    /**
     * 发言人的群内角色（原始字符串）。
     *
     * 朋友实测：官方机器人**在消息事件里就能收到**权限字段（群主 / 管理员 / 群成员三级），
     * 不用等群成员列表接口。字段可能叫 member_role / role / member_type，全部兜一遍，
     * 拿不到才退回成员列表。
     */
    val authorRole: String? = null,
    /** `author` 对象的完整原文。只在调试信息里展示，用来确认角色字段到底叫什么。 */
    val authorJson: String? = null,
    /** 结构化卡片（ark_data）原始 JSON，用来画卡片气泡。 */
    val arkJson: String? = null,
)
