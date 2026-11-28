package top.aryun.botclient.data.repo

import top.aryun.botclient.data.db.AppDatabase
import top.aryun.botclient.data.db.ContactEntity
import top.aryun.botclient.data.db.ConversationEntity
import top.aryun.botclient.data.db.MessageEntity
import top.aryun.botclient.data.gateway.IncomingMessage
import top.aryun.botclient.data.gateway.TargetKind

/**
 * 会话与消息的本地库访问。
 *
 * 必须落库的原因：平台没有任何历史消息接口，客户端只能在事件到达那一刻把消息写下来，
 * 否则一断线（或一重启）就永久丢失。[MessageDao.insert] 用 IGNORE 策略，靠
 * `(conversationKey, dedupKey)` 唯一索引挡住平台的重复推送。
 */
class ChatRepository(private val db: AppDatabase) {

    private val messageDao = db.messageDao()
    private val conversationDao = db.conversationDao()
    private val contactDao = db.contactDao()

    suspend fun conversations(): List<ConversationEntity> = conversationDao.all()

    suspend fun searchMessages(query: String): List<MessageEntity> =
        messageDao.searchMessages(query)

    suspend fun contacts(): List<ContactEntity> = contactDao.all()

    /** 收到消息 / 手动添加时顺手记一条联系人（生命周期比会话长）。 */
    suspend fun upsertContact(key: String, kind: TargetKind, targetId: String, displayName: String) {
        contactDao.upsert(
            ContactEntity(key = key, kind = kind.name, targetId = targetId, displayName = displayName),
        )
    }

    suspend fun deleteContact(key: String) {
        contactDao.delete(key)
    }

    suspend fun messages(conversationKey: String, limit: Int = 200): List<MessageEntity> =
        messageDao.pageRecent(conversationKey, limit)

    /** 收消息：先去重入库，再更新会话摘要与未读。 */
    suspend fun saveIncoming(
        conversationKey: String,
        kind: TargetKind,
        targetId: String,
        displayName: String,
        message: IncomingMessage,
        preview: String,
        isActiveConversation: Boolean,
        mediaUrl: String? = null,
        mediaKind: String? = null,
    ) {
        val dedupKey = message.dedupKey.ifBlank { "${message.eventId}:${message.at}" }

        messageDao.insert(
            MessageEntity(
                key = "in:$dedupKey",
                conversationKey = conversationKey,
                dedupKey = dedupKey,
                direction = "in",
                replyToMsgId = null,
                authorId = message.authorId,
                // 发言人昵称优先，拿不到才退回会话名——群聊里绝不能把群名当发言人。
                authorName = message.authorName.ifBlank { displayName },
                msgType = mediaKind ?: "text",
                text = message.text,
                mediaJson = mediaUrl?.let {
                    org.json.JSONObject().put("url", it).put("kind", mediaKind.orEmpty()).toString()
                },
                sentAt = message.at,
                status = "received",
                platformMsgId = message.eventId.ifBlank { null },
                quoteRef = message.quoteRefIdx,
                authorIsBot = message.authorIsBot,
                quotedPreview = message.quotedPreview,
                quotedRefIdx = message.quotedRefIdx,
                arkJson = message.arkJson,
            ),
        )

        upsertContact(conversationKey, kind, targetId, displayName)

        upsertConversation(
            key = conversationKey,
            kind = kind,
            targetId = targetId,
            displayName = displayName,
            preview = preview,
            at = message.at,
            bumpUnread = !isActiveConversation,
        )
    }

    /**
     * 发消息成功后落库；失败不写，避免库里出现假消息。
     *
     * [quoteRef] 传发送响应里的 `ext_info.ref_idx`：平台只在这条消息自己的引用索引上
     * 认「引用我」，缺了它，机器人自己发的消息就无法被引用（参考实现同款处理）。
     */
    suspend fun saveOutgoing(
        conversationKey: String,
        text: String,
        platformMsgId: String?,
        at: Long,
        quoteRef: String? = null,
        mediaUrl: String? = null,
        mediaKind: String? = null,
        quotedPreview: String? = null,
    ) {
        val dedupKey = "out:${platformMsgId ?: at}"
        messageDao.insert(
            MessageEntity(
                key = dedupKey,
                conversationKey = conversationKey,
                dedupKey = dedupKey,
                direction = "out",
                replyToMsgId = null,
                authorId = "self",
                authorName = "我",
                msgType = mediaKind ?: "text",
                text = text,
                mediaJson = mediaUrl?.let {
                    org.json.JSONObject().put("url", it).put("kind", mediaKind.orEmpty()).toString()
                },
                sentAt = at,
                status = "sent",
                platformMsgId = platformMsgId,
                quoteRef = quoteRef,
                quotedPreview = quotedPreview,
            ),
        )

        upsertConversation(
            key = conversationKey,
            kind = null,
            targetId = null,
            displayName = null,
            preview = text,
            at = at,
            bumpUnread = false,
        )
    }

    suspend fun markRead(conversationKey: String) = conversationDao.markRead(conversationKey)

    /** 只删本地一条消息（撤回成功后调用，或用户手动删除）。 */
    suspend fun deleteLocal(conversationKey: String, messageKey: String) {
        messageDao.deleteByKey(messageKey)
    }

    /** 撤回成功：平台侧已经没了，本地保留内容并打「已撤回」标记。 */
    suspend fun markRecalled(messageKey: String) {
        messageDao.markRecalled(messageKey)
    }

    /**
     * 服务器回传的「机器人已发消息」落库。
     *
     * 必须落库：聊天页打开时会从库里重载该会话消息并覆盖内存，
     * 只放内存会出现「列表里看得到、点进去就没了」。
     */
    suspend fun saveServer(
        conversationKey: String,
        itemId: String?,
        text: String,
        at: Long,
        mediaUrl: String? = null,
        mediaKind: String? = null,
    ) {
        val dedupKey = "srv:" + (itemId ?: "$at-${text.hashCode()}")
        messageDao.insert(
            MessageEntity(
                key = dedupKey,
                conversationKey = conversationKey,
                dedupKey = dedupKey,
                direction = "srv",
                replyToMsgId = null,
                authorId = "self",
                authorName = "机器人",
                msgType = mediaKind ?: "text",
                text = text,
                mediaJson = mediaUrl?.let {
                    org.json.JSONObject().put("url", it).put("kind", mediaKind.orEmpty()).toString()
                },
                sentAt = at,
                status = "sent",
                platformMsgId = null,
                quoteRef = null,
            ),
        )
    }

    suspend fun setMuted(conversationKey: String, muted: Boolean) =
        conversationDao.setMuted(conversationKey, muted)

    /**
     * 本地系统提示：管理员模块里「谁被禁言 / 解禁 / 移出」的操作留痕。
     *
     * 它**不是平台消息**——平台不会把这类操作推给客户端，所以只能自己记。
     * 必须落库，否则退出会话再进来就没了，用户会以为操作没生效。
     * `direction = "sys"`，UI 据此渲染成居中的一行灰字（QQ 里那种）。
     * 刻意**不更新**会话摘要：操作记录不该顶掉最后一条聊天预览。
     */
    suspend fun saveSystemHint(
        conversationKey: String,
        text: String,
        at: Long = System.currentTimeMillis(),
    ) {
        val dedupKey = "sys:$at"
        messageDao.insert(
            MessageEntity(
                key = dedupKey,
                conversationKey = conversationKey,
                dedupKey = dedupKey,
                direction = "sys",
                replyToMsgId = null,
                authorId = "self",
                authorName = "系统",
                msgType = "text",
                text = text,
                mediaJson = null,
                sentAt = at,
                status = "sent",
                platformMsgId = null,
                quoteRef = null,
            ),
        )
    }

    /** 用户手动改的群昵称（机器人接口拿不到真群名，只能手填）。 */
    suspend fun setDisplayName(conversationKey: String, name: String) =
        conversationDao.setDisplayName(conversationKey, name)

    /** 只清消息，**保留会话行**——联系人页要用它，删了下次就找不到这个人了。 */
    suspend fun clearMessages(conversationKey: String) {
        messageDao.clear(conversationKey)
        conversationDao.resetPreview(conversationKey)
    }

    /** 只删会话行，消息保留（用于消息页的「删除」）。 */
    suspend fun deleteConversationRow(conversationKey: String) {
        conversationDao.delete(conversationKey)
    }

    /** 真正删除一个联系人/群（只在联系人页长按删除时调）。 */
    suspend fun deleteConversation(conversationKey: String) {
        messageDao.clear(conversationKey)
        conversationDao.delete(conversationKey)
    }

    /** 用户手动添加的联系人（平台没有列表接口，只能自己维护）。 */
    suspend fun addConversation(
        key: String,
        kind: TargetKind,
        targetId: String,
        displayName: String,
    ) {
        conversationDao.upsert(
            ConversationEntity(
                key = key,
                kind = kind.name,
                targetId = targetId,
                displayName = displayName,
                lastMessageAt = System.currentTimeMillis(),
                lastPreview = "手动添加",
            ),
        )
    }

    private suspend fun upsertConversation(
        key: String,
        kind: TargetKind?,
        targetId: String?,
        displayName: String?,
        preview: String,
        at: Long,
        bumpUnread: Boolean,
    ) {
        val existing = conversationDao.all().firstOrNull { it.key == key }
        val entity = ConversationEntity(
            key = key,
            kind = (kind ?: existing?.let { kindOf(it.kind) })?.name ?: TargetKind.C2c.name,
            targetId = targetId ?: existing?.targetId.orEmpty(),
            displayName = displayName ?: existing?.displayName.orEmpty(),
            muted = existing?.muted ?: false,
            unread = if (bumpUnread) (existing?.unread ?: 0) + 1 else (existing?.unread ?: 0),
            lastMessageAt = at,
            lastPreview = preview,
        )
        conversationDao.upsert(entity)
    }

    private fun kindOf(raw: String): TargetKind? =
        TargetKind.entries.firstOrNull { it.name == raw }
}
