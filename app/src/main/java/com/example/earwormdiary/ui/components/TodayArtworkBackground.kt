package com.example.earwormdiary.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import coil.imageLoader
import coil.request.ImageRequest
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.LocalSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/** Cover atmosphere: bright artwork above, quiet text below, continuous color behind navigation. */
object TodayArtworkStyle {
    val base = Color(0xFF24262C)
    val foreground = Color.White
    val secondary = Color.White.copy(alpha = 0.88f)
    val glass = Color.White.copy(alpha = 0.12f)
    val selected = Color.White.copy(alpha = 0.2f)
    val border = Color.White.copy(alpha = 0.16f)
    val destructive = Color(0xFFFFDAD6)
}

private const val BACKDROP_SIZE = 96
data class TodayArtwork(val bitmap: ImageBitmap, val minimumScrim: Float)
private val backdropCache = LruCache<List<LocalSong>, TodayArtwork>(4)

@Composable
fun rememberTodayArtwork(record: DailyRecord?): TodayArtwork? {
    val context = LocalContext.current.applicationContext
    // Category edits do not decode or blur the same covers again.
    val songs = record?.songs.orEmpty().takeIf { songs -> songs.any { !it.isNone } }.orEmpty()
    var artwork by remember(songs) { mutableStateOf(backdropCache.get(songs)) }
    LaunchedEffect(context, songs) {
        if (songs.isEmpty() || artwork != null) return@LaunchedEffect
        artwork = createTodayArtwork(context, songs).also { backdropCache.put(songs, it) }
    }
    return artwork
}

@Composable
fun TodayArtworkBackground(artwork: TodayArtwork?, modifier: Modifier = Modifier) {
    Box(modifier.background(TodayArtworkStyle.base)) {
        Crossfade(targetState = artwork, animationSpec = spring(), label = "todayArtwork") { current ->
            val minimumScrim = current?.minimumScrim ?: 0f
            if (current != null) {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    // Stretch the already blurred square so every part of a multi-cover stays visible.
                    contentScale = ContentScale.FillBounds
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = max(0.42f, minimumScrim)),
                0.32f to Color.Black.copy(alpha = max(0.30f, minimumScrim)),
                0.63f to Color.Black.copy(alpha = max(0.62f, minimumScrim)),
                1f to Color.Black.copy(alpha = 0.82f)
            )))
        }
    }
}

/** Match the reserved system bars on older Android and restore their appearance on other pages. */
@Suppress("DEPRECATION")
@Composable
fun TodayArtworkSystemBars(artwork: TodayArtwork?, enabled: Boolean) {
    if (!enabled) return
    val context = LocalContext.current
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>().firstOrNull() ?: return
    val window = activity.window
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    DisposableEffect(window) {
        val statusColor = window.statusBarColor
        val navigationColor = window.navigationBarColor
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        onDispose {
            window.statusBarColor = statusColor
            window.navigationBarColor = navigationColor
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
        }
    }
    SideEffect {
        val bitmap = artwork?.bitmap?.asAndroidBitmap()
        val top = bitmap?.let { Color(it.getPixel(it.width / 2, 0)) } ?: TodayArtworkStyle.base
        val bottom = bitmap?.let { Color(it.getPixel(it.width / 2, it.height - 1)) } ?: TodayArtworkStyle.base
        window.statusBarColor = Color.Black.copy(alpha = max(0.42f, artwork?.minimumScrim ?: 0f))
            .compositeOver(top).toArgb()
        window.navigationBarColor = Color.Black.copy(alpha = 0.82f).compositeOver(bottom).toArgb()
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }
}

private suspend fun createTodayArtwork(context: Context, songs: List<LocalSong>): TodayArtwork {
    val covers = coroutineScope {
        songs.map { song -> async(Dispatchers.IO) {
            when {
                song.isText || song.isNone -> null
                song.albumArtUri.toString().startsWith("http") -> context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(song.albumArtUri.toString())
                        .size(200)
                        .allowHardware(false)
                        .build()
                ).drawable?.toBitmap()
                else -> loadLocalAudioCover(context, song.uri, song.lastModified)?.asAndroidBitmap()
            }
        } }.awaitAll()
    }
    return withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(BACKDROP_SIZE, BACKDROP_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val side = BACKDROP_SIZE.toFloat()
        canvas.drawColor(android.graphics.Color.LTGRAY)
        songs.forEachIndexed { index, song ->
            canvas.save()
            canvas.clipPath(recordCoverSegmentPath(Size(side, side), songs.size, index).asAndroidPath())
            val cover = covers[index]
            when {
                song.isText -> {
                    val (start, end) = textCoverColors(song.title)
                    paint.shader = LinearGradient(0f, 0f, side, side, start.toArgb(), end.toArgb(), Shader.TileMode.CLAMP)
                    canvas.drawPaint(paint)
                    paint.shader = null
                }
                cover != null -> {
                    val scale = max(side / cover.width, side / cover.height)
                    val center = segmentNormalizedCenter(songs.size, index)
                    val left = (side - cover.width * scale) * center.x
                    val top = (side - cover.height * scale) * center.y
                    canvas.drawBitmap(cover, null, RectF(left, top,
                        left + cover.width * scale, top + cover.height * scale), paint)
                }
            }
            canvas.restore()
        }
        currentCoroutineContext().ensureActive()
        try {
            gaussianBlur(bitmap)
        } finally {
            bitmap.recycle()
        }
    }
}

/** One small, separable Gaussian per cover change; works on API 26+ without RenderEffect. */
private suspend fun gaussianBlur(bitmap: Bitmap): TodayArtwork {
    val side = BACKDROP_SIZE
    val radius = 24
    val sigma = 12f
    val kernel = FloatArray(radius * 2 + 1) { offset ->
        val distance = (offset - radius).toFloat()
        exp(-distance * distance / (2f * sigma * sigma))
    }
    val sum = kernel.sum()
    kernel.indices.forEach { kernel[it] /= sum }
    val pixels = IntArray(side * side)
    val scratch = IntArray(pixels.size)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    repeat(2) { axis ->
        for (y in 0 until side) {
            currentCoroutineContext().ensureActive()
            for (x in 0 until side) {
                var red = 0f
                var green = 0f
                var blue = 0f
                kernel.forEachIndexed { index, weight ->
                    val sampleX = if (axis == 0) (x + index - radius).coerceIn(0, side - 1) else x
                    val sampleY = if (axis == 1) (y + index - radius).coerceIn(0, side - 1) else y
                    val color = pixels[sampleY * side + sampleX]
                    red += ((color shr 16) and 255) * weight
                    green += ((color shr 8) and 255) * weight
                    blue += (color and 255) * weight
                }
                scratch[y * side + x] = (255 shl 24) or (red.roundToInt().coerceIn(0, 255) shl 16) or
                    (green.roundToInt().coerceIn(0, 255) shl 8) or blue.roundToInt().coerceIn(0, 255)
            }
        }
        scratch.copyInto(pixels)
    }
    // Bound the brightest channel after the scrim to 40% sRGB. Even the secondary
    // white text then exceeds 4.5:1 contrast, including when scrolled over pale artwork.
    val brightestChannel = pixels.maxOf { color ->
        maxOf((color shr 16) and 255, (color shr 8) and 255, color and 255)
    } / 255f
    val minimumScrim = if (brightestChannel > 0.4f) 1f - 0.4f / brightestChannel else 0f
    return TodayArtwork(
        Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap(),
        minimumScrim
    )
}
