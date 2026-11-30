package top.aryun.botclient.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.widget.ImageView
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 极简图片加载器：自己下载 + 解码，不引第三方图片库。
 *
 * 为什么不用 Coil：这个应用只需要「显示聊天里的图片」，引入图片库会多一层
 * 网络栈与初始化配置（Coil 3 还要手动注册 OkHttp fetcher），出问题的面更大。
 *
 * 支持两种来源：`content://`（本机刚选的图）与 `https://`（对方发来的图）。
 */
private val imageHttp: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

/** 解码结果：动图走 [drawable]，静图走 [bitmap]。 */
private class DrawableResult(val bitmap: Bitmap? = null, val drawable: Drawable? = null)

/** 32 张图的 LRU，退出聊天页后自然被回收。 */
private val bitmapCache = LruCache<String, Bitmap>(32)

@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** 解码出宽高比（w/h）后回调一次，调用方据此决定缩略图高度，避免裁掉画面。 */
    onAspect: ((Float) -> Unit)? = null,
    /** 底色；看全屏大图时传 Transparent，别在黑色背景上铺一块灰。 */
    backgroundColor: Color? = null,
    /** 解码上限（长边像素）。缩略图用 1080 省内存，全屏看图要传大值，否则会被采样糊掉。 */
    maxWidthPx: Int = 1080,
) {
    val context = LocalContext.current
    // 缓存键带上采样上限：同一张图缩略图与原图各存一份，互相不污染。
    val cacheKey = "$url@$maxWidthPx"
    var bitmap by remember(cacheKey) { mutableStateOf<Bitmap?>(null) }
    // GIF 动图：BitmapFactory 只能解出第一帧，必须走 ImageDecoder 拿 AnimatedImageDrawable。
    var animated by remember(cacheKey) { mutableStateOf<Drawable?>(null) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        bitmapCache.get(cacheKey)?.let {
            bitmap = it
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = if (url.startsWith("content://")) {
                    context.contentResolver.openInputStream(Uri.parse(url))?.use { it.readBytes() }
                } else {
                    imageHttp.newCall(Request.Builder().url(url).build()).execute().use { res ->
                        if (res.isSuccessful) res.body?.bytes() else null
                    }
                } ?: return@runCatching null

                // GIF 走另一条路：先判断文件头，是动图就直接解成 Drawable，
                // 不走下面的 BitmapFactory（那样只会画出第一帧）。
                val isGif = bytes.size > 6 &&
                    bytes[0] == 'G'.code.toByte() &&
                    bytes[1] == 'I'.code.toByte() &&
                    bytes[2] == 'F'.code.toByte()
                if (isGif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val drawable = runCatching {
                        ImageDecoder.decodeDrawable(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes)))
                    }.getOrNull()
                    if (drawable != null) return@runCatching DrawableResult(drawable = drawable)
                }

                // 按调用方要的上限采样：缩略图省内存，看图不糊。
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxWidthPx) sample *= 2

                DrawableResult(
                    BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    ),
                )
            }.getOrNull()
        }

        val result = decoded
        if (result != null) {
            val anim = result.drawable
            if (anim != null) {
                animated = anim
                // 自动播放：Compose 拿不到 Drawable 的播放状态，这里直接 start。
                (anim as? AnimatedImageDrawable)?.start()
            } else {
                val bmp = result.bitmap
                if (bmp != null) {
                    bitmapCache.put(cacheKey, bmp)
                    bitmap = bmp
                    if (bmp.height > 0) onAspect?.invoke(bmp.width.toFloat() / bmp.height)
                } else {
                    failed = true
                }
            }
        } else {
            failed = true
        }
    }

    Box(
        modifier = modifier.background(backgroundColor ?: MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val anim = animated
        val bmp = bitmap
        if (anim != null) {
            // Compose 的 Image 不接 Drawable，动图只能用 AndroidView 装 ImageView。
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = if (contentScale == ContentScale.Crop) {
                            ImageView.ScaleType.CENTER_CROP
                        } else {
                            ImageView.ScaleType.FIT_CENTER
                        }
                        setImageDrawable(anim)
                        (anim as? AnimatedImageDrawable)?.start()
                    }
                },
                update = { it.setImageDrawable(anim) },
            )
        } else if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        } else {
            Text(
                if (failed) "图片加载失败" else "加载中…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
