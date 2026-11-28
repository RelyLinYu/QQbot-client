package top.aryun.botclient.domain

import top.aryun.botclient.data.gateway.TargetKind

/**
 * 被动回复窗口。
 *
 * 平台规则（见 `.api-spec`）：只有在「有人 @ 机器人 / 私聊机器人」之后的一段时间内，
 * 机器人才能带 `msg_id` 回消息，且同一触发消息能回的次数有限；超窗或超次就只能走主动消息，
 * 而主动消息受「用户可关闭 + 每日 1000 条」三重压制。
 *
 * 因此这个类不是可选的优化，而是**输入框能不能点的唯一依据**。
 *
 * 默认值取自规格（群 5 分钟 / 单聊 60 分钟，4~5 次）；这些数字**必须允许从设置里覆盖**，
 * 因为平台可能按主体或灰度调整，写死会在某天突然全部发不出去。
 */
data class ReplyWindow(
    val kind: TargetKind,
    /** 触发消息到达时刻。 */
    val triggerAtMillis: Long,
    /** 触发这条窗口的消息 id（平台事件里的 `id`），回复时作为 `msg_id` 带去，满足被动回复配额。 */
    val triggerMsgId: String? = null,
    /** 引用凭证：`message_scene.ext[]` 里的 `msg_idx`。带它才会显示成「引用某条消息」。 */
    val triggerQuoteRef: String? = null,
    /** 已用掉的回复次数（失败不占配额，只有成功才 +1）。 */
    val usedReplies: Int = 0,
) {
    val durationMillis: Long
        get() = when (kind) {
            TargetKind.Group -> GROUP_WINDOW_MS
            TargetKind.C2c -> C2C_WINDOW_MS
        }

    val maxReplies: Int
        get() = when (kind) {
            TargetKind.Group -> GROUP_MAX_REPLIES
            TargetKind.C2c -> C2C_MAX_REPLIES
        }

    fun expiresAtMillis(): Long = triggerAtMillis + durationMillis

    fun remainingMillis(now: Long = System.currentTimeMillis()): Long =
        (expiresAtMillis() - now).coerceAtLeast(0L)

    fun remainingReplies(): Int = (maxReplies - usedReplies).coerceAtLeast(0)

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = remainingMillis(now) == 0L

    /** 还能不能被动回复；不能时给 UI 一句话原因。 */
    fun state(now: Long = System.currentTimeMillis()): State = when {
        isExpired(now) -> State.Expired
        remainingReplies() == 0 -> State.Exhausted
        else -> State.Available(remainingMillis(now), remainingReplies())
    }

    /** 记一次成功回复。失败不调用；调用方只在 HTTP 2xx 时调。 */
    fun afterReply(): ReplyWindow = copy(usedReplies = usedReplies + 1)

    sealed interface State {
        data class Available(val remainingMillis: Long, val remainingReplies: Int) : State
        data object Expired : State
        data object Exhausted : State
    }

    /** UI 文案：输入栏上方那一条，必须如实说明"为什么不能发"。 */
    fun hint(now: Long = System.currentTimeMillis()): String = when (val s = state(now)) {
        is State.Available -> {
            val min = s.remainingMillis / 60_000
            val sec = (s.remainingMillis % 60_000) / 1_000
            "被动回复窗口 %02d:%02d · 剩余 %d 次".format(min, sec, s.remainingReplies)
        }

        State.Expired -> "被动回复窗口已过，需等对方再发消息；现在只能发主动消息（受限）"
        State.Exhausted -> "本条消息的回复次数已用完，需等对方再发消息"
    }

    companion object {
        /** 群聊窗口：规格写 5 分钟。 */
        const val GROUP_WINDOW_MS = 5 * 60 * 1000L

        /** 单聊窗口：规格写 60 分钟。 */
        const val C2C_WINDOW_MS = 60 * 60 * 1000L

        /** 群聊单条触发的最大回复次数：规格写 5 次。 */
        const val GROUP_MAX_REPLIES = 5

        /** 单聊单条触发的最大回复次数：规格写 4 次。 */
        const val C2C_MAX_REPLIES = 4
    }
}

/**
 * 会话级的窗口管理：一个会话里可能连着来好几条消息，每条各有自己的窗口。
 *
 * 语义：任意一条触发消息的窗口还有余量，就允许被动回复；发出去时**消耗最新的那个仍有
 * 余量的窗口**（平台按 msg_id 计次，所以回复要绑到具体某条触发消息上）。
 */
class ReplyWindowRegistry {
    private val byConversation = mutableMapOf<String, MutableList<ReplyWindow>>()

    fun onTrigger(
        conversationKey: String,
        kind: TargetKind,
        atMillis: Long,
        triggerMsgId: String? = null,
        triggerQuoteRef: String? = null,
    ) {
        byConversation.getOrPut(conversationKey) { mutableListOf() }
            .add(
                ReplyWindow(
                    kind = kind,
                    triggerAtMillis = atMillis,
                    triggerMsgId = triggerMsgId,
                    triggerQuoteRef = triggerQuoteRef,
                ),
            )
    }

    /** 找出这次回复该绑的窗口；返回 null 表示只能走主动消息。 */
    fun acquire(conversationKey: String, now: Long = System.currentTimeMillis()): Acquired? {
        val list = byConversation[conversationKey] ?: return null
        // 先清理彻底过期的，避免无限增长。
        list.removeAll { it.isExpired(now) && it.remainingReplies() > 0 }

        // 取「最新且仍可用」的那个：平台按 msg_id 计次，回应最近的触发最自然。
        val index = list.indexOfLast { it.state(now) is ReplyWindow.State.Available }
        if (index < 0) return null
        return Acquired(conversationKey, index, list[index])
    }

    /** 回复成功后才提交，避免失败也扣次数。 */
    fun commit(acquired: Acquired) {
        val list = byConversation[acquired.conversationKey] ?: return
        val current = list.getOrNull(acquired.index) ?: return
        list[acquired.index] = current.afterReply()
    }

    /** 清掉已过期且次数用完的窗口。会话被清空时调用。 */
    fun clear(conversationKey: String) {
        byConversation.remove(conversationKey)
    }

    data class Acquired(val conversationKey: String, val index: Int, val window: ReplyWindow)
}
