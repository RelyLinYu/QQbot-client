package top.aryun.botclient.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设计令牌（来自《01-色彩与主题》色板 C · Blue）。
 *
 * 换主色只改 accent 三个值，表面阶梯不跟着动。
 * 明暗两套都必须在，且深色不是反色：表面靠抬高变亮，彩色降饱和提亮。
 */
object Tokens {
    // 浅色（15-移动端IM：暖纸底，不是纯白、也不是冷灰）
    val BgLight = Color(0xFFF4F2EE)
    val SurfaceLight = Color(0xFFFFFFFF)
    val Surface2Light = Color(0xFFEFECE6)
    /** 发丝线。移动端不用 0.5px——高 DPR 下会渲染成半透明一像素，看着像脏边。 */
    val BorderLight = Color(0x12000000)
    val Text1Light = Color(0xFF232019)
    val Text2Light = Color(0xFF6D685F)
    val Text3Light = Color(0xFFA09A8F)
    val AccentLight = Color(0xFF007AFF)
    val OnAccentLight = Color(0xFFFFFFFF)
    val AccentSoftLight = Color(0xFFE6F1FF)
    val DangerLight = Color(0xFFDC2626)
    /** 未读角标（状态色，不跟着主题走）。 */
    val UnreadLight = Color(0xFFFF3B30)

    // 深色（不是反色：底带一点暖的近黑，表面靠抬高变亮）
    val BgDark = Color(0xFF0C0B0A)
    val SurfaceDark = Color(0xFF16150F)
    val Surface2Dark = Color(0xFF1E1D17)
    val BorderDark = Color(0x17FFFFFF)
    val Text1Dark = Color(0xFFECEBE8)
    val Text2Dark = Color(0xFF9B968C)
    val Text3Dark = Color(0xFF6E6A62)
    val AccentDark = Color(0xFF0A84FF)
    val OnAccentDark = Color(0xFF0C0B0A)
    val AccentSoftDark = Color(0xFF14283F)
    val DangerDark = Color(0xFFF87171)
    val UnreadDark = Color(0xFFFF3B30)

    /** 间距：4 的倍数，成对用 8。 */
    object Space {
        val XS = 4.dp
        val S = 8.dp
        val M = 12.dp
        val L = 16.dp
        val XL = 24.dp
    }
}

private val LightColors = lightColorScheme(
    primary = Tokens.AccentLight,
    onPrimary = Tokens.OnAccentLight,
    primaryContainer = Tokens.AccentSoftLight,
    onPrimaryContainer = Tokens.AccentLight,
    background = Tokens.BgLight,
    onBackground = Tokens.Text1Light,
    surface = Tokens.SurfaceLight,
    onSurface = Tokens.Text1Light,
    surfaceVariant = Tokens.Surface2Light,
    onSurfaceVariant = Tokens.Text2Light,
    outline = Tokens.BorderLight,
    error = Tokens.DangerLight,
    // 以下这组不显式指定的话会用 M3 基线色（淡紫粉），菜单/弹窗/头像方块全变粉。
    surfaceDim = Tokens.BgLight,
    surfaceBright = Tokens.SurfaceLight,
    surfaceContainerLowest = Tokens.SurfaceLight,
    surfaceContainerLow = Tokens.SurfaceLight,
    surfaceContainer = Tokens.SurfaceLight,
    surfaceContainerHigh = Tokens.SurfaceLight,
    surfaceContainerHighest = Tokens.Surface2Light,
    inverseSurface = Tokens.Text1Light,
    inverseOnSurface = Tokens.SurfaceLight,
    secondaryContainer = Tokens.Surface2Light,
    onSecondaryContainer = Tokens.Text1Light,
    tertiaryContainer = Tokens.AccentSoftLight,
    onTertiaryContainer = Tokens.AccentLight,
)

private val DarkColors = darkColorScheme(
    primary = Tokens.AccentDark,
    onPrimary = Tokens.OnAccentDark,
    primaryContainer = Tokens.AccentSoftDark,
    onPrimaryContainer = Tokens.AccentDark,
    background = Tokens.BgDark,
    onBackground = Tokens.Text1Dark,
    surface = Tokens.SurfaceDark,
    onSurface = Tokens.Text1Dark,
    surfaceVariant = Tokens.Surface2Dark,
    onSurfaceVariant = Tokens.Text2Dark,
    outline = Tokens.BorderDark,
    error = Tokens.DangerDark,
    surfaceDim = Tokens.BgDark,
    surfaceBright = Tokens.Surface2Dark,
    surfaceContainerLowest = Tokens.BgDark,
    surfaceContainerLow = Tokens.SurfaceDark,
    surfaceContainer = Tokens.SurfaceDark,
    surfaceContainerHigh = Tokens.Surface2Dark,
    surfaceContainerHighest = Tokens.Surface2Dark,
    inverseSurface = Tokens.Text1Dark,
    inverseOnSurface = Tokens.BgDark,
    secondaryContainer = Tokens.Surface2Dark,
    onSecondaryContainer = Tokens.Text1Dark,
    tertiaryContainer = Tokens.AccentSoftDark,
    onTertiaryContainer = Tokens.AccentDark,
)

/**
 * 圆角策略（15-移动端IM）：气泡 16（尾角 5）/ composer 18 / 头像 13 / 标签 4~8。
 *
 * 气泡的尾角收窄是这套风格的方向暗示，必须和 [BubbleShapes] 一起用，不能用统一的 large。
 */
private val GuanJiShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(13.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
)

/**
 * 气泡形状：贴头像那一侧的上角收到 5dp，其余 16dp。
 *
 * 「对方左上收窄、自己右上收窄」是 15 的签名特征之一——四角同圆角就失去"谁在说"的方向暗示。
 */
object BubbleShapes {
    /** 收到的消息：左上收窄（头像在左）。 */
    val Incoming = androidx.compose.foundation.shape.RoundedCornerShape(
        5.dp, 16.dp, 16.dp, 16.dp,
    )

    /** 自己发的消息：右上收窄。 */
    val Outgoing = androidx.compose.foundation.shape.RoundedCornerShape(
        16.dp, 5.dp, 16.dp, 16.dp,
    )
}

/**
 * 字号只有 4 档：17 / 14 / 12 / 11。层级靠字重与颜色拉开，不靠不断加大字号。
 */
private val GuanJiTypography = Typography(
    headlineSmall = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    // 消息正文：14.5sp / 行高 1.6 —— 中文长消息在 1.4 行高下明显更累
    bodyMedium = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelSmall = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Normal, lineHeight = 14.sp),
)

@Composable
fun GuanJiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = GuanJiShapes,
        typography = GuanJiTypography,
        content = content,
    )
}
