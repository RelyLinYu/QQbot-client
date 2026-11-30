package top.aryun.botclient.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.aryun.botclient.ui.theme.Tokens

/**
 * 解析出来的卡片内容。
 *
 * 字段名全部来自**真机回传的三份 ark JSON**，不是猜的：
 * ```
 * miniapp(哔哩哔哩): {"fields":{"preview":…,"source":"哔哩哔哩","source_logo":…,"title":…}}
 * tuwen(靓号站):   {"fields":{"desc":…,"jump_url":…,"title":…}}
 * tuwen(音乐):     {"fields":{"desc":…,"jump_url":…,"title":…,"tag":"QQ音乐"}}
 * ```
 */
data class ArkCardData(
    val title: String,
    val desc: String,
    val url: String,
    /** 大预览图（卡片主图）——只有 miniapp 有。 */
    val preview: String,
    /** 小图标（卡片来源 logo）——字段名是 `source_logo`。 */
    val icon: String,
    /** 底部来源名：`tag` 优先（"QQ音乐"），其次 `source`（"哔哩哔哩"）。 */
    val source: String,
    /** `miniapp` / `tuwen` / `contact_card` —— 每种布局都不一样，必须分开渲染。 */
    val kind: String,
    /** 好友名片的头像（圆形）。 */
    val avatar: String = "",
    /** 好友名片的昵称。 */
    val nickname: String = "",
    /** 好友名片的账号行（"账号：10001"）。 */
    val account: String = "",
)

fun parseArkCard(json: String?): ArkCardData? {
    if (json.isNullOrBlank()) return null
    return runCatching {
        val obj = org.json.JSONObject(json)
        val fields = obj.optJSONObject("fields") ?: org.json.JSONObject()

        fun pick(vararg keys: String): String =
            keys.firstNotNullOfOrNull { k ->
                fields.optString(k).takeIf { it.isNotBlank() && it.startsWith("http") }
            }.orEmpty()

        // 来源名：tag（"QQ音乐"）→ source（"哔哩哔哩"）→ 兜底。
        // ⚠️ 绝不能回退到 ark_name：那是**卡片类型名**（"图文H5"/"小程序"），
        // 之前就是这么错的，界面上把来源显示成「图文H5」。
        val source = fields.optString("tag")
            .ifBlank { fields.optString("source") }
            .ifBlank { "其他来源" }

        val kind = obj.optString("ark_type")
        ArkCardData(
            title = fields.optString("title").ifBlank { obj.optString("prompt") },
            desc = fields.optString("desc"),
            url = fields.optString("jump_url"),
            preview = pick("preview", "image", "cover", "pic", "image_url"),
            icon = pick("source_logo", "icon", "tag_icon", "avatar"),
            source = source,
            kind = kind,
            avatar = fields.optString("avatar"),
            nickname = fields.optString("nickname"),
            account = fields.optString("contact"),
        )
    }.getOrNull()?.takeIf { it.title.isNotBlank() || it.desc.isNotBlank() }
}

/**
 * 结构化卡片气泡。
 *
 * 布局按 `ark_type` 分两条 —— QQ 自己就是分开的（真机截图对照确认）：
 *
 * - **miniapp（小程序）**：顶部来源行（logo + 来源名）→ 标题 → 大图
 * - **tuwen（图文H5）**：标题 → 描述 → 底部来源（tag）
 *
 * 唯一复刻不了的是「图文H5」卡片右侧那个来源大图标：它不在 ark 里，
 * 是 QQ 客户端按 `tag` 用**内置资源**画出来的，没有 URL 可取。
 *
 * 注意：这里**没有** clickable —— 点击统一由外层气泡处理。
 * 卡片自带 clickable 会吃掉父级的水平拖拽，导致「有的卡片能左滑引用、有的不能」。
 */
@Composable
fun ArkCardBubble(data: ArkCardData) {
    val isMiniApp = data.kind == "miniapp"
    val isContact = data.kind == "contact_card"
    Column(modifier = Modifier.fillMaxWidth()) {
        if (isContact) {
            // 好友名片：左圆形头像 + 昵称，底部分隔线 + tag
            Row(verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(
                    url = data.avatar,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(24.dp)),
                )
                Spacer(Modifier.width(Tokens.Space.M))
                Text(
                    data.nickname.ifBlank { data.title },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(Tokens.Space.M))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)
            Spacer(Modifier.height(Tokens.Space.S))
            Text(
                data.source,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (isMiniApp) {
            if (data.icon.isNotBlank() || data.source.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (data.icon.isNotBlank()) {
                        RemoteImage(
                            url = data.icon,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(5.dp)),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        data.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(Tokens.Space.S))
            }
            Text(
                data.title.ifBlank { "卡片消息" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (data.preview.isNotBlank()) {
                Spacer(Modifier.height(Tokens.Space.S))
                RemoteImage(
                    url = data.preview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            // 底部「▣ QQ小程序」标识：QQ 的 miniapp 卡片都有这一栏
            Spacer(Modifier.height(Tokens.Space.M))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outline,
                thickness = 1.dp,
            )
            Spacer(Modifier.height(Tokens.Space.S))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(
                        id = top.aryun.botclient.R.drawable.ic_card_miniapp_placeholder,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "QQ小程序",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            // 图文H5：左边文字、右边来源图标（QQ 就是这个排法）
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        data.title.ifBlank { "卡片消息" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (data.desc.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            data.desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (data.icon.isNotBlank()) {
                    Spacer(Modifier.width(Tokens.Space.S))
                    RemoteImage(
                        url = data.icon,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    // 拿不到来源图标 URL 时用占位矢量图 —— 这个图标是 QQ 客户端的内置资源，
                    // ark_data 里没有字段，永远拿不到真图。
                    Spacer(Modifier.width(Tokens.Space.S))
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(
                            id = top.aryun.botclient.R.drawable.ic_card_source_placeholder,
                        ),
                        contentDescription = null,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                }
            }
            if (data.preview.isNotBlank()) {
                Spacer(Modifier.height(Tokens.Space.S))
                RemoteImage(
                    url = data.preview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            Spacer(Modifier.height(Tokens.Space.M))
            // 底部只留「图标 + 来源名」。不再额外挂「打开链接」——
            // QQ 的卡片没有这个提示，整块卡片本身就是可点的。
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (data.icon.isNotBlank()) {
                    RemoteImage(
                        url = data.icon,
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    // 来源图标（QQ音乐的音符等）不在 ark_data 里，只能占位
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(
                            id = top.aryun.botclient.R.drawable.ic_card_source_placeholder,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    data.source,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 用系统浏览器打开卡片链接。 */
fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
