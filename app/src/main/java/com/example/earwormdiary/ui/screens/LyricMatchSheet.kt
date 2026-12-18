package com.example.earwormdiary.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.data.model.RemoteSongSource
import com.example.earwormdiary.data.model.SongSearchResult
import com.example.earwormdiary.data.network.NeteaseApi
import com.example.earwormdiary.data.network.QqMusicApi
import com.example.earwormdiary.ui.components.AlbumCover
import com.example.earwormdiary.utils.LocalLyricIndex
import com.example.earwormdiary.utils.LyricMatchLine
import com.example.earwormdiary.utils.matchingLyricLines
import com.example.earwormdiary.utils.prepareLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun highlightedLyrics(text: String, ranges: List<IntRange>): AnnotatedString {
    val color = MaterialTheme.colorScheme.tertiary
    return remember(text, ranges, color) {
        buildAnnotatedString {
            append(text)
            val highlight = SpanStyle(color = color, fontWeight = FontWeight.SemiBold)
            for (range in ranges) {
                if (!range.isEmpty() && range.first >= 0 && range.last < text.length) {
                    addStyle(highlight, range.first, range.last + 1)
                }
            }
        }
    }
}

private suspend fun loadMatches(
    song: LocalSong,
    query: String,
    index: LocalLyricIndex?
): List<LyricMatchLine>? = withContext(Dispatchers.Default) {
    val id = song.displayRemoteId
    val lyrics = when (song.remoteSource) {
        RemoteSongSource.NETEASE -> NeteaseApi.getLyrics(id ?: return@withContext null)
        RemoteSongSource.QQ_MUSIC -> QqMusicApi.getLyrics(id ?: return@withContext null)
        else -> return@withContext index?.matchesForTrack(song.uri.toString(), query)
    }
    if (lyrics.isEmpty()) return@withContext null
    matchingLyricLines(lyrics.map(::prepareLyrics), query)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricMatchSheet(
    result: SongSearchResult,
    query: String,
    index: LocalLyricIndex?,
    onDismiss: () -> Unit
) {
    val song = result.song
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var retry by remember { mutableIntStateOf(0) }
    var matches by remember(song.uri, query, retry) { mutableStateOf<List<LyricMatchLine>?>(null) }
    var unavailable by remember(song.uri, query, retry) { mutableStateOf(false) }
    LaunchedEffect(song.uri, query, retry) {
        val lines = try {
            loadMatches(song, query, index)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        unavailable = lines == null
        matches = lines.orEmpty()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surfaceDim
    ) {
        // 与耳虫卡片一样，独立窗口的系统栏也要跟随应用主题。
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val surface = MaterialTheme.colorScheme.surfaceDim
        SideEffect {
            if (window != null) {
                @Suppress("DEPRECATION")
                window.navigationBarColor = surface.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        val height = LocalConfiguration.current.screenHeightDp
        val lines = matches
        Column(
            Modifier.fillMaxWidth()
                .height((height * if (height < 500) 0.8f else 0.56f).dp)
                .padding(horizontal = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlbumCover(song, Modifier.size(56.dp).clip(MaterialTheme.shapes.medium))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = {
                    scope.launch {
                        state.hide()
                        if (!state.isVisible) onDismiss()
                    }
                }) {
                    Icon(Icons.Default.Close, contentDescription = "关闭歌词详情")
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("「$query」", modifier = Modifier.weight(1f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.tertiary)
                if (!lines.isNullOrEmpty()) {
                    Text("匹配 ${lines.size} 个位置", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            if (lines == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                    if (lines.isEmpty()) {
                        item {
                            Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    if (unavailable) "暂时无法获取完整歌词" else "完整歌词中没有直接匹配的内容",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                result.matchedLyricSnippet?.let { preview ->
                                    Text("搜索摘要", style = MaterialTheme.typography.labelMedium)
                                    Text(highlightedLyrics(preview, result.matchedLyricRanges))
                                }
                                if (unavailable) {
                                    TextButton(onClick = { retry++ }) { Text("重试") }
                                }
                            }
                        }
                    }
                    items(lines) { line ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(line.position, modifier = Modifier.widthIn(min = 44.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(highlightedLyrics(line.snippet.text, line.snippet.matchedRanges),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}
