package top.aryun.botclient.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.aryun.botclient.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 视频缩略图 + 播放器。
 *
 * 平台只给视频 URL（收到的）或本机 content://（刚发的），没有封面图，
 * 所以自己抽首帧：先把视频落一份到 cache 目录，再用 MediaMetadataRetriever 取第一帧。
 * 远端 URL 不能直接喂给 retriever（带鉴权参数、且必须在 IO 线程），落盘最稳。
 */
private val videoHttp: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

private val frameCache = android.util.LruCache<String, Bitmap>(8)

@Composable
fun VideoThumb(url: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var frame by remember(url) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        frameCache.get(url)?.let {
            frame = it
            return@LaunchedEffect
        }
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { firstFrame(context, url) }.getOrNull()
        }
        if (bitmap != null) {
            frameCache.put(url, bitmap)
            frame = bitmap
        } else {
            failed = true
        }
    }

    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        frame?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        // 播放按钮压在上面，不管有没有抽到帧都显示——用户至少知道能点。
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        if (failed) {
            Text(
                "点开播放",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(6.dp),
            )
        }
    }
}

/**
 * 全屏播放器：不用系统 MediaController（那个控件又老又丑），自己画控制层。
 *
 * 结构：黑色底 → VideoView 铺满（自适应居中，非 16:9 会有黑边，这是必然的）
 *      → 点画面切换播放/暂停，暂停时中间显示大播放键
 *      → 底部一条半透明控制条：时间 + 进度条 + 后退 10s / 播放暂停 / 前进 10s
 *      → 顶部左侧关闭。
 */
/**
 * 播放器进度条（自绘）。
 *
 * - 轨道 3dp、圆角；已播放段纯白，未播放段白 28%
 * - 圆点 5dp，拖动时放大到 7dp
 * - 按下即定位（不用等抬起），松手才真正 seek
 */
@Composable
private fun VideoSeekBar(
    progress: Float,
    onScrub: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(0f) }
    val shown = (if (dragging) live else progress).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .height(32.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    dragging = true
                    live = (down.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onScrub(live)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        live = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onScrub(live)
                        change.consume()
                    }
                    dragging = false
                    onCommit(live)
                }
            },
    ) {
        val cy = size.height / 2f
        val trackH = 3.dp.toPx()
        val radius = (if (dragging) 7.dp else 5.dp).toPx()
        val startX = radius
        val endX = size.width - radius
        // 底轨
        drawLine(
            color = Color.White.copy(alpha = 0.28f),
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = trackH,
            cap = StrokeCap.Round,
        )
        // 已播放
        val x = startX + (endX - startX) * shown
        drawLine(
            color = Color.White,
            start = Offset(startX, cy),
            end = Offset(x, cy),
            strokeWidth = trackH,
            cap = StrokeCap.Round,
        )
        // 圆点
        drawCircle(color = Color.White, radius = radius, center = Offset(x, cy))
    }
}

@Composable
fun VideoPlayerDialog(url: String, onClose: () -> Unit) {
    var player by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableStateOf(0) }
    var position by remember { mutableStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.parse(url))
                        setOnPreparedListener { mp ->
                            duration = mp.duration
                            start()
                            playing = true
                        }
                        setOnCompletionListener {
                            playing = false
                            position = duration
                        }
                        player = this
                    }
                },
            )

            // 每 400ms 同步一次进度（没暂停且没在拖动手动定位时才覆盖）。
            LaunchedEffect(playing) {
                while (playing) {
                    player?.let { if (!dragging) position = it.currentPosition }
                    kotlinx.coroutines.delay(400)
                }
            }

            // 点画面 = 播放/暂停
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        player?.let {
                            if (it.isPlaying) {
                                it.pause()
                                playing = false
                            } else {
                                it.start()
                                playing = true
                            }
                        }
                    },
            )

            if (!playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable {
                            player?.let {
                                it.start()
                                playing = true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .safeDrawingPadding()
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.Space.L, vertical = Tokens.Space.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "‹ 关闭",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClick = onClose)
                        .padding(horizontal = Tokens.Space.S, vertical = 4.dp),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .safeDrawingPadding()
                    // 再往上抬一点：进度条正好压在手势导航条上，容易误触（用户反馈贴底）。
                    .padding(start = Tokens.Space.L, end = Tokens.Space.L, top = Tokens.Space.S, bottom = 14.dp),
            ) {
                // 进度条自己画：细轨道 + 已播放白段 + 小圆点。
                // Material 的 Slider 在黑底上会露出淡紫轨道和大号圆点，跟播放器完全不搭。
                val shownMs = if (dragging) dragValue.toInt() else position
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatTime(shownMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(52.dp),
                    )
                    VideoSeekBar(
                        progress = if (duration > 0) {
                            (if (dragging) dragValue else position.toFloat()) / duration
                        } else {
                            0f
                        },
                        onScrub = {
                            dragging = true
                            dragValue = it * duration
                        },
                        onCommit = { ratio ->
                            val target = (ratio * duration).toInt().coerceIn(0, duration)
                            player?.seekTo(target)
                            position = target
                            dragging = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        formatTime(duration),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(52.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ControlButton("⟲ 10s") {
                        player?.let {
                            val target = (it.currentPosition - 10_000).coerceAtLeast(0)
                            it.seekTo(target)
                            position = target
                        }
                    }
                    Spacer(Modifier.width(Tokens.Space.XL))
                    ControlButton(if (playing) "⏸" else "▶") {
                        player?.let {
                            if (it.isPlaying) {
                                it.pause()
                                playing = false
                            } else {
                                it.start()
                                playing = true
                            }
                        }
                    }
                    Spacer(Modifier.width(Tokens.Space.XL))
                    ControlButton("10s ⟳") {
                        player?.let {
                            val target = (it.currentPosition + 10_000).coerceAtMost(duration)
                            it.seekTo(target)
                            position = target
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = Tokens.Space.M, vertical = 6.dp),
    )
}

private fun formatTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = total / 60
    val seconds = total % 60
    return "%02d:%02d".format(minutes, seconds)
}

/** 取首帧：远端先落盘，本机 content:// 直接读。 */
private fun firstFrame(context: Context, url: String): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        if (url.startsWith("content://")) {
            retriever.setDataSource(context, Uri.parse(url))
        } else {
            val cached = cacheFileFor(context, url)
            if (!cached.exists() || cached.length() == 0L) {
                videoHttp.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body ?: return null
                    cached.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
            }
            retriever.setDataSource(cached.absolutePath)
        }
        retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } finally {
        runCatching { retriever.release() }
    }
}

private fun cacheFileFor(context: Context, url: String): File {
    val dir = File(context.cacheDir, "video").apply { mkdirs() }
    return File(dir, url.hashCode().toString() + ".mp4")
}
