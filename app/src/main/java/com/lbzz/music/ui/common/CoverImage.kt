package com.lbzz.music.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lbzz.guard.components.FathomColors
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.sin

/**
 * 极简封面加载器：内存 LRU（48MB）+ 同一张图不并发重复下载。
 * 封面只是列表装饰，失败就退回原来的渐变色块，不发提示、不重试。
 */
private object CoverStore {

    private val cache = object : LruCache<String, Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    /** 封面落盘缓存：冷启动直接读文件，不用再把列表封面重新下一遍。 */
    private var dir: File? = null

    fun configure(context: Context) {
        if (dir == null) {
            dir = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }
        }
    }

    private fun key(url: String, px: Int): String = "$url#${bucket(px)}"

    /**
     * 封面按三档尺寸缓存：同一张图不管调用点要多大都落在同一档，
     * 列表渲染前的预加载和行里真正取图才一定对得上，不会预加载完又重新下一遍。
     */
    private fun bucket(px: Int): Int = when {
        px <= 160 -> 160
        px <= 320 -> 320
        else -> 480
    }

    private fun fileFor(url: String, px: Int): File? {
        val d = dir ?: return null
        return File(d, Integer.toHexString(url.hashCode()) + "-${bucket(px)}.img")
    }

    fun delete(url: String) {
        if (url.isBlank()) return
        val snapshot = cache.snapshot()
        snapshot.keys.filter { it.startsWith("$url#") }.forEach { cache.remove(it) }
        runCatching {
            val prefix = Integer.toHexString(url.hashCode()) + "-"
            dir?.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
        }
    }

    private val locks = ConcurrentHashMap<String, Any>()

    suspend fun load(url: String, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val key = key(url, px)
        cache.get(key)?.let { return@withContext it }
        val lock = locks.getOrPut(key) { Any() }
        synchronized(lock) {
            cache.get(key)?.let { return@withContext it }
            // 先试落盘缓存，命中就不用再走网络。
            val file = fileFor(url, px)
            if (file != null && file.isFile) {
                val cached = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (cached != null) {
                    cache.put(key, cached)
                    return@withContext cached
                }
            }
            val bitmap = decode(url, bucket(px)) ?: return@withContext null
            cache.put(key, bitmap)
            runCatching {
                file?.outputStream()?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
            }
            bitmap
        }
    }

    /** 封面里占比最高的颜色（按 4bit/通道分桶后取桶内均值），太灰太黑时退回整体均值。 */
    suspend fun dominant(url: String): Long = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext 0xFF5B5BD6L
        dominantCache[url]?.let { return@withContext it }
        val bmp = decode(url, 24) ?: return@withContext 0xFF5B5BD6L
        val w = bmp.width
        val h = bmp.height
        val buckets = HashMap<Int, LongArray>()
        var sumR = 0L; var sumG = 0L; var sumB = 0L; var n = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val px = bmp.getPixel(x, y)
                val a = px ushr 24 and 0xFF
                if (a < 200) continue
                val r = px shr 16 and 0xFF
                val g = px shr 8 and 0xFF
                val b = px and 0xFF
                sumR += r; sumG += g; sumB += b; n++
                val key = (r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)
                val acc = buckets.getOrPut(key) { LongArray(4) }
                acc[0] += r; acc[1] += g; acc[2] += b; acc[3]++
            }
        }
        if (n == 0) return@withContext 0xFF5B5BD6L
        // 不是简单取出现最多的颜色：热门色往往是肤色/灰底，按“数量 × 饱和度”打分才挑得出版面色。
        var bestScore = -1.0f
        var bestColor: Triple<Long, Long, Long>? = null
        buckets.values.forEach { acc ->
            if (acc[3] == 0L) return@forEach
            val r = acc[0] / acc[3]
            val g = acc[1] / acc[3]
            val b = acc[2] / acc[3]
            val mx = maxOf(r, g, b).toFloat()
            val mn = minOf(r, g, b).toFloat()
            val sat = if (mx <= 0f) 0f else (mx - mn) / mx
            val score = acc[3] * (0.35f + sat * 1.8f)
            if (score > bestScore) {
                bestScore = score
                bestColor = Triple(r, g, b)
            }
        }
        val (br, bg, bb) = bestColor ?: Triple(sumR / n, sumG / n, sumB / n)
        // 统一把主题色提到能当背景的亮度/饱和度，太暗的封面色直接发光会看不见。
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(br.toInt(), bg.toInt(), bb.toInt(), hsv)
        hsv[1] = if (hsv[1] < 0.12f) 0.14f else hsv[1].coerceAtLeast(0.42f)
        hsv[2] = hsv[2].coerceIn(0.48f, 0.78f)
        val out = android.graphics.Color.HSVToColor(hsv).toLong() and 0xFFFFFFFFL
        dominantCache[url] = out
        out
    }

    private val dominantCache = ConcurrentHashMap<String, Long>()

    private fun decode(url: String, px: Int): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36")
                setRequestProperty("Referer", "https://music.163.com/")
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = BufferedInputStream(conn.inputStream).use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val target = px.coerceAtLeast(64)
            while (bounds.outWidth / (sample * 2) >= target) sample *= 2
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

/** 初始化封面落盘缓存目录。 */
fun configureCoverCache(context: Context) = CoverStore.configure(context)

/** 取消收藏时把封面缓存一起删掉。 */
fun deleteCoverCache(url: String) = CoverStore.delete(url)

/** 供通知栏/锁屏取封面位图。 */
suspend fun loadCoverBitmap(url: String, px: Int = 320): Bitmap? =
    if (url.isBlank()) null else CoverStore.load(url, px)

/**
 * 列表渲染前把封面一次备齐：并发受限，全部到位（或超时）才返回。
 * 调用方等它回来再把列表交给界面，列表出来时就不会一张张慢慢冒。
 */
suspend fun preloadCovers(urls: List<String>, px: Int, timeoutMs: Long = 8_000) {
    val distinct = urls.filter { it.isNotBlank() }.distinct()
    if (distinct.isEmpty()) return
    val gate = Semaphore(6)
    withTimeoutOrNull(timeoutMs) {
        coroutineScope {
            distinct.map { url ->
                async(Dispatchers.IO) { gate.withPermit { CoverStore.load(url, px) } }
            }.awaitAll()
        }
    }
}

/** 有封面就画封面，没有就画占位渐变，尺寸和圆角由调用方给。 */
@Composable
fun CoverImage(
    url: String,
    size: Dp,
    radius: Dp,
    startColor: Long = 0xFFE8EAED,
    endColor: Long = 0xFFD5D8DD,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, url) {
        value = CoverStore.load(url, (size.value * 2.5f).toInt().coerceIn(96, 600))
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Brush.linearGradient(listOf(Color(startColor), Color(endColor))))
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** 评论头像：圆形，失败就留深色底。 */
@Composable
fun AvatarImage(url: String, size: Dp, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, url) {
        value = if (url.isBlank()) null else CoverStore.load(url, (size.value * 2).toInt().coerceIn(64, 240))
    }
    Box(
        modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(Color(0xFF2A2A31))
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 播放页背景：封面按屏幕宽度等比例铺开（左右不留白），
 * 下面直接接黑色，这样切换歌词/封面时封面的视觉大小不变。
 */
@Composable
fun CoverBlurBackground(
    url: String,
    startColor: Long,
    endColor: Long,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, url) {
        // 只用十几像素的缩略图铺满，相当于只留几个色块，模糊感最重。
        value = if (url.isBlank()) null else CoverStore.load(url, 16)
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0F))
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val art = bitmap
        if (art != null && art.width > 0) {
            val heightPx = widthPx * art.height / art.width
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(with(androidx.compose.ui.platform.LocalDensity.current) { heightPx.toDp() })
            ) {
                Image(
                    bitmap = art.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        // 上段保留封面色，往下压到黑，白字才站得住
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.30f to Color(0xFF0B0B0F).copy(alpha = 0.25f),
                        0.62f to Color(0xFF0B0B0F).copy(alpha = 0.82f),
                        1f to Color(0xFF0B0B0F),
                    )
                )
        )
    }
}

/**
 * 封面模糊底图：封面缩到 72px 后模糊一次并缓存，背景直接把它放大铺满。
 * 成本只在切歌时付一次（72×72 约五千像素，几毫秒，在 IO 线程），
 * 之后每帧只是贴一张小图，和原来的色斑背景开销一致。
 */
private val auraCache = ConcurrentHashMap<String, Bitmap>()

suspend fun coverAura(url: String): Bitmap? = withContext(Dispatchers.IO) {
    if (url.isBlank()) return@withContext null
    auraCache[url]?.let { return@withContext it }
    val src = CoverStore.load(url, 72) ?: return@withContext null
    val small = if (src.width <= 72 && src.height <= 72) {
        src
    } else {
        val w = 72
        val h = (src.height.toFloat() * w / src.width).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(src, w, h, true)
    }
    val blurred = boxBlur(small, 6, 3)
    // 只留最近二十来首，多了纯占内存
    if (auraCache.size > 24) auraCache.keys.take(8).forEach { auraCache.remove(it) }
    auraCache[url] = blurred
    blurred
}

/** 分离式盒式模糊：横竖各走几趟，块状柔化效果和“重度高斯”肉眼无差。 */
private fun boxBlur(src: Bitmap, radius: Int, passes: Int): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 2 || h < 2 || radius < 1) return src
    val a = IntArray(w * h)
    val b = IntArray(w * h)
    src.getPixels(a, 0, w, 0, 0, w, h)
    repeat(passes) {
        blurPass(a, b, w, h, radius, true)
        blurPass(b, a, w, h, radius, false)
    }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(a, 0, w, 0, 0, w, h)
    }
}

private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
    val len = if (horizontal) w else h
    val lines = if (horizontal) h else w
    val div = radius * 2 + 1
    fun at(line: Int, pos: Int): Int {
        val p = pos.coerceIn(0, len - 1)
        return if (horizontal) line * w + p else p * w + line
    }
    for (line in 0 until lines) {
        var sa = 0; var sr = 0; var sg = 0; var sb = 0
        for (k in -radius..radius) {
            val px = src[at(line, k)]
            sa += px ushr 24 and 0xFF
            sr += px shr 16 and 0xFF
            sg += px shr 8 and 0xFF
            sb += px and 0xFF
        }
        for (i in 0 until len) {
            dst[at(line, i)] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
            val out = src[at(line, i - radius)]
            val add = src[at(line, i + radius + 1)]
            sa += (add ushr 24 and 0xFF) - (out ushr 24 and 0xFF)
            sr += (add shr 16 and 0xFF) - (out shr 16 and 0xFF)
            sg += (add shr 8 and 0xFF) - (out shr 8 and 0xFF)
            sb += (add and 0xFF) - (out and 0xFF)
        }
    }
}

/**
 * 根背景：封面本身放大模糊铺满，上半留色、往下渐隐到近黑。
 * 比抽象色斑更贴封面；封面没到位时退回色斑，两者交叉淡入，切歌不闪黑。
 */
@Composable
fun CoverAuraBackground(
    url: String,
    colors: List<Long>,
    modifier: Modifier = Modifier,
    /** 浅色档：不压暗封面，改用白色薄雾把封面调成浅色底，保住色相又不糊字。 */
    light: Boolean = false,
) {
    val aura by produceState<Bitmap?>(initialValue = null, url) {
        value = coverAura(url)
    }
    Box(modifier.fillMaxSize().background(if (light) FathomColors.Bg else Color(0xFF0B0B0F))) {
        Crossfade(targetState = aura, animationSpec = tween(600), label = "coverAura") { bmp ->
            if (bmp == null) {
                PaletteBackground(colors = colors, animated = false)
            } else {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
                if (!light) {
                    // 压暗：留一点封面色，但白字和歌词要站得住
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0xFF0B0B0F).copy(alpha = 0.25f),
                                    0.45f to Color(0xFF0B0B0F).copy(alpha = 0.55f),
                                    1f to Color(0xFF0B0B0F).copy(alpha = 0.92f),
                                )
                            )
                    )
                }
            }
        }
        // 浅色档的白色薄雾压在整个底图（含封面未加载时的色斑兜底）之上：
        // 上段薄一点让封面色相透出来，越往下越实，底部控制区仍是干净的亮底。
        if (light) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.46f),
                            0.5f to Color.White.copy(alpha = 0.6f),
                            1f to Color.White.copy(alpha = 0.82f),
                        )
                    )
            )
        }
    }
}

/** 封面主色调色板：分桶统计后按「数量 × 饱和度」挑前几个颜色。 */
private val paletteCache = java.util.concurrent.ConcurrentHashMap<String, List<Long>>()

suspend fun coverPalette(url: String, count: Int = 4): List<Long> = withContext(Dispatchers.IO) {
    if (url.isBlank()) return@withContext emptyList()
    paletteCache[url]?.let { return@withContext it }
    val bmp = CoverStore.load(url, 32) ?: return@withContext emptyList()
    val buckets = HashMap<Int, LongArray>()
    var y = 0
    while (y < bmp.height) {
        var x = 0
        while (x < bmp.width) {
            val px = bmp.getPixel(x, y)
            val a = px ushr 24 and 0xFF
            if (a >= 200) {
                val r = px shr 16 and 0xFF
                val g = px shr 8 and 0xFF
                val b = px and 0xFF
                val key = (r shr 5 shl 6) or (g shr 5 shl 3) or (b shr 5)
                val acc = buckets.getOrPut(key) { LongArray(4) }
                acc[0] += r
                acc[1] += g
                acc[2] += b
                acc[3]++
            }
            x += 2
        }
        y += 2
    }
    val picked = buckets.values
        .filter { it[3] > 0 }
        .sortedByDescending { acc ->
            val r = acc[0] / acc[3]
            val g = acc[1] / acc[3]
            val b = acc[2] / acc[3]
            val mx = maxOf(r, g, b).toFloat()
            val mn = minOf(r, g, b).toFloat()
            val sat = if (mx <= 0f) 0f else (mx - mn) / mx
            acc[3] * (0.4f + sat * 1.6f)
        }
        .take(count)
        .map { acc ->
            var r = (acc[0] / acc[3]).toInt()
            var g = (acc[1] / acc[3]).toInt()
            var b = (acc[2] / acc[3]).toInt()
            // 当背景用，太暗抬一点
            val mx = maxOf(r, g, b)
            if (mx < 60) {
                r = (r * 2.2f).toInt().coerceAtMost(255)
                g = (g * 2.2f).toInt().coerceAtMost(255)
                b = (b * 2.2f).toInt().coerceAtMost(255)
            }
            (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        }
    paletteCache[url] = picked
    picked
}

/**
 * 调色板背景：底色压黑，再叠几块大小、长短轴、角度都不同的柔和色斑，
 * 叠出来是不规则的色块分布；每张封面构图固定，换歌才换。
 * animated=false 时完全不跑动画（浮层里用，省掉每帧重绘）。
 */
@Composable
fun PaletteBackground(
    colors: List<Long>,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val c0 by animateColorAsState(Color(colors.getOrElse(0) { 0xFF2B2B3A }), tween(700), label = "c0")
    val c1 by animateColorAsState(Color(colors.getOrElse(1) { 0xFF1A1A24 }), tween(700), label = "c1")
    val c2 by animateColorAsState(Color(colors.getOrElse(2) { 0xFF0B0B0F }), tween(700), label = "c2")
    val c3 by animateColorAsState(
        Color(colors.getOrElse(3) { colors.getOrElse(1) { 0xFF22222E } }),
        tween(700),
        label = "c3"
    )
    // 用配色本身当种子：同一首歌曲每次都是同一套形状，切歌才换构图
    val seed = remember(colors) {
        colors.fold(17) { acc, v -> acc * 31 + (v xor (v ushr 32)).toInt() }
    }
    if (animated) {
        AnimatedPalette(c0, c1, c2, c3, seed, modifier)
    } else {
        // 静态背景（根层就用这一档）：先把这套渐变离屏画成一张半分辨率小图，
        // 之后每帧只贴一张图。直接画 4 个大径向渐变意味着每帧全屏混合 4 次，
        // 是左右翻页时最主要的填充成本。
        StaticPalette(c0, c1, c2, c3, seed, modifier)
    }
}

@Composable
private fun AnimatedPalette(
    c0: Color,
    c1: Color,
    c2: Color,
    c3: Color,
    seed: Int,
    modifier: Modifier,
) {
    // 只驱动两个慢速值，在绘制阶段才读，不触发重组
    val drift by rememberInfiniteTransition(label = "paletteDrift").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    val sway by rememberInfiniteTransition(label = "paletteSway").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "sway",
    )
    Canvas(modifier.fillMaxSize()) {
        drawPalette(c0, c1, c2, c3, seed, drift, sway)
    }
}

@Composable
private fun StaticPalette(
    c0: Color,
    c1: Color,
    c2: Color,
    c3: Color,
    seed: Int,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val image = remember(c0, c1, c2, c3, seed, widthPx, heightPx) {
            rasterizePalette(c0, c1, c2, c3, seed, widthPx, heightPx)
        }
        if (image == null) {
            Canvas(Modifier.fillMaxSize()) { drawPalette(c0, c1, c2, c3, seed, 0f, 0f) }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(
                    image = image,
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                    filterQuality = FilterQuality.Low,
                )
            }
        }
    }
}

/** 把这套配色离屏光栅化成一张小图；色斑本身就是大块柔和渐变，缩到三成放大也看不出差别。 */
private fun rasterizePalette(
    c0: Color,
    c1: Color,
    c2: Color,
    c3: Color,
    seed: Int,
    widthPx: Float,
    heightPx: Float,
): ImageBitmap? {
    if (widthPx < 1f || heightPx < 1f) return null
    val w = (widthPx * 0.3f).toInt().coerceIn(1, 1200)
    val h = (heightPx * 0.3f).toInt().coerceIn(1, 2600)
    return runCatching {
        val bitmap = ImageBitmap(w, h)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = GraphicsCanvas(bitmap),
            size = Size(w.toFloat(), h.toFloat()),
        ) {
            drawPalette(c0, c1, c2, c3, seed, 0f, 0f)
        }
        bitmap
    }.getOrNull()
}

/** 底色 + 四个长短轴/角度各异的色斑 + 底部压暗；动画路径和离屏位图共用这一份构图。 */
private fun DrawScope.drawPalette(
    c0: Color,
    c1: Color,
    c2: Color,
    c3: Color,
    seed: Int,
    dx: Float,
    dy: Float,
) {
    drawRect(Color(0xFF0B0B0F))
    val rnd = kotlin.random.Random(seed)
    val blobs = listOf(c0, c1, c3, c2)
    blobs.forEachIndexed { index, color ->
        val dirX = if (index % 2 == 0) 1f else -1f
        val dirY = if (index < 2) 1f else -1f
        val cx = size.width * (0.10f + rnd.nextFloat() * 0.80f) + dx * size.width * 0.09f * dirX
        val cy = size.height * (0.04f + rnd.nextFloat() * 0.58f) + dy * size.height * 0.075f * dirY
        val radius = size.width * (0.48f + rnd.nextFloat() * 0.52f) * (1f + dx * 0.08f * dirX)
        // 每个色斑长短轴比和旋转角都不同，避免看成规整的圆
        val squash = 0.45f + rnd.nextFloat() * 0.75f
        val rotateDeg = rnd.nextFloat() * 360f
        val alpha = if (index == 0) 0.92f else 0.58f
        withTransform({
            rotate(rotateDeg, Offset(cx, cy))
            scale(1f, squash, Offset(cx, cy))
        }) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to color.copy(alpha = alpha),
                    0.55f to color.copy(alpha = alpha * 0.35f),
                    1f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }
    }
    // 下半部分压暗，保证歌名、进度条和按钮的字够清楚
    drawRect(
        brush = Brush.verticalGradient(
            0.42f to Color.Transparent,
            0.80f to Color(0xFF0B0B0F).copy(alpha = 0.5f),
            1f to Color(0xFF0B0B0F).copy(alpha = 0.82f),
        )
    )
}

