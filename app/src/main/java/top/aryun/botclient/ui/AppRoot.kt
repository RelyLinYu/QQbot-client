package top.aryun.botclient.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.aryun.botclient.data.AvatarUrls
import top.aryun.botclient.data.ChatRecord
import top.aryun.botclient.data.ChatRecordParser
import top.aryun.botclient.data.SendMode
import top.aryun.botclient.data.gateway.GatewayState
import top.aryun.botclient.data.gateway.TargetKind
import top.aryun.botclient.data.media.MediaKind
import top.aryun.botclient.ui.theme.BubbleShapes
import top.aryun.botclient.ui.theme.Tokens
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField

/** 容器尺寸不做补间：只动画位移，避免横滑时被纵向尺寸变化带出「斜角」。 */
private fun noSizeTransform(): SizeTransform =
    SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() }

@Composable
fun AppRoot(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 系统「移除动画」打开时把时长归零，不做硬撑的动效。
    val motionOn = rememberMotionEnabled()

    // 系统返回手势/返回键要回到上一级，而不是直接退出 App。
    // 规则：设置弹窗 → 关它；聊天页 → 回会话列表；其余（会话列表本身）放行让系统退出。
    BackHandler(
        enabled = state.showSettings || state.showContacts || state.showSearch || state.openChatKey != null,
    ) {
        when {
            state.showSettings -> viewModel.closeSettings()
            state.showSearch -> viewModel.closeSearch()
            state.showContacts -> viewModel.closeContacts()
            else -> viewModel.closeChat()
        }
    }

    // 背景必须铺满**整个窗口**（含状态栏/导航栏区域），否则 safeDrawingPadding 把 Surface
    // 缩进去以后，状态栏那条露出的是窗口底色，和页面背景差一线，看起来像有一条分隔带。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Surface(
        // safeDrawing 同时覆盖状态栏、导航栏与输入法：不加这层，标题会被状态栏压住，
        // 键盘升起时输入框也不会被顶上来。
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        // 路由级转场：进聊天从右侧推入、返回反向退出，设置淡入。
        // 空间连贯比"瞬间换页"更好读：用户知道自己在往里走还是往回退。
        val route = when {
            !state.loggedIn -> "login"
            state.showSettings -> "settings"
            state.showSearch -> "search"
            state.openChatKey != null -> "chat"
            else -> "home"
        }
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                when {
                    // 进聊天：新页从右侧滑入，旧页原地不动。
                    initialState == "home" && targetState == "chat" ->
                        (slideInHorizontally(
                            animationSpec = tween(Motion.Screen.motionMs(motionOn), easing = Motion.SilkEasing),
                        ) { it } togetherWith slideOutHorizontally(
                            animationSpec = tween(Motion.Screen.motionMs(motionOn), easing = Motion.SilkEasing),
                        ) { 0 }).using(noSizeTransform())

                    // 返回：和进入对称——当前页从右侧滑出，首页原地不动。
                    // 尺寸补间依然 snap，所以不会再出现「斜着缩」。
                    initialState == "chat" && targetState == "home" ->
                        (slideInHorizontally(
                            animationSpec = tween(Motion.Screen.motionMs(motionOn), easing = Motion.SilkEasing),
                        ) { 0 } togetherWith slideOutHorizontally(
                            animationSpec = tween(Motion.Screen.motionMs(motionOn), easing = Motion.SilkEasing),
                        ) { it }).using(noSizeTransform())

                    else -> fadeIn(tween(Motion.State.motionMs(motionOn), easing = Motion.SilkEasing)) togetherWith
                        fadeOut(tween(160))
                }
            },
        ) { current ->
        when (current) {
            "login" -> LoginScreen(onLogin = viewModel::login, error = state.error)

            "settings" -> SettingsScreen(
                current = state.sendMode,
                onPick = viewModel::setSendMode,
                onDismiss = viewModel::closeSettings,
            )

            "search" -> GlobalSearchScreen(
                state = state,
                onBack = viewModel::closeSearch,
                onQuery = viewModel::searchAll,
                onOpenHit = { hit ->
                    viewModel.closeSearch()
                    viewModel.openChat(hit.conversationKey)
                },
            )

            "chat" -> ChatScreen(
                state = state,
                onBack = viewModel::closeChat,
                onDraftChange = viewModel::updateDraft,
                onSend = viewModel::send,
                onQuote = viewModel::setQuote,
                onClearQuote = viewModel::clearQuote,
                onMention = viewModel::mention,
                onClearNotice = viewModel::clearNotice,
                onClearError = viewModel::clearError,
                onRecall = viewModel::recall,
                onDelete = viewModel::deleteLocal,
                onPickImages = { uris -> viewModel.sendImages(uris, MediaKind.Image) },
                onPickVideos = { uris -> viewModel.sendImages(uris, MediaKind.Video) },
                onPickFile = viewModel::sendFile,
                onForward = viewModel::forward,
                onLoadGroupAdmin = viewModel::loadGroupAdmin,
                onMuteMember = viewModel::muteMember,
                onUnmuteMember = viewModel::unmuteMember,
                onKickMember = viewModel::kickMember,
                onLoadGroupMembers = viewModel::loadGroupMembers,
                onResend = viewModel::resend,
                onMediaRatio = viewModel::rememberMediaRatio,
            )

            else -> HomeScreen(
                state = state,
                onOpen = viewModel::openChat,
                onReconnect = viewModel::reconnect,
                onLogout = viewModel::logout,
                onOpenSettings = viewModel::openSettings,
                onOpenProfile = viewModel::openProfile,
                onSearch = viewModel::setSearch,
                onOpenSearch = viewModel::openSearch,
                onClearConversation = viewModel::clearConversation,
                onToggleMute = viewModel::toggleMute,
                onTogglePin = viewModel::togglePin,
                onRemoveConversation = viewModel::removeConversationFromList,
                onSetGroupNumber = viewModel::setGroupNumber,
                onSetGroupName = viewModel::setGroupName,
                onAddContact = viewModel::addContact,
                onDeleteContact = viewModel::deleteContact,
                onAutoRefresh = viewModel::autoRefreshContacts,
            )
        }
        }
        }
        }

        // 底部悬浮提示：无按钮、2.2 秒自动淡出；新提示直接顶掉旧的。
        val toast = state.error ?: state.notice
        ToastHost(
            message = toast,
            isError = state.error != null,
            onDismiss = {
                if (state.error != null) viewModel.clearError() else viewModel.clearNotice()
            },
        )

        if (state.showProfile) {
            AlertDialog(
                onDismissRequest = viewModel::closeProfile,
                title = { Text("机器人资料", style = MaterialTheme.typography.titleMedium) },
                text = {
                    Column {
                        Text(
                            state.botSelf?.username ?: "加载中…",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(Tokens.Space.S))
                        Text("AppID ${state.appId}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "连接：${describeConnection(state.connection)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "版本 ${top.aryun.botclient.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                confirmButton = { TextButton(onClick = viewModel::closeProfile) { Text("关闭") } },
            )
        }
    }

/** 悬浮 toast：底部略高于输入区，自己消失，不打扰操作。 */
@Composable
private fun ToastHost(message: String?, isError: Boolean, onDismiss: () -> Unit) {
    val motionOn = rememberMotionEnabled()
    // 记住最后一条非空内容，这样退出动画期间还有字可显示。
    var lastMessage by remember { mutableStateOf<String?>(null) }
    var lastIsError by remember { mutableStateOf(false) }
    LaunchedEffect(message, isError) {
        if (message != null) {
            lastMessage = message
            lastIsError = isError
            kotlinx.coroutines.delay(2200)
            onDismiss()
        }
    }

    // imePadding：键盘弹起时整块提示往上让，否则错误条会被键盘盖住（用户报的问题）。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(Motion.State.motionMs(motionOn), easing = Motion.SilkEasing)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180, easing = Motion.SilkEasing)) { it / 3 },
        ) {
            val shown = message ?: lastMessage ?: return@AnimatedVisibility
            val errorShown = message != null && isError || (message == null && lastIsError)
            Box(
                modifier = Modifier
                    .padding(bottom = 120.dp, start = Tokens.Space.XL, end = Tokens.Space.XL)
                    .background(
                        color = if (errorShown) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.inverseSurface
                        },
                        shape = MaterialTheme.shapes.medium,
                    )
                    .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.M),
            ) {
                Text(
                    shown,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (errorShown) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.inverseOnSurface
                    },
                )
            }
        }
    }
}

@Composable
private fun LoginScreen(onLogin: (String, String) -> Unit, error: String?) {
    var appId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Tokens.Space.XL, vertical = Tokens.Space.L),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("官机客户端", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(Tokens.Space.XS))
        Text(
            "QQ 机器人开放平台",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Tokens.Space.XL))

        // MiuiX 试点：输入框换成小米风格组件
        MiuixTextField(
            value = appId,
            onValueChange = { appId = it.trim() },
            label = "AppID",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Tokens.Space.M))

        MiuixTextField(
            value = secret,
            onValueChange = { secret = it.trim() },
            label = "AppSecret",
            modifier = Modifier.fillMaxWidth(),
        )

        if (error != null) {
            Spacer(Modifier.height(Tokens.Space.M))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(Tokens.Space.XL))
        MiuixButton(
            onClick = { onLogin(appId, secret) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("登录")
        }

        Spacer(Modifier.height(Tokens.Space.L))
        Text(
            "还没有机器人？先去 q.qq.com 注册，拿到 AppID 与 AppSecret 再回来。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 主界面：QQ 那种「底栏两个页签 + 侧边栏」结构。
 *
 * 页签：消息 / 联系人（联系人页替代了以前藏在抽屉里的入口）；
 * 侧边栏：上方「我的」，下方「设置 / 退出」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(
    state: UiState,
    onOpen: (String) -> Unit,
    onReconnect: () -> Unit,
    onLogout: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onClearConversation: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRemoveConversation: (String) -> Unit,
    onSetGroupNumber: (String, String) -> Unit,
    onSetGroupName: (String, String) -> Unit,
    onAddContact: (TargetKind, String, String) -> Unit,
    onDeleteContact: (String) -> Unit,
    onAutoRefresh: () -> Unit,
) {
    val motionOn = rememberMotionEnabled()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val drawerWidth = (LocalConfiguration.current.screenWidthDp * 0.62f).dp
    var tab by remember { mutableStateOf(0) }
    // 长按群会话 → 手填群号/群名（私聊不再需要手填，平台已给头像）。
    var groupEdit by remember { mutableStateOf<ConversationUi?>(null) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(drawerWidth)) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.L),
                ) {
                    Text("官机客户端", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(Tokens.Space.XS))
                    Text(
                        "AppID ${state.appId.ifBlank { "-" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        describeConnection(state.connection),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.Space.M))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(Tokens.Space.S))
                    NavigationDrawerItem(
                        label = { Text("我的", style = MaterialTheme.typography.bodyLarge) },
                        selected = false,
                        icon = { Icon(Icons.Default.Person, contentDescription = null) },
                        onClick = {
                            scope.launch { drawerState.close() }
                            onOpenProfile()
                        },
                        modifier = Modifier.padding(horizontal = Tokens.Space.XS),
                    )
                    // 设置/退出沉到底部：跟 QQ 一致，低频操作不占主区。
                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(Tokens.Space.S))
                    NavigationDrawerItem(
                        label = { Text("退出", style = MaterialTheme.typography.bodyLarge) },
                        selected = false,
                        icon = { Icon(Icons.Default.ExitToApp, contentDescription = null) },
                        onClick = {
                            scope.launch { drawerState.close() }
                            onLogout()
                        },
                        modifier = Modifier.padding(horizontal = Tokens.Space.XS),
                    )
                    Spacer(Modifier.height(Tokens.Space.S))
                }
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(Motion.State.motionMs(motionOn) + 40, easing = Motion.SilkEasing)) { dir * it / 6 } +
                            fadeIn(tween(Motion.State.motionMs(motionOn)))) togetherWith
                            (slideOutHorizontally(tween(Motion.State.motionMs(motionOn) + 40, easing = Motion.SilkEasing)) { -dir * it / 6 } +
                                fadeOut(tween(150)))
                    },
                    label = "tab",
                ) { currentTab ->
                when (currentTab) {
                    0 -> MessagesContent(
                        state = state,
                        onOpen = onOpen,
                        onReconnect = onReconnect,
                        onSearch = onSearch,
                        onOpenSearch = onOpenSearch,
                        onClearConversation = onClearConversation,
                        onToggleMute = onToggleMute,
                        onTogglePin = onTogglePin,
                        onRemoveConversation = onRemoveConversation,
                        onGroupEdit = { groupEdit = it },
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onGoContacts = { tab = 1 },
                    )

                    else -> ContactsContent(
                        state = state,
                        onOpen = onOpen,
                        onAdd = onAddContact,
                        onDelete = onDeleteContact,
                        onEnter = onAutoRefresh,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                    )
                }
                }
            }
            BottomTabBar(tab = tab, onPick = { tab = it })
        }
    }

    groupEdit?.let { conv ->
        GroupEditDialog(
            conv = conv,
            initialNumber = state.groupNumbers[conv.key].orEmpty(),
            onDismiss = { groupEdit = null },
            onSave = { number ->
                onSetGroupNumber(conv.key, number)
                groupEdit = null
            },
        )
    }

}

/** 底栏两个页签。 */
@Composable
private fun BottomTabBar(tab: Int, onPick: (Int) -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("消息" to 0, "联系人" to 1).forEach { (label, index) ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onPick(index) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (tab == index) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessagesContent(
    state: UiState,
    onOpen: (String) -> Unit,
    onReconnect: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onClearConversation: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRemoveConversation: (String) -> Unit,
    onGroupEdit: (ConversationUi) -> Unit,
    onOpenDrawer: () -> Unit,
    onGoContacts: () -> Unit,
) {
    // 不再有搜索：用户明确要「删掉消息页顶部搜索框，不要搜索功能了」。
    // 置顶的排最前，其余按最后消息时间倒序。
    val filtered = remember(state.conversations, state.pinnedKeys) {
        state.conversations.sortedWith(
            compareByDescending<ConversationUi> { it.key in state.pinnedKeys }
                .thenByDescending { it.lastAt },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Tokens.Space.XS, end = Tokens.Space.L, top = Tokens.Space.XS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "侧边栏")
            }
            Text("消息", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.padding(horizontal = Tokens.Space.L),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .background(statusColor(state.connection), MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = Tokens.Space.S, vertical = 3.dp),
            ) {
                Text(
                    describeConnection(state.connection),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusTextColor(state.connection),
                )
            }
            Spacer(Modifier.weight(1f))
            // 自动重连有次数上限，失败/降级后仍需手动兜底，所以保留但压扁成小字。
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onReconnect)
                    .padding(horizontal = Tokens.Space.M),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "重连",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Spacer(Modifier.height(Tokens.Space.XS))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (filtered.isEmpty()) {
            // 空状态必须带一个可执行的动作（规范 10 §二：别只说「暂无数据」）。
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "还没有会话",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.Space.XS))
                    Text(
                        "让对方在群里 @ 机器人，或私聊它",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Tokens.Space.L))
                    MiuixButton(onClick = onGoContacts) { Text("手动添加会话") }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = Tokens.Space.L)) {
                itemsIndexed(filtered, key = { _, it -> it.key }) { index, conv ->
                    var menu by remember { mutableStateOf(false) }
                    // 增删/重排时让其余项平滑补位（规范 22 §1.4：高度和位移分工，
                    // 这里被删项直接消失，其余项靠 animateItem 滑上来，不做高度过渡）。
                    Box(modifier = Modifier.animateItem()) {
                        val pinnedRow = conv.key in state.pinnedKeys
                        Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onOpen(conv.key) },
                                    onLongClick = { menu = true },
                                )
                                .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.M),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                AvatarBox(
                                    name = conv.displayName,
                                    url = avatarFor(state, conv),
                                    size = 42.dp,
                                )
                                if (conv.unread > 0) {
                                    // 未读贴**右上角**：左上角被置顶竖条占着，两个信号挤在 4px 内会糊成一坨。
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 5.dp, y = (-5).dp)
                                            // 免打扰时角标变灰而不是消失：消失会让人以为没消息。
                                            .background(
                                                if (conv.muted) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                                } else {
                                                    Tokens.UnreadLight
                                                },
                                                CircleShape,
                                            )
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            if (conv.unread > 99) "99+" else conv.unread.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (conv.muted) {
                                                MaterialTheme.colorScheme.surface
                                            } else {
                                                MaterialTheme.colorScheme.onPrimary
                                            },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(Tokens.Space.M))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        conv.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(Tokens.Space.S))
                                    // 右侧一列：时间在上、全量标识在下，统一右对齐，
                                    // 两者在同一列里，中线自然对齐。
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            AppViewModel.timeText(conv.lastAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (conv.kind == TargetKind.Group) {
                                            Spacer(Modifier.height(2.dp))
                                            val full = conv.key in state.fullMessageGroups
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        if (full) {
                                                            MaterialTheme.colorScheme.primaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.surfaceVariant
                                                        },
                                                        MaterialTheme.shapes.extraLarge,
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                            ) {
                                                Text(
                                                    if (full) "全量" else "仅@",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (full) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(Tokens.Space.XS))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // 置顶用小字 + 左侧竖条，不再涂整行底色（那和选中态撞语义）。
                                    if (pinnedRow) {
                                        Text(
                                            "置顶",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = 4.dp),
                                        )
                                    }
                                    Text(
                                        conv.lastText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        // 名单式：1px 发丝线分隔，最后一行不画
                        if (index < filtered.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline,
                                thickness = 1.dp,
                                modifier = Modifier.padding(start = Tokens.Space.L + 42.dp + Tokens.Space.M),
                            )
                        }
                        }
                        // 置顶：左侧 3dp 主色竖条（比涂整行底色更轻，也不和选中态撞语义）
                        if (pinnedRow) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 6.dp)
                                    .width(3.dp)
                                    .height(26.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }

                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            shadowElevation = 8.dp,
                        ) {
                            // 只有群需要手填群号（群信息接口常挂 11253，拿不到群头像）。
                            // 私聊不再要 QQ 号：平台在消息事件里已经给了 avatar。
                            if (conv.kind == TargetKind.Group) {
                                DropdownMenuItem(
                                    text = { Text("群号（取群头像）", style = MaterialTheme.typography.bodyMedium) },
                                    onClick = {
                                        menu = false
                                        onGroupEdit(conv)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (conv.muted) "关免打扰" else "免打扰", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    menu = false
                                    onToggleMute(conv.key)
                                },
                            )
                            val pinned = conv.key in state.pinnedKeys
                            DropdownMenuItem(
                                text = { Text(if (pinned) "取消置顶" else "置顶", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    menu = false
                                    onTogglePin(conv.key)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    menu = false
                                    onRemoveConversation(conv.key)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("清空本地记录", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    menu = false
                                    onClearConversation(conv.key)
                                },
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = Tokens.Space.L + 40.dp + Tokens.Space.M),
                    )
                }
            }
        }
    }
}

/**
 * 联系人页签。
 *
 * 排序：联系人（私聊）在上、群聊在下，各自按名称 A-Z 排（忽略大小写），两组都能收起。
 * 长按一行 → 删除联系人（只在这里能删；聊天页清空记录不会删联系人）。
 */
/** 全局消息搜索：跨会话搜本地库，点结果直接跳进那个会话。 */
@Composable
private fun GlobalSearchScreen(
    state: UiState,
    onBack: () -> Unit,
    onQuery: (String) -> Unit,
    onOpenHit: (SearchHitUi) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("返回", style = MaterialTheme.typography.bodySmall) }
            Text("搜索消息", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                if (state.searchHits.isEmpty()) "" else "${state.searchHits.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MiuixTextField(
            value = state.searchQuery,
            onValueChange = onQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.Space.L),
        )
        Spacer(Modifier.height(Tokens.Space.S))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        when {
            state.searchQuery.isBlank() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "输入关键词，跨会话搜本地聊天记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.searchHits.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "没有匹配的消息",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> LazyColumn(contentPadding = PaddingValues(bottom = Tokens.Space.L)) {
                items(state.searchHits, key = { it.messageKey }) { hit ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenHit(hit) }
                            .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.M),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                hit.conversationName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                AppViewModel.timeText(hit.at),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            (if (hit.outgoing) "我：" else "") + hit.text,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
private fun ContactsContent(
    state: UiState,
    onOpen: (String) -> Unit,
    onAdd: (TargetKind, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onEnter: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var peopleOpen by remember { mutableStateOf(true) }
    var groupsOpen by remember { mutableStateOf(true) }

    // 进页面自动补一次资料（昵称/头像），一个会话本次启动只查一次。
    LaunchedEffect(Unit) { onEnter() }

    val people = remember(state.contacts) {
        state.contacts.filter { it.kind == TargetKind.C2c }
            .sortedBy { it.displayName.lowercase() }
    }
    val groups = remember(state.contacts) {
        state.contacts.filter { it.kind == TargetKind.Group }
            .sortedBy { it.displayName.lowercase() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Tokens.Space.XS, end = Tokens.Space.XL, top = Tokens.Space.XS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "侧边栏")
            }
            Text("联系人", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { adding = true }) {
                Text("添加", style = MaterialTheme.typography.bodySmall)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = Tokens.Space.L),
        ) {
            if (people.isEmpty() && groups.isEmpty()) {
                item {
                    Text(
                        "还没有已知的联系人。有人给机器人发过消息后，这里就会出现。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Tokens.Space.L),
                    )
                }
            }
            if (people.isNotEmpty()) {
                item {
                    ContactSectionHeader(
                        text = "联系人 ${people.size}",
                        expanded = peopleOpen,
                        onToggle = { peopleOpen = !peopleOpen },
                    )
                }
                if (peopleOpen) {
                    items(people, key = { "c_${it.key}" }) { conv ->
                        ContactRow(
                            conv = conv,
                            state = state,
                            onClick = { onOpen(conv.key) },
                            onDelete = { onDelete(conv.key) },
                        )
                    }
                }
            }
            if (groups.isNotEmpty()) {
                item {
                    ContactSectionHeader(
                        text = "群聊 ${groups.size}",
                        expanded = groupsOpen,
                        onToggle = { groupsOpen = !groupsOpen },
                    )
                }
                if (groupsOpen) {
                    items(groups, key = { "g_${it.key}" }) { conv ->
                        ContactRow(
                            conv = conv,
                            state = state,
                            onClick = { onOpen(conv.key) },
                            onDelete = { onDelete(conv.key) },
                        )
                    }
                }
            }
        }
    }

    if (adding) {
        AddContactDialog(
            onDismiss = { adding = false },
            onAdd = { kind, id, name ->
                onAdd(kind, id, name)
                adding = false
            },
        )
    }
}

@Composable
private fun ContactSectionHeader(text: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = Tokens.Space.L),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (expanded) "收起" else "展开",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactRow(
    conv: ContactUi,
    state: UiState,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var copied by remember(conv.key) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarBox(name = conv.displayName, url = avatarFor(state, conv), size = 36.dp)
        Spacer(Modifier.width(Tokens.Space.M))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                conv.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // openid 点一下就能复制，方便分享/添加
            Text(
                if (copied) "已复制 openid" else conv.targetId,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(conv.targetId))
                    copied = true
                },
            )
        }
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
        ) {
            DropdownMenuItem(
                text = { Text("删除联系人", style = MaterialTheme.typography.bodyMedium) },
                onClick = {
                    menu = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * 会话头像解析：**平台给的 avatar 优先**，手填号码只做兜底，最后首字方块。
 *
 * 顺序反过来过：以前是手填优先，于是平台明明给了头像，用户没填号码反而看不到。
 * 手填群号仍留着——群信息接口会挂 11253 的机器人拿不到群头像，那时只能靠它。
 */
private fun avatarFor(state: UiState, conv: ContactUi): String? = when (conv.kind) {
    TargetKind.Group -> state.memberAvatars[conv.targetId]
        ?: AvatarUrls.group(state.groupNumbers[conv.key].orEmpty())

    TargetKind.C2c -> state.memberAvatars[conv.targetId]
        ?: AvatarUrls.user(state.contactQqs[conv.targetId].orEmpty())
}

private fun avatarFor(state: UiState, conv: ConversationUi): String? = when (conv.kind) {
    TargetKind.Group -> state.memberAvatars[conv.targetId]
        ?: AvatarUrls.group(state.groupNumbers[conv.key].orEmpty())

    TargetKind.C2c -> state.memberAvatars[conv.targetId]
        ?: AvatarUrls.user(state.contactQqs[conv.targetId].orEmpty())
}

@Composable
private fun AddContactDialog(
    onDismiss: () -> Unit,
    onAdd: (TargetKind, String, String) -> Unit,
) {
    var kind by remember { mutableStateOf(TargetKind.C2c) }
    var openid by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加联系人或群", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(TargetKind.C2c to "私聊", TargetKind.Group to "群聊").forEach { (k, label) ->
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (kind == k) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraLarge)
                                .background(
                                    if (kind == k) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .clickable { kind = k }
                                .padding(horizontal = Tokens.Space.M, vertical = 6.dp),
                        )
                        Spacer(Modifier.width(Tokens.Space.S))
                    }
                }
                Spacer(Modifier.height(Tokens.Space.M))
                CompactField(
                    value = openid,
                    onValueChange = { openid = it.trim() },
                    placeholder = if (kind == TargetKind.Group) "群 openid" else "对方 openid",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Tokens.Space.S))
                CompactField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "显示名称（可留空）",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Tokens.Space.S))
                Text(
                    "OpenID 平时用不到，这里只是兜底入口。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(kind, openid, name) }) { Text("添加") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 头像方块：有 URL 就显示真头像（手填群号/QQ 号才可能有），否则退回首字方块。 */
@Composable
private fun AvatarBox(name: String, url: String?, size: Dp = 40.dp) {
    val shape = RoundedCornerShape(size / 4)
    if (url != null) {
        RemoteImage(
            url = url,
            modifier = Modifier
                .size(size)
                .clip(shape),
            contentScale = ContentScale.Crop,
        )
    } else {
        // 没有头像时按昵称散列取一种底色：同一个人恒定同色，不同人尽量不同色。
        val palette = listOf(
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer,
        )
        val (bg, fg) = palette[Math.floorMod(name.hashCode(), palette.size)]
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.take(1).ifBlank { "?" },
                style = MaterialTheme.typography.labelMedium,
                color = fg,
            )
        }
    }
}

/**
 * 群号设置：群号只用来拼 `p.qlogo.cn/gh/{群号}/{群号}/` 取群头像。
 *
 * 已经不提供改群名了——群信息接口能稳定拿到真群名，手填纯属多一个会填错的字段。
 */
@Composable
private fun GroupEditDialog(
    conv: ConversationUi,
    initialNumber: String,
    onDismiss: () -> Unit,
    onSave: (number: String) -> Unit,
) {
    var number by remember(conv.key) { mutableStateOf(initialNumber) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("群号", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarBox(name = conv.displayName, url = AvatarUrls.group(number), size = 44.dp)
                    Spacer(Modifier.width(Tokens.Space.M))
                    Text(
                        "群号只用来取群头像，不参与任何接口调用，只存本机。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(Tokens.Space.M))
                CompactField(
                    value = number,
                    onValueChange = { v -> number = v.filter { it.isDigit() } },
                    placeholder = "群号（纯数字）",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(number) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 全屏看图：点任意位置关闭，图片按 Fit 显示（不裁切）。 */
@Composable
private fun ImageViewer(url: String, onClose: () -> Unit) {
    // 放大进入：真正的共享元素要跨 Dialog window（Compose 的 sharedElement 不支持），
    // 这里用 scale 0.9 → 1 近似「放大打开」，比直接弹出有连续感。
    val zoom = remember { androidx.compose.animation.core.Animatable(0.9f) }
    LaunchedEffect(url) {
        zoom.animateTo(
            1f,
            androidx.compose.animation.core.tween(220, easing = Motion.SilkEasing),
        )
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogEnter {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .safeDrawingPadding()
                .clickable(onClick = onClose)
                .graphicsLayer {
                    scaleX = zoom.value
                    scaleY = zoom.value
                },
            contentAlignment = Alignment.Center,
        ) {
            RemoteImage(
                url = url,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                backgroundColor = Color.Transparent,
                // 全屏看图给足分辨率（3000px 长边），缩略图那档 1080 在这里显然会糊。
                maxWidthPx = 3000,
            )
            Text(
                "点击任意位置关闭",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp),
            )
        }
        }
    }
}

/**
 * 「选中」：弹一个只读文本框，进页面就全选，调系统原生选择器。
 * 这样用户可以自己拖选范围、复制/剪切，比我们自己实现选择靠谱。
 */
@Composable
private fun TextSelectDialog(text: String, onClose: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    var field by remember(text) { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("选中文本", style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                readOnly = true,
                maxLines = 14,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
    LaunchedEffect(text) {
        runCatching { focusRequester.requestFocus() }
    }
}

/** 转发：平台没有转发接口，只能选一个会话把文本重发过去。 */
@Composable
private fun ForwardDialog(
    conversations: List<ConversationUi>,
    onDismiss: () -> Unit,
    onPick: (ConversationUi) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("转发到", style = MaterialTheme.typography.titleMedium) },
        text = {
            if (conversations.isEmpty()) {
                Text("没有其它会话可转发", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(conversations, key = { it.key }) { conv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(conv) }
                                .padding(vertical = Tokens.Space.S),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AvatarBox(name = conv.displayName, url = null, size = 28.dp)
                            Spacer(Modifier.width(Tokens.Space.S))
                            Text(
                                conv.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 群管理区的数据快照；null 表示这个成员不该显示管理入口（私聊 / 自己 / 机器人）。 */
private data class GroupAdminUi(
    /** 机器人在本群的管理能力。 */
    val status: GroupAdminStatus,
    /** 已被禁言的到期时刻（毫秒），null = 不在禁言名单里。 */
    val mutedUntil: Long?,
    val busy: Boolean,
)

/**
 * 成员资料：昵称与头像都用平台消息事件里给的值，不再要用户手填 QQ 号。
 *
 * 群聊里额外带一块「群管理」：禁言 / 解除禁言 / 移出群聊。
 * 这些动作只有**机器人是群管理员**时才成立，所以 botIsAdmin 明确为 false 时整块换成一行说明，
 * 不显示点不动的按钮。
 */
@Composable
private fun MemberProfileDialog(
    target: ChatMessageUi,
    messageCount: Int,
    lastAt: Long?,
    avatarUrl: String?,
    admin: GroupAdminUi?,
    onDismiss: () -> Unit,
    onMute: (Long) -> Unit,
    onUnmute: () -> Unit,
    onKick: () -> Unit,
    onOpenMembers: () -> Unit,
) {
    var copied by remember(target.authorId) { mutableStateOf(false) }
    var showAdmin by remember(target.authorId) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val nameText = target.authorName.ifBlank { "该成员" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("成员资料", style = MaterialTheme.typography.titleMedium) },
        text = {
            // 群聊里这块会长到 300dp 以上，小屏 + 大字体时必须能滚，否则底部按钮点不到。
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarBox(name = target.authorName, url = avatarUrl, size = 48.dp)
                    Spacer(Modifier.width(Tokens.Space.M))
                    Column {
                        Text(
                            target.authorName.ifBlank { "未知" },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "openid ${target.authorId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(Tokens.Space.S))
                            Text(
                                if (copied) "已复制" else "复制",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(target.authorId))
                                        copied = true
                                    }
                                    .padding(horizontal = Tokens.Space.XS, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Tokens.Space.M))
                Text(
                    "本会话发言 $messageCount 条" +
                        (lastAt?.let { " · 最近 ${AppViewModel.timeText(it)}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (admin != null) {
                    Spacer(Modifier.height(Tokens.Space.M))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Tokens.Space.M))
                    // 只留一个入口。禁言/解禁/移出全塞在这个弹窗里会挤成一团（用户原话：
                    // 「解禁言/禁言/移除都挤在一起排版」），具体操作进「管理员模块」弹窗做。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { showAdmin = true }
                            .padding(vertical = Tokens.Space.XS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "管理员模块",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                adminSummaryText(admin),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            "›",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        // 不再有 QQ 号可存，这个弹窗只剩「看」和「管理」，一个关闭按钮就够。
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )

    if (showAdmin && admin != null) {
        AdminModuleDialog(
            name = nameText,
            admin = admin,
            onDismiss = { showAdmin = false },
            onMute = onMute,
            onUnmute = onUnmute,
            onKick = {
                showAdmin = false
                onKick()
            },
            onOpenMembers = {
                showAdmin = false
                onOpenMembers()
            },
        )
    }
}

/** 管理区的一个小按钮：中性灰底，不抢主色（弹层红线：不许 M3 基线淡紫粉）。 */
@Composable
private fun AdminAction(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = if (danger) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(MaterialTheme.shapes.small)
            .background(bg, MaterialTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.XS),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

/**
 * 「管理员模块」弹窗：禁言（天/时/分三段输入）/ 解除禁言 / 移出群聊。
 *
 * 单独一个弹窗而不是塞进成员资料：三个操作 + 时长输入挤在一起必然排不开，
 * 而且「移出群聊」是不可撤销操作，值得独占视线。
 */
@Composable
private fun AdminModuleDialog(
    name: String,
    admin: GroupAdminUi,
    onDismiss: () -> Unit,
    onMute: (Long) -> Unit,
    onUnmute: () -> Unit,
    onKick: () -> Unit,
    onOpenMembers: () -> Unit,
) {
    var days by remember(name) { mutableStateOf("") }
    var hours by remember(name) { mutableStateOf("") }
    var minutes by remember(name) { mutableStateOf("") }
    var confirmKick by remember(name) { mutableStateOf(false) }

    val totalSeconds = muteSecondsOf(days, hours, minutes)
    val muted = admin.mutedUntil?.let { it > System.currentTimeMillis() } ?: false

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理员模块", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(Tokens.Space.XS))
                Text(
                    if (muted) {
                        "已禁言至 " + (admin.mutedUntil?.let { muteUntilText(it) } ?: "未知")
                    } else {
                        "当前未禁言"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when (admin.status) {
                    GroupAdminStatus.Admin -> {
                        Spacer(Modifier.height(Tokens.Space.M))
                        Text(
                            "禁言时长",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Tokens.Space.XS))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Tokens.Space.XS),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DurationField(days, { v -> days = v }, "天")
                            DurationField(hours, { v -> hours = v }, "时")
                            DurationField(minutes, { v -> minutes = v }, "分")
                        }
                        Spacer(Modifier.height(Tokens.Space.XS))
                        Text(
                            "不填按 0 算，最长 30 天",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(Modifier.height(Tokens.Space.M))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Tokens.Space.XS),
                        ) {
                            AdminAction(
                                text = if (muted) "改禁言" else "禁言",
                                enabled = !admin.busy && totalSeconds > 0,
                                modifier = Modifier.weight(1f),
                                onClick = { onMute(totalSeconds) },
                            )
                            AdminAction(
                                text = "解除禁言",
                                enabled = !admin.busy && muted,
                                modifier = Modifier.weight(1f),
                                onClick = onUnmute,
                            )
                        }

                        Spacer(Modifier.height(Tokens.Space.M))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(Tokens.Space.M))
                        AdminAction(
                            text = "移出群聊",
                            enabled = !admin.busy,
                            danger = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { confirmKick = true },
                        )
                    }

                    GroupAdminStatus.Checking -> Text(
                        "正在确认群管理权限…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    GroupAdminStatus.NotAdmin -> Text(
                        "机器人不是本群管理员，无法禁言或移出成员",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    is GroupAdminStatus.Unknown -> Text(
                        admin.status.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // 成员列表放在权限分支**之外**：这个接口只看白名单、不看角色，
                // 机器人不是管理员时照样可能拉得到，不该跟着一起藏起来。
                Spacer(Modifier.height(Tokens.Space.M))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(Tokens.Space.M))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { onOpenMembers() }
                        .padding(vertical = Tokens.Space.XS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "群成员列表",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "›",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )

    // 踢人不可撤销（被踢的人要群主重新邀请才能回来），必须二次确认。
    if (confirmKick) {
        AlertDialog(
            onDismissRequest = { confirmKick = false },
            title = { Text("移出群聊", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "把 $name 移出本群？对方需要群主重新邀请才能回来。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmKick = false
                    onKick()
                }) { Text("移出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmKick = false }) { Text("取消") } },
        )
    }
}

/**
 * 群成员列表。
 *
 * 平台这个接口**不回头像**，所以每行只能给首字方块；也**不返回禁言状态**，
 * 想知道谁被禁了得另外查 `restrict_chat_setting`，这里不做（避免一次弹窗打两三个接口）。
 */
@Composable
private fun GroupMembersDialog(
    state: GroupMembersUi,
    groupName: String,
    onLoadMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (groupName.isBlank()) "群成员" else "群成员 · $groupName",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                when {
                    // 一条都没拉到、又在报错：直接把原因摊开（11253 白名单这种事必须说明白）。
                    state.members.isEmpty() && state.error != null -> Text(
                        state.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    state.members.isEmpty() && state.loading -> Text(
                        "正在加载…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    state.members.isEmpty() -> Text(
                        "这个群还没有成员信息",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    else -> {
                        Text(
                            "共 ${state.members.size} 人" + if (state.nextCursor != null) "（还有更多）" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Tokens.Space.S))
                        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                            items(state.members, key = { it.openid }) { member ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = Tokens.Space.XS),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AvatarBox(name = member.name, url = null, size = 32.dp)
                                    Spacer(Modifier.width(Tokens.Space.S))
                                    Text(
                                        member.name.ifBlank { member.openid.take(8) },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    member.roleLabel?.let { label ->
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .background(
                                                    MaterialTheme.colorScheme.surfaceVariant,
                                                    MaterialTheme.shapes.small,
                                                )
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (state.nextCursor != null) {
                            Spacer(Modifier.height(Tokens.Space.S))
                            AdminAction(
                                text = if (state.loading) "加载中…" else "加载更多",
                                enabled = !state.loading,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onLoadMore,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** 天/时/分三段输入 → 总秒数。空 = 0，全空就是 0 秒（此时禁言按钮不可点）。 */
private fun muteSecondsOf(days: String, hours: String, minutes: String): Long =
    (days.toLongOrNull() ?: 0L) * 86400L +
        (hours.toLongOrNull() ?: 0L) * 3600L +
        (minutes.toLongOrNull() ?: 0L) * 60L

/** 一段数字输入 + 单位。三段并排，所以给固定窄宽度。 */
@Composable
private fun DurationField(value: String, onChange: (String) -> Unit, unit: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CompactField(
            value = value,
            onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(3)) },
            placeholder = "0",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(56.dp),
        )
        Spacer(Modifier.width(Tokens.Space.XS))
        Text(
            unit,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 成员资料里那行摘要：一眼看出「能不能管」和「管成什么样」。 */
private fun adminSummaryText(admin: GroupAdminUi): String {
    val muted = admin.mutedUntil?.let { it > System.currentTimeMillis() } ?: false
    return when (admin.status) {
        GroupAdminStatus.Admin ->
            if (muted) {
                "已禁言至 " + (admin.mutedUntil?.let { muteUntilText(it) } ?: "")
            } else {
                "禁言 / 解除禁言 / 移出群聊"
            }

        GroupAdminStatus.Checking -> "正在确认权限…"
        GroupAdminStatus.NotAdmin -> "机器人不是本群管理员"
        is GroupAdminStatus.Unknown -> admin.status.reason
    }
}

/**
 * 从媒体 URL 里抠文件名。
 *
 * 平台的文件消息正文经常只有一个「文件」两个字、`attachments[].filename` 也可能为空，
 * 但 URL 的 path 末段通常带着原始文件名，这是最后一道兜底。
 */
private fun fileNameFromUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val last = url.substringBefore('?').substringAfterLast('/')
    if (last.isBlank()) return null
    val decoded = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
    return decoded.takeIf { it.contains('.') && it.length > 3 }
}

/**
 * 把平台给的成员角色归一成 [owner] / [admin] / null。
 *
 * 不能只认小写 `owner`：平台字段可能大小写不一致，也不排除返回中文。
 * 归一放在一个函数里，界面上所有地方（气泡标签、成员列表）都走它。
 */
private fun roleKind(raw: String?): String? {
    val v = raw?.trim()?.lowercase() ?: return null
    return when {
        v.isEmpty() -> null
        v == "owner" || v == "群主" || v == "creator" || v.contains("owner") -> "owner"
        v == "admin" || v == "administrator" || v == "管理员" || v.contains("admin") -> "admin"
        else -> null
    }
}

/** 文件大小格式化，照 QQ 的写法：22.04 KB。 */
private fun fileSizeText(bytes: Long?): String {
    if (bytes == null || bytes <= 0) return "大小未知"
    val kb = bytes / 1024.0
    return when {
        kb < 1 -> "$bytes B"
        kb < 1024 -> String.format(java.util.Locale.US, "%.2f KB", kb)
        else -> String.format(java.util.Locale.US, "%.2f MB", kb / 1024)
    }
}

/**
 * 文件消息卡片：左上文件名、右下大小、右上占位图。
 * 下载中把「大小」换成进度百分比，完成后换成「已保存」，全程有反馈。
 */
@Composable
private fun FileCardBubble(
    fileName: String,
    fileSize: Long?,
    cardShape: androidx.compose.ui.graphics.Shape,
) {
    // 按扩展名给图标着色：音频红、视频蓝、其余灰。QQ 就是这么区分的。
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val accent = when (ext) {
        "mp3", "wav", "flac", "m4a", "aac" -> Color(0xFFFF4D4F)
        "mp4", "mov", "mkv", "avi" -> Color(0xFF3B82F6)
        "jpg", "jpeg", "png", "gif", "webp" -> Color(0xFF22C55E)
        "pdf" -> Color(0xFFEF4444)
        "zip", "rar", "7z" -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            // QQ 那种宽扁卡：236 宽、64 高（约 3.7:1）。
            // 文件消息外层气泡是透明的（不画那层），所以卡片**自己**要有底和描边，
            // 否则在一片背景色上只剩文字，看着像没边框。
            .width(236.dp)
            .height(64.dp)
            .background(MaterialTheme.colorScheme.surface, cardShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, cardShape)
            // 波纹在这层自己画：clip 和背景用同一个 shape，覆盖绝对贴合。
            .clip(cardShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = {},
            )
            .padding(start = Tokens.Space.M, end = Tokens.Space.S),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 168.dp)
                .padding(vertical = 10.dp),
        ) {
            Text(
                fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            // 大小固定在左下角（和 QQ 一致），不是紧贴文件名。
            Text(
                fileSizeText(fileSize),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // 右侧类型图标（白底圆角块 + 彩色图形），只是视觉，不可点。
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(
                    id = top.aryun.botclient.R.drawable.ic_file_generic,
                ),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(accent),
            )
        }
    }
}

/** 气泡外侧那个「双击重发」的小圆点。抽出来是因为左右两侧各要用一次。 */
@Composable
private fun ResendDot(onDoubleTap: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
            // 双击才重发：单击太容易在滑动时误触（之前误复读过别人的话）。
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(
                id = top.aryun.botclient.R.drawable.ic_resend,
            ),
            contentDescription = "复制重发",
            modifier = Modifier.size(12.dp),
        )
    }
}

/**
 * 一条消息的排查用快照。
 *
 * 为什么要有它：卡片长得不对、引用点了不跳，这类问题光看界面看不出来，
 * 必须拿到**用户环境里那条消息的原始字段**才能定位（项目规矩：修 bug 的验收标准是真实数据跑通）。
 */
private fun debugInfoOf(msg: ChatMessageUi, roleRaw: String? = null): String = buildString {
    appendLine("key: ${msg.key}")
    appendLine("direction: ${msg.direction}")
    appendLine("authorName: ${msg.authorName}")
    appendLine("authorId: ${msg.authorId}")
    appendLine("at: ${msg.at}")
    appendLine("mediaKind: ${msg.mediaKind}")
    appendLine("mediaUrl: ${msg.mediaUrl}")
    appendLine("platformMsgId: ${msg.platformMsgId}")
    appendLine("quoteRef: ${msg.quoteRef}")
    appendLine("quotedPreview: ${msg.quotedPreview}")
    appendLine("quotedRefIdx: ${msg.quotedRefIdx}")
    appendLine("recalled: ${msg.recalled}")
    appendLine("isBot: ${msg.isBot}")
    appendLine("memberRole: ${roleRaw ?: "(未取到)"}")
    appendLine("roleMapped: ${roleKind(roleRaw) ?: "(未匹配)"}")
    appendLine("authorJson: ${msg.authorJson ?: "(无)"}")
    appendLine("arkJson: ${msg.arkJson ?: "（无）"}")
    append("text: ${msg.text}")
}

/** 禁言到期时刻：当天只给时分，跨天补上日期——群里最关心的是「什么时候能说话」。 */
private fun muteUntilText(at: Long): String {
    val sameDay = android.text.format.DateUtils.isToday(at)
    val pattern = if (sameDay) "HH:mm" else "M月d日 HH:mm"
    return java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date(at))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatScreen(
    state: UiState,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onQuote: (ChatMessageUi) -> Unit,
    onClearQuote: () -> Unit,
    onMention: (String, String) -> Unit,
    onClearNotice: () -> Unit,
    onClearError: () -> Unit,
    onRecall: (ChatMessageUi) -> Unit,
    onDelete: (ChatMessageUi) -> Unit,
    onPickImages: (List<android.net.Uri>) -> Unit,
    onPickVideos: (List<android.net.Uri>) -> Unit,
    onPickFile: (android.net.Uri) -> Unit,
    onForward: (String, String) -> Unit,
    onLoadGroupAdmin: (String) -> Unit,
    onMuteMember: (String, String, String, Long) -> Unit,
    onUnmuteMember: (String, String, String) -> Unit,
    onKickMember: (String, String, String) -> Unit,
    onLoadGroupMembers: (String, Boolean) -> Unit,
    onResend: (ChatMessageUi) -> Unit,
    onMediaRatio: (ChatMessageUi, Float) -> Unit,
) {
    val motionOn = rememberMotionEnabled()
    val key = state.openChatKey ?: return
    val conv = state.conversations.firstOrNull { it.key == key }
    val messages = state.messages[key].orEmpty()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.isNotEmpty()) onPickImages(uris)
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.isNotEmpty()) onPickVideos(uris)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickFile(uri)
    }

    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val filteredMessages = remember(messages, query) {
        if (query.isBlank()) messages else messages.filter { it.text.contains(query, true) }
    }
    val listState = rememberLazyListState()
    val quoteScope = rememberCoroutineScope()
    // 引用跳转后的高亮目标。tick 每次自增，保证「同一条消息连点两次」也能重新触发动画。
    var highlightKey by remember { mutableStateOf<String?>(null) }
    var highlightTick by remember { mutableIntStateOf(0) }
    var membersOpen by remember(key) { mutableStateOf(false) }
    /**
     * 点引用条 → 滚到被引用那条。
     *
     * 靠 `quotedRefIdx` 去匹配某条消息自己的 `quoteRef`（两者都是平台给的 ref_idx）。
     * 匹配不上就是「那条不在本地」（平台不推历史、或早被清了），此时什么也不做——
     * 用户要的就是「定位不到就算了」，不该弹错误。
     * 注意列表是 reverseLayout + asReversed()，所以索引要翻过来算。
     */
    val quoteContext = androidx.compose.ui.platform.LocalContext.current
    val jumpToQuote: (ChatMessageUi) -> Unit = { target ->
        val refIdx = target.quotedRefIdx
        val pos = if (refIdx == null) {
            -1
        } else {
            // 先用 quoteRef 匹配；全量群里 ref_idx 常常就是事件 id，再拿 platformMsgId 兜一次
            filteredMessages.indexOfFirst { it.quoteRef == refIdx || it.platformMsgId == refIdx }
        }
        if (pos >= 0) {
            val reversedIndex = (filteredMessages.size - 1 - pos).coerceAtLeast(0)
            val targetKey = filteredMessages[pos].key
            quoteScope.launch {
                // 平滑滚到目标（不要用 scrollToItem：那是**瞬移**，视觉上就是「闪一下」）。
                // 长距离滚动必须让用户看见过程，才知道是从哪儿跳到哪儿。
                listState.animateScrollToItem(reversedIndex)
                // ⚠️ scrollToItem 返回时 layoutInfo **还没反映新位置**（要等下一次测量）。
                // 之前直接读 visibleItemsInfo，经常拿到 null → 居中那步被跳过 →
                // 目标只停在贴底位置，看起来就是「没回弹到原消息位置」。
                // 这里等两帧再读，拿到真实位置。
                withFrameNanos { }
                val info = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == reversedIndex }
                    ?: run {
                        withFrameNanos { }
                        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == reversedIndex }
                    }
                if (info != null) {
                    val viewport = listState.layoutInfo.viewportSize.height
                    val targetTop = (viewport - info.size) / 2
                    listState.animateScrollBy((info.offset - targetTop).toFloat())
                }
                // 滚到位之后再亮：滚的过程中亮，用户根本看不清亮的是哪条。
                highlightKey = targetKey
                highlightTick += 1
                // 动画总时长约 2s（260+1100+620）。播完就把 key 清掉：
                // 否则列表复用这个条目时会重建 LaunchedEffect，把「加深效果」再放一遍
                // （用户报「上滑触顶时之前点过的消息又亮了一下」）。
                delay(2000)
                if (highlightKey == targetKey) highlightKey = null
            }
        } else {
            // 找不到目标时不能静默 —— 用户分不清是「没跳」还是「跳错了」。
            android.widget.Toast
                .makeText(
                    quoteContext,
                    "定位不到这条原消息（不在本地记录里）",
                    android.widget.Toast.LENGTH_SHORT,
                )
                .show()
        }
    }
    var profileTarget by remember { mutableStateOf<ChatMessageUi?>(null) }
    var recordView by remember { mutableStateOf<ChatRecord?>(null) }
    var imageView by remember { mutableStateOf<String?>(null) }
    var videoView by remember { mutableStateOf<String?>(null) }
    var forwardText by remember { mutableStateOf<String?>(null) }
    var selectedText by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = recordView != null) { recordView = null }
    BackHandler(enabled = imageView != null) { imageView = null }
    BackHandler(enabled = videoView != null) { videoView = null }
    BackHandler(enabled = forwardText != null) { forwardText = null }
    BackHandler(enabled = selectedText != null) { selectedText = null }

    // 进群时确认机器人是不是群管理员（决定「群管理」区显示还是显示一行说明），
    // 顺带拉一次禁言名单，弹窗里才能标出「当前禁言至几点」。
    LaunchedEffect(key) { onLoadGroupAdmin(key) }

    // 进会话：直接瞬时定位到底（animate 会让首屏从顶上滚下来，看起来"不流畅"）。
    // 之后来新消息 / 自己发出去：再平滑滚到底。
    var initialScrolled by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, filteredMessages.size) {
        if (filteredMessages.isEmpty()) return@LaunchedEffect
        if (!initialScrolled) {
            listState.scrollToItem(0)
            initialScrolled = true
        } else {
            listState.animateScrollToItem(0)
        }
    }

    // 记录查看器里按昵称找头像：平台不给记录内成员的头像，只能用本会话已知映射。
    val avatarByName = remember(messages, state.contactQqs, state.memberAvatars) {
        messages.filter { it.direction == "in" && it.authorName.isNotBlank() }
            .associate { m ->
                m.authorName to (
                    state.memberAvatars[m.authorId]
                        ?: AvatarUrls.user(state.contactQqs[m.authorId].orEmpty())
                    )
            }
            .filterValues { it != null }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("返回", style = MaterialTheme.typography.bodySmall) }
            if (conv?.kind == TargetKind.Group) {
                AvatarBox(
                    name = conv.displayName,
                    url = state.memberAvatars[conv.targetId]
                        ?: AvatarUrls.group(state.groupNumbers[key].orEmpty()),
                    size = 28.dp,
                )
                Spacer(Modifier.width(Tokens.Space.S))
            }
            Text(
                conv?.displayName ?: "会话",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                searching = !searching
                if (!searching) query = ""
            }) { Text(if (searching) "取消" else "搜索", style = MaterialTheme.typography.bodySmall) }
        }
        if (searching) {
            CompactField(
                value = query,
                onValueChange = { query = it },
                placeholder = "在聊天记录里搜索",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.Space.M, vertical = Tokens.Space.XS),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // 关掉 overscroll 的拉伸/辉光：滑到顶时那块深色标记是系统默认效果，
        // 在聊天页里看起来像渲染错误（用户报「莫名出现深色回弹标记」）。
        @Suppress("DEPRECATION")
        CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            // reverseLayout：列表从底部往上排，键盘弹起、窗口变矮时最新一条自然贴着输入框。
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = Tokens.Space.M, vertical = Tokens.Space.M),
        ) {
            items(filteredMessages.asReversed(), key = { it.key }) { msg ->
                Box(modifier = Modifier.animateItem()) {
                MessageRow(
                    msg = msg,
                    selectedForQuote = state.pendingQuote?.key == msg.key,
                    avatarUrl = state.memberAvatars[msg.authorId]
                        ?: AvatarUrls.user(state.contactQqs[msg.authorId].orEmpty()),
                    onQuote = onQuote,
                    onMention = onMention,
                    onRecall = onRecall,
                    onDelete = onDelete,
                    // 点开头像顺手重查一次群管理权限：权限是在 QQ 里改的，
                    // 缓存住就得重启 App 才生效，用户不接受。
                    onOpenProfile = {
                        profileTarget = it
                        onLoadGroupAdmin(key)
                    },
                    onOpenRecord = { recordView = it },
                    onOpenImage = { imageView = it },
                    onOpenVideo = { videoView = it },
                    onForward = { text -> forwardText = text },
                    onSelect = { selectedText = it },
                    onJumpToQuote = jumpToQuote,
                    onResend = onResend,
                    onMediaRatio = onMediaRatio,
                    // 角色来源按可靠性排序：
                    // ① 消息事件 author 里自带的 member_role（朋友实测有，最准、零额外请求）
                    // ② bot_state（只对机器人自己有效）
                    // ③ 群成员列表（要白名单，且要等拉取）
                    roleRaw = msg.memberRoleRaw ?: state.memberRoles[msg.authorId],
                    roleTag = roleKind(
                        msg.memberRoleRaw
                            ?: if (
                                msg.isBot && state.botAdmin[state.openChatKey] == GroupAdminStatus.Admin
                            ) {
                                "admin"
                            } else {
                                state.memberRoles[msg.authorId]
                            },
                    ),
                    highlightSignal = if (highlightKey == msg.key) highlightTick else 0,
                )
                }
            }
        }
        }

        var lastQuote by remember { mutableStateOf<ChatMessageUi?>(null) }
        LaunchedEffect(state.pendingQuote) {
            if (state.pendingQuote != null) lastQuote = state.pendingQuote
        }
        AnimatedVisibility(
            visible = state.pendingQuote != null,
            enter = fadeIn(tween(Motion.State.motionMs(motionOn))) + expandVertically(tween(Motion.State.motionMs(motionOn), easing = Motion.SilkEasing)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160, easing = Motion.SilkEasing)),
        ) {
            val quoted = state.pendingQuote ?: lastQuote ?: return@AnimatedVisibility
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.Space.M, vertical = 2.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                    .padding(horizontal = Tokens.Space.S, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    // 被引用的本身如果是一条回复，这里也照实显示它的正文（引用主体就是那条回复本身）。
                    "引用：${quoted.authorName} · ${quoted.text.take(20).ifBlank { "[非文本消息]" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onClearQuote) { Text("取消", style = MaterialTheme.typography.labelSmall) }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.XS),
        ) {
            // loading 延迟 120ms 再显示：发得快的消息根本看不到「发送中…」这个闪。
            // 按钮禁用仍然立刻生效（防重复提交是另一件事）。
            var showSending by remember { mutableStateOf(false) }
            LaunchedEffect(state.sending) {
                if (state.sending) {
                    delay(120)
                    if (state.sending) showSending = true
                } else {
                    showSending = false
                }
            }
            var field by remember {
                mutableStateOf(TextFieldValue(state.draft, TextRange(state.draft.length)))
            }
            LaunchedEffect(state.draft) {
                if (field.text != state.draft) {
                    field = TextFieldValue(state.draft, TextRange(state.draft.length))
                }
            }

            // 回车：短按发送，按住不放约 0.4 秒换行。
            // Android 上键盘的 Enter 是以 KeyEvent 进来的，所以能拦；拦下来就得自己插换行，
            // 否则长按期间一个字都换不了。
            var enterDownAt by remember { mutableStateOf(0L) }
            var enterLongHeld by remember { mutableStateOf(false) }
            val enterScope = rememberCoroutineScope()

            Row(verticalAlignment = Alignment.CenterVertically) {
                CompactField(
                    field = field,
                    onValueChange = { v ->
                        field = v
                        onDraftChange(v.text)
                    },
                    placeholder = "发消息…",
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .onPreviewKeyEvent { event ->
                            if (event.key != Key.Enter) return@onPreviewKeyEvent false
                            when (event.type) {
                                KeyEventType.KeyDown -> {
                                    if (enterDownAt == 0L) {
                                        enterDownAt = System.currentTimeMillis()
                                        enterLongHeld = false
                                        enterScope.launch {
                                            delay(400)
                                            // 还按着 → 判成长按，插入换行
                                            if (enterDownAt != 0L) {
                                                enterLongHeld = true
                                                val next = field.text + "\n"
                                                field = TextFieldValue(next, TextRange(next.length))
                                                onDraftChange(next)
                                            }
                                        }
                                    }
                                    true
                                }

                                KeyEventType.KeyUp -> {
                                    val wasLong = enterLongHeld
                                    val held = System.currentTimeMillis() - enterDownAt
                                    enterDownAt = 0L
                                    enterLongHeld = false
                                    // 长按那次已经换过行了，抬手不该再发出去。
                                    if (!wasLong && held < 400 && !state.sending && state.draft.isNotBlank()) {
                                        onSend()
                                    }
                                    true
                                }

                                else -> false
                            }
                        },
                )
                Spacer(Modifier.width(Tokens.Space.S))
                val canSend = !state.sending && state.draft.isNotBlank()
                MiuixButton(
                    onClick = onSend,
                    enabled = canSend,
                ) {
                    Text(if (showSending) "发送中" else "发送")
                }
            }

            // 工具条：均分排布、灰字，和聊天页同底色（QQ 那样整体融合，没有分界线）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                listOf(
                    "图片" to { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    "视频" to { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    "文件" to { filePicker.launch(arrayOf("*/*")) },
                ).forEach { (label, action) ->
                    Box(
                        // 视觉上还是小字，但热区撑到 44dp（Material 建议 48，这里已尽量靠近）。
                        modifier = Modifier
                            .height(44.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(enabled = !state.sending, onClick = action)
                            .padding(horizontal = Tokens.Space.M),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (showSending) {
                Text(
                    "发送中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Tokens.Space.S),
                )
            }
        }

        profileTarget?.let { target ->
            val fromTarget = messages.filter { it.authorId == target.authorId && it.direction == "in" }
            // 群管理区只对「群里的别人」出现：私聊没有这些接口，自己和自己机器人也没有可操作性。
            val adminUi = if (
                conv != null &&
                conv.kind == TargetKind.Group &&
                target.direction == "in" &&
                !target.isBot &&
                target.authorId.isNotBlank() &&
                target.authorId != "self"
            ) {
                GroupAdminUi(
                    status = state.botAdmin[conv.key] ?: GroupAdminStatus.Checking,
                    mutedUntil = state.mutedMembers["${conv.key}|${target.authorId}"],
                    busy = state.memberActionBusy,
                )
            } else {
                null
            }
            MemberProfileDialog(
                target = target,
                messageCount = fromTarget.size,
                lastAt = fromTarget.lastOrNull()?.at,
                // 平台消息事件里的 avatar 优先；之前手填过的 QQ 号只当老数据兼容。
                avatarUrl = state.memberAvatars[target.authorId]
                    ?: AvatarUrls.user(state.contactQqs[target.authorId].orEmpty()),
                admin = adminUi,
                onDismiss = { profileTarget = null },
                onMute = { seconds -> onMuteMember(key, target.authorId, target.authorName, seconds) },
                onUnmute = { onUnmuteMember(key, target.authorId, target.authorName) },
                onKick = {
                    onKickMember(key, target.authorId, target.authorName)
                    profileTarget = null
                },
                onOpenMembers = {
                    profileTarget = null
                    membersOpen = true
                    onLoadGroupMembers(key, false)
                },
            )
        }

        if (membersOpen) {
            GroupMembersDialog(
                state = state.groupMembers[key] ?: GroupMembersUi(),
                groupName = conv?.displayName.orEmpty(),
                onLoadMore = { onLoadGroupMembers(key, true) },
                onDismiss = { membersOpen = false },
            )
        }

        recordView?.let { record ->
            ChatRecordViewer(
                record = record,
                onClose = { recordView = null },
                onOpenImage = { imageView = it },
                avatarFor = { name -> avatarByName[name] },
            )
        }

        imageView?.let { url ->
            ImageViewer(url = url, onClose = { imageView = null })
        }

        videoView?.let { url ->
            VideoPlayerDialog(url = url, onClose = { videoView = null })
        }

        selectedText?.let { text ->
            TextSelectDialog(text = text, onClose = { selectedText = null })
        }

        forwardText?.let { text ->
            ForwardDialog(
                conversations = state.conversations.filterNot { it.key == key },
                onDismiss = { forwardText = null },
                onPick = { target ->
                    onForward(text, target.key)
                    forwardText = null
                },
            )
        }
    }
}

/**
 * 一条消息：
 *  - 左滑超过 56dp → 设为引用目标
 *  - 长按头像 → 单人资料；单击头像 → 资料
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    msg: ChatMessageUi,
    selectedForQuote: Boolean,
    onQuote: (ChatMessageUi) -> Unit,
    onMention: (String, String) -> Unit,
    onRecall: (ChatMessageUi) -> Unit,
    onDelete: (ChatMessageUi) -> Unit,
    onOpenProfile: (ChatMessageUi) -> Unit,
    onOpenRecord: (ChatRecord) -> Unit,
    avatarUrl: String?,
    onOpenImage: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onForward: (String) -> Unit,
    onSelect: (String) -> Unit,
    onJumpToQuote: (ChatMessageUi) -> Unit = {},
    /** 复制重发。只有「能重发」的消息才显示那个小按钮。 */
    onResend: (ChatMessageUi) -> Unit = {},
    /** 图片解码出真实比例后回写（下次进会话直接按正确比例渲染）。 */
    onMediaRatio: (ChatMessageUi, Float) -> Unit = { _, _ -> },

    /** 这个发言人在群里的角色（已归一：`admin` / `owner`），用来在昵称后挂标签。 */
    roleTag: String? = null,
    /** 同一角色的**原始值**，只喂给调试信息，方便排查「为什么没匹配上」。 */
    roleRaw: String? = null,
    /** 大于 0 时触发一次高亮（引用跳转定位提示）；0 = 不亮。 */
    highlightSignal: Int = 0,
) {
    // 本地系统提示（禁言/解禁/移出群的操作留痕）：居中一行灰字，不带头像、不可左滑引用。
    // 平台不推这类事件，所以是 direction == "sys" 的本地记录。
    if (msg.direction == "sys") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Tokens.Space.S),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                msg.text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        MaterialTheme.shapes.small,
                    )
                    .padding(horizontal = Tokens.Space.M, vertical = Tokens.Space.XS),
            )
        }
        return
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    // 引用跳转后的定位提示：整条消息刷一层浅灰，节奏比点击涟漪慢——
    // 快闪只能看到「闪了一下」，看不出落在了哪条上。
    val highlight = remember { Animatable(0f) }
    LaunchedEffect(highlightSignal) {
        if (highlightSignal <= 0) return@LaunchedEffect
        highlight.snapTo(0f)
        highlight.animateTo(1f, tween(260))
        delay(1100)                       // 停住，让眼睛跟得上
        highlight.animateTo(0f, tween(620)) // 退得比进慢一点，收得自然
    }
    val outgoing = msg.direction == "out" || msg.direction == "srv"
    var dragged by remember { mutableStateOf(0f) }
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    // 只有收到的消息才当「聊天记录」渲染：自己发出去的是纯文本，QQ 那边也是原文。
    val record = remember(msg.text, outgoing) {
        if (outgoing) null else ChatRecordParser.parse(msg.text)
    }
    // 卡片也提前解析：气泡的点击分发要用到它（点卡片打开链接）。
    val arkCard = remember(msg.arkJson) { parseArkCard(msg.arkJson) }
    /**
     * 左滑引用对**所有真实消息**开放：文字、图片、视频、语音、文件、卡片、聊天记录都行。
     *
     * 用户明确要求「理想情况所有消息都可以回弹」。平台那边引用只认
     * `message_reference.message_id`，跟消息类型无关，所以没有任何技术理由按类型挡。
     * 排除的只有两种：本地系统提示（`sys`，它根本不是平台上的一条消息、没有引用凭证），
     * 以及已撤回的（平台上已经没这条了，引用必然失败）。
     */
    // 左滑引用对**所有真实消息**开放，自己发的也能引用。
    // （曾经因为"引用自己的话没意义"擅自加过 direction == "in"，被用户直接否掉：
    //  他要什么就是什么，别用我的合理性判断去削减功能。）
    val canQuote = msg.direction != "sys" &&
        !msg.recalled &&
        (msg.quoteRef != null || msg.platformMsgId != null)
    // 可重发：文本或媒体都行；卡片不行（发消息接口没有 ark 字段），系统提示也不行。
    val canResend = msg.direction != "sys" &&
        !msg.recalled &&
        msg.arkJson == null &&
        (msg.text.isNotBlank() || msg.mediaUrl != null)
    // 优先用库里存的真实比例；没有就先用 0（未知）走占位，解码完回写。
    // 以前初值写死 4:3，重进会话时竖图会先按 4:3 裁一刀再纠正——就是「重进后图片被遮挡」。
    var imageRatio by remember(msg.key, msg.mediaRatio) {
        mutableStateOf(msg.mediaRatio ?: 0f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Tokens.Space.XS)
            .background(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.085f * highlight.value),
                shape = RoundedCornerShape(10.dp),
            )
            .pointerInput(msg.key, canQuote) {
                if (!canQuote) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = {
                        // canQuote 里已经判过「有 quoteRef 或 platformMsgId」——
                        // 全量群常常没有 msg_idx，用事件 id 兜底，只认 quoteRef 会导致全量群引不了。
                        if (dragged < -threshold) onQuote(msg)
                        dragged = 0f
                    },
                    onDragCancel = { dragged = 0f },
                ) { _, delta -> dragged += delta }
            },
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!outgoing) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .combinedClickable(
                        onClick = { onOpenProfile(msg) },
                        onLongClick = { onMention(msg.authorId, msg.authorName) },
                    ),
            ) {
                AvatarBox(name = msg.authorName, url = avatarUrl, size = 28.dp)
            }
            Spacer(Modifier.width(Tokens.Space.S))
        }

        var menuOpen by remember { mutableStateOf(false) }
        // 「查看原始数据」弹窗：标题 to 内容。既能看（可选中）又能复制。
        var viewer by remember { mutableStateOf<Pair<String, String>?>(null) }
        val clipboard = LocalClipboardManager.current
        // 按压缩放（Telegram 那种「按了一下」的手感），松手用弹簧弹回。
        val press = rememberPressScale()

        // 15-IM：自己 = 实心主色 + 白字；对方 = 白底 + 1px 发丝边。
        // 气泡贴头像那一侧的上角收到 5dp，是「谁在说」的方向暗示，不能四角同圆角。
        val bubbleShape = if (outgoing) BubbleShapes.Outgoing else BubbleShapes.Incoming
        // 图片/视频本身就是一整块内容，外面再套一层气泡会多一圈底色和内边距（用户不要）。
        // 带引用的媒体仍然要气泡：引用条得有底才能看清。
        val mediaOnly = (
            msg.mediaKind == "image" ||
                msg.mediaKind == "video" ||
                msg.mediaKind == "file"
            ) && msg.quotedPreview == null
        val bubbleColor = when {
            mediaOnly -> Color.Transparent
            outgoing -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surface
        }
        val bodyTextColor = if (outgoing) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        }
        val timeColor = if (outgoing) {
            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

        Box {
            // 气泡外只放一层"头部"（昵称 / Bot / 时间）。气泡内只留消息本体——
            // 用户明确要求「消息卡片里只包含消息本体，其他元素放外面」。
            Column(
                horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!outgoing) {
                    Text(
                        msg.authorName.ifBlank { "成员" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // Bot 与 群主/管理员 可以同时成立（机器人也能被设成群管理员），
                    // 两个标签**都列出来**，顺序固定：身份在前、角色在后。
                    // 顺序照 QQ：身份在前、Bot 在后（群主 > 管理员 > Bot）
                    val badges = buildList {
                        when (roleTag) {
                            "owner" -> add("群主")
                            "admin" -> add("管理员")
                        }
                        if (msg.isBot) add("Bot")
                    }
                    badges.forEach { badge ->
                        Spacer(Modifier.width(Tokens.Space.XS))
                        if (badge == "Bot") {
                            // 机器人标识照 QQ 官方：蓝色线性小机器人图标，不带文字。
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(
                                    id = top.aryun.botclient.R.drawable.ic_bot_official,
                                ),
                                contentDescription = "机器人",
                                modifier = Modifier.size(15.dp),
                            )
                        } else {
                            // 身份标签照 QQ 配色：群主金黄、管理员绿。
                            val badgeBg = if (badge == "群主") {
                                Color(0xFFFFA726)
                            } else {
                                Color(0xFF00B96B)
                            }
                            Box(
                                modifier = Modifier
                                    .background(badgeBg, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(Tokens.Space.S))
                }
                Text(
                    AppViewModel.timeFullText(msg.at),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(3.dp))

            // 图标和气泡放在**同一行**里：这样它的位置只由气泡决定（间距固定、垂直居中对齐气泡），
            // 不再受上方「昵称/时间」那行宽度的影响——之前短句时图标不跟着气泡走就是这个原因。
            Row(verticalAlignment = Alignment.CenterVertically) {
            if (outgoing && canResend) {
                ResendDot(onDoubleTap = { onResend(msg) }, modifier = Modifier.padding(end = 8.dp))
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .pressedScale(press)
                    .background(color = bubbleColor, shape = bubbleShape)
                    .then(
                        if (outgoing || mediaOnly) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, bubbleShape)
                        },
                    )
                    // clip 必须在水波纹之前，否则长按/点击的浮层是矩形。
                    // 一律用气泡 shape（左上 5dp、其余 16dp）：文件卡片也用同一个，
                    // 这样波纹和卡片严丝合缝，也不会跟别的消息长得不一样。
                    .clip(bubbleShape)
                    .combinedClickable(
                        interactionSource = press.interaction,
                        // 文件卡片的波纹由卡片**自己**画（同层 clip 才能严丝合缝）；
                        // 气泡层再画一层就会和卡片圆角/内边距对不上。
                        indication = if (msg.mediaKind == "file" && mediaOnly) {
                            null
                        } else {
                            LocalIndication.current
                        },
                        // 点气泡：卡片 / 聊天记录 / 图片 / 视频 统一在这里分发。
                        // **子元素一律不带 clickable** —— 那会吃掉父级的水平拖拽，
                        // 表现就是「有的卡片能左滑引用、有的不能」（用户实测反馈）。
                        onClick = {
                            when {
                                arkCard != null && arkCard.url.isNotBlank() -> openUrl(context, arkCard.url)
                                record != null -> onOpenRecord(record)
                                msg.mediaKind == "image" && msg.mediaUrl != null -> onOpenImage(msg.mediaUrl)
                                msg.mediaKind == "video" && msg.mediaUrl != null -> onOpenVideo(msg.mediaUrl)
                            }
                        },
                        onLongClick = { menuOpen = true },
                    ),
            ) {
            Column(
                modifier = Modifier.padding(
                    start = if (mediaOnly) 0.dp else Tokens.Space.M,
                    end = if (mediaOnly) 0.dp else Tokens.Space.M,
                    top = if (mediaOnly) 0.dp else Tokens.Space.S,
                    bottom = if (mediaOnly) 0.dp else Tokens.Space.S,
                ),
            ) {
                if (msg.recalled) {
                    Text(
                        "已撤回",
                        style = MaterialTheme.typography.labelSmall,
                        // 自己发的消息是主色实心底，红色调亮一点才看得清；
                        // 对方的是白底，直接用 error 色。
                        color = if (outgoing) {
                            Color(0xFFFF8A8A)
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
                if (selectedForQuote) {
                    Text(
                        "已选为引用",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(2.dp))

                // 引用态：先把「被引用的那条」画成一条浅色小条，再画本条正文（跟 QQ 一致）。
                msg.quotedPreview?.let { preview ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 水波纹要画在底色之上，否则会被背景盖住
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                // 引用体的底色比正文深一档，否则「引用的部分」和「我说的话」糊在一起
                                if (outgoing) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            )
                            // 点引用条 → 滚到被引用那条。**不按「有没有 ref_idx」禁用**：
                            // 图片/聊天记录/卡片的引用经常拿不到 ref_idx，禁用了就完全没反应，
                            // 用户会以为坏了。点下去找不到目标时静默即可。
                            .clickable { onJumpToQuote(msg) }
                            .padding(horizontal = Tokens.Space.S, vertical = 5.dp),
                    ) {
                        val cut = preview.indexOf('：')
                        val who = if (cut > 0) preview.substring(0, cut) else ""
                        val body = if (cut > 0) preview.substring(cut + 1) else preview
                        if (who.isNotBlank()) {
                            Text(
                                who,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (outgoing) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            body.ifBlank { "[非文本消息]" },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (outgoing) {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(Tokens.Space.XS))
                }

                val kind = msg.mediaKind
                val url = msg.mediaUrl
                when {
                    arkCard != null -> ArkCardBubble(arkCard)

                    record != null -> ChatRecordBubble(record = record)

                    // 图片/视频**不要**自己的 clickable：那会吃掉父级的水平拖拽，
                    // 导致「图片/视频气泡左滑引不了」。点击交给气泡统一处理。
                    kind == "image" && url != null -> {
                        val known = imageRatio > 0f
                        val ratio = if (known) imageRatio.coerceIn(0.5f, 2.5f) else 1.4f
                        // 表情包几乎都是方的，按小尺寸显示（120dp）；普通照片仍按 200dp。
                        // 之前不分，表情包被拉得跟照片一样大，很怪。
                        val imgWidth = if (known && ratio in 0.85f..1.18f) 120.dp else 200.dp
                        RemoteImage(
                            url = url,
                            modifier = Modifier
                                .width(imgWidth)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(10.dp)),
                            // 比例已知才 Crop（正好填满）；未知先用 Fit，宁可留白也不裁掉画面。
                            contentScale = if (known) ContentScale.Crop else ContentScale.Fit,
                            onAspect = {
                                imageRatio = it
                                onMediaRatio(msg, it)
                            },
                        )
                    }

                    kind == "video" -> VideoThumb(
                        url = url,
                        modifier = Modifier
                            .size(200.dp, 120.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )

                    kind == "voice" -> VoiceBubble(url = url)
                    kind == "file" -> FileCardBubble(
                        // 三级兜底：平台给的 filename → URL 末段 → 正文 → 只能写「文件」
                        fileName = msg.fileName
                            ?.takeIf { it.isNotBlank() }
                            ?: fileNameFromUrl(msg.mediaUrl)
                            ?: msg.text.removePrefix("[文件]").trim()
                                .takeIf { it.isNotBlank() && it != "文件" }
                            ?: fileNameFromUrl(msg.text)
                            ?: "文件",
                        fileSize = msg.fileSize,
                        cardShape = bubbleShape,
                    )

                    else -> Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = bodyTextColor)
                }
            }

            }
            if (!outgoing && canResend) {
                ResendDot(onDoubleTap = { onResend(msg) }, modifier = Modifier.padding(start = 8.dp))
            }
            }
            }

            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 8.dp,
                // 不抢焦点：抢焦点会强制收起键盘，关掉后焦点回输入框又把键盘拉起来，
                // 一长按一松手键盘闪两下（用户报的「流程很乱」）。
                properties = PopupProperties(focusable = false),
            ) {
                DropdownMenuItem(
                    text = { Text("复制", style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        clipboard.setText(AnnotatedString(msg.text))
                        menuOpen = false
                    },
                )
                DropdownMenuItem(
                    text = { Text("转发", style = MaterialTheme.typography.bodyMedium) },
                    onClick = { menuOpen = false; onForward(msg.text) },
                )
                DropdownMenuItem(
                    text = { Text("引用", style = MaterialTheme.typography.bodyMedium) },
                    onClick = { menuOpen = false; onQuote(msg) },
                )
                DropdownMenuItem(
                    text = { Text("删除", style = MaterialTheme.typography.bodyMedium) },
                    onClick = { menuOpen = false; onDelete(msg) },
                )
                // 「选中」是复制文字用的：图片/视频没有可选文字，直接不给这一项。
                val mediaOnlyMenu = (msg.mediaKind == "image" || msg.mediaKind == "video")
                if (!mediaOnlyMenu) {
                    DropdownMenuItem(
                        text = { Text("选中", style = MaterialTheme.typography.bodyMedium) },
                        onClick = { menuOpen = false; onSelect(msg.text) },
                    )
                }
                // 采集入口：把卡片、媒体、引用等原始字段整份复制出去，
                // 这样排查「卡片长得不对 / 引用跳不过去」时能拿到用户环境的真数据，而不是靠猜。
                DropdownMenuItem(
                    text = { Text("查看调试信息", style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        menuOpen = false
                        viewer = "调试信息" to debugInfoOf(msg, roleRaw)
                    },
                )
                // 自己发的消息额外给「撤回」——这条不属于菜单风格问题，是功能，不能丢。
                if (outgoing && !msg.recalled) {
                    DropdownMenuItem(
                        text = { Text("撤回", style = MaterialTheme.typography.bodyMedium) },
                        onClick = { menuOpen = false; onRecall(msg) },
                    )
                }
            }

            // ⚠️ 这个弹窗必须在 DropdownMenu **外面**：放里面的话菜单一关（expanded=false）
            // 整个 menu 内容就不再组合，弹窗会跟着不显示，点「查看」像没反应一样。
            viewer?.let { (vTitle, vBody) ->
                AlertDialog(
                    onDismissRequest = { viewer = null },
                    title = { Text(vTitle, style = MaterialTheme.typography.titleMedium) },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SelectionContainer {
                                Text(
                                    vBody,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(vBody))
                            android.widget.Toast
                                .makeText(context, "已复制", android.widget.Toast.LENGTH_SHORT)
                                .show()
                            viewer = null
                        }) { Text("复制") }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewer = null }) { Text("关闭") }
                    },
                )
            }
        }
    }
}

/**
 * 合并转发进来的聊天记录：QQ 那种缩略卡片。
 *
 * 只显示前 3 条做预览，点一下打开全屏查看器看全部。
 */
@Composable
private fun ChatRecordBubble(record: ChatRecord) {
    Column(
        modifier = Modifier
            .width(230.dp)
            .padding(horizontal = Tokens.Space.XS, vertical = Tokens.Space.XS),
    ) {
        Text(
            record.title.removeSurrounding("[", "]"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(Tokens.Space.XS))

        record.entries.take(3).forEach { entry ->
            Row {
                Text(
                    entry.sender.ifBlank { "成员" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    "：",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    entry.summary(),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(2.dp))
        }
        if (record.entries.size > 3) {
            Text(
                "…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(vertical = Tokens.Space.S),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "查看全部 ${record.entries.size} 条消息",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text("›", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** 全屏查看一份聊天记录：气泡样式逐条列出，编号方便对照。 */
@Composable
private fun ChatRecordViewer(
    record: ChatRecord,
    onClose: () -> Unit,
    onOpenImage: (String) -> Unit,
    avatarFor: (String) -> String?,
) {
    val clipboard = LocalClipboardManager.current
    val rawContext = androidx.compose.ui.platform.LocalContext.current
    // 查看原文：和「查看调试信息」同一套交互（弹窗 + 选择 + 复制），不再直接抢剪贴板。
    var showRaw by remember { mutableStateOf(false) }
    if (showRaw) {
        AlertDialog(
            onDismissRequest = { showRaw = false },
            title = { Text("记录原文", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            record.raw,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(record.raw))
                    android.widget.Toast
                        .makeText(
                            rawContext,
                            "已复制",
                            android.widget.Toast.LENGTH_SHORT,
                        )
                        .show()
                    showRaw = false
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { showRaw = false }) { Text("关闭") }
            },
        )
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogEnter {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.S),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onClose) {
                        Text("返回", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        record.title.removeSurrounding("[", "]"),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${record.entries.size} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { showRaw = true }) {
                        Text("查看原文", style = MaterialTheme.typography.labelSmall)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Tokens.Space.L,
                        end = Tokens.Space.L,
                        top = Tokens.Space.L,
                        bottom = Tokens.Space.L + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Tokens.Space.M),
                ) {
                    itemsIndexed(record.entries) { index, entry ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AvatarBox(name = entry.sender, url = avatarFor(entry.sender), size = 28.dp)
                                Spacer(Modifier.width(Tokens.Space.S))
                                Text(
                                    entry.sender.ifBlank { "成员" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "#${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(horizontal = Tokens.Space.M, vertical = Tokens.Space.S),
                            ) {
                                // 这条本身是引用消息：先画被引用那块（浅色小条），再画正文。
                                entry.quoted?.takeIf { it.isNotBlank() }?.let { quoted ->
                                    Text(
                                        quoted,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                                            .padding(horizontal = Tokens.Space.S, vertical = 4.dp),
                                    )
                                    Spacer(Modifier.height(Tokens.Space.XS))
                                }
                                // 记录里的卡片消息：按卡片结构画，不要显示「[卡片消息] 图文H5 / title:…」
                                entry.card?.let { card ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(horizontal = Tokens.Space.S, vertical = Tokens.Space.S),
                                    ) {
                                        Text(
                                            card.title.ifBlank { "卡片消息" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (card.desc.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                card.desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (card.source.isNotBlank()) {
                                            Spacer(Modifier.height(Tokens.Space.S))
                                            Text(
                                                card.source,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (entry.content.isNotBlank() && entry.card == null) {
                                    SelectionContainer {
                                        Text(
                                            entry.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                                entry.attachments.forEach { attachment ->
                                    if (entry.content.isNotBlank()) Spacer(Modifier.height(Tokens.Space.XS))
                                    if (attachment.isImage) {
                                        // 竖图不再强制 1:1 占满一行：宽度压到约半栏，高度按原始比例走。
                                        var imgRatio by remember(attachment.url) { mutableStateOf(1f) }
                                        RemoteImage(
                                            url = attachment.url,
                                            modifier = Modifier
                                                .width(150.dp)
                                                .aspectRatio(imgRatio.coerceIn(0.4f, 1.6f))
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onOpenImage(attachment.url) },
                                            contentScale = ContentScale.Crop,
                                            onAspect = { imgRatio = it },
                                        )
                                    } else {
                                        Text(
                                            "[文件] ${attachment.fileName.ifBlank { "附件" }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
        }

@Composable
private fun SettingsScreen(
    current: SendMode,
    onPick: (SendMode) -> Unit,
    onDismiss: () -> Unit,
) {

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text(
                    "被动回复会显示成「回复」并 @ 对方，所以默认先发普通消息。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Tokens.Space.XS))
                Text(
                    "当前版本 ${top.aryun.botclient.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Tokens.Space.M))
                SendMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(mode) }
                            .padding(vertical = Tokens.Space.XS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = { onPick(mode) })
                        Column(modifier = Modifier.padding(start = Tokens.Space.XS)) {
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun statusColor(state: GatewayState) = when (state) {
    is GatewayState.Online -> MaterialTheme.colorScheme.primaryContainer
    is GatewayState.Failed, is GatewayState.Degraded -> MaterialTheme.colorScheme.errorContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}

@Composable
private fun statusTextColor(state: GatewayState) = when (state) {
    is GatewayState.Online -> MaterialTheme.colorScheme.primary
    is GatewayState.Failed, is GatewayState.Degraded -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun describeConnection(state: GatewayState): String = when (state) {
    GatewayState.Idle -> "已断开"
    GatewayState.Connecting -> "正在连接…"
    is GatewayState.Online -> if (state.resumed) "在线 · 已恢复" else "在线"
    is GatewayState.Retrying -> "第 ${state.attempt} 次重连中"
    is GatewayState.Degraded -> "已降级"
    is GatewayState.Failed -> "连接失败"
}
