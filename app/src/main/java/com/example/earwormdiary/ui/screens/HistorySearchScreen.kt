package com.example.earwormdiary.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.Category
import com.example.earwormdiary.data.model.SongHistory
import com.example.earwormdiary.ui.components.SongRecordCard
import com.example.earwormdiary.utils.HistorySearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest

@Stable
class HistorySearchState(
    private val queryState: MutableState<String>,
    private val focusState: MutableState<Boolean>,
    val listState: LazyListState,
    private val resultState: State<List<SongHistory>?>,
    private val scope: CoroutineScope
) {
    var query: String
        get() = queryState.value
        set(value) {
            queryState.value = value
            scope.launch { listState.scrollToItem(0) }
        }
    var didRequestFocus: Boolean
        get() = focusState.value
        set(value) { focusState.value = value }
    val results: List<SongHistory>? get() = resultState.value
}

/** Lives in AppEntry so neither the data nor scroll position is rebuilt for a calendar visit. */
@Composable
fun rememberHistorySearchState(histories: List<SongHistory>, enabled: Boolean = true): HistorySearchState {
    val query = rememberSaveable { mutableStateOf("") }
    val focused = rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val results = remember { mutableStateOf<List<SongHistory>?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val search by produceState<HistorySearch?>(null, enabled) {
        if (enabled && value == null) value = withContext(Dispatchers.IO) { HistorySearch.load(context) }
    }
    var cachedIndex by remember { mutableStateOf<Pair<List<SongHistory>, Map<String, List<String>>>?>(null) }
    LaunchedEffect(histories, search, enabled) {
        if (!enabled) return@LaunchedEffect
        val readySearch = search ?: return@LaunchedEffect
        val index = cachedIndex?.takeIf { it.first === histories }?.second ?: withContext(Dispatchers.Default) {
            histories.associate { it.key to readySearch.terms(it.song.title, it.song.artist) }
        }
        cachedIndex = histories to index
        snapshotFlow { query.value }.collectLatest { input ->
            results.value = withContext(Dispatchers.Default) {
                val matches = readySearch.matcher(input)
                histories.filter { matches(index[it.key].orEmpty()) }
            }
        }
    }
    return remember { HistorySearchState(query, focused, listState, results, scope) }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HistorySearchScreen(
    state: HistorySearchState,
    categories: List<Category>,
    onSongClick: (String) -> Unit,
    onClose: () -> Unit
) {
    val query = state.query
    val results = state.results
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (!state.didRequestFocus) {
            focusRequester.requestFocus()
            state.didRequestFocus = true
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopAppBar(
                title = { Text("搜索历史耳虫") },
                navigationIcon = {
                    IconButton(onClick = { keyboard?.hide(); onClose() }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭历史搜索")
                    }
                },
                // AppEntry's content already reserves the system-bar insets.
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
            OutlinedTextField(
                value = query,
                onValueChange = { state.query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                    .focusRequester(focusRequester),
                placeholder = { Text("搜索歌名或歌手", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = {
                        state.query = ""
                    }) { Icon(Icons.Default.Close, contentDescription = "清空搜索") }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
            )
            Text(
                if (results == null) "正在整理历史耳虫…" else "${results.size} 首历史耳虫 · 仅检索本地记录",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (results == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (results.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp)
                    .scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
                    contentAlignment = Alignment.Center) {
                    Text(if (query.isBlank()) "记录第一首耳虫后，就可以在这里找到它。" else "没有找到匹配的历史耳虫，试试歌名或歌手的部分文字。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(state = state.listState, modifier = Modifier.weight(1f).testTag("history-search-results"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(results, key = { it.key }) { history ->
                        SongRecordCard(
                            date = history.latest.date, entry = history.latest.entry, categories = categories,
                            categoryIds = history.categoryIds, appearanceCount = history.count,
                            highlightDate = true,
                            onClick = { keyboard?.hide(); onSongClick(history.key) }
                        )
                    }
                }
            }
        }
    }
}
