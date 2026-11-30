package top.aryun.botclient.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * 本地消息表。
 *
 * 三条硬约束（都由平台限制倒推出来）：
 *  1. **必须自建**：平台没有任何历史消息接口，断线期间的事件永久丢失，只能在事件到达那一刻落库。
 *  2. **必须去重**：平台会重复推送同一事件，唯一键用 `(conversationKey, dedupKey)`。
 *  3. **msg_id 是不透明字符串**：单聊两段 `ROBOT1.0_a.b`、群聊三段 `ROBOT1.0_a.b.c`，
 *     禁止按 `.` 切分或做长度校验，只能整体存取。
 */
@Entity(
    tableName = "message",
    indices = [
        Index(value = ["conversationKey", "dedupKey"], unique = true),
        Index(value = ["conversationKey", "sentAt"]),
    ],
)
data class MessageEntity(
    @PrimaryKey val key: String,
    /** 本地会话主键：群 = "group:<group_openid>"，单聊 = "c2c:<user_openid>"。 */
    val conversationKey: String,
    /** 平台事件 id（去重键），不解析、不切分。 */
    val dedupKey: String,
    /** outgoing / incoming。 */
    val direction: String,
    /** 群聊回复要用的触发消息 id。 */
    val replyToMsgId: String?,
    val authorId: String,
    val authorName: String,
    /** text / image / video / voice / file / markdown / unknown。 */
    val msgType: String,
    val text: String,
    /** 附件 JSON：url / content_type / 尺寸 / voice_wav_url / asr_refer_text。 */
    val mediaJson: String?,
    val sentAt: Long,
    /** sending / sent / failed，发送失败要能重试。 */
    val status: String,
    val platformMsgId: String?,
    /** 这条消息的引用凭证（收到的消息取事件里的 `msg_idx`），左滑引用它时用。 */
    val quoteRef: String? = null,
    /** 已撤回：平台侧撤回成功，本地保留内容并打标（QQ 里已经看不到了）。 */
    val recalled: Boolean = false,
    /** 发送者是机器人（`author.bot`），UI 在昵称后标 Bot。 */
    val authorIsBot: Boolean = false,
    /** 这条消息引用了谁：形如「昵称：被引用正文」，用于渲染引用态气泡。 */
    val quotedPreview: String? = null,
    /** 被引用那条消息的 ref_idx（`message_scene.ext` 的 ref_msg_idx），点击引用条时靠它定位。 */
    val quotedRefIdx: String? = null,
    /** 结构化卡片（ark_data）原始 JSON。 */
    val arkJson: String? = null,
)

@Dao
interface MessageDao {
    /** 重复事件直接忽略：返回 -1 表示已存在，可据此跳过 UI 刷新与未读累加。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity): Long

    /** 最近 N 条；不带 offset 的重载会让 Room 的代码生成器报重复方法，所以分开命名。 */
    @Query("SELECT * FROM message WHERE key = :key LIMIT 1")
    suspend fun byKey(key: String): MessageEntity?

    @Query("SELECT * FROM message WHERE conversationKey = :key ORDER BY sentAt DESC LIMIT :limit")
    suspend fun pageRecent(key: String, limit: Int = 50): List<MessageEntity>

    @Query("SELECT * FROM message WHERE conversationKey = :key ORDER BY sentAt DESC LIMIT :limit OFFSET :offset")
    suspend fun pageAt(key: String, limit: Int, offset: Int): List<MessageEntity>

    @Query("UPDATE message SET status = :status, platformMsgId = :platformMsgId WHERE key = :key")
    suspend fun markSent(key: String, status: String, platformMsgId: String?)

    @Query("DELETE FROM message WHERE conversationKey = :key")
    suspend fun clear(key: String)

    /** 回写附件 JSON（目前只用来记图片宽高比，避免重进会话时按错误比例裁切）。 */
    @Query("UPDATE message SET mediaJson = :json WHERE key = :key")
    suspend fun updateMediaJson(key: String, json: String)

    @Query("DELETE FROM message WHERE key = :key")
    suspend fun deleteByKey(key: String)

    /** 撤回成功后只打标，不删内容——本地要能继续看到「这条被撤回了」。 */
    @Query("UPDATE message SET recalled = 1 WHERE key = :key")
    suspend fun markRecalled(key: String)

    /** 全局搜索：跨会话按正文模糊匹配，最近优先。 */
    @Query("SELECT * FROM message WHERE text LIKE '%' || :q || '%' ORDER BY sentAt DESC LIMIT 120")
    suspend fun searchMessages(q: String): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM message WHERE conversationKey = :key")
    suspend fun count(key: String): Int
}

/** 会话表：会话列表的数据源。未读数在这里维护，不靠扫消息表。 */
@Entity(tableName = "conversation")
data class ConversationEntity(
    @PrimaryKey val key: String,
    val kind: String,
    val targetId: String,
    val displayName: String,
    val muted: Boolean = false,
    val unread: Int = 0,
    val lastMessageAt: Long = 0,
    val lastPreview: String = "",
)

@Dao
interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("SELECT * FROM conversation ORDER BY lastMessageAt DESC")
    suspend fun all(): List<ConversationEntity>

    @Query("UPDATE conversation SET unread = unread + 1, lastMessageAt = :at, lastPreview = :preview WHERE key = :key")
    suspend fun bump(key: String, at: Long, preview: String)

    @Query("UPDATE conversation SET unread = 0 WHERE key = :key")
    suspend fun markRead(key: String)

    @Query("UPDATE conversation SET muted = :muted WHERE key = :key")
    suspend fun setMuted(key: String, muted: Boolean)

    @Query("UPDATE conversation SET displayName = :name WHERE key = :key")
    suspend fun setDisplayName(key: String, name: String)

    /** 清空聊天记录但保留这一行：联系人页还要用它，下次能直接进会话。 */
    @Query("UPDATE conversation SET lastPreview = '', unread = 0 WHERE key = :key")
    suspend fun resetPreview(key: String)

    @Query("DELETE FROM conversation WHERE key = :key")
    suspend fun delete(key: String)
}

/**
 * 联系人表。
 *
 * 为什么单独一张表：会话（conversation）会随「清空聊天记录」被删掉，但**联系人要留着**，
 * 否则清一次记录就找不到这个人了。两者生命周期不同，不能混用一张表。
 */
@Entity(tableName = "contact")
data class ContactEntity(
    @PrimaryKey val key: String,
    val kind: String,
    val targetId: String,
    val displayName: String,
    val lastSeenAt: Long = System.currentTimeMillis(),
)

@Dao
interface ContactDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(contact: ContactEntity)

    @Query("SELECT * FROM contact")
    suspend fun all(): List<ContactEntity>

    @Query("DELETE FROM contact WHERE key = :key")
    suspend fun delete(key: String)
}

/**
 * 事件游标：resume 的关键。
 *
 * `session_id` 与 `seq` 每次变化都要落盘——进程被杀后只有靠它才能 resume，
 * 否则重启即重新 identify，断线期间的事件永久丢失。
 */
@Entity(tableName = "event_cursor")
data class EventCursorEntity(
    @PrimaryKey val appId: String,
    val sessionId: String?,
    val seq: Int?,
    val savedAt: Long,
)

@Dao
interface EventCursorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(cursor: EventCursorEntity)

    @Query("SELECT * FROM event_cursor WHERE appId = :appId")
    suspend fun load(appId: String): EventCursorEntity?
}
