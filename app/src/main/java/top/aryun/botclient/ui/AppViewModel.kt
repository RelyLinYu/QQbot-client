package top.aryun.botclient.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.aryun.botclient.App
import top.aryun.botclient.data.ChatRecordParser
import top.aryun.botclient.data.SendMode
import top.aryun.botclient.data.api.ApiResult
import top.aryun.botclient.data.api.GroupMember
import top.aryun.botclient.data.api.QqBotApi
import top.aryun.botclient.data.api.SentMessage
import top.aryun.botclient.data.api.adminFailText as adminFailTextOf
import top.aryun.botclient.data.api.clampMuteSeconds
import top.aryun.botclient.data.api.durationText
import top.aryun.botclient.data.api.rfc3339Cst
import top.aryun.botclient.data.db.ConversationEntity
import top.aryun.botclient.data.db.MessageEntity
import top.aryun.botclient.data.gateway.GatewayDispatch
import top.aryun.botclient.data.gateway.GatewayState
import top.aryun.botclient.data.gateway.IncomingMessage
import top.aryun.botclient.data.gateway.TargetKind
import top.aryun.botclient.data.media.MediaKind
import top.aryun.botclient.domain.ReplyWindowRegistry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatMessageUi(
    val key: String,
    val direction: String,
    val authorName: String,
    val authorId: String = "",
    val text: String,
    val at: Long,
    /** 这条消息的引用凭证（`msg_idx`），左滑引用它时用。 */
    val quoteRef: String? = null,
    /** 平台侧的消息 id，撤回时要用。 */
    val platformMsgId: String? = null,
    /** 附件地址：本机选图是 content://，对方发来是 https://。 */
    val mediaUrl: String? = null,
    /** 图片宽高比（w/h）。从库里读出来的真实比例，没有就 null（UI 再解码补上并回写）。 */
    val mediaRatio: Float? = null,
    /** image / video / voice / file；null 表示纯文本。 */
    val mediaKind: String? = null,
    /** 文件消息的真实文件名（卡片左上角显示）。 */
    val fileName: String? = null,
    /** 文件大小（字节）。平台不给时为 null。 */
    val fileSize: Long? = null,
    /** 这条消息作者在群里的原始角色值（调试用，界面不直接显示）。 */
    val memberRoleRaw: String? = null,
    /** 发言人 author 原文（调试用）。 */
    val authorJson: String? = null,
    /** 已撤回：平台侧撤回成功，本地保留内容并打标。 */
    val recalled: Boolean = false,
    /** 发送者自己的用户 openid（群消息里要靠它发起私聊）。 */
    val peerOpenId: String? = null,
    /** 发送者是机器人 → 昵称后标 Bot。 */
    val isBot: Boolean = false,
    /** 引用态：这条消息引用了谁（形如「昵称：正文」）；null 表示不是引用消息。 */
    val quotedPreview: String? = null,
    /** 被引用那条消息的 ref_idx，点引用条时按它定位；null = 定位不了（比如那条不在本地）。 */
    val quotedRefIdx: String? = null,
    /** 结构化卡片原始 JSON（ark_data）；null 表示不是卡片消息。 */
    val arkJson: String? = null,
)

data class ConversationUi(
    val key: String,
    val kind: TargetKind,
    val targetId: String,
    val displayName: String,
    val unread: Int = 0,
    val lastText: String = "",
    val lastAt: Long = 0,
    val muted: Boolean = false,
)

/** 全局搜索命中的一条消息。 */
data class SearchHitUi(
    val messageKey: String,
    val conversationKey: String,
    val conversationName: String,
    val text: String,
    val at: Long,
    val outgoing: Boolean,
)

data class ContactUi(
    val key: String,
    val kind: TargetKind,
    val targetId: String,
    val displayName: String,
)

/**
 * 机器人在某个群里能不能做管理动作。
 *
 * 之所以不止「是/不是管理员」两个状态：查权限本身也可能失败
 * （这些群管理接口要内邀白名单，普通机器人一律 11253）。
 * 把失败吞成「不是管理员」会误导用户去反复确认群设置，所以失败要单独一个态。
 */
/**
 * 群成员列表的分页状态。
 *
 * [loaded] 区分「还没拉过」和「拉过但空」——不区分的话，白名单不通时会一直显示「正在加载」。
 */
data class GroupMembersUi(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val members: List<GroupMember> = emptyList(),
    /** 下一页游标；null = 没有更多了。 */
    val nextCursor: String? = null,
)

sealed interface GroupAdminStatus {
    /** 还没查回来。 */
    object Checking : GroupAdminStatus
    object Admin : GroupAdminStatus
    object NotAdmin : GroupAdminStatus
    /** 查不动，[reason] 直接给人看。 */
    data class Unknown(val reason: String) : GroupAdminStatus
}

/** 一条文件消息的下载进度。 */
data class DownloadUi(
    /** 0f..1f；null 表示大小未知。 */
    val progress: Float? = null,
    val done: Boolean = false,
    /** 完成后实际保存位置（给用户看的路径）。 */
    val savedPath: String? = null,
)

data class UiState(
    val loggedIn: Boolean = false,
    val appId: String = "",
    val connection: GatewayState = GatewayState.Idle,
    val conversations: List<ConversationUi> = emptyList(),
    val openChatKey: String? = null,
    val messages: Map<String, List<ChatMessageUi>> = emptyMap(),
    val draft: String = "",
    val sending: Boolean = false,
    val sendMode: SendMode = SendMode.Auto,
    /** 左滑选中的「引用目标」；发送时把它的 quoteRef 填进 message_reference。 */
    val pendingQuote: ChatMessageUi? = null,
    val showSettings: Boolean = false,
    /** 机器人资料弹窗。 */
    val showProfile: Boolean = false,
    val botSelf: top.aryun.botclient.data.api.BotSelf? = null,
    /** 会话列表搜索词。 */
    val search: String = "",
    /** 一次性的提示（如「已改用引用回复」），展示后由 UI 清掉。 */
    val notice: String? = null,
    val error: String? = null,
    /** 会话 key → 用户手填的群号（平台只给 group_openid），用来拼群头像。 */
    val groupNumbers: Map<String, String> = emptyMap(),
    /** openid → 用户手填的 QQ 号，用来拼成员头像。 */
    val contactQqs: Map<String, String> = emptyMap(),
    /** 已确认开启「全量消息」的群会话 key（收到 GROUP_MESSAGE_CREATE 才确认）。 */
    val fullMessageGroups: Set<String> = emptySet(),
    /** 平台直接给的头像（openid → author.avatar URL），优先于手填 QQ 号。 */
    val memberAvatars: Map<String, String> = emptyMap(),
    /** 联系人页（本机已知 + 手动添加）。 */
    val showContacts: Boolean = false,
    /** 联系人（与会话分开存：清空聊天记录不会删掉这里）。 */
    val contacts: List<ContactUi> = emptyList(),
    /** 置顶会话的 key。 */
    val pinnedKeys: Set<String> = emptySet(),
    /** 全局搜索页。 */
    val showSearch: Boolean = false,
    val searchQuery: String = "",
    val searchHits: List<SearchHitUi> = emptyList(),
    /** 群会话 key → 机器人在该群的管理能力（不在表里 = 还没查过）。 */
    val botAdmin: Map<String, GroupAdminStatus> = emptyMap(),
    /** "会话key|member_openid" → 禁言到期时刻（毫秒）；0 表示平台没给到期时间。 */
    val mutedMembers: Map<String, Long> = emptyMap(),
    /** 禁言/踢人请求进行中，用来禁掉按钮防止重复提交（平台 60 QPM，连点很容易撞限频）。 */
    val memberActionBusy: Boolean = false,
    /** 群会话 key → 成员列表分页状态。 */
    val groupMembers: Map<String, GroupMembersUi> = emptyMap(),
    /**
     * openid → 群内角色（`member` / `admin` / `owner`）。
     *
     * 消息事件里**不带**成员角色，只能靠群成员列表接口补。
     * 那个接口挂 11253 白名单，拿不到时这里就是空的，界面自然不显示角色标签。
     */
    val memberRoles: Map<String, String> = emptyMap(),
    /**
     * 待发送的 @ 目标（member_openid → 昵称）。
     *
     * 为什么要单独记：平台**只在 markdown 消息里**支持真实 @
     * （官方文本交互文档：`<qqbot-at-user id="" />` 支持的消息类型是「markdown 消息」）。
     * 普通文本消息里发 `<@openid>` 一律渲染成纯文本，这就是以前「假 @」的根因。
     */
    val pendingMentions: Map<String, String> = emptyMap(),
    /** 文件消息 key → 下载进度。 */
    val downloads: Map<String, DownloadUi> = emptyMap(),
)

class AppViewModel : ViewModel() {

    private val app get() = App.instance
    private val credentials get() = app.credentials
    private val api: QqBotApi get() = app.api
    private val gateway get() = app.gateway
    private val repo get() = app.repository
    private val settings get() = app.settings

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val windows = ReplyWindowRegistry()
    /** 本次启动已自动补过资料的会话，避免每次进联系人页都打一遍接口。 */
    private val infoRefreshedKeys = mutableSetOf<String>()
    private var tokenCache: String? = null
    private var tokenExpiresAt = 0L

    init {
        val loggedIn = credentials.appId != null && credentials.appSecret != null
        _state.update {
            it.copy(
                loggedIn = loggedIn,
                appId = credentials.appId.orEmpty(),
                // 发送方式固定「自动」，不再提供切换（设置页已移除）。
                // 即使本机存过 Active/Passive 的旧值也忽略，避免行为跟界面不一致。
                sendMode = SendMode.Auto,
                groupNumbers = settings.groupNumbers(),
                contactQqs = settings.contactQqs(),
                fullMessageGroups = settings.fullMessageGroups(),
                memberAvatars = settings.memberAvatars(),
            )
        }
        observeGateway()
        observeUnreadBadge()
        if (loggedIn) {
            // 先从本地库恢复上次的会话与消息——平台没有历史消息接口，本地库就是唯一记录。
            loadFromDb()
            gateway.ensureStarted()
            // 数据来源只有一条：网关推送 + 本地库。没有服务器托管、没有 outbox 轮询。
        }
    }

    /** 未读总数变化 → 同步桌面角标。 */
    private fun observeUnreadBadge() {
        viewModelScope.launch {
            state
                .map { st -> st.conversations.sumOf { it.unread } }
                .distinctUntilChanged()
                .collect { count -> runCatching { app.updateUnreadBadge(count) } }
        }
    }

    private fun observeGateway() {
        viewModelScope.launch {
            gateway.state.collect { s ->
                _state.update { it.copy(connection = s) }
                if (s is GatewayState.Failed) _state.update { it.copy(error = s.reason) }
            }
        }
        viewModelScope.launch {
            gateway.events.collect { event ->
                if (event is GatewayDispatch.Message) onIncoming(event.message)
            }
        }
    }

    private fun loadFromDb() {
        viewModelScope.launch {
            val list = runCatching { repo.conversations() }.getOrDefault(emptyList())
            _state.update { st -> st.copy(conversations = list.map { it.toUi() }) }
        }
        viewModelScope.launch {
            val contacts = runCatching { repo.contacts() }.getOrDefault(emptyList())
            _state.update { st ->
                st.copy(contacts = contacts.map { ContactUi(it.key, TargetKind.valueOf(it.kind), it.targetId, it.displayName) })
            }
        }
    }

    fun login(appId: String, secret: String) {
        val id = appId.trim()
        val key = secret.trim()
        if (id.isBlank() || key.isBlank()) {
            _state.update { it.copy(error = "AppID 与 AppSecret 都要填") }
            return
        }
        credentials.appId = id
        credentials.appSecret = key
        _state.update { it.copy(loggedIn = true, appId = id, error = null) }
        gateway.start()
    }

    fun logout() {
        gateway.stop()
        credentials.clear()
        tokenCache = null
        // 主动退出 = 不想再被快捷登录顶回来，永久关掉（清数据重装才恢复）。
        _state.value = UiState()
    }

    fun reconnect() = gateway.ensureStarted()

    fun openChat(key: String) {
        // 会话可能已被「删除」（只移出列表）。从联系人页进来时先把会话行补回来，
        // 否则 send() 里按 key 找不到会话，点发送会毫无反应。
        if (_state.value.conversations.none { it.key == key }) {
            val contact = _state.value.contacts.firstOrNull { it.key == key }
            if (contact != null) {
                viewModelScope.launch {
                    runCatching { repo.addConversation(key, contact.kind, contact.targetId, contact.displayName) }
                }
                _state.update { st ->
                    st.copy(
                        conversations = st.conversations + ConversationUi(
                            key = key,
                            kind = contact.kind,
                            targetId = contact.targetId,
                            displayName = contact.displayName,
                            lastText = "",
                            lastAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
        _state.update { it.copy(openChatKey = key) }
        viewModelScope.launch {
            runCatching { repo.markRead(key) }
            val msgs = runCatching { repo.messages(key) }.getOrDefault(emptyList())
            _state.update { st ->
                st.copy(
                    messages = st.messages + (key to msgs.map { it.toUi() }.sortedBy { m -> m.at }),
                    conversations = st.conversations.map { if (it.key == key) it.copy(unread = 0) else it },
                )
            }
        }
    }

    fun closeChat() = _state.update { it.copy(openChatKey = null) }

    fun updateDraft(text: String) = _state.update { st ->
        // 待 @ 列表跟着草稿走：用户把「@昵称」删了，就不该再 @ 他。
        val alive = st.pendingMentions.filter { (_, name) -> text.contains("@$name") }
        st.copy(draft = text, pendingMentions = alive)
    }

    /** 左滑消息 → 设为引用目标（QQ 的手感）。 */
    /**
     * 左滑引用：跟 QQ 一样，**自动 @ 上被引用消息的发送者**。
     *
     * 只记 openid、不往草稿里插「@昵称」文本——发送时由 [outgoingContent] 拼
     * `<qqbot-at-user>` 标签，输入框保持干净。
     * 自己发的消息不 @（引用自己的话再 @ 自己没意义）。
     */
    fun setQuote(message: ChatMessageUi) = _state.update { st ->
        val autoMention = if (message.direction == "in" && message.authorId.isNotBlank()) {
            mapOf(message.authorId to message.authorName)
        } else {
            emptyMap()
        }
        // 输入框里真的插 "@昵称 "，用户想删就删——删了 [updateDraft] 会把对应的 @ 也撤掉。
        val marker = if (autoMention.isEmpty()) "" else "@${message.authorName} "
        val draft = if (marker.isBlank() || st.draft.startsWith(marker)) st.draft else marker + st.draft
        st.copy(
            pendingQuote = message,
            pendingMentions = st.pendingMentions + autoMention,
            draft = draft,
            notice = null,
            error = null,
        )
    }

    /** 取消引用时，把「引用带出来的那个 @」一起撤掉（手动 @ 的保留）。 */
    fun clearQuote() = _state.update { st ->
        val quoted = st.pendingQuote
        val remaining = if (quoted != null && quoted.direction == "in") {
            st.pendingMentions - quoted.authorId
        } else {
            st.pendingMentions
        }
        st.copy(pendingQuote = null, pendingMentions = remaining)
    }

    /**
     * 长按头像 → 插入对方昵称。
     *
     * 实测：规格里的 `<qqbot-at-user id="…" />`、老式 `<@openid>`、无空格变体、成对标签
     * 四种写法在群聊里**全部被渲染成纯文本**（真机截图确认），所以机器人无法在群里真正 @ 到人。
     * 这里只插入可读的 `@昵称`，并提示对方不会收到提醒，避免误导。
     */
    fun mention(memberOpenid: String, displayName: String) {
        val name = displayName.trim()
        if (name.isEmpty()) return
        if (memberOpenid.isBlank()) {
            _state.update { it.copy(error = "这个成员没有 openid，@ 不了") }
            return
        }
        val marker = "@$name "
        _state.update { st ->
            if (st.draft.startsWith(marker)) {
                st
            } else {
                st.copy(
                    draft = marker + st.draft,
                    pendingMentions = st.pendingMentions + (memberOpenid to name),
                )
            }
        }
    }

    /**
     * 把「草稿 + 待 @ 目标」组装成真正要发出去的 content。
     *
     * - 没有 @ 目标 → 原样纯文本，`markdown = false`
     * - 有 @ 目标 → 用 markdown 消息，正文前拼 `<qqbot-at-user id="…" />`，
     *   并把草稿里那串给人看的「@昵称 」剥掉（否则会显示两遍）
     */
    private fun outgoingContent(text: String): Pair<String, Boolean> {
        val mentions = _state.value.pendingMentions
        if (mentions.isEmpty()) return text to false

        val prefix = mentions.entries.joinToString("") {
            "<qqbot-at-user id=\"${it.key}\" /> "
        }
        var body = text
        for (name in mentions.values) {
            // 宽松剥离：`@昵称 `、`@昵称`（用户可能删掉了尾空格）都要吃掉。
            // 只认带空格的写法时，残留的「@昵称」会和 markdown 标签一起渲染成**两个 @**。
            val marker = "@$name"
            while (true) {
                val trimmed = body.trimStart()
                if (!trimmed.startsWith(marker)) break
                body = trimmed.removePrefix(marker).trimStart()
            }
        }
        // 只 @ 不说话时，content 会只剩一个标签（尾部还有空格）。
        // 补一个零宽空格，避免平台把「纯 @ 标签」当成空正文再补一次 @，显示成两个。
        val finalBody = if (body.isBlank()) "​" else body
        return (prefix + finalBody) to true
    }

    /**
     * 从群成员资料直接发起私聊。
     *
     * 普通用户根本拿不到 openid，所以「手动填 openid」只能是兜底；
     * 真正好用的入口是：在群里看到谁 → 点他头像 → 发私聊。
     * 用的是 `author.id`（用户 openid），不是群内的 member_openid。
     */
    fun openPrivateChat(peerOpenId: String, name: String) {
        val id = peerOpenId.trim()
        if (id.isBlank()) {
            _state.update { it.copy(error = "这个成员没有用户 openid，无法私聊") }
            return
        }
        val key = "c2c:$id"
        val display = name.ifBlank { shortId(id) }
        if (_state.value.conversations.none { it.key == key }) {
            viewModelScope.launch {
                runCatching { repo.addConversation(key, TargetKind.C2c, id, display) }
                runCatching { repo.upsertContact(key, TargetKind.C2c, id, display) }
            }
            _state.update { st ->
                st.copy(
                    conversations = (
                        st.conversations + ConversationUi(
                            key = key,
                            kind = TargetKind.C2c,
                            targetId = id,
                            displayName = display,
                            lastText = "手动添加",
                            lastAt = System.currentTimeMillis(),
                        )
                        ).sortedByDescending { it.lastAt },
                )
            }
        }
        _state.update { it.copy(showProfile = false) }
        openChat(key)
    }

    fun openSearch() = _state.update { it.copy(showSearch = true, searchQuery = "", searchHits = emptyList()) }

    fun closeSearch() = _state.update { it.copy(showSearch = false) }

    /** 全局搜索：跨会话搜本地消息（平台没有历史接口，库是唯一来源）。 */
    fun searchAll(query: String) {
        _state.update { it.copy(searchQuery = query) }
        val q = query.trim()
        if (q.isEmpty()) {
            _state.update { it.copy(searchHits = emptyList()) }
            return
        }
        viewModelScope.launch {
            val names = _state.value.conversations.associate { it.key to it.displayName } +
                _state.value.contacts.associate { it.key to it.displayName }
            val hits = runCatching { repo.searchMessages(q) }.getOrDefault(emptyList()).map { m ->
                SearchHitUi(
                    messageKey = m.key,
                    conversationKey = m.conversationKey,
                    conversationName = names[m.conversationKey] ?: m.conversationKey,
                    text = m.text.ifBlank { "[非文本消息]" },
                    at = m.sentAt,
                    outgoing = m.direction == "out",
                )
            }
            _state.update { it.copy(searchHits = hits) }
        }
    }

    fun openContacts() = _state.update { it.copy(showContacts = true) }

    fun closeContacts() = _state.update { it.copy(showContacts = false) }

    /**
     * 手动添加联系人或群。
     *
     * 平台**没有好友列表 / 机器人群列表接口**（接口索引里只有 `/users/@me/guilds` 是频道），
     * 所以想主动发起会话只能自己维护这一份名单：填 openid + 昵称即可建会话。
     */
    fun addContact(kind: TargetKind, rawId: String, name: String) {
        val id = rawId.trim()
        if (id.isBlank()) {
            _state.update { it.copy(error = "openid 不能为空") }
            return
        }
        val key = if (kind == TargetKind.Group) "group:$id" else "c2c:$id"
        if (_state.value.conversations.any { it.key == key }) {
            _state.update { it.copy(error = "这个会话已经在列表里了") }
            return
        }
        val display = name.trim().ifBlank {
            if (kind == TargetKind.Group) "群 ${shortId(id)}" else shortId(id)
        }
        viewModelScope.launch {
            runCatching { repo.addConversation(key, kind, id, display) }
            runCatching { repo.upsertContact(key, kind, id, display) }
        }
        _state.update { st ->
            val conv = ConversationUi(
                key = key,
                kind = kind,
                targetId = id,
                displayName = display,
                lastText = "手动添加",
                lastAt = System.currentTimeMillis(),
            )
            st.copy(
                conversations = (st.conversations + conv).sortedByDescending { it.lastAt },
                contacts = st.contacts.filterNot { it.key == key } + ContactUi(key, kind, id, display),
                notice = "已添加 $display",
            )
        }
    }

    /** 反查对端资料补昵称/头像；号码不在白名单时会报 11253，属于预期。 */
    fun refreshContactInfo(conv: ConversationUi) {
        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(error = "凭证已失效") }
                return@launch
            }
            val result = if (conv.kind == TargetKind.Group) {
                api.fetchGroupInfo(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId)
            } else {
                api.fetchUserInfo(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId)
            }
            when (result) {
                is ApiResult.Ok -> {
                    val info = result.value
                    val name = info.name.takeIf { it.isNotBlank() } ?: conv.displayName
                    runCatching { repo.setDisplayName(conv.key, name) }
                    info.avatar?.let { settings.setMemberAvatar(conv.targetId, it) }
                    _state.update { st ->
                        st.copy(
                            conversations = st.conversations.map {
                                if (it.key == conv.key) it.copy(displayName = name) else it
                            },
                            memberAvatars = settings.memberAvatars(),
                            notice = "资料已更新",
                        )
                    }
                }

                is ApiResult.Err -> _state.update { it.copy(error = "取资料失败：[${result.code}] ${result.message}") }
                is ApiResult.Net -> _state.update { it.copy(error = "取资料失败：${result.message}") }
            }
        }
    }

    fun openSettings() = _state.update { it.copy(showSettings = true) }

    fun closeSettings() = _state.update { it.copy(showSettings = false) }

    fun setSearch(q: String) = _state.update { it.copy(search = q) }

    /** 打开机器人资料：顺手拉一次 /users/@me（名字与头像是只读的）。 */
    fun openProfile() {
        _state.update { it.copy(showProfile = true) }
        viewModelScope.launch {
            val token = ensureToken() ?: return@launch
            when (val r = api.fetchMe(QqBotApi.DEFAULT_BASE_URL, token)) {
                is ApiResult.Ok -> _state.update { it.copy(botSelf = r.value) }
                is ApiResult.Err -> _state.update { it.copy(error = "取机器人资料失败：[${r.code}] ${r.message}") }
                is ApiResult.Net -> _state.update { it.copy(error = "取机器人资料失败：${r.message}") }
            }
        }
    }

    fun closeProfile() = _state.update { it.copy(showProfile = false) }

    /**
     * 手填群号：平台只给 `group_openid`，拿不到真群号，所以群头像只能靠用户填。
     * 填完立刻拼 `https://p.qlogo.cn/gh/{群号}/{群号}/` 显示。
     */
    fun setGroupNumber(conversationKey: String, number: String) {
        settings.setGroupNumber(conversationKey, number)
        _state.update {
            it.copy(
                groupNumbers = settings.groupNumbers(),
                notice = if (number.filter { c -> c.isDigit() }.isBlank()) "已清除群号" else "群号已保存",
            )
        }
    }

    /** 手填群昵称：写进本地会话表，之后新消息不会再把它覆盖回「群 xxxx」。 */
    fun setGroupName(conversationKey: String, name: String) {
        val clean = name.trim()
        if (clean.isBlank()) {
            _state.update { it.copy(error = "群昵称不能为空") }
            return
        }
        viewModelScope.launch { runCatching { repo.setDisplayName(conversationKey, clean) } }
        _state.update { st ->
            st.copy(
                conversations = st.conversations.map {
                    if (it.key == conversationKey) it.copy(displayName = clean) else it
                },
                notice = "群昵称已更新",
            )
        }
    }

    /** 手填成员 QQ 号：同样只为拼头像，不参与接口调用。 */
    fun setContactQq(authorId: String, qq: String) {
        settings.setContactQq(authorId, qq)
        _state.update {
            it.copy(
                contactQqs = settings.contactQqs(),
                notice = if (qq.filter { c -> c.isDigit() }.isBlank()) "已清除 QQ 号" else "QQ 号已保存",
            )
        }
    }


    /** 会话免打扰：只影响本机通知（平台没有这个能力）。 */    fun toggleMute(key: String) {
        val target = _state.value.conversations.firstOrNull { it.key == key } ?: return
        val muted = !target.muted
        viewModelScope.launch { runCatching { repo.setMuted(key, muted) } }
        _state.update { st ->
            st.copy(
                notice = if (muted) "已开启免打扰" else "已关闭免打扰",
                conversations = st.conversations.map { if (it.key == key) it.copy(muted = muted) else it },
            )
        }
    }

    /**
     * 清空聊天记录：**保留会话/联系人**，只把消息删掉。
     * 联系人页要靠这一行才能下次直接进会话。
     */
    fun clearConversation(key: String) {
        // 会话行也删掉（消息页不再显示它），但**联系人保留**，联系人页还能看到、能直接进。
        viewModelScope.launch { runCatching { repo.deleteConversation(key) } }
        _state.update { st ->
            st.copy(
                conversations = st.conversations.filterNot { it.key == key },
                messages = st.messages - key,
                notice = "已清空本地记录（联系人保留）",
                openChatKey = if (st.openChatKey == key) null else st.openChatKey,
            )
        }
    }

    /** 置顶 / 取消置顶（只影响消息页排序，存本机）。 */
    fun togglePin(key: String) {
        val pinned = key in _state.value.pinnedKeys
        settings.setPinned(key, !pinned)
        _state.update {
            it.copy(
                pinnedKeys = settings.pinnedKeys(),
                notice = if (pinned) "已取消置顶" else "已置顶",
            )
        }
    }

    /**
     * 只把会话从消息列表里移掉：**不动本地消息、也不动联系人**。
     * 以后从联系人页点进来还能看到历史。
     */
    fun removeConversationFromList(key: String) {
        viewModelScope.launch { runCatching { repo.deleteConversationRow(key) } }
        _state.update { st ->
            st.copy(
                conversations = st.conversations.filterNot { it.key == key },
                openChatKey = if (st.openChatKey == key) null else st.openChatKey,
                notice = "已从列表移除",
            )
        }
    }

    /** 从联系人页真正删掉这个联系人/群。 */
    fun deleteContact(key: String) {
        viewModelScope.launch {
            runCatching { repo.deleteContact(key) }
            runCatching { repo.deleteConversation(key) }
        }
        _state.update { st ->
            st.copy(
                conversations = st.conversations.filterNot { it.key == key },
                contacts = st.contacts.filterNot { it.key == key },
                messages = st.messages - key,
                notice = "已删除联系人",
            )
        }
    }

    /**
     * 自动补资料（昵称/头像）。
     *
     * 平台的反查接口是按 openid 查的，所以只要会话里有 openid 就能补——这就是它存在的意义。
     * 但接口可能挂 11253（白名单），所以这里**静默失败**，不弹错误打扰用户。
     * 每个会话每次启动只查一次。
     */
    fun autoRefreshContacts() {
        val todo = _state.value.conversations.filterNot { it.key in infoRefreshedKeys }
        if (todo.isEmpty()) return
        viewModelScope.launch {
            todo.forEach { conv ->
                infoRefreshedKeys += conv.key
                refreshInfoSilently(conv.key, conv.targetId, conv.kind)
            }
        }
    }

    /**
     * 静默反查一个会话的资料（昵称/头像）。
     *
     * 「静默」是必须的：群信息接口可能挂 11253（平台内邀白名单），
     * 补不上就继续用占位名，用户照样能聊；这里弹错误只是噪音。
     */
    private suspend fun refreshInfoSilently(convKey: String, targetId: String, kind: TargetKind) {
        val token = ensureToken() ?: return
        val result = if (kind == TargetKind.Group) {
            api.fetchGroupInfo(QqBotApi.DEFAULT_BASE_URL, token, targetId)
        } else {
            api.fetchUserInfo(QqBotApi.DEFAULT_BASE_URL, token, targetId)
        }
        if (result !is ApiResult.Ok) return

        val info = result.value
        val name = info.name.takeIf { it.isNotBlank() }
        if (name != null) {
            // 库和内存都要改：只改内存的话，下次从库里重载消息又会退回占位名。
            runCatching { repo.setDisplayName(convKey, name) }
            _state.update { st ->
                st.copy(
                    conversations = st.conversations.map {
                        if (it.key == convKey) it.copy(displayName = name) else it
                    },
                    contacts = st.contacts.map {
                        if (it.key == convKey) it.copy(displayName = name) else it
                    },
                )
            }
        }
        info.avatar?.let { avatar ->
            settings.setMemberAvatar(targetId, avatar)
            _state.update { it.copy(memberAvatars = settings.memberAvatars()) }
        }
    }

    fun setSendMode(mode: SendMode) {
        settings.sendMode = mode
        _state.update { it.copy(sendMode = mode, showSettings = false) }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun conversationKey(msg: IncomingMessage): String = when (msg.kind) {
        TargetKind.Group -> "group:${msg.targetId}"
        TargetKind.C2c -> "c2c:${msg.targetId}"
    }

    private fun onIncoming(msg: IncomingMessage) {
        val key = conversationKey(msg)
        windows.onTrigger(key, msg.kind, msg.at, msg.eventId, msg.quoteRefIdx)

        // 收到全量模式事件 = 这个群开了「接收所有消息」；平台没有查询接口，只能这样记。
        if (msg.kind == TargetKind.Group && msg.fullMessage) {
            settings.markFullMessage(key)
            _state.update { it.copy(fullMessageGroups = settings.fullMessageGroups()) }
        }

        // 平台给了 author.avatar 就存下来：比用户手填 QQ 号可靠。
        msg.authorAvatar?.let { avatar ->
            settings.setMemberAvatar(msg.authorId, avatar)
            _state.update { it.copy(memberAvatars = settings.memberAvatars()) }
        }

        val existing = _state.value.conversations.firstOrNull { it.key == key }
        // 群会话不能拿发言人昵称当群名——那样每来一条消息群名就变一次。
        // 平台群消息不带群名（群信息接口挂 11253 白名单），所以群用固定名 + openid 尾号。
        val displayName = when (msg.kind) {
            TargetKind.Group -> existing?.displayName?.takeIf { it.isNotBlank() } ?: "群 ${shortId(msg.targetId)}"
            TargetKind.C2c -> msg.authorName.ifBlank {
                existing?.displayName ?: shortId(msg.targetId)
            }
        }

        // 语音消息平台会额外给一个转好的 wav 地址，优先用它——原 url 可能是 SILK，播不了。
        val voiceUrl = msg.attachments.firstOrNull {
            it.voiceWavUrl != null || it.contentType.startsWith("audio")
        }

        // 附件按类型分开显示，不能一律 [附件]——用户分不清来的是图还是文件。
        val first = msg.attachments.firstOrNull()
        val mediaKind = when {
            first == null -> null
            first.contentType.startsWith("image") -> "image"
            first.contentType.startsWith("video") -> "video"
            first.contentType.startsWith("audio") || first.voiceWavUrl != null -> "voice"
            else -> "file"
        }
        val arkTitle = msg.arkJson?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
            ?.let { ark -> ark.optString("prompt").ifBlank { ark.optString("ark_name") } }
            ?.takeIf { it.isNotBlank() }

        val preview = when {
            // 卡片消息正文通常是空的，用卡片标题当摘要。
            msg.text.isBlank() && arkTitle != null -> "[卡片] $arkTitle"
            // 转发过来的聊天记录原文很长，会话列表只能放摘要。
            ChatRecordParser.parse(msg.text) != null -> ChatRecordParser.previewOf(msg.text).orEmpty()
            msg.text.isNotBlank() -> msg.text
            mediaKind != null -> when (mediaKind) {
                "image" -> "[图片]"
                "video" -> "[视频]"
                "voice" -> "[语音]"
                else -> "[文件] ${first?.fileName.orEmpty()}".trim()
            }

            else -> "[消息]"
        }
        val active = _state.value.openChatKey == key

        // 先落库，再刷 UI：库是唯一可信记录，UI 只是它的投影。
        viewModelScope.launch {
            runCatching {
                repo.saveIncoming(
                    conversationKey = key,
                    kind = msg.kind,
                    targetId = msg.targetId,
                    displayName = displayName,
                    message = msg,
                    preview = preview,
                    isActiveConversation = active,
                    mediaUrl = first?.url,
                    mediaKind = mediaKind,
                )
            }
            // 群会话第一次出现时，名字只能是 `群 xxxx…xxxx` 这种 openid 占位
            // （平台推群消息不带群名）。这里顺手反查一次真实群名/群头像，
            // 不用等用户去点联系人页。放在落库之后，否则 UPDATE 打在还不存在的行上。
            if (msg.kind == TargetKind.Group && infoRefreshedKeys.add(key)) {
                refreshInfoSilently(key, msg.targetId, TargetKind.Group)
            }
        }

        _state.update { st ->
            val conv = ConversationUi(
                key = key,
                kind = msg.kind,
                targetId = msg.targetId,
                displayName = displayName,
                // muted 必须沿用旧值——以前漏了这个字段，每来一条消息就把免打扰冲掉。
                muted = existing?.muted ?: false,
                unread = if (active) 0 else (existing?.unread ?: 0) + 1,
                lastText = preview,
                lastAt = msg.at,
            )
            val list = (st.conversations.filterNot { it.key == key } + conv).sortedByDescending { it.lastAt }
            val entry = ChatMessageUi(
                key = "in:${msg.dedupKey.ifBlank { msg.eventId }}",
                direction = "in",
                // 群聊里 authorName 必须是发言人昵称，不能拿会话名（群名）顶替，
                // 否则一整个群的消息都顶着同一个名字。
                authorName = msg.authorName.ifBlank { displayName },
                authorId = msg.authorId,
                // 气泡里必须是原文（聊天记录要靠它拆卡片）；preview 只给会话列表用。
                // 纯附件消息原文是空的，此时退回 preview（[图片]/[文件] 文件名）当占位。
                text = msg.text.ifBlank { preview },
                at = msg.at,
                quoteRef = msg.quoteRefIdx,
                platformMsgId = msg.eventId.ifBlank { null },
                mediaUrl = if (mediaKind == "voice") voiceUrl?.voiceWavUrl ?: voiceUrl?.url else first?.url,
                mediaKind = mediaKind,
                fileName = first?.fileName,
                fileSize = first?.size,
                peerOpenId = msg.authorUserOpenId,
                isBot = msg.authorIsBot,
                memberRoleRaw = msg.authorRole,
                authorJson = msg.authorJson,
                quotedPreview = msg.quotedPreview,
                quotedRefIdx = msg.quotedRefIdx,
                arkJson = msg.arkJson,
            )
            st.copy(
                conversations = list,
                messages = st.messages + (key to (st.messages[key].orEmpty() + entry)),
                contacts = (
                    st.contacts.filterNot { it.key == key } +
                        // 群的联系人名字必须跟会话一致用群标识，不能拿发言人昵称
                        // （否则每来一条消息，联系人里的"群名"就变成最后说话的人）。
                        ContactUi(key, msg.kind, msg.targetId, displayName)
                    ),
            )
        }
    }

    fun send() {
        val st = _state.value
        val key = st.openChatKey ?: return
        val text = st.draft.trim()
        if (text.isEmpty() || st.sending) return
        val conv = st.conversations.firstOrNull { it.key == key } ?: return

        _state.update { it.copy(sending = true, error = null, notice = null) }

        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(sending = false, error = "凭证已失效，请重新填写 AppSecret") }
                return@launch
            }

            when (val mode = settings.sendMode) {
                SendMode.Active -> plainThenFinish(key, conv, text, token, fallback = false, mode = mode)
                SendMode.Passive -> passiveThenFinish(key, conv, text, token, mode = mode)
                SendMode.Auto -> autoSend(key, conv, text, token)
            }
        }
    }

    /**
     * 自动模式（决策 A）：先发普通消息——不带 msg_id，不引用、不 @ 任何人。
     * 被平台拒绝（通常是对方关闭了主动消息）时才降级成引用回复，并明确告诉用户。
     */
    private suspend fun autoSend(key: String, conv: ConversationUi, text: String, token: String) {
        // 用户显式选了引用目标时，**不能走普通消息**——普通消息不带 message_reference，
        // 平台自然不显示引用（全量群里主动消息能发成功，所以以前"引用"只在非全量群生效）。
        if (_state.value.pendingQuote != null) {
            passiveThenFinish(key, conv, text, token, mode = SendMode.Auto)
            return
        }

        // 有 @ 目标时必须走 markdown，否则 @ 不生效（见 pendingMentions 的注释）。
        val (plainContent, plainMarkdown) = outgoingContent(text)
        val plain = api.sendMessage(
            baseUrl = QqBotApi.DEFAULT_BASE_URL,
            token = token,
            kind = conv.kind,
            targetId = conv.targetId,
            content = plainContent,
            replyToMsgId = null,
            msgSeq = null,
            markdown = plainMarkdown,
        )

        if (plain is ApiResult.Ok) {
            finishOk(key, text, plain.value)
            return
        }

        val acquired = windows.acquire(key)
        if (acquired == null) {
            _state.update {
                it.copy(sending = false, error = describeFailure(plain, "普通消息发送失败，且当前没有可用的被动回复窗口"))
            }
            return
        }

        val (passiveContent, passiveMarkdown) = outgoingContent(text)
        val passive = api.sendMessage(
            baseUrl = QqBotApi.DEFAULT_BASE_URL,
            token = token,
            kind = conv.kind,
            targetId = conv.targetId,
            content = passiveContent,
            replyToMsgId = acquired.window.triggerMsgId,
            msgSeq = acquired.window.usedReplies + 1,
            markdown = passiveMarkdown,
            // 引用气泡靠这个字段：优先左滑选中的那条，其次触发消息的 msg_idx；
            // 两者都没有时退回事件 id——实测平台也认（探针第 3 条显示了引用）。
            quoteMessageId = _state.value.pendingQuote?.quoteRef
                ?: acquired.window.triggerQuoteRef
                ?: acquired.window.triggerMsgId,
        )

        when (passive) {
            is ApiResult.Ok -> {
                windows.commit(acquired)
                finishOk(
                    key,
                    text,
                    passive.value,
                    notice = if (_state.value.pendingQuote == null && acquired.window.triggerQuoteRef == null) {
                        "对方未开启主动消息，已改用被动回复（这条消息平台没有引用凭证，不会显示引用气泡）"
                    } else {
                        null
                    },
                    quotedPreview = quotePreviewOf(),
                )
            }

            else -> _state.update {
                it.copy(sending = false, error = describeFailure(passive, "发送失败"))
            }
        }
    }

    private suspend fun plainThenFinish(
        key: String,
        conv: ConversationUi,
        text: String,
        token: String,
        fallback: Boolean,
        mode: SendMode,
    ) {
        val result = api.sendMessage(
            baseUrl = QqBotApi.DEFAULT_BASE_URL,
            token = token,
            kind = conv.kind,
            targetId = conv.targetId,
            content = text,
            replyToMsgId = null,
            msgSeq = null,
            markdown = false,
        )
        when (result) {
            is ApiResult.Ok -> finishOk(key, text, result.value)
            else -> _state.update {
                it.copy(sending = false, error = describeFailure(result, "发送失败"))
            }
        }
    }

    private suspend fun passiveThenFinish(
        key: String,
        conv: ConversationUi,
        text: String,
        token: String,
        mode: SendMode,
    ) {
        val acquired = windows.acquire(key)
        if (acquired == null) {
            _state.update {
                it.copy(sending = false, error = "被动回复窗口已过或次数用完：等对方再发消息，或把发送方式改成「仅普通消息」")
            }
            return
        }

        // 引用 + @ 要同时成立：@ 只在 markdown 里生效，所以有 @ 目标时整条走 markdown，
        // 引用仍靠 message_reference 那个字段，两者不冲突。
        val (quotedContent, quotedMarkdown) = outgoingContent(text)
        val result = api.sendMessage(
            baseUrl = QqBotApi.DEFAULT_BASE_URL,
            token = token,
            kind = conv.kind,
            targetId = conv.targetId,
            content = quotedContent,
            replyToMsgId = acquired.window.triggerMsgId,
            msgSeq = acquired.window.usedReplies + 1,
            quoteMessageId = _state.value.pendingQuote?.quoteRef
                ?: acquired.window.triggerQuoteRef
                ?: acquired.window.triggerMsgId,
            markdown = quotedMarkdown,
        )

        when (result) {
            is ApiResult.Ok -> {
                windows.commit(acquired)
                finishOk(
                    key,
                    text,
                    result.value,
                    notice = null,
                    quotedPreview = quotePreviewOf(),
                )
            }

            else -> _state.update { it.copy(sending = false, error = describeFailure(result, "发送失败")) }
        }
    }

    private fun finishOk(
        key: String,
        text: String,
        sent: SentMessage,
        notice: String? = null,
        mediaUrl: String? = null,
        mediaKind: String? = null,
        fileName: String? = null,
        fileSize: Long? = null,
        clearDraft: Boolean = true,
        quotedPreview: String? = null,
    ) {
        val at = System.currentTimeMillis()
        // 自己发的引用消息也要记住「引用了谁」。
        // 之前只存了 quotedPreview（摘要文本），没存 quotedRefIdx，
        // 于是点自己这条消息的引用条必然「定位不到原消息」。
        val quotedRefIdx = _state.value.pendingQuote?.quoteRef
        viewModelScope.launch {
            runCatching {
                repo.saveOutgoing(
                    key,
                    text,
                    sent.id.ifBlank { null },
                    at,
                    sent.refIdx,
                    mediaUrl,
                    mediaKind,
                    quotedPreview,
                    quotedRefIdx,
                )
            }
        }
        _state.update { st ->
            val entry = ChatMessageUi(
                key = "out:${sent.id.ifBlank { at.toString() }}",
                direction = "out",
                authorName = "我",
                authorId = "self",
                text = text,
                at = at,
                quoteRef = sent.refIdx,
                platformMsgId = sent.id.ifBlank { null },
                mediaUrl = mediaUrl,
                mediaKind = mediaKind,
                fileName = fileName,
                fileSize = fileSize,
                quotedPreview = quotedPreview,
                quotedRefIdx = quotedRefIdx,
            )
            st.copy(
                sending = false,
                draft = if (clearDraft) "" else st.draft,
                notice = notice,
                pendingQuote = if (clearDraft) null else st.pendingQuote,
                pendingMentions = if (clearDraft) emptyMap() else st.pendingMentions,
                messages = st.messages + (key to (st.messages[key].orEmpty() + entry)),
                conversations = st.conversations.map {
                    if (it.key == key) it.copy(lastText = text, lastAt = at) else it
                }.sortedByDescending { it.lastAt },
            )
        }
    }

    /** 当前引用目标的摘要（「昵称：正文」），写进消息里用于画引用块。 */
    private fun quotePreviewOf(): String? = _state.value.pendingQuote?.let {
        "${it.authorName}：${it.text.take(60)}"
    }

    private fun describeFailure(result: ApiResult<*>, fallback: String): String = when (result) {
        is ApiResult.Err -> "[${result.code}] ${result.message}"
        is ApiResult.Net -> result.message
        is ApiResult.Ok<*> -> fallback
    }

    private suspend fun ensureToken(): String? {
        val cached = tokenCache
        if (cached != null && System.currentTimeMillis() < tokenExpiresAt - 60_000) return cached

        val appId = credentials.appId ?: return null
        val secret = credentials.appSecret ?: return null
        return when (val r = api.fetchAccessToken(appId, secret)) {
            is ApiResult.Ok -> {
                tokenCache = r.value.token
                tokenExpiresAt = r.value.expiresAtMillis
                r.value.token
            }

            else -> null
        }
    }

    private fun shortId(id: String): String = if (id.length <= 8) id else id.take(4) + "…" + id.takeLast(4)

    private fun MessageEntity.toUi(): ChatMessageUi {
        // mediaJson 形如 {"url":"...","kind":"image"}
        val media = mediaJson?.let { raw ->
            runCatching { org.json.JSONObject(raw) }.getOrNull()
        }
        return ChatMessageUi(
            key = key,
            direction = direction,
            authorName = authorName,
            authorId = authorId,
            text = text,
            at = sentAt,
            quoteRef = quoteRef,
            platformMsgId = platformMsgId,
            mediaUrl = media?.optString("url")?.takeIf { it.isNotBlank() },
            mediaKind = media?.optString("kind")?.takeIf { it.isNotBlank() },
            mediaRatio = media?.optDouble("ratio", 0.0)?.toFloat()?.takeIf { it > 0f },
            recalled = recalled,
            isBot = authorIsBot,
            quotedPreview = quotedPreview,
            quotedRefIdx = quotedRefIdx,
            arkJson = arkJson,
        )
    }

    fun sendImage(uri: android.net.Uri) = sendMedia(uri, MediaKind.Image)

    fun sendVideo(uri: android.net.Uri) = sendMedia(uri, MediaKind.Video)

    /**
     * 批量发送。
     *
     * 以前并发发多张会撞平台去重：每张都拿同一个窗口、`msg_seq` 都是 1，
     * 平台判「相同 msg_id + msg_seq 重复发送」直接失败 → 表现是"有几张发不出去"。
     * 现在改为**发送前就把序号占掉**（见 sendMedia 里的 commit 顺序），并发也不会重号。
     */
    fun sendImages(uris: List<android.net.Uri>, mediaKind: MediaKind) {
        uris.forEach { uri -> sendMedia(uri, mediaKind) }
    }

    /** 发任意文件（file_type=4，平台接受任意格式；文件名取自文档提供者）。 */
    fun sendFile(uri: android.net.Uri) {
        sendMedia(uri, MediaKind.File, queryDisplayName(uri))
    }

    /** 从 content:// 里取真实文件名，取不到就返回 null 用默认名。 */
    private fun queryDisplayName(uri: android.net.Uri): String? = runCatching {
        app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()

    /**
     * 发富媒体：读 Uri → 四步上传 → 拿 file_info → 发 msg_type=7。
     *
     * 上传失败按阶段报出来（申请上传/分片/合并），否则只看到"发送失败"没法排查。
     */
    private fun sendMedia(
        uri: android.net.Uri,
        mediaKind: MediaKind,
        overrideName: String? = null,
    ) {
        val st = _state.value
        val key = st.openChatKey ?: return
        val conv = st.conversations.firstOrNull { it.key == key } ?: return

        _state.update { it.copy(sending = true, error = null, notice = null) }

        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(sending = false, error = "凭证已失效，请重新填写 AppSecret") }
                return@launch
            }

            val bytes = runCatching {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                _state.update { it.copy(sending = false, error = "读不到这个文件，换一个试试") }
                return@launch
            }

            val ext = when (mediaKind) {
                MediaKind.Image -> "jpg"
                MediaKind.Video -> "mp4"
                MediaKind.Voice -> "wav"
                MediaKind.File -> "bin"
            }
            val fileName = overrideName?.takeIf { it.isNotBlank() }
                ?: "${mediaKind.name.lowercase()}_${System.currentTimeMillis()}.$ext"
            val uploaded = app.mediaUploader.upload(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                bytes = bytes,
                fileName = fileName,
                mediaKind = mediaKind,
                onProgress = { step -> _state.update { it.copy(notice = step) } },
            )

            if (uploaded !is ApiResult.Ok) {
                val msg = when (uploaded) {
                    is ApiResult.Err -> "上传失败：[$uploaded.code] ${uploaded.message}"
                    is ApiResult.Net -> "上传失败：${uploaded.message}"
                    else -> "上传失败"
                }
                _state.update { it.copy(sending = false, error = msg) }
                return@launch
            }

            val acquired = windows.acquire(key)
            // 先占号再发：并发发多张时若等成功后再 commit，几张会拿到同一个 msg_seq，
            // 平台按「相同 msg_id + msg_seq」判重复直接失败。
            val seq = acquired?.let { it.window.usedReplies + 1 }
            acquired?.let { windows.commit(it) }

            val sent = api.sendMedia(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                fileInfo = uploaded.value.fileInfo,
                replyToMsgId = acquired?.window?.triggerMsgId,
                msgSeq = seq,
            )

            // 文件类把真实文件名带进气泡，别只显示 [文件]。
            val label = if (mediaKind == MediaKind.File) "[文件] $fileName" else "[${mediaKind.label}]"
            when (sent) {
                is ApiResult.Ok -> {
                    finishOk(
                        key = key,
                        text = label,
                        sent = sent.value,
                        mediaUrl = uri.toString(),
                        mediaKind = when (mediaKind) {
                            MediaKind.Image -> "image"
                            MediaKind.Video -> "video"
                            MediaKind.Voice -> "voice"
                            MediaKind.File -> "file"
                        },
                        fileName = if (mediaKind == MediaKind.File) fileName else null,
                        fileSize = if (mediaKind == MediaKind.File) bytes.size.toLong() else null,
                    )
                }

                is ApiResult.Err -> _state.update {
                    it.copy(sending = false, error = "发送失败：[${sent.code}] ${sent.message}")
                }

                is ApiResult.Net -> _state.update { it.copy(sending = false, error = sent.message) }
            }
        }
    }

    /**
     * 把文件消息下载到手机「下载」目录。
     *
     * 走系统的 DownloadManager：Android 10+ 写公共目录不需要任何权限，
     * 而且断点续传、通知栏进度、完成后点开都由系统负责，比自己开线程写文件稳。
     */
    fun downloadFile(message: ChatMessageUi) {
        val url = message.mediaUrl
        if (url.isNullOrBlank()) {
            _state.update { it.copy(error = "这条消息没有可下载的文件地址") }
            return
        }
        val name = (message.fileName ?: message.text.removePrefix("[文件]").trim())
            .ifBlank { "qqbot_file_${System.currentTimeMillis()}" }
            .replace(Regex("[\\/:*?\"<>|]"), "_")
        val msgKey = message.key
        // 只有「正在下载」才拦；已完成或失败的允许再点一次重新下。
        val existing = _state.value.downloads[msgKey]
        if (existing != null && !existing.done) return

        _state.update {
            it.copy(downloads = it.downloads + (msgKey to DownloadUi(progress = 0f)), error = null)
        }

        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val response = okhttp3.OkHttpClient().newCall(
                        okhttp3.Request.Builder().url(url).build(),
                    ).execute()
                    if (!response.isSuccessful) error("HTTP " + response.code)
                    val body = response.body ?: error("响应为空")
                    val total = body.contentLength()

                    // 落到系统「下载」目录，用户在文件管理器里能直接找到。
                    val output: java.io.OutputStream =
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                                put(
                                    android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                                    android.os.Environment.DIRECTORY_DOWNLOADS,
                                )
                                // MIME 不填的话，文件管理器的「下载」分类里可能不显示它。
                                put(
                                    android.provider.MediaStore.MediaColumns.MIME_TYPE,
                                    mimeOf(name),
                                )
                            }
                            val uri = app.contentResolver.insert(
                                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                values,
                            ) ?: error("无法创建下载文件")
                            app.contentResolver.openOutputStream(uri, "w")
                                ?: error("无法写入下载文件")
                        } else {
                            @Suppress("DEPRECATION")
                            val dir = android.os.Environment.getExternalStoragePublicDirectory(
                                android.os.Environment.DIRECTORY_DOWNLOADS,
                            ).apply { mkdirs() }
                            java.io.FileOutputStream(java.io.File(dir, name))
                        }

                    var totalWritten = 0L
                    output.use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8 * 1024)
                            var written = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                written += read
                                totalWritten = written
                                val ratio = if (total > 0) {
                                    (written.toFloat() / total).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                _state.update { st ->
                                    st.copy(
                                        downloads = st.downloads + (
                                            msgKey to DownloadUi(progress = ratio)
                                            ),
                                    )
                                }
                            }
                        }
                    }
                    // 写完必须非空才算成功：之前 0 字节也报「已保存」，用户到目录里找不到文件。
                    if (totalWritten <= 0L) error("下载内容为空，可能是链接已失效")
                    name
                }
            }

            outcome.onSuccess { saved ->
                _state.update { st ->
                    st.copy(
                        downloads = st.downloads + (
                            msgKey to DownloadUi(progress = 1f, done = true, savedPath = "下载/" + saved)
                            ),
                        notice = "已保存到「下载/" + saved + "」",
                    )
                }
            }.onFailure { err ->
                _state.update { st ->
                    st.copy(
                        downloads = st.downloads - msgKey,
                        error = "下载失败：" + (err.message ?: "未知原因"),
                    )
                }
            }
        }
    }

    /**
     * 复制重发：把这条消息按原样再发一次。
     *
     * 能力边界（平台限制，不是没做）：
     * - **文本**：直接重发。
     * - **图片 / 视频 / 语音 / 文件**：平台要求先上传拿 `file_info` 再发，所以是
     *   「下载原文件 → 重新上传 → 发送」。收到的那种 `multimedia.nt.qq.com` 临时地址
     *   带 rkey 会过期，过期了就只能报错，没法重发。
     * - **卡片**：发不出去。发消息接口没有 ark 字段，平台只能收不能发。
     */
    fun resend(message: ChatMessageUi) {
        val st = _state.value
        val key = st.openChatKey ?: return
        val conv = st.conversations.firstOrNull { it.key == key } ?: return
        if (st.sending) return
        if (message.direction == "sys") return
        if (message.recalled) {
            _state.update { it.copy(error = "已撤回的消息不能重发") }
            return
        }
        if (message.arkJson != null) {
            _state.update { it.copy(error = "平台不支持发送卡片消息，只能重发文本或媒体") }
            return
        }

        val mediaKind = message.mediaKind
        if (mediaKind == null) {
            resendText(key, conv, message.text)
        } else {
            resendMedia(key, conv, message, mediaKind)
        }
    }

    /**
     * 图片解码出真实比例后回写。
     *
     * 只在「库里还没有这条比例」时写一次，避免每次滚动都打一次数据库。
     */
    fun rememberMediaRatio(message: ChatMessageUi, ratio: Float) {
        if (ratio <= 0f) return
        if (message.mediaRatio != null) return
        val key = _state.value.openChatKey ?: return
        // 内存态先更新，界面立刻用正确比例；再异步落库，下次进会话直接命中。
        _state.update { st ->
            st.copy(
                messages = st.messages + (
                    key to st.messages[key].orEmpty().map {
                        if (it.key == message.key) it.copy(mediaRatio = ratio) else it
                    }
                    ),
            )
        }
        viewModelScope.launch { runCatching { repo.updateMediaRatio(message.key, ratio) } }
    }

    /** 重发一条文本。和正常发送共用 [finishOk]，但不清草稿、不动待引用状态。 */
    private fun resendText(key: String, conv: ConversationUi, text: String) {
        if (text.isBlank()) {
            _state.update { it.copy(error = "这条消息没有可重发的内容") }
            return
        }
        _state.update { it.copy(sending = true, error = null, notice = null) }
        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(sending = false, error = "凭证已失效，无法重发") }
                return@launch
            }
            val sent = api.sendMessage(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                content = text,
                replyToMsgId = null,
                msgSeq = null,
            )
            when (sent) {
                is ApiResult.Ok -> finishOk(key, text, sent.value, clearDraft = false)
                else -> _state.update {
                    it.copy(sending = false, error = describeFailure(sent, "重发失败"))
                }
            }
        }
    }

    /** 重发一条媒体：下载原文件 → 重新上传 → 发送。 */
    private fun resendMedia(
        key: String,
        conv: ConversationUi,
        message: ChatMessageUi,
        mediaKind: String,
    ) {
        val url = message.mediaUrl
        if (url.isNullOrBlank()) {
            _state.update { it.copy(error = "这条消息没有可重发的文件") }
            return
        }
        _state.update { it.copy(sending = true, error = null, notice = "正在准备重发…") }
        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(sending = false, error = "凭证已失效，无法重发") }
                return@launch
            }

            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    if (url.startsWith("content://")) {
                        app.contentResolver.openInputStream(android.net.Uri.parse(url))?.use { it.readBytes() }
                    } else {
                        // 收到的图片/视频是带 rkey 的临时地址，过期就下不回来了。
                        okhttp3.OkHttpClient().newCall(
                            okhttp3.Request.Builder().url(url).build(),
                        ).execute().use { if (it.isSuccessful) it.body?.bytes() else null }
                    }
                }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                _state.update {
                    it.copy(sending = false, error = "原文件已失效（链接带时效），这条重发不了")
                }
                return@launch
            }

            val kind = when (mediaKind) {
                "image" -> MediaKind.Image
                "video" -> MediaKind.Video
                "voice" -> MediaKind.Voice
                else -> MediaKind.File
            }
            val ext = when (kind) {
                MediaKind.Image -> "jpg"
                MediaKind.Video -> "mp4"
                MediaKind.Voice -> "wav"
                MediaKind.File -> "bin"
            }
            val uploaded = app.mediaUploader.upload(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                bytes = bytes,
                fileName = "resend_${System.currentTimeMillis()}.$ext",
                mediaKind = kind,
                onProgress = { step -> _state.update { it.copy(notice = step) } },
            )
            if (uploaded !is ApiResult.Ok) {
                _state.update {
                    it.copy(sending = false, error = describeFailure(uploaded, "重新上传失败"))
                }
                return@launch
            }

            val sent = api.sendMedia(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                fileInfo = uploaded.value.fileInfo,
            )
            when (sent) {
                is ApiResult.Ok -> finishOk(
                    key = key,
                    text = message.text.ifBlank { "[${kind.label}]" },
                    sent = sent.value,
                    mediaUrl = message.mediaUrl,
                    mediaKind = mediaKind,
                    clearDraft = false,
                )
                else -> _state.update {
                    it.copy(sending = false, error = describeFailure(sent, "重发失败"))
                }
            }
        }
    }

    /**
     * 转发到其它会话。
     *
     * 平台没有转发接口，只能把文本当普通消息重发一次——所以图片/视频这类附件转发不了，
     * 只转文字（会话里会提示）。
     */
    fun forward(text: String, targetKey: String) {
        val conv = _state.value.conversations.firstOrNull { it.key == targetKey } ?: return
        if (text.isBlank()) {
            _state.update { it.copy(error = "这条消息没有可转发的文字内容") }
            return
        }
        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(error = "凭证已失效，无法转发") }
                return@launch
            }
            _state.update { it.copy(notice = "正在转发…") }
            val result = api.sendMessage(
                baseUrl = QqBotApi.DEFAULT_BASE_URL,
                token = token,
                kind = conv.kind,
                targetId = conv.targetId,
                content = text,
                replyToMsgId = null,
                msgSeq = null,
                markdown = false,
            )
            when (result) {
                is ApiResult.Ok -> finishOk(targetKey, text, result.value, clearDraft = false)
                else -> _state.update {
                    it.copy(error = describeFailure(result, "转发失败"))
                }
            }
        }
    }

    /** 撤回：仅群聊 + 2 分钟内有效；单聊接口没有撤回能力。 */
    fun recall(message: ChatMessageUi) {
        val st = _state.value
        val key = st.openChatKey ?: return
        val conv = st.conversations.firstOrNull { it.key == key } ?: return
        val msgId = message.platformMsgId

        if (msgId.isNullOrBlank()) {
            _state.update { it.copy(error = "这条消息没有平台消息 id，无法撤回") }
            return
        }
        if (conv.kind != TargetKind.Group) {
            _state.update { it.copy(error = "单聊消息不支持撤回（平台只在群聊提供撤回接口）") }
            return
        }
        if (System.currentTimeMillis() - message.at > 2 * 60 * 1000) {
            _state.update { it.copy(error = "超过 2 分钟，平台已不允许撤回") }
            return
        }

        viewModelScope.launch {
            val token = ensureToken()
            if (token == null) {
                _state.update { it.copy(error = "凭证已失效，无法撤回") }
                return@launch
            }
            when (val r = api.recallGroupMessage(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, msgId)) {
                is ApiResult.Ok -> {
                    // 平台那边已经撤回了，但本地**保留内容**并打标：
                    // 用户要的是「QQ 里没了、这里还能看到，并标注已撤回」。
                    runCatching { repo.markRecalled(message.key) }
                    _state.update { s ->
                        s.copy(
                            notice = "已撤回",
                            messages = s.messages + (
                                key to s.messages[key].orEmpty().map {
                                    if (it.key == message.key) it.copy(recalled = true) else it
                                }
                                ),
                        )
                    }
                }

                is ApiResult.Err -> _state.update { it.copy(error = "[${r.code}] ${r.message}") }
                is ApiResult.Net -> _state.update { it.copy(error = r.message) }
            }
        }
    }

    /** 只删本地记录，不动平台（平台没有「为我删除」这种接口）。 */
    fun deleteLocal(message: ChatMessageUi) {
        val key = _state.value.openChatKey ?: return
        viewModelScope.launch { runCatching { repo.deleteLocal(key, message.key) } }
        _state.update { s ->
            s.copy(messages = s.messages + (key to s.messages[key].orEmpty().filterNot { it.key == message.key }))
        }
    }

    // ── 群管理：禁言 / 解禁 / 移出群 ────────────────────────────────────────────
    //
    // 协议层的硬限制（客户端改不了，不要试图绕过）：
    //  · 机器人必须是**群管理员**；
    //  · 目标必须是**普通成员**——群主、其他管理员、机器人一律动不了；
    //  · 禁言上限 30 天，没有「永久」；
    //  · 踢人还要平台侧「移除群成员」权限，并且只存在于**白名单群聊**那一组里。
    //
    // 所以管理入口在 UI 上先按「机器人是否管理员」显示/隐藏，别让用户点了再看一串失败。

    /** 进群 / 点开头像时重查：机器人在本群的管理能力 + 禁言名单（是管理员才拉名单）。 */
    fun loadGroupAdmin(convKey: String) {
        val conv = _state.value.conversations.firstOrNull { it.key == convKey } ?: return
        if (conv.kind != TargetKind.Group) return

        viewModelScope.launch {
            val token = ensureToken() ?: return@launch

            // **每次进群、每次点开头像都重查**，不做终态缓存。
            // 群里的管理员权限是在 QQ 客户端里改的，App 这边缓存住了就得重启才生效——
            // 用户明确不接受「改完权限要重启软件」（原话）。
            when (val r = api.fetchBotState(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId)) {
                is ApiResult.Ok -> _state.update {
                    val status = if (r.value.isAdmin) GroupAdminStatus.Admin else GroupAdminStatus.NotAdmin
                    it.copy(botAdmin = it.botAdmin + (conv.key to status))
                }
                // 查权限本身失败（白名单/网络）时给一个能看的理由，
                // 不能停在「正在确认」上——那看起来像卡死，用户会一直等。
                is ApiResult.Err -> _state.update {
                    it.copy(
                        botAdmin = it.botAdmin + (
                            conv.key to GroupAdminStatus.Unknown(failText(r, "无法确认群管理权限"))
                            ),
                    )
                }
                is ApiResult.Net -> _state.update {
                    it.copy(
                        botAdmin = it.botAdmin + (
                            conv.key to GroupAdminStatus.Unknown("网络异常，无法确认群管理权限")
                            ),
                    )
                }
            }

            // 顺手把成员角色摸一遍（静默）：聊天页要靠它给「群主 / 管理员」挂标签。
            // 成员列表接口只看白名单不看角色，所以不限制在「机器人是管理员」时拉。
            if (_state.value.memberRoles.isEmpty()) {
                loadGroupMembers(convKey, nextPage = false, silent = true)
            }

            // 只有确认是管理员才拉禁言名单：不是管理员 / 权限查不动时这个 GET 必然失败，
            // 每次进群白打一次还会在错误日志里刷噪声。
            if (_state.value.botAdmin[conv.key] == GroupAdminStatus.Admin) {
                when (val r = api.getRestrictChatSetting(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId)) {
                    is ApiResult.Ok -> _state.update { st ->
                        st.copy(
                            mutedMembers = st.mutedMembers + r.value.associate { m ->
                                "${conv.key}|${m.memberOpenid}" to m.expireAtMillis
                            },
                        )
                    }
                    else -> Unit
                }
            }
        }
    }

    /**
     * 拉群成员列表（分页累加）。
     *
     * 不是「管理员才能看」——接口只看白名单不看角色，所以入口对所有群会话开放。
     * 失败要原样说清楚：11253 是「白名单才可用」，不是「你没权限」，两者用户要做的事完全不同。
     */
    fun loadGroupMembers(convKey: String, nextPage: Boolean = false, silent: Boolean = false) {
        val conv = _state.value.conversations.firstOrNull { it.key == convKey } ?: return
        if (conv.kind != TargetKind.Group) return

        val current = _state.value.groupMembers[convKey] ?: GroupMembersUi()
        if (current.loading) return
        if (nextPage && current.nextCursor == null) return

        val cursor = if (nextPage) current.nextCursor else null

        viewModelScope.launch {
            _state.update {
                it.copy(
                    groupMembers = it.groupMembers + (
                        convKey to current.copy(
                            loading = true,
                            // 静默拉取时连 loading 都不亮，避免聊天页闪一下「加载中」
                            error = if (silent) current.error else null,
                        )
                        ),
                )
            }
            val token = ensureToken()
            if (token == null) {
                _state.update {
                    it.copy(
                        groupMembers = it.groupMembers + (
                            convKey to current.copy(loading = false, loaded = true, error = "凭证已失效")
                            ),
                    )
                }
                return@launch
            }

            when (val r = api.fetchGroupMembers(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, cursor)) {
                is ApiResult.Ok -> _state.update { st ->
                    // 顺手把角色记下来：聊天页要靠它给管理员/群主挂标签。
                    val roleMap = st.memberRoles + r.value.members.associate { it.openid to it.role }
                    val prev = if (nextPage) current.members else emptyList()
                    // 翻页期间可能有人进群/退群，按 openid 去重，避免同一个人出现两次。
                    val merged = prev + r.value.members.filterNot { m -> prev.any { it.openid == m.openid } }
                    st.copy(
                        memberRoles = roleMap,
                        groupMembers = st.groupMembers + (
                            convKey to GroupMembersUi(
                                loading = false,
                                loaded = true,
                                error = null,
                                members = merged.sortedWith(
                                    compareBy<GroupMember> { it.roleWeight }.thenBy { it.name },
                                ),
                                nextCursor = r.value.nextCursor,
                            )
                            ),
                    )
                }

                is ApiResult.Err -> _state.update { st ->
                    st.copy(
                        groupMembers = st.groupMembers + (
                            convKey to current.copy(
                                loading = false,
                                loaded = true,
                                error = if (silent) null else failText(r, "取群成员失败"),
                            )
                            ),
                    )
                }

                is ApiResult.Net -> _state.update { st ->
                    st.copy(
                        groupMembers = st.groupMembers + (
                            convKey to current.copy(
                                loading = false,
                                loaded = true,
                                error = if (silent) null else "网络异常：${r.message}",
                            )
                            ),
                    )
                }
            }
        }
    }

    /**
     * 禁言 [seconds] 秒（超过 30 天自动夹住）。
     *
     * 采用「先 add、失败且不是权限错就改 update」：判断某人是不是已在禁言要多一次 GET，
     * 而 add 失败最常见的理由就是「已经在禁言中」，此时 update 会覆盖原时长。
     */
    fun muteMember(convKey: String, memberOpenid: String, name: String, seconds: Long) {
        if (memberOpenid.isBlank()) return
        if (_state.value.memberActionBusy) return
        val conv = _state.value.conversations.firstOrNull { it.key == convKey } ?: return
        if (conv.kind != TargetKind.Group) return

        val (capped, clamped) = clampMuteSeconds(seconds)

        viewModelScope.launch {
            _state.update { it.copy(memberActionBusy = true, notice = null, error = null) }
            try {
                val token = ensureToken()
                if (token == null) {
                    _state.update { it.copy(error = "凭证已失效，无法操作") }
                    return@launch
                }

                val expireAt = rfc3339Cst(System.currentTimeMillis() + capped * 1000L)
                var result = api.restrictChatSetting(
                    QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, memberOpenid, "add", expireAt,
                )
                var overwrote = false

                // add 失败 → 大概率是「已在禁言」，改 update 覆盖原时长。
                if (result !is ApiResult.Ok) {
                    val retry = api.restrictChatSetting(
                        QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, memberOpenid, "update", expireAt,
                    )
                    if (retry is ApiResult.Ok) {
                        result = retry
                        overwrote = true
                    }
                }

                when (result) {
                    is ApiResult.Ok -> {
                        val until = System.currentTimeMillis() + capped * 1000L
                        val nameText = name.ifBlank { "该成员" }
                        _state.update { st ->
                            st.copy(
                                notice = buildString {
                                    append("【成功】")
                                    append(nameText)
                                    append(" 已被禁言 ")
                                    append(durationText(capped))
                                    if (overwrote) append("｜覆盖原时长")
                                    if (clamped) append("｜已达上限 30 天")
                                },
                                mutedMembers = st.mutedMembers + ("$convKey|$memberOpenid" to until),
                            )
                        }
                        // 群里留一条痕（QQ 里那种居中小字），否则过两天谁也说不清谁封的。
                        appendSystemHint(
                            convKey,
                            "$nameText 被管理员禁言 ${durationText(capped)}",
                        )
                    }
                    is ApiResult.Err -> _state.update { it.copy(error = failText(result, "禁言失败")) }
                    is ApiResult.Net -> _state.update { it.copy(error = result.message) }
                }
            } finally {
                _state.update { it.copy(memberActionBusy = false) }
            }
        }
    }

    /** 解除禁言。先查名单才能给出「他本来就没被禁言」这种明确结果。 */
    fun unmuteMember(convKey: String, memberOpenid: String, name: String) {
        if (memberOpenid.isBlank()) return
        if (_state.value.memberActionBusy) return
        val conv = _state.value.conversations.firstOrNull { it.key == convKey } ?: return
        if (conv.kind != TargetKind.Group) return

        viewModelScope.launch {
            _state.update { it.copy(memberActionBusy = true, notice = null, error = null) }
            try {
                val token = ensureToken()
                if (token == null) {
                    _state.update { it.copy(error = "凭证已失效，无法操作") }
                    return@launch
                }

                val nameText = name.ifBlank { "该成员" }
                var knownMuted: Boolean? = null
                when (val q = api.getRestrictChatSetting(QqBotApi.DEFAULT_BASE_URL, token, conv.targetId)) {
                    is ApiResult.Ok -> knownMuted = q.value.any { it.memberOpenid == memberOpenid }
                    // 查不动不等于没禁言——退化成直接 del，让平台自己判定。
                    else -> Unit
                }

                if (knownMuted == false) {
                    _state.update { it.copy(error = "【失败】$nameText 没有被禁言") }
                    return@launch
                }

                val result = api.restrictChatSetting(
                    QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, memberOpenid, "del", "",
                )
                when (result) {
                    is ApiResult.Ok -> {
                        _state.update { st ->
                            st.copy(
                                notice = "【成功】$nameText 已解除禁言",
                                mutedMembers = st.mutedMembers - "$convKey|$memberOpenid",
                            )
                        }
                        appendSystemHint(convKey, "$nameText 被管理员解除禁言")
                    }
                    is ApiResult.Err -> _state.update { it.copy(error = failText(result, "解除禁言失败")) }
                    is ApiResult.Net -> _state.update { it.copy(error = result.message) }
                }
            } finally {
                _state.update { it.copy(memberActionBusy = false) }
            }
        }
    }

    /**
     * 移出群聊（踢人）。UI 侧必须已经做过二次确认——这个操作不可撤销，
     * 被踢的人需要群主重新邀请才能回来。
     */
    fun kickMember(convKey: String, memberOpenid: String, name: String) {
        if (memberOpenid.isBlank()) return
        if (_state.value.memberActionBusy) return
        val conv = _state.value.conversations.firstOrNull { it.key == convKey } ?: return
        if (conv.kind != TargetKind.Group) return

        viewModelScope.launch {
            _state.update { it.copy(memberActionBusy = true, notice = null, error = null) }
            try {
                val token = ensureToken()
                if (token == null) {
                    _state.update { it.copy(error = "凭证已失效，无法操作") }
                    return@launch
                }

                val nameText = name.ifBlank { "该成员" }
                when (val result = api.batchRemoveMembers(
                    QqBotApi.DEFAULT_BASE_URL, token, conv.targetId, listOf(memberOpenid),
                )) {
                    is ApiResult.Ok -> {
                        _state.update { st ->
                            st.copy(
                                notice = "【成功】$nameText 已被移出群聊",
                                mutedMembers = st.mutedMembers - "$convKey|$memberOpenid",
                            )
                        }
                        appendSystemHint(convKey, "$nameText 被管理员移出群聊")
                    }
                    is ApiResult.Err -> _state.update { it.copy(error = failText(result, "移出群聊失败")) }
                    is ApiResult.Net -> _state.update { it.copy(error = result.message) }
                }
            } finally {
                _state.update { it.copy(memberActionBusy = false) }
            }
        }
    }

    /**
     * 往会话里插一条本地系统提示（居中灰字），同时落库。
     *
     * 平台不会把「谁被禁言了」推给客户端，所以这条只能自己记；
     * 不落库的话退出会话再进来就没了，用户会以为操作没生效。
     */
    private fun appendSystemHint(convKey: String, text: String) {
        val at = System.currentTimeMillis()
        viewModelScope.launch { runCatching { repo.saveSystemHint(convKey, text, at) } }
        _state.update { st ->
            val entry = ChatMessageUi(
                key = "sys:$at",
                direction = "sys",
                authorName = "系统",
                authorId = "self",
                text = text,
                at = at,
            )
            st.copy(messages = st.messages + (convKey to (st.messages[convKey].orEmpty() + entry)))
        }
    }

    /**
     * 平台错误码 → 人话（实现在 [adminFailText]，纯函数，有单测）。
     *
     * 踢人失败的两个码含义完全不同（一个在群里开、一个在 WEB 端开），
     * 笼统回「没权限」等于让用户去两处瞎试。
     */
    /** 按扩展名猜 MIME：MediaStore 不填的话文件管理器的「下载」分类里看不到。 */
    private fun mimeOf(fileName: String): String = when (
        fileName.substringAfterLast('.', "").lowercase()
    ) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "mp4" -> "video/mp4"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "txt" -> "text/plain"
        "apk" -> "application/vnd.android.package-archive"
        else -> "application/octet-stream"
    }

    private fun failText(result: ApiResult.Err, fallback: String): String =
        adminFailTextOf(result.code, result.message, fallback)

    private fun ConversationEntity.toUi() = ConversationUi(
        key = key,
        kind = TargetKind.entries.firstOrNull { it.name == kind } ?: TargetKind.C2c,
        targetId = targetId,
        displayName = displayName,
        unread = unread,
        lastText = lastPreview,
        lastAt = lastMessageAt,
        muted = muted,
    )

    companion object {
        fun timeText(at: Long): String =
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

        /** 气泡头部的时间：带月日，形如 `08.29 15:30`（用户要求「带上月日，08.29 这样」）。 */
        fun timeFullText(at: Long): String =
            SimpleDateFormat("MM.dd HH:mm", Locale.getDefault()).format(Date(at))
    }
}
