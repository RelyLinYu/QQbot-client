package top.aryun.botclient.ui

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import top.aryun.botclient.ui.theme.Tokens

/**
 * 语音气泡的播放按钮。
 *
 * 平台会给一条语音两个地址：原始 url（可能是 SILK，系统播不了）和 `voice_wav_url`（转好的 wav）。
 * 上层已经把 wav 优先塞进 mediaUrl，这里只管播。
 */
@Composable
fun VoiceBubble(url: String?, modifier: Modifier = Modifier) {
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    // 播完自动复位
    LaunchedEffect(player) {
        player?.setOnCompletionListener { playing = false }
    }

    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .clickable(enabled = url != null) {
                if (url == null) return@clickable
                val p = player
                if (p == null) {
                    runCatching {
                        MediaPlayer().apply {
                            setDataSource(url)
                            prepareAsync()
                            setOnPreparedListener {
                                start()
                                playing = true
                            }
                            setOnErrorListener { _, _, _ ->
                                failed = true
                                playing = false
                                true
                            }
                        }
                    }.onSuccess { player = it }.onFailure { failed = true }
                } else if (playing) {
                    runCatching { p.pause() }
                    playing = false
                } else {
                    runCatching { p.start() }
                    playing = true
                }
            }
            .padding(horizontal = Tokens.Space.M, vertical = Tokens.Space.S),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (playing) "⏸" else "▶",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Box(Modifier.width(Tokens.Space.S))
            Text(
                when {
                    failed -> "语音播放失败"
                    playing -> "播放中…"
                    else -> "语音"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
