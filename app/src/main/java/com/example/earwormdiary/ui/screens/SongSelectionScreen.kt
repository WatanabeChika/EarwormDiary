package com.example.earwormdiary.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.data.model.RemoteSongSource
import com.example.earwormdiary.data.model.SongSearchMode
import com.example.earwormdiary.data.model.SongSearchResult
import com.example.earwormdiary.data.network.NeteaseApi
import com.example.earwormdiary.data.network.QqMusicApi
import com.example.earwormdiary.ui.components.AlbumCover
import com.example.earwormdiary.utils.LocalLyricIndex
import com.example.earwormdiary.utils.loadMusicFromCache
import com.example.earwormdiary.utils.scanLocalLyricFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val ONLINE_RESULT_LIMIT = 20

internal enum class OnlineSearchProvider(
    val label: String,
    val loadingLabel: String,
    val idHint: String
) {
    NETEASE(
        label = "网易云音乐",
        loadingLabel = "正在连接网易云音乐...",
        idHint = "没找到的话，可直接输入网易云歌曲或播客 ID 进行精确匹配。"
    ),
    QQ_MUSIC(
        label = "QQ 音乐",
        loadingLabel = "正在连接 QQ 音乐...",
        idHint = "没找到的话，可直接输入 QQ 音乐歌曲 ID 进行精确匹配。"
    )
}

internal fun resolveSearchProvider(
    query: String,
    localResultCount: Int?,
    requested: OnlineSearchProvider?,
    preferred: OnlineSearchProvider
): OnlineSearchProvider? = when {
    query.isBlank() || localResultCount == null -> null
    requested != null -> requested
    localResultCount == 0 -> preferred
    else -> null
}

private data class NetworkSearchResult(
    val songs: List<SongSearchResult>,
    val idMatchedKeys: Set<String>
)

@Composable
fun SongSelectionView(
    targetDate: java.time.LocalDate,
    folderUris: List<Uri>,
    allowNoneSelection: Boolean = true,
    excludedSongs: List<LocalSong> = emptyList(),
    onSongSelected: (LocalSong) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(SongSearchMode.SONG) }
    val query = searchQuery.trim()
    val mode = searchMode
    val focusManager = LocalFocusManager.current
    var details by remember(query, mode, folderUris) { mutableStateOf<SongSearchResult?>(null) }
    fun openDetails(result: SongSearchResult) {
        focusManager.clearFocus()
        details = result
    }
    val excludedSongKeys = remember(excludedSongs) { excludedSongs.map(::songSelectionKey).toSet() }
    var allSongs by remember(folderUris) { mutableStateOf<List<LocalSong>?>(null) }
    var lyricIndex by remember(folderUris) { mutableStateOf<LocalLyricIndex?>(null) }

    LaunchedEffect(folderUris) {
        allSongs = loadMusicFromCache(context)
    }

    // 输入变化只重查索引。扫描被取消时保留未加载状态，下次进入歌词模式会重新扫描。
    val songs = allSongs
    val needsLyrics = mode == SongSearchMode.LYRIC && query.isNotEmpty()
    // 在输入第一句歌词时可直接复用已经开始的本地扫描，清空或改词不重启扫描。
    LaunchedEffect(folderUris, songs, mode) {
        if (mode != SongSearchMode.LYRIC || songs == null || lyricIndex != null) return@LaunchedEffect
        lyricIndex = scanLocalLyricFiles(context, folderUris, songs)
    }
    details?.let { result ->
        LyricMatchSheet(result, query, lyricIndex, onDismiss = { details = null })
    }

    // null 表示本轮本地检索尚未完成，只有完成后的空列表才允许自动联网。
    val index = if (needsLyrics) lyricIndex else null
    var localResults by remember(query, mode, songs, excludedSongKeys) {
        mutableStateOf<List<SongSearchResult>?>(null)
    }
    LaunchedEffect(query, mode, songs, index, excludedSongKeys) {
        if (songs == null || (needsLyrics && index == null)) return@LaunchedEffect
        localResults = withContext(Dispatchers.Default) {
            if (index != null) {
                val byUri = songs.associateBy { it.uri.toString() }
                val searchContext = currentCoroutineContext()
                index.search(query) { searchContext.ensureActive() }.mapNotNull { match ->
                    val song = byUri[match.trackKey] ?: return@mapNotNull null
                    if (songSelectionKey(song) in excludedSongKeys) return@mapNotNull null
                    SongSearchResult(song, match.snippet.text, match.snippet.matchedRanges)
                }
            } else if (mode == SongSearchMode.SONG) {
                songs.filter {
                    songSelectionKey(it) !in excludedSongKeys && (query.isEmpty() ||
                        it.title.contains(query, ignoreCase = true) ||
                        it.artist.contains(query, ignoreCase = true))
                }.map(::SongSearchResult)
            } else {
                emptyList()
            }
        }
    }

    var preferredProvider by remember { mutableStateOf(OnlineSearchProvider.NETEASE) }
    var requestedProvider by remember(query, mode, folderUris, excludedSongKeys) {
        mutableStateOf<OnlineSearchProvider?>(null)
    }
    fun selectProvider(provider: OnlineSearchProvider) {
        preferredProvider = provider
        requestedProvider = provider
    }

    val localSongs = localResults
    val selectedProvider = resolveSearchProvider(query, localSongs?.size, requestedProvider, preferredProvider)
    var networkResult by remember(query, mode, selectedProvider, excludedSongKeys) {
        mutableStateOf<NetworkSearchResult?>(null)
    }
    LaunchedEffect(query, mode, selectedProvider, excludedSongKeys) {
        if (selectedProvider == null) return@LaunchedEffect
        try {
            val result = when (selectedProvider) {
                OnlineSearchProvider.NETEASE -> searchNetease(query, mode)
                OnlineSearchProvider.QQ_MUSIC -> searchQqMusic(query, mode)
            }
            currentCoroutineContext().ensureActive()
            val visibleSongs = result.songs
                .filterNot { songSelectionKey(it.song) in excludedSongKeys }
                .take(ONLINE_RESULT_LIMIT)
            val visibleMatchKeys = visibleSongs
                .map { networkSongKey(it.song) }
                .filter(result.idMatchedKeys::contains)
                .toSet()
            networkResult = NetworkSearchResult(visibleSongs, visibleMatchKeys)
            if (visibleSongs.isEmpty()) {
                Toast.makeText(context, "没有找到相关网络歌曲", Toast.LENGTH_SHORT).show()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            exception.printStackTrace()
            networkResult = NetworkSearchResult(emptyList(), emptySet())
        }
    }
    val online = networkResult
    val listState = rememberLazyListState()
    LaunchedEffect(query, mode) {
        listState.scrollToItem(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 16.dp)
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Default.Close, contentDescription = "取消")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "选择记录",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(if (searchMode == SongSearchMode.LYRIC) "输入记忆中的歌词片段" else "搜索歌名、歌手") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            shape = RoundedCornerShape(12.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SongSearchMode.entries.forEach { mode ->
                val selected = searchMode == mode
                Surface(
                    onClick = { searchMode = mode },
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (mode == SongSearchMode.SONG) "歌名/歌手" else "歌词",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (songs == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (allowNoneSelection) {
                        item(key = "special_none") {
                            SongListItem(
                                song = LocalSong.createNone(),
                                onClick = { onSongSelected(LocalSong.createNone()) }
                            )
                        }
                    }

                    if (searchQuery.isNotBlank() && searchMode == SongSearchMode.SONG) {
                        item(key = "special_text_${searchQuery}") {
                            val textSong = LocalSong.createText(searchQuery)
                            if (!excludedSongKeys.contains(songSelectionKey(textSong))) {
                                SongListItem(
                                    song = textSong,
                                    onClick = { onSongSelected(textSong) }
                                )
                            }
                        }
                    }

                    if (!localSongs.isNullOrEmpty()) {
                        item("local_header") {
                            Text(
                                text = if (mode == SongSearchMode.LYRIC) "本地歌词结果（${localSongs.size}）" else "本地结果",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                            )
                        }
                        items(localSongs, key = { songItemStableKey(it.song) }) { result ->
                            SongListItem(
                                song = result.song,
                                onClick = { onSongSelected(result.song) },
                                matchedLyricSnippet = result.matchedLyricSnippet,
                                matchedLyricRanges = result.matchedLyricRanges,
                                onDetails = if (needsLyrics) ({ openDetails(result) }) else null
                            )
                        }
                    }

                    if (query.isNotEmpty()) {
                        // 首项的稳定 key 会保持滚动位置，加载时不能让底部分隔线成为首项。
                        if (localSongs != null) {
                            item("network_divider") {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            }
                        }

                        if (localSongs == null) {
                            item("local_lyric_loading") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (needsLyrics) "正在搜索本地歌词..." else "正在搜索本地歌曲...",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else if (selectedProvider == null) {
                            item("network_search_action") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OnlineSearchProvider.entries.forEach { provider ->
                                        Surface(
                                            onClick = { selectProvider(provider) },
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.Cloud,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "${provider.label}搜索",
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (online == null) {
                            item("network_loading") {
                                val nextProvider = if (selectedProvider == OnlineSearchProvider.NETEASE) {
                                    OnlineSearchProvider.QQ_MUSIC
                                } else {
                                    OnlineSearchProvider.NETEASE
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (searchMode == SongSearchMode.LYRIC) {
                                            "${selectedProvider.label}正在搜索歌词..."
                                        } else {
                                            selectedProvider.loadingLabel
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Surface(
                                        onClick = { selectProvider(nextProvider) },
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Text(
                                            text = "切换音源",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            val networkSongs = online.songs
                            val idMatchedKeys = online.idMatchedKeys
                            item("network_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (searchMode == SongSearchMode.LYRIC) {
                                            "歌词结果（${selectedProvider.label}）"
                                        } else {
                                            "网络结果（${selectedProvider.label}）"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val nextProvider = if (selectedProvider == OnlineSearchProvider.NETEASE) {
                                        OnlineSearchProvider.QQ_MUSIC
                                    } else {
                                        OnlineSearchProvider.NETEASE
                                    }
                                    Surface(
                                        onClick = { selectProvider(nextProvider) },
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Text(
                                            text = "切换到 ${nextProvider.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }

                            if (networkSongs.isEmpty()) {
                                item("network_empty") {
                                    Text(
                                        text = "没有找到结果",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                                    )
                                }
                            } else {
                                items(networkSongs, key = { songItemStableKey(it.song) }) { searchResult ->
                                    val song = searchResult.song
                                    val isIdMatch = networkSongKey(song) in idMatchedKeys

                                    Column {
                                        if (isIdMatch) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Link,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = preciseMatchLabel(song),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }

                                        SongListItem(
                                            song = song,
                                            onClick = { onSongSelected(song) },
                                            matchedLyricSnippet = if (searchMode == SongSearchMode.LYRIC) {
                                                searchResult.matchedLyricSnippet
                                            } else {
                                                null
                                            },
                                            matchedLyricRanges = searchResult.matchedLyricRanges,
                                            onDetails = if (needsLyrics) ({ openDetails(searchResult) }) else null,
                                            backgroundColor = if (isIdMatch) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                    }
                                }

                                if (idMatchedKeys.isEmpty() && searchMode == SongSearchMode.SONG) {
                                    item("network_id_hint") {
                                        Text(
                                            text = selectedProvider.idHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SongListItem(
    song: LocalSong,
    onClick: () -> Unit,
    backgroundColor: Color = Color.Transparent,
    matchedLyricSnippet: String? = null,
    matchedLyricRanges: List<IntRange> = emptyList(),
    onDetails: (() -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        color = backgroundColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumCover(
                song = song,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
            )

            Column(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .weight(1f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (song.isText) {
                            Text(
                                text = "点击将其作为歌名记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (!song.isNone) {
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (onDetails != null) {
                        TextButton(onClick = onDetails) {
                            Text("详情", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                if (!matchedLyricSnippet.isNullOrBlank()) {
                    Text(
                        text = highlightedLyrics(matchedLyricSnippet, matchedLyricRanges),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private suspend fun searchNetease(query: String, mode: SongSearchMode): NetworkSearchResult = coroutineScope {
    val keywordSearch = async { NeteaseApi.searchSongResults(query, ONLINE_RESULT_LIMIT, mode) }
    val exactSong = if (mode == SongSearchMode.SONG && looksLikeNeteaseId(query)) {
        async { NeteaseApi.getSongDetail(query) }
    } else {
        null
    }
    val exactPodcast = if (mode == SongSearchMode.SONG && looksLikeNeteaseId(query)) {
        async { NeteaseApi.getPodcastDetail(query) }
    } else {
        null
    }

    val exactMatches = buildList {
        exactSong?.await()?.let { add(SongSearchResult(it)) }
        exactPodcast?.await()?.let { add(SongSearchResult(it)) }
    }
    val mergedSongs = dedupeNetworkResults(exactMatches + keywordSearch.await())

    NetworkSearchResult(
        songs = mergedSongs,
        idMatchedKeys = exactMatches.map { networkSongKey(it.song) }.toSet()
    )
}

private suspend fun searchQqMusic(query: String, mode: SongSearchMode): NetworkSearchResult = coroutineScope {
    val keywordSearch = async { QqMusicApi.searchSongResults(query, ONLINE_RESULT_LIMIT, mode) }
    val exactSong = if (mode == SongSearchMode.SONG && looksLikeQqMusicId(query)) {
        async { QqMusicApi.getSongDetail(query) }
    } else {
        null
    }

    // QQ 对部分普通英文关键词也会返回空的 track_info，不能标成 ID 命中。
    val exactMatches = listOfNotNull(exactSong?.await()?.takeIf {
        it.title.isNotBlank() && it.displayRemoteId.equals(query, ignoreCase = true)
    }?.let(::SongSearchResult))
    val mergedSongs = dedupeNetworkResults(exactMatches + keywordSearch.await())

    NetworkSearchResult(
        songs = mergedSongs,
        idMatchedKeys = exactMatches.map { networkSongKey(it.song) }.toSet()
    )
}

private fun dedupeNetworkResults(songs: List<SongSearchResult>): List<SongSearchResult> {
    val seenKeys = mutableSetOf<String>()
    return songs.filter { result -> seenKeys.add(networkSongKey(result.song)) }
}

private fun preciseMatchLabel(song: LocalSong): String {
    val remoteId = song.displayRemoteId ?: song.id.toString()
    return when (song.remoteSource) {
        RemoteSongSource.NETEASE -> "网易云歌曲 ID 精确匹配: $remoteId"
        RemoteSongSource.NETEASE_PODCAST -> "网易云播客 ID 精确匹配: $remoteId"
        RemoteSongSource.QQ_MUSIC -> "QQ 音乐 ID 精确匹配: $remoteId"
        else -> "ID 精确匹配: $remoteId"
    }
}

private fun looksLikeNeteaseId(query: String): Boolean {
    return query.all(Char::isDigit)
}

private fun looksLikeQqMusicId(query: String): Boolean {
    val trimmed = query.trim()
    return trimmed.length in 8..20 &&
        trimmed.all { it.isLetterOrDigit() } &&
        trimmed.any { it.isLetter() }
}

private fun songSelectionKey(song: LocalSong): String = com.example.earwormdiary.data.model.songHistoryKey(
    song.title, song.artist, song.isText, song.isNone
)

private fun songItemStableKey(song: LocalSong): String {
    return when {
        song.isNone -> "special:none"
        song.isText -> "special:text:${song.title.trim().lowercase()}"
        song.isRemote -> networkSongKey(song)
        else -> "local:${song.id}:${song.uri}"
    }
}

private fun networkSongKey(song: LocalSong): String {
    val source = song.remoteSource ?: "REMOTE"
    val remoteId = song.displayRemoteId ?: song.id.toString()
    return "$source:$remoteId"
}
