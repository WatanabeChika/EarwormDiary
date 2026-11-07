package com.example.earwormdiary.ui.components

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.earwormdiary.data.model.LocalSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

// Keep the original calendar preload budget so adjacent months can stay warm together.
private val coverCacheSizeKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
val bitmapCache = object : LruCache<String, ImageBitmap>(coverCacheSizeKb) {
    override fun sizeOf(key: String, value: ImageBitmap): Int {
        return (value.width * value.height * 4) / 1024
    }
}
private val missingCovers = LruCache<String, Boolean>(128)
private val coverLocks = Array(16) { Mutex() }
private val coverDecoders = Semaphore(2)
private fun coverKey(uri: Uri, lastModified: Long) = "$uri#$lastModified"

suspend fun loadLocalAudioCover(
    context: android.content.Context,
    uri: Uri,
    lastModified: Long = 0L
): ImageBitmap? = withContext(Dispatchers.IO) {
    val key = coverKey(uri, lastModified)
    coverLocks[(key.hashCode() and Int.MAX_VALUE) % coverLocks.size].withLock {
        bitmapCache.get(key)?.let { return@withContext it }
        if (missingCovers.get(key) == true) return@withContext null
        val bitmap = coverDecoders.withPermit { decodeLocalAudioCover(context, uri) }
        if (bitmap != null) bitmapCache.put(key, bitmap) else missingCovers.put(key, true)
        bitmap
    }
}

private fun decodeLocalAudioCover(context: android.content.Context, uri: Uri): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val embeddedPicture = retriever.embeddedPicture
        if (embeddedPicture != null) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(embeddedPicture, 0, embeddedPicture.size, options)
            options.inSampleSize = calculateInSampleSize(options, 200, 200)
            options.inJustDecodeBounds = false
            return BitmapFactory
                .decodeByteArray(embeddedPicture, 0, embeddedPicture.size, options)
                ?.asImageBitmap()
        }
    } catch (e: Exception) {
        e.printStackTrace()
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
    return null
}

fun calculateInSampleSize(
    options: BitmapFactory.Options,
    reqWidth: Int,
    reqHeight: Int
): Int {
    val (height, width) = options.run { outHeight to outWidth }
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize
}

@Composable
fun AlbumCover(
    song: LocalSong,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    cropAlignment: Alignment = Alignment.Center,
    compactTextCover: Boolean = false
) {
    if (song.isNone) {
        Box(
            modifier = modifier.background(Color(0xFFE0E0E0)),
            contentAlignment = cropAlignment
        ) {
            Icon(
                Icons.Default.Block,
                contentDescription = "无",
                tint = Color.Gray,
                modifier = Modifier.fillMaxSize(0.5f)
            )
        }
        return
    }

    if (song.isText) {
        val (color1, color2) = textCoverColors(song.title)
        val displayText = if (compactTextCover) {
            firstDisplayCharacter(song.title)
        } else {
            song.title
        }
        Box(
            modifier = modifier.background(Brush.linearGradient(listOf(color1, color2))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayText,
                style = if (compactTextCover) {
                    MaterialTheme.typography.titleMedium.copy(lineHeight = 16.sp)
                } else {
                    MaterialTheme.typography.titleSmall
                },
                fontWeight = FontWeight.Bold,
                color = Color.DarkGray,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(if (compactTextCover) 2.dp else 10.dp),
                maxLines = if (compactTextCover) 1 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    val context = LocalContext.current
    val isNetwork = song.albumArtUri.toString().startsWith("http")

    Box(
        modifier = modifier.background(Color.LightGray),
        contentAlignment = cropAlignment
    ) {
        if (isNetwork) {
            AsyncImage(
                model = remember(context, song.albumArtUri) { ImageRequest.Builder(context)
                    .data(song.albumArtUri.toString())
                    .crossfade(true)
                    .build() },
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = cropAlignment
            )
        } else {
            val cacheKey = coverKey(song.uri, song.lastModified)
            var bitmap by remember(cacheKey) { mutableStateOf(bitmapCache.get(cacheKey)) }

            LaunchedEffect(cacheKey) {
                if (bitmap == null) {
                    bitmap = loadLocalAudioCover(context, song.uri, song.lastModified)
                }
            }

            if (bitmap != null) {
                Image(
                    painter = BitmapPainter(bitmap!!),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = cropAlignment
                )
            } else {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White)
            }
        }
    }
}

internal fun textCoverColors(title: String): Pair<Color, Color> {
    val hash = title.hashCode()
    return Color(0xFF80DEEA.toInt() + (hash % 0x002222)) to
        Color(0xFFFFF59D.toInt() - (hash % 0x001111))
}

private fun firstDisplayCharacter(text: String): String {
    return text.firstOrNull { !it.isWhitespace() }?.toString() ?: "?"
}
