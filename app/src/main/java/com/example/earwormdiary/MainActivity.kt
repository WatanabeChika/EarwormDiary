package com.example.earwormdiary

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedCallback
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.UserInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.earwormdiary.data.local.CategoryStorage
import com.example.earwormdiary.data.local.RecordStorage
import com.example.earwormdiary.data.model.Category
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.HistoryCategoryEdit
import com.example.earwormdiary.data.model.buildSongHistories
import com.example.earwormdiary.data.model.recategorizeSongHistory
import com.example.earwormdiary.ui.components.SongHistorySheet
import com.example.earwormdiary.ui.components.preloadCalendarArtwork
import com.example.earwormdiary.ui.components.CategorySelectionDialog
import com.example.earwormdiary.ui.components.FrostedHistoryBackground
import com.example.earwormdiary.ui.components.TodayArtworkBackground
import com.example.earwormdiary.ui.components.TodayArtworkStyle
import com.example.earwormdiary.ui.components.TodayArtworkSystemBars
import com.example.earwormdiary.ui.components.rememberTodayArtwork
import com.example.earwormdiary.ui.components.UpwardDismissContainer
import com.example.earwormdiary.ui.components.UpwardDismissState
import com.example.earwormdiary.ui.screens.HistorySearchScreen
import com.example.earwormdiary.ui.screens.rememberHistorySearchState
import com.example.earwormdiary.ui.screens.CalendarScreen
import com.example.earwormdiary.ui.screens.CategoryManagementScreen
import com.example.earwormdiary.ui.screens.DataBackupScreen
import com.example.earwormdiary.ui.screens.LibrarySettingsScreen
import com.example.earwormdiary.ui.screens.SettingsMenuScreen
import com.example.earwormdiary.ui.screens.SongSelectionView
import com.example.earwormdiary.ui.screens.TodayScreen
import com.example.earwormdiary.ui.theme.DiaryArtworkTheme
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.example.earwormdiary.data.model.SongHistory

private const val EDIT_MODE_ADD = "add"
private const val EDIT_MODE_REPLACE = "replace"
private const val EDIT_MODE_REPLACE_ALL = "replace_all"

@Stable
private class DiaryState {
    val records = mutableStateMapOf<LocalDate, DailyRecord>()
    var categories by mutableStateOf(emptyList<Category>())
    var loaded by mutableStateOf(false)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppEntry()
        }
    }
}

@Composable
fun AppEntry() {
    DiaryArtworkTheme { DiaryAppContent() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiaryAppContent() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val navController = rememberNavController()
    val diary = remember { DiaryState() }
    LaunchedEffect(diary) {
        val (loadedRecords, loadedCategories) = withContext(Dispatchers.IO) {
            RecordStorage.loadRecords(context) to CategoryStorage.loadCategories(context)
        }
        Snapshot.withMutableSnapshot {
            diary.records.putAll(loadedRecords)
            diary.categories = loadedCategories
            diary.loaded = true
        }
    }
    if (!diary.loaded) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        return
    }
    val records = diary.records

    fun save() {
        RecordStorage.enqueueSave(context, records.toMap())
    }

    fun updateRecord(date: LocalDate, transform: (DailyRecord) -> DailyRecord?) {
        val currentRecord = records[date] ?: return
        val updatedRecord = transform(currentRecord)
        if (updatedRecord == null) {
            records.remove(date)
        } else {
            records[date] = updatedRecord
        }
        save()
    }

    var calendarSelectedDate by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<LocalDate, String>(
        save = { it.toString() }, restore = { LocalDate.parse(it) }
    )) { mutableStateOf(LocalDate.now()) }
    var calendarFocusRequest by rememberSaveable { mutableIntStateOf(0) }
    var calendarAppliedFocusRequest by remember { mutableIntStateOf(-1) }

    val prefs = remember { context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE) }
    val savedUris = remember {
        prefs.getStringSet("folder_uris", emptySet())?.map { it.toUri() } ?: emptyList()
    }
    var folderUris by remember { mutableStateOf(savedUris) }

    fun updateFolders(newUris: List<Uri>) {
        folderUris = newUris
        prefs.edit { putStringSet("folder_uris", newUris.map { it.toString() }.toSet()) }
    }

    val categories = diary.categories

    fun updateCategories(newCategories: List<Category>) {
        diary.categories = newCategories
        CategoryStorage.saveCategories(context, newCategories)
    }

    var selectedCategoryStatsId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryStatsSortByFrequency by rememberSaveable(selectedCategoryStatsId) { mutableStateOf(false) }

    val recordSnapshot = records.toMap()
    LaunchedEffect(recordSnapshot) {
        preloadCalendarArtwork(context, recordSnapshot, listOf(YearMonth.now()))
    }
    val histories by produceState(emptyList<SongHistory>(), recordSnapshot) {
        value = withContext(Dispatchers.Default) { buildSongHistories(recordSnapshot) }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination?.route
    val historySearchState = rememberHistorySearchState(histories, enabled = currentDestination == "history/search")
    val historySearchDismissState = remember { UpwardDismissState() }
    var historySongKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedHistory = histories.find { it.key == historySongKey }
    var historyPreloadDates by remember { mutableStateOf(emptyList<LocalDate>()) }
    LaunchedEffect(selectedHistory?.key, historyPreloadDates, recordSnapshot) {
        if (selectedHistory != null) {
            preloadCalendarArtwork(context, recordSnapshot, historyPreloadDates.map { YearMonth.from(it) }.distinct())
        }
    }
    val historySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var historyCategoryEdit by remember { mutableStateOf<HistoryCategoryEdit?>(null) }
    var historyJumpInProgress by remember { mutableStateOf(false) }
    // The exact source back-stack entry is retained until the user leaves the preview flow.
    var calendarReturnEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    val isCalendar = currentDestination == "calendar" || currentDestination == "calendar/history"
    val showBottomBar = currentDestination == "today" || isCalendar
    val todayRecord = records[LocalDate.now()]
    val todayArtwork = rememberTodayArtwork(todayRecord)
    TodayArtworkSystemBars(artwork = todayArtwork, enabled = true)

    fun invalidateCalendarReturn() {
        calendarReturnEntryId = null
    }

    fun navigateManually(route: String) {
        if (historyJumpInProgress || navController.currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
        invalidateCalendarReturn()
        if (navController.currentDestination?.route == "calendar/history") {
            // A manual action commits the preview as the normal calendar and drops the return chain.
            navController.navigate(if (route == "today") "today" else "calendar") {
                popUpTo("today")
                launchSingleTop = true
            }
            if (route != "calendar" && route != "today") navController.navigate(route)
        } else navController.navigateSingle(route)
    }

    fun navigateToSelection(date: LocalDate, mode: String, index: Int = -1) {
        navigateManually("selection/$date/$mode/$index")
    }

    fun closeHistorySearch() {
        if (!historyJumpInProgress && navController.currentDestination?.route == "history/search") {
            navController.popBackStack()
        }
    }

    fun openSongHistory(key: String) {
        if (historyJumpInProgress || navController.currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
        invalidateCalendarReturn()
        historyCategoryEdit = null
        historyPreloadDates = emptyList()
        historySongKey = key
    }

    fun returnFromCalendar() {
        if (historyJumpInProgress || navController.currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
        val sourceId = calendarReturnEntryId
        invalidateCalendarReturn()
        if (sourceId != null && navController.previousBackStackEntry?.id == sourceId) {
            navController.popBackStack()
        } else {
            navController.navigate("today") { popUpTo("today"); launchSingleTop = true }
        }
    }

    LaunchedEffect(currentDestination) {
        if (currentDestination != null && currentDestination != "settings/category" && currentDestination != "calendar/history") {
            selectedCategoryStatsId = null
        }
    }

    val topBarTitle = when {
        currentDestination == "today" -> "今日旋律"
        isCalendar -> "耳虫日历"
        currentDestination == "history/search" -> "搜索历史耳虫"
        currentDestination == "settings" -> "设置"
        currentDestination == "settings/library" -> "音乐库管理"
        currentDestination == "settings/category" -> "类别管理"
        currentDestination == "settings/backup" -> "数据导出与导入"
        currentDestination?.startsWith("selection") == true -> "选择歌曲"
        else -> "Daily Music"
    }

    val displayTopBarTitle = when {
        currentDestination == "settings/category" && selectedCategoryStatsId != null -> "类别统计"
        else -> topBarTitle
    }

    Box(Modifier.fillMaxSize()) {
    FrostedHistoryBackground(visible = selectedHistory != null && !historyJumpInProgress &&
        historySheetState.targetValue != SheetValue.Hidden) {
    // One stationary backdrop spans every destination and the navigation chrome.
    TodayArtworkBackground(artwork = todayArtwork, modifier = Modifier.fillMaxSize())
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            if (currentDestination?.startsWith("selection") != true && currentDestination != "history/search") {
                TopAppBar(
                    title = { Text(displayTopBarTitle) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    navigationIcon = {
                        // 如果是设置及其子页面，显示返回箭头
                        if (isCalendar && calendarReturnEntryId != null) {
                            IconButton(onClick = { returnFromCalendar() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回刚刚的列表")
                            }
                        } else if (currentDestination == "settings/library" ||
                            currentDestination == "settings/backup" ||
                            currentDestination == "settings/category") {
                            IconButton(onClick = {
                                if (currentDestination == "settings/category" && selectedCategoryStatsId != null) {
                                    selectedCategoryStatsId = null
                                } else {
                                    navController.popBackStack()
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                            }
                        } else if (currentDestination == "settings") {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                            }
                        }
                    },
                    actions = {
                        if (currentDestination == "settings/category" && selectedCategoryStatsId != null) {
                            IconButton(onClick = { categoryStatsSortByFrequency = !categoryStatsSortByFrequency }) {
                                Icon(Icons.Default.SwapVert, contentDescription = if (categoryStatsSortByFrequency)
                                    "切换为按最近出现排序" else "切换为按出现频次排序")
                            }
                        }
                        if (showBottomBar) {
                            IconButton(onClick = { navigateManually("history/search") }) {
                                Icon(Icons.Default.Search, contentDescription = "搜索历史耳虫")
                            }
                        }
                        if (showBottomBar) {
                            IconButton(onClick = { navigateManually("settings") }) {
                                Icon(Icons.Default.Settings, contentDescription = "设置")
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                CustomAnimatedBottomBar(
                    currentDestination = if (isCalendar) "calendar" else currentDestination,
                    immersive = true,
                    onNavigate = { route -> navigateManually(route) }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "today",
            modifier = Modifier.padding(innerPadding)
        ) {
            // ================== 今日页面 (Today) ==================
            composable(
                route = "today",
                enterTransition = {
                    when (initialState.destination.route) {
                        "calendar" -> slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(300))
                        else -> fadeIn(spring())
                    }
                },
                exitTransition = {
                    when (targetState.destination.route) {
                        "calendar" -> slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300))
                        else -> fadeOut(spring())
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize().onHorizontalSwipe(
                    onSwipeLeft = { navigateManually("calendar") }
                )) {
                    TodayScreen(
                        records = recordSnapshot,
                        categories = categories,
                        onAddSong = {
                            navigateToSelection(LocalDate.now(), EDIT_MODE_ADD)
                        },
                        onReplaceSong = { index ->
                            navigateToSelection(LocalDate.now(), EDIT_MODE_REPLACE, index)
                        },
                        onReplaceAllSongs = {
                            navigateToSelection(LocalDate.now(), EDIT_MODE_REPLACE_ALL)
                        },
                        onDeleteSong = { index ->
                            updateRecord(LocalDate.now()) { it.removeSong(index) }
                        },
                        onDeleteAllSongs = {
                            records.remove(LocalDate.now())
                            save()
                        },
                        onUpdateRecord = { updatedRecord ->
                            records[updatedRecord.date] = updatedRecord
                            save()
                        }
                    )
                }
            }

            // ================== 日历页面 (Calendar) ==================
            listOf("calendar", "calendar/history").forEach { calendarRoute ->
            composable(
                route = calendarRoute,
                enterTransition = {
                    when (initialState.destination.route) {
                        "today" -> slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300))
                        else -> if (calendarRoute == "calendar/history") EnterTransition.None else fadeIn(spring())
                    }
                },
                exitTransition = {
                    when (targetState.destination.route) {
                        "today" -> slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(300))
                        else -> fadeOut(spring())
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize().onHorizontalSwipe(
                    onSwipeRight = { navigateManually("today") }
                )) {
                    CalendarScreen(
                        records = recordSnapshot,
                        categories = categories,
                        selectedDate = calendarSelectedDate,
                        focusRequestId = calendarFocusRequest,
                        onFocusRequestApplied = { calendarAppliedFocusRequest = it },
                        onSongClick = ::openSongHistory,
                        onModalOpened = ::invalidateCalendarReturn,
                        onDateSelected = { calendarSelectedDate = it },
                        onAddSong = { date -> navigateToSelection(date, EDIT_MODE_ADD) },
                        onReplaceSong = { date, index ->
                            navigateToSelection(date, EDIT_MODE_REPLACE, index)
                        },
                        onReplaceAllSongs = { date ->
                            navigateToSelection(date, EDIT_MODE_REPLACE_ALL)
                        },
                        onDeleteSong = { date, index ->
                            updateRecord(date) { it.removeSong(index) }
                        },
                        onRemoveRecord = { date ->
                            records.remove(date)
                            save()
                        },
                        onCopyRecord = { sourceDate, targetDate ->
                            val sourceRecord = records[sourceDate]
                            if (sourceRecord != null) {
                                records[targetDate] = sourceRecord.copy(date = targetDate)
                                save()
                            }
                        },
                        onUpdateRecord = { updatedRecord ->
                            records[updatedRecord.date] = updatedRecord
                            save()
                        }
                    )
                }
            }
            }

            composable(
                route = "history/search",
                enterTransition = { slideInVertically(tween(300)) { -it } },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = {
                    val dragOffset = historySearchDismissState.offsetY.roundToInt()
                    slideOutVertically(tween(300)) { -it - dragOffset }
                }
            ) {
                LaunchedEffect(Unit) { historySearchDismissState.reset() }
                UpwardDismissContainer(historySearchDismissState, ::closeHistorySearch) {
                    HistorySearchScreen(historySearchState, categories, ::openSongHistory, ::closeHistorySearch)
                }
            }

            // ================== 设置主菜单 ==================
            composable(
                route = "settings",
                enterTransition = {
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300))
                },
                exitTransition = {
                    val targetRoute = targetState.destination.route
                    if (targetRoute?.startsWith("settings/") == true) {
                        fadeOut(spring())
                    } else {
                        slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(300))
                    }
                },
                popEnterTransition = {
                    val initialRoute = initialState.destination.route
                    if (initialRoute?.startsWith("settings/") == true) {
                        fadeIn(spring())
                    } else {
                        slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300))
                    }
                }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .onHorizontalSwipe(onSwipeRight = { navController.popBackStack() }),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsMenuScreen(
                        onNavigateToLibrary = { navController.navigate("settings/library") },
                        onNavigateToCategory = { navController.navigate("settings/category") },
                        onNavigateToBackup = { navController.navigate("settings/backup") }
                    )
                }
            }

            // ================== 设置/音乐库 (子菜单) ==================
            composable(
                route = "settings/library",
                enterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                },
                exitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .onHorizontalSwipe(onSwipeRight = {
                            if (selectedCategoryStatsId != null) {
                                selectedCategoryStatsId = null
                            } else {
                                navController.popBackStack()
                            }
                        }),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LibrarySettingsScreen(
                        folderUris = folderUris,
                        records = recordSnapshot,
                        onAddFolder = { uri ->
                            if (!folderUris.contains(uri)) updateFolders(
                                folderUris + uri
                            )
                        },
                        onRemoveFolder = { uri -> updateFolders(folderUris - uri) },
                        onRecordsUpdated = { updatedRecords ->
                            Snapshot.withMutableSnapshot {
                                records.clear()
                                records.putAll(updatedRecords)
                            }
                            save()
                        }
                    )
                }
            }

            // ================== 设置/导出 (子菜单) ==================
            composable(
                route = "settings/backup",
                enterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                },
                exitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .onHorizontalSwipe(onSwipeRight = {
                            if (selectedCategoryStatsId != null) {
                                selectedCategoryStatsId = null
                            } else {
                                navController.popBackStack()
                            }
                        }),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DataBackupScreen(
                        records = recordSnapshot,
                        categories = categories,
                        onImportRecords = { newRecords ->
                            // 合并数据：将导入的记录 put 到现有 map 中
                            records.putAll(newRecords)
                            save()
                        },
                        onCategoriesChanged = { newCategories ->
                            updateCategories(newCategories)
                        }
                    )
                }
            }

            // ================== 设置/类别管理 ==================
            composable(
                route = "settings/category",
                enterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                },
                exitTransition = {
                    if (targetState.destination.route == "calendar/history") ExitTransition.None
                    else slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(300)
                    )
                },
                popEnterTransition = {
                    if (initialState.destination.route == "calendar/history") EnterTransition.None
                    else slideInHorizontally(tween(300)) { it }
                }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .onHorizontalSwipe(onSwipeRight = {
                            if (selectedCategoryStatsId != null) {
                                selectedCategoryStatsId = null
                            } else {
                                navController.popBackStack()
                            }
                        }),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CategoryManagementScreen(
                        categories = categories,
                        records = recordSnapshot,
                        selectedCategoryId = selectedCategoryStatsId,
                        onSelectedCategoryIdChange = { if (!historyJumpInProgress) selectedCategoryStatsId = it },
                        onCategoriesChanged = { updateCategories(it) },
                        onSongClick = ::openSongHistory,
                        sortByFrequency = categoryStatsSortByFrequency,
                        histories = histories
                    )
                }
            }

            // ================== 检索页面 (Selection) ==================
            composable(
                route = "selection/{date}/{mode}/{index}",
                arguments = listOf(
                    navArgument("date") { type = NavType.StringType },
                    navArgument("mode") { type = NavType.StringType },
                    navArgument("index") { type = NavType.IntType }
                ),
                enterTransition = {
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(350))
                },
                exitTransition = {
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(240))
                },
                popExitTransition = {
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(240))
                }
            ) { backStackEntry ->
                val dateString = backStackEntry.arguments?.getString("date") ?: LocalDate.now().toString()
                val targetDate = LocalDate.parse(dateString)
                val mode = backStackEntry.arguments?.getString("mode") ?: EDIT_MODE_ADD
                val targetIndex = backStackEntry.arguments?.getInt("index") ?: -1
                val currentRecord = records[targetDate]
                val isAppendingToExistingRecord = mode == EDIT_MODE_ADD && currentRecord != null

                PullToDismissContainer(
                    onDismiss = { navController.popBackStack() }
                ) {
                    SongSelectionView(
                        targetDate = targetDate,
                        folderUris = folderUris,
                        allowNoneSelection = !isAppendingToExistingRecord,
                        excludedSongs = if (isAppendingToExistingRecord) currentRecord.songs else emptyList(),
                        onSongSelected = { song ->
                            val updatedRecord = when (mode) {
                                EDIT_MODE_ADD -> {
                                    if (currentRecord == null) {
                                        DailyRecord.single(targetDate, song)
                                    } else if (currentRecord.canAddMore && currentRecord.entries.none { it.song.isNone }) {
                                        currentRecord.addSong(song)
                                    } else {
                                        currentRecord
                                    }
                                }
                                EDIT_MODE_REPLACE -> {
                                    val currentRecord = records[targetDate]
                                    if (currentRecord != null && targetIndex in currentRecord.entries.indices) {
                                        currentRecord.replaceSong(targetIndex, song)
                                    } else {
                                        DailyRecord.single(targetDate, song)
                                    }
                                }
                                EDIT_MODE_REPLACE_ALL -> DailyRecord.single(targetDate, song)
                                else -> DailyRecord.single(targetDate, song)
                            }
                            records[targetDate] = updatedRecord
                            save()
                            navController.popBackStack()
                        },
                        onCancel = { navController.popBackStack() }
                    )
                }
            }
        }
    }
    }
    // This blocker remains above every destination and all chrome for the complete hand-off.
    if (historyJumpInProgress) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        })
    }
    }

    if (currentDestination == "calendar/history" || historyJumpInProgress) {
        BackHandler { returnFromCalendar() }
    }
    selectedHistory?.let { history ->
        SongHistorySheet(
            history = history,
            categories = categories,
            sheetState = historySheetState,
            enabled = !historyJumpInProgress,
            onDismiss = { if (!historyJumpInProgress) { historySongKey = null; historyCategoryEdit = null } },
            onEditCategory = { if (!historyJumpInProgress) historyCategoryEdit = it },
            onVisibleDatesChanged = { historyPreloadDates = it },
            onDateSelected = { date ->
                if (!historyJumpInProgress) {
                    // Capture the source before suspension; only this coroutine may complete the jump.
                    val source = navController.currentBackStackEntry
                    val fromCalendar = source?.destination?.route == "calendar" ||
                        source?.destination?.route == "calendar/history"
                    historyJumpInProgress = true
                    historyCategoryEdit = null
                    // Register synchronously, before the next Compose frame can install its blocker.
                    val backLock = object : OnBackPressedCallback(true) {
                        override fun handleOnBackPressed() = Unit
                    }
                    backDispatcher?.addCallback(backLock)
                    val focusRequest = calendarFocusRequest + 1
                    if (!fromCalendar) {
                        calendarSelectedDate = date
                        calendarFocusRequest = focusRequest
                        calendarReturnEntryId = source?.id
                        navController.navigate("calendar/history") { launchSingleTop = true }
                    }
                    scope.launch {
                        try {
                            do {
                                try {
                                    historySheetState.hide()
                                } catch (interrupted: CancellationException) {
                                    // A simultaneous scrim dismissal also hides the sheet. Finish the
                                    // same hand-off, while still respecting Activity/scope cancellation.
                                    currentCoroutineContext().ensureActive()
                                }
                            } while (historySheetState.isVisible)
                            historySongKey = null
                            // Keep the month change visible when jumping inside the existing calendar.
                            // A deep source prepares its new calendar while the sheet is closing.
                            if (fromCalendar) {
                                calendarSelectedDate = date
                                calendarFocusRequest = focusRequest
                            }
                            // Wait for navigation/animation to resume before accepting another action.
                            snapshotFlow { navController.currentBackStackEntry }
                                .first { it?.destination?.route == "calendar" || it?.destination?.route == "calendar/history" }
                                ?.lifecycle?.currentStateFlow?.first { it == Lifecycle.State.RESUMED }
                            snapshotFlow { calendarAppliedFocusRequest }.first { it == focusRequest }
                        } finally {
                            backLock.remove()
                            historyJumpInProgress = false
                        }
                    }
                }
            }
        )
        historyCategoryEdit?.let { target ->
            CategorySelectionDialog(
                categories = categories,
                currentCategoryId = target.fromCategoryId,
                title = if (target.date == null) "修改使用此类别的全部记录" else "修改 ${target.date} 的类别",
                onCategorySelected = { categoryId ->
                    records.putAll(recategorizeSongHistory(records, history.key, target, categoryId))
                    save()
                    historyCategoryEdit = null
                },
                onDismissRequest = { historyCategoryEdit = null }
            )
        }
    }
}

@Composable
fun CustomAnimatedBottomBar(
    currentDestination: String?,
    immersive: Boolean = false,
    onNavigate: (String) -> Unit
) {
    val selectedIndex = if (currentDestination == "calendar") 1 else 0
    val items = listOf(
        Triple("today", "今日", Icons.Default.Home),
        Triple("calendar", "日历", Icons.Default.DateRange)
    )

    Surface(
        color = if (immersive) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = if (immersive) 0.dp else 3.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(80.dp)
        ) {
            val targetBias = if (selectedIndex == 0) -1f else 1f
            val animatedBias by animateFloatAsState(
                targetValue = targetBias,
                animationSpec = tween(durationMillis = 300),
                label = "bias"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .fillMaxHeight()
                    .align(BiasAlignment(animatedBias, 0f))
                    .padding(vertical = 12.dp, horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            color = if (immersive) TodayArtworkStyle.selected else MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.extraLarge
                        )
                )
            }

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, (route, label, icon) ->
                    val isSelected = selectedIndex == index
                    val contentColor = if (immersive) {
                        if (isSelected) TodayArtworkStyle.foreground else TodayArtworkStyle.secondary
                    } else if (isSelected)
                        MaterialTheme.colorScheme.onSecondaryContainer
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onNavigate(route) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = contentColor
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

fun NavController.navigateSingle(route: String) {
    if (this.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        val currentRoute = this.currentDestination?.route
        if (currentRoute != route) {
            if (route == "today" || route == "calendar") {
                this.navigate(route) {
                    popUpTo("today") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            } else {
                this.navigate(route)
            }
        }
    }
}

fun Modifier.onHorizontalSwipe(
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    threshold: Float = 50f
): Modifier = pointerInput(onSwipeLeft, onSwipeRight, threshold) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull()

            if (change != null && change.changedToDown()) {
                var dragTotalX = 0f
                var dragTotalY = 0f
                var isHorizontalLocked = false
                var isVerticalLocked = false

                do {
                    val moveEvent = awaitPointerEvent()
                    val moveChange = moveEvent.changes.firstOrNull() ?: break

                    if (moveChange.positionChange() != Offset.Zero) {
                        val delta = moveChange.positionChange()
                        dragTotalX += delta.x
                        dragTotalY += delta.y

                        if (!isHorizontalLocked && !isVerticalLocked) {
                            if (dragTotalX.absoluteValue > dragTotalY.absoluteValue + 5f) {
                                isHorizontalLocked = true
                            } else if (dragTotalY.absoluteValue > dragTotalX.absoluteValue + 5f) {
                                isVerticalLocked = true
                            }
                        }

                        if (isHorizontalLocked) {
                            moveChange.consume()
                        }
                    }
                } while (moveEvent.changes.any { it.pressed })

                if (isHorizontalLocked) {
                    if (dragTotalX > threshold && onSwipeRight != null) {
                        onSwipeRight()
                    } else if (dragTotalX < -threshold && onSwipeLeft != null) {
                        onSwipeLeft()
                    }
                }
            }
        }
    }
}

@Composable
fun PullToDismissContainer(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var offsetY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val dismissThreshold = with(density) { 80.dp.toPx() }

    var isDismissed by remember { mutableStateOf(false) }

    fun performDismiss() {
        if (!isDismissed) {
            isDismissed = true
            onDismiss()
        }
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (offsetY > 0) {
                    val newOffset = (offsetY + available.y).coerceAtLeast(0f)
                    val consumed = offsetY - newOffset
                    offsetY = newOffset
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == UserInput && available.y > 0) {
                    offsetY += available.y
                    return available
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (offsetY > dismissThreshold) {
                    performDismiss()
                } else {
                    offsetY = 0f
                }
                return super.onPostFling(consumed, available)
            }
        }
    }

    val releaseListenerModifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.all { !it.pressed }) {
                    if (offsetY > dismissThreshold) {
                        performDismiss()
                    } else if (offsetY > 0) {
                        offsetY = 0f
                    }
                }
            }
        }
    }

    val animatedOffset by animateFloatAsState(
        targetValue = offsetY,
        animationSpec = tween(durationMillis = 300),
        label = "offset"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
            .then(releaseListenerModifier)
            .offset { IntOffset(0, animatedOffset.roundToInt()) }
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()
    }
}
