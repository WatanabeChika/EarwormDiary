package com.example.earwormdiary.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.*
import com.example.earwormdiary.ui.components.*
import com.example.earwormdiary.ui.screens.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Isolated Compose fixtures: these tests never read or overwrite the user's stored records. */
@OptIn(ExperimentalMaterial3Api::class)
class HistoryInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val category = Category("active", "焦点")
    private val archived = Category("archived", "旧分类", archived = true)

    private fun history(index: Int, categoryId: String? = category.id): SongHistory {
        val song = LocalSong.createText("回响 $index")
        return SongHistory(song.historyKey(), listOf(SongOccurrence(
            LocalDate.of(2026, 10, 15).minusDays(index.toLong()), RecordEntry(song, categoryId))))
    }

    @Test fun tapOutsideSheetDismissesWithoutSwiping() {
        var dismissed = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize())
                var visible by remember { mutableStateOf(true) }
                if (visible) SongHistorySheet(history(0), listOf(category),
                    rememberModalBottomSheetState(skipPartiallyExpanded = true), true,
                    onDismiss = { visible = false; dismissed = true }, onDateSelected = {}, onEditCategory = {})
            }
        }
        compose.onNodeWithText("点类别批量修改 · 点日期回到日历").assertExists()
        // Dispatch an actual pointer tap to the dialog's uncovered area, rather than invoking semantics.
        compose.onNode(isDialog()).performTouchInput { click(Offset(centerX, height * 0.1f)) }
        compose.waitUntil(5_000) { dismissed }
        compose.onNodeWithText("点类别批量修改 · 点日期回到日历").assertDoesNotExist()
    }

    @Test fun archivedCategoryUsesIconAndCannotChooseUncategorized() {
        compose.setContent {
            MaterialTheme { HistoryCategoryChip(archived.id, listOf(archived)) }
        }
        compose.onNodeWithText("旧分类").assertExists()
        compose.onNodeWithText("已归档", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("已归档类别").assertExists()
    }

    @Test fun categoryPickerOffersOnlyActiveCategories() {
        var chosen: String? = null
        compose.setContent {
            MaterialTheme { CategorySelectionDialog(listOf(category, archived), null,
                onCategorySelected = { chosen = it }, onDismissRequest = {}) }
        }
        compose.onNodeWithText("未分类").assertDoesNotExist()
        compose.onNodeWithText("旧分类").assertDoesNotExist()
        compose.onNodeWithText("焦点").performClick()
        compose.runOnIdle { assertEquals(category.id, chosen) }
    }

    @Test fun searchPlaceholderStaysOnOneLineAndCloseSharesTitleRow() {
        var closed = false
        compose.setContent {
            val state = HistorySearchState(remember { mutableStateOf("") }, remember { mutableStateOf(true) },
                rememberLazyListState(), remember { mutableStateOf(emptyList()) }, rememberCoroutineScope())
            MaterialTheme { HistorySearchScreen(state, listOf(category), {}, { closed = true }) }
        }
        compose.onNodeWithText("搜索歌名或歌手", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                assertTrue(getLayout(layouts))
                assertEquals(1, layouts.single().lineCount)
            }
        val title = compose.onNodeWithText("搜索历史耳虫").fetchSemanticsNode().boundsInRoot
        val close = compose.onNodeWithContentDescription("关闭历史搜索").fetchSemanticsNode().boundsInRoot
        assertTrue(abs(title.center.y - close.center.y) <= with(compose.density) { 8.dp.toPx() })
        compose.onNodeWithContentDescription("关闭历史搜索").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun continuingPastListEndDismissesButOrdinaryScrollDoesNot() {
        var dismissed = 0
        val histories = (0 until 20).map(::history)
        compose.setContent {
            val state = HistorySearchState(remember { mutableStateOf("") }, remember { mutableStateOf(true) },
                rememberLazyListState(), remember { mutableStateOf(histories) }, rememberCoroutineScope())
            val dismissState = remember { UpwardDismissState() }
            MaterialTheme {
                UpwardDismissContainer(dismissState, { dismissed++ }) {
                    HistorySearchScreen(state, listOf(category), {}, {})
                }
            }
        }
        compose.onNodeWithTag("history-search-results").performScrollToIndex(5).performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, dismissed) }
        compose.onNodeWithTag("history-search-results").performScrollToIndex(histories.lastIndex)
            .performTouchInput { swipeUp(durationMillis = 400) }
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test fun categorySummaryStartsNearTopWithoutExtraSortingRow() {
        val history = history(0)
        val record = DailyRecord(history.latest.date, listOf(history.latest.entry))
        compose.setContent {
            MaterialTheme { CategoryStatsScreen(category.id, listOf(category),
                mapOf(record.date to record), {}, sortByFrequency = true) }
        }
        val titleTop = compose.onNodeWithText(category.name).fetchSemanticsNode().boundsInRoot.top
        assertTrue(titleTop <= with(compose.density) { 60.dp.toPx() })
        compose.onNodeWithText("排序：出现频次（从高到低）").assertExists()
        compose.onNodeWithText("最近出现").assertDoesNotExist()
    }

    @Test fun oneResultStillMakesTheRemainingViewportRespondToExitGesture() {
        var dismissed = false
        compose.setContent {
            val state = HistorySearchState(remember { mutableStateOf("") }, remember { mutableStateOf(true) },
                rememberLazyListState(), remember { mutableStateOf(listOf(history(0))) }, rememberCoroutineScope())
            MaterialTheme {
                UpwardDismissContainer(remember { UpwardDismissState() }, { dismissed = true }) {
                    HistorySearchScreen(state, listOf(category), {}, {})
                }
            }
        }
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("history-search-results").fetchSemanticsNode().boundsInRoot
        assertTrue(root.bottom - list.bottom <= with(compose.density) { 8.dp.toPx() })
        compose.onNodeWithTag("history-search-results").performTouchInput {
            swipe(Offset(centerX, height * 0.9f), Offset(centerX, height * 0.4f), durationMillis = 400)
        }
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test fun uncategorizedIsFirstAndCannotBeDraggedOrArchived() {
        var categoryWrites = 0
        val day = LocalDate.of(2026, 10, 15)
        val records = mapOf(day to DailyRecord.single(day, LocalSong.createText("未分类歌曲")))
        compose.setContent {
            MaterialTheme {
                CategoryManagementScreen(listOf(category, archived), records, null, {},
                    { categoryWrites++ }, {}, false)
            }
        }
        val fixedTop = compose.onNodeWithText("未分类").fetchSemanticsNode().boundsInRoot.top
        val categoryTop = compose.onNodeWithText(category.name).fetchSemanticsNode().boundsInRoot.top
        assertTrue(fixedTop < categoryTop)
        compose.onNodeWithContentDescription("固定首位").assertExists()
        compose.onNodeWithText("未分类").performTouchInput {
            swipe(Offset(10f, centerY), Offset(10f, height + 160f), durationMillis = 400)
        }
        compose.runOnIdle { assertEquals(0, categoryWrites) }
        compose.onNodeWithText("未分类").performTouchInput { swipeLeft() }
        val afterTop = compose.onNodeWithText("未分类").fetchSemanticsNode().boundsInRoot.top
        assertEquals(fixedTop, afterTop, 1f)
    }

    @Test fun noneAloneDoesNotCreateUncategorizedEntry() {
        val day = LocalDate.of(2026, 10, 15)
        compose.setContent {
            MaterialTheme {
                CategoryManagementScreen(listOf(category), mapOf(day to DailyRecord.single(day, LocalSong.createNone())),
                    null, {}, {}, {}, false)
            }
        }
        compose.onNodeWithText(category.name).assertExists()
        compose.onNodeWithText("未分类").assertDoesNotExist()
    }

    @Test fun uncategorizedStatsDeduplicateAndOpenTheSameHistory() {
        val song = LocalSong.createText("未分类歌曲")
        val first = LocalDate.of(2026, 10, 15)
        val second = first.plusDays(1)
        val third = first.plusDays(2)
        val records = mapOf(first to DailyRecord.single(first, song),
            second to DailyRecord.single(second, song, "deleted"),
            third to DailyRecord.single(third, song, category.id),
            third.plusDays(1) to DailyRecord.single(third.plusDays(1), LocalSong.createNone()))
        var clicked: String? = null
        compose.setContent {
            var selected by remember { mutableStateOf<String?>(null) }
            MaterialTheme {
                CategoryManagementScreen(listOf(category), records, selected,
                    { selected = it }, {}, { clicked = it }, true)
            }
        }
        compose.onNodeWithText("未分类").performClick()
        compose.onNodeWithText("共 1 首歌曲，在此类别中出现 2 次。").assertExists()
        compose.onNodeWithText("出现 2 次").assertExists()
        compose.onNodeWithText("未分类歌曲").performClick()
        compose.runOnIdle { assertEquals(song.historyKey(), clicked) }
    }

    @Test fun historyTimelineReportsNewVisibleDatesForPreloadingWhenScrolled() {
        val song = LocalSong.createText("跨月回响")
        val dates = (0..11).map { LocalDate.of(2026, 11, 7).minusMonths(it.toLong()) }
        val history = SongHistory(song.historyKey(), dates.map { SongOccurrence(it, RecordEntry(song)) })
        val visible = AtomicReference(emptyList<LocalDate>())
        compose.setContent {
            MaterialTheme {
                SongHistorySheet(history, emptyList(), rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    true, {}, {}, {}, onVisibleDatesChanged = { visible.set(it) })
            }
        }
        compose.waitUntil(5_000) { visible.get().isNotEmpty() }
        assertTrue(dates.first() in visible.get())
        assertFalse(dates.last() in visible.get())
        compose.onNodeWithTag("history-timeline").performScrollToIndex(dates.lastIndex)
        compose.waitUntil(5_000) { dates.last() in visible.get() }
        assertFalse(dates.first() in visible.get())
    }
}
