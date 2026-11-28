package top.aryun.botclient.ui

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext

/**
 * 动效基调（对标 Telegram 的「丝滑」）：
 *
 * - **快**：按压反馈 120ms，状态变化 200~260ms，页面切换 300ms 左右。慢一点就不丝滑，是拖沓。
 * - **减速曲线**：进用 [SilkEasing]（0.16, 1, 0.3, 1 一类的强减速），出比进更快——这比时长更影响手感。
 * - **空间连贯**：进聊天从右侧推入、返回反向退出，用户脑子里有「层级」而不是「换了个页面」。
 * - **只在有意义的地方动**：不为了好看让列表逐项飞入。
 *
 * 系统「移除动画」打开（ANIMATOR_DURATION_SCALE = 0）时全部归零，不硬撑动画。
 */
object Motion {

    /** 按压反馈。 */
    const val Press = 120

    /** 常规状态变化（页签、引用条、提示）。 */
    const val State = 220

    /** 页面级切换。 */
    const val Screen = 300

    val SilkEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** 按压回弹：阻尼略低、刚度高，松手瞬间弹回，像被按了一下。 */
    fun <T> pressSpring() = spring<T>(dampingRatio = 0.62f, stiffness = 900f)
}

/** 系统是否允许动画。Compose 读不到"Remove animations"开关，只能自己问 Settings。 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
}

/** 时长开关：关掉动画时返回 0，交给 tween 让变化瞬时完成。 */
fun Int.motionMs(enabled: Boolean): Int = if (enabled) this else 0

/**
 * 可按压缩放：气泡、页签、工具条这类「实体」被按下时缩一点，松开弹回。
 *
 * 需要调用方把返回的 [MutableInteractionSource] 传给 clickable，才能收到按压状态。
 */
@Composable
fun rememberPressScale(scaleDown: Float = 0.96f, enabled: Boolean = true): PressScaleState {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = Motion.pressSpring(),
        label = "pressScale",
    )
    return PressScaleState(interaction, scale)
}

class PressScaleState(
    val interaction: MutableInteractionSource,
    val scale: Float,
)

/** 便捷写法：直接给 Modifier 加缩放。 */
fun Modifier.pressedScale(state: PressScaleState): Modifier = this.scale(state.scale)

/**
 * 全屏弹层的进场：轻微放大 + 淡入。
 *
 * 用 Material 的 container-transform 思路做简化版——用户能感知「从当前页面长出来」，
 * 而不是「啪地换了一屏」。退出不做动画（Dialog 消失本身够快，硬塞反而卡）。
 */
@Composable
fun DialogEnter(content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(Motion.State, easing = Motion.SilkEasing),
        label = "dialogAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.94f,
        animationSpec = tween(Motion.Screen, easing = Motion.SilkEasing),
        label = "dialogScale",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            },
    ) {
        content()
    }
}
