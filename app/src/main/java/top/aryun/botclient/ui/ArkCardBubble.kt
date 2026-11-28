package top.aryun.botclient.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.aryun.botclient.ui.theme.Tokens

/** 解析出来的卡片内容。 */
data class ArkCardData(
    val title: String,
    val desc: String,
    val url: String,
    /** 大预览图（卡片主图）。 */
    val preview: String,
    /** 小图标（QQ音乐、好友名片头像这类）。 */
    val icon: String,
    val source: String,
    val kind: String,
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

        ArkCardData(
            title = fields.optString("title").ifBlank { obj.optString("prompt") },
            desc = fields.optString("desc"),
            url = fields.optString("jump_url"),
            // QQ 各类型的字段名不统一：主图/图标/头像都试一遍。
            preview = pick("preview", "image", "cover", "pic", "image_url"),
            icon = pick("icon", "tag_icon", "avatar", "source_logo"),
            source = fields.optString("source").ifBlank { obj.optString("ark_name") },
            kind = obj.optString("ark_type"),
        )
    }.getOrNull()?.takeIf { it.title.isNotBlank() || it.desc.isNotBlank() }
}

/**
 * 结构化卡片气泡：标题 + 描述 + 预览图 + 来源，点一下用浏览器打开 jump_url。
 *
 * 平台只给 ark_data（没有可点的原生卡片），所以渲染成一张"像卡片"的方块就是极限。
 */
@Composable
fun ArkCardBubble(data: ArkCardData, onOpen: (String) -> Unit) {
    Column(
        modifier = Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = data.url.isNotBlank()) {
                if (data.url.isNotBlank()) onOpen(data.url)
            }
            .padding(Tokens.Space.S),
    ) {
        if (data.preview.isNotBlank()) {
            RemoteImage(
                url = data.preview,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.height(Tokens.Space.S))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 没有主图时，用小图标/头像顶上（QQ音乐、好友名片这类卡片就是这种形态）
            if (data.preview.isBlank() && data.icon.isNotBlank()) {
                RemoteImage(
                    url = data.icon,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(Tokens.Space.S))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    data.title.ifBlank { "卡片消息" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (data.desc.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        data.desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(Tokens.Space.S))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                data.source.ifBlank { "卡片" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (data.url.isNotBlank()) {
                Spacer(Modifier.width(Tokens.Space.S))
                Text(
                    "打开链接 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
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
