package com.example.earwormdiary.utils

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.example.earwormdiary.data.model.LocalSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private const val MAX_LYRIC_FILES = 5000
private const val MAX_LYRIC_FILE_BYTES = 128 * 1024
private const val MAX_TOTAL_LYRIC_BYTES = 32 * 1024 * 1024
private const val LYRIC_CACHE_LIFETIME_MILLIS = 10 * 60 * 1000L

private data class CachedLyrics(
    val folderKey: String,
    val songs: List<LocalSong>,
    val index: LocalLyricIndex,
    val createdAt: Long
)

@Volatile
private var cachedLyrics: CachedLyrics? = null

private data class LyricDocumentUri(
    val treeUri: Uri,
    val documentId: String,
    val fileName: String
)

suspend fun scanLocalLyricFiles(
    context: Context,
    folderUris: List<Uri>,
    songs: List<LocalSong>
): LocalLyricIndex = withContext(Dispatchers.IO) {
    if (folderUris.isEmpty() || songs.isEmpty()) return@withContext LocalLyricIndex(emptyList(), emptyList())
    val folderKey = folderUris.map(Uri::toString).sorted().joinToString("|")
    cachedLyrics?.takeIf {
        it.folderKey == folderKey && it.songs == songs &&
            System.currentTimeMillis() - it.createdAt < LYRIC_CACHE_LIFETIME_MILLIS
    }?.let { return@withContext it.index }

    val lyricFiles = mutableListOf<LyricDocumentUri>()
    val audioFiles = mutableMapOf<String, String>()
    var scanComplete = true
    for (treeUri in folderUris) {
        currentCoroutineContext().ensureActive()
        try {
            collectLyricFiles(
                context, treeUri, DocumentsContract.getTreeDocumentId(treeUri), lyricFiles, audioFiles
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            scanComplete = false
            Log.w("LocalLyrics", "无法读取音乐目录", exception)
        }
    }

    val tracks = songs.map { song ->
        val key = song.uri.toString()
        LocalLyricTrack(key, song.title, audioFiles[key] ?: song.uri.lastPathSegment.orEmpty(), song.artist)
    }
    val documents = mutableListOf<LocalLyricDocument>()
    var totalBytes = 0
    coroutineScope {
        for (batch in lyricFiles.chunked(6)) {
            ensureActive()
            if (totalBytes >= MAX_TOTAL_LYRIC_BYTES) break
            val files = batch.map { file ->
                async {
                    try {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(file.treeUri, file.documentId)
                        context.contentResolver.openInputStream(uri)?.use(::readBoundedLyricFile)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll()
            for ((index, bytes) in files.withIndex()) {
                if (bytes == null || bytes.size > MAX_LYRIC_FILE_BYTES) continue
                totalBytes += bytes.size
                if (totalBytes > MAX_TOTAL_LYRIC_BYTES) break
                val lyrics = decodeLyrics(bytes)
                if (lyrics.isNotBlank()) documents += LocalLyricDocument(batch[index].fileName, lyrics)
            }
        }
    }
    val index = withContext(Dispatchers.Default) {
        LocalLyricIndex(documents, tracks) { ensureActive() }
    }
    currentCoroutineContext().ensureActive()
    if (scanComplete && index.songCount > 0 && documents.size == lyricFiles.size) {
        cachedLyrics = CachedLyrics(folderKey, songs, index, System.currentTimeMillis())
    }
    Log.d("LocalLyrics", "歌词文件 ${lyricFiles.size}，可读 ${documents.size}，关联歌曲 ${index.songCount}")
    index
}

private suspend fun collectLyricFiles(
    context: Context,
    treeUri: Uri,
    parentDocumentId: String,
    result: MutableList<LyricDocumentUri>,
    audioFiles: MutableMap<String, String>
) {
    if (result.size >= MAX_LYRIC_FILES) return
    val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
    val directory = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val cursor = context.contentResolver.query(childUri, projection, null, null, null) ?: return

    cursor.use { rows ->
        val idColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (rows.moveToNext() && result.size < MAX_LYRIC_FILES) {
            currentCoroutineContext().ensureActive()
            if (idColumn < 0) continue
            val documentId = rows.getString(idColumn) ?: continue
            val fileName = if (nameColumn >= 0) rows.getString(nameColumn).orEmpty() else ""
            val mimeType = if (mimeColumn >= 0) rows.getString(mimeColumn).orEmpty() else ""
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                collectLyricFiles(context, treeUri, documentId, result, audioFiles)
            } else if (fileName.endsWith(".lrc", ignoreCase = true)) {
                result += LyricDocumentUri(treeUri, documentId, "$directory/$fileName")
            } else {
                // 文档 ID 可能是纯数字，配对使用同一目录下查询到的显示名。
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                audioFiles[uri.toString()] = "$directory/$fileName"
            }
        }
    }
}

private fun readBoundedLyricFile(input: java.io.InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var remaining = MAX_LYRIC_FILE_BYTES + 1
    while (remaining > 0) {
        val readCount = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (readCount < 0) break
        output.write(buffer, 0, readCount)
        remaining -= readCount
    }
    return output.toByteArray()
}

private fun decodeLyrics(bytes: ByteArray): String {
    if (bytes.size >= 2) {
        val bom = (bytes[0].toInt() and 0xff) * 256 + (bytes[1].toInt() and 0xff)
        if (bom == 0xfffe || bom == 0xfeff) return bytes.toString(Charsets.UTF_16)
    }
    val charsets = listOfNotNull(Charsets.UTF_8, runCatching { Charset.forName("GB18030") }.getOrNull())
    for (charset in charsets) {
        val decoded = runCatching {
            charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        if (decoded != null) return decoded.removePrefix("\uFEFF")
    }
    return bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
}
