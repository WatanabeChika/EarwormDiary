package com.example.earwormdiary.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.scale
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Hardware blur on Android 12+, a small software-blurred snapshot on Android 8–11. */
@Composable
fun FrostedHistoryBackground(visible: Boolean, content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val radius = animateDpAsState(if (visible) 16.dp else 0.dp, label = "historyBackgroundBlur")
        // Read animation state in the layer phase: do not recompose the whole NavHost per frame.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val pixels = radius.value.toPx()
            renderEffect = if (pixels > 0f) BlurEffect(pixels, pixels, TileMode.Clamp) else null
            clip = true
        }) { content() }
    } else {
        val layer = rememberGraphicsLayer()
        var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
        val density = LocalDensity.current.density
        LaunchedEffect(visible) {
            snapshot = if (visible) {
                while (layer.size.width == 0 || layer.size.height == 0) withFrameNanos { }
                val bitmap = layer.toImageBitmap()
                withContext(Dispatchers.Default) { blurSnapshot(bitmap, density) }
            } else null
        }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }) { content() }
            if (visible) snapshot?.let {
                Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds)
            }
        }
    }
}

private fun blurSnapshot(source: ImageBitmap, density: Float): ImageBitmap {
    val width = source.width.coerceAtMost(320).coerceAtLeast(1)
    val scale = width.toFloat() / source.width.coerceAtLeast(1)
    val height = (source.height * scale).roundToInt().coerceAtLeast(1)
    val original = source.asAndroidBitmap()
    val readable = if (original.config == Bitmap.Config.HARDWARE) original.copy(Bitmap.Config.ARGB_8888, false)
        else original
    val bitmap = readable.scale(width, height, true)
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    if (readable !== original && readable !== bitmap) readable.recycle()
    if (bitmap !== original) bitmap.recycle()
    val scratch = IntArray(pixels.size)
    val radius = (16 * density * scale).roundToInt().coerceIn(2, 12)
    // Two separable box passes approximate a Gaussian at the downsampled resolution.
    fun pass(input: IntArray, output: IntArray, horizontal: Boolean) {
        val rows = if (horizontal) height else width
        val columns = if (horizontal) width else height
        fun offset(row: Int, column: Int) = if (horizontal) row * width + column else column * width + row
        val size = radius * 2 + 1
        for (row in 0 until rows) {
            var red = 0; var green = 0; var blue = 0
            fun add(column: Int, sign: Int) {
                val color = input[offset(row, column.coerceIn(0, columns - 1))]
                red += ((color shr 16) and 255) * sign
                green += ((color shr 8) and 255) * sign
                blue += (color and 255) * sign
            }
            for (column in -radius..radius) add(column, 1)
            for (column in 0 until columns) {
                output[offset(row, column)] = (255 shl 24) or ((red / size) shl 16) or
                    ((green / size) shl 8) or (blue / size)
                add(column - radius, -1)
                add(column + radius + 1, 1)
            }
        }
    }
    repeat(2) { pass(pixels, scratch, true); pass(scratch, pixels, false) }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}
