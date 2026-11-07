package com.example.earwormdiary.ui

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.earwormdiary.AppEntry
import com.example.earwormdiary.data.local.CategoryStorage
import com.example.earwormdiary.data.local.RecordStorage
import com.example.earwormdiary.data.model.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Exercise the real root coordinator with isolated storage, without changing user records. */
class HistoryNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var directory: File
    private lateinit var screenshots: File
    private val today = LocalDate.now()
    private val categories = listOf(Category("active", "通勤"), Category("archived", "旧收藏", true))

    private fun isolatedContext(base: Context) = object : ContextWrapper(base) {
        override fun getFilesDir(): File = directory
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences("history-navigation-test-$name", mode)
    }

    @Before fun setup() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        directory = Files.createTempDirectory(base.cacheDir.toPath(), "history-navigation-").toFile()
        screenshots = File(base.cacheDir, "history-navigation-screenshots").apply { mkdirs() }
        val context = isolatedContext(base)
        val records = (0 until 40).associate { index ->
            val date = today.minusDays(index.toLong())
            date to DailyRecord.single(date, LocalSong.createText("旋律 $index", "歌手 $index"),
                if (index % 3 == 0) null else if (index % 5 == 0) "archived" else "active")
        } + (today.minusDays(41) to DailyRecord.single(today.minusDays(41), LocalSong.createNone())) +
            (today.minusMonths(3) to DailyRecord.single(today.minusMonths(3),
                LocalSong.createText("旋律 0", "歌手 0"), "active"))
        RecordStorage.saveRecords(context, records)
        CategoryStorage.saveCategories(context, categories)
        compose.setContent {
            val activityContext = LocalContext.current
            val wrapped = remember(activityContext) { isolatedContext(activityContext) }
            CompositionLocalProvider(LocalContext provides wrapped) { MaterialTheme { AppEntry() } }
        }
        waitForText("今日旋律")
    }

    @After fun cleanup() { directory.deleteRecursively() }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        // A device screenshot includes both windows, so the frosted background is visible too.
        val bitmap = if (name == "sheet") checkNotNull(
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        ) else compose.onRoot().captureToImage().asAndroidBitmap()
        File(screenshots, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertSamePosition(before: Rect, after: Rect) {
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.left, after.left, 1f)
    }

    @Test fun todaySearchCanVisitCalendarAndReturnToTheSameQueryAndScrollPosition() {
        val search = compose.onNodeWithContentDescription("搜索历史耳虫").fetchSemanticsNode().boundsInRoot
        val settings = compose.onNodeWithContentDescription("设置").fetchSemanticsNode().boundsInRoot
        assertEquals(settings.center.y, search.center.y, 1f)
        screenshot("today")
        compose.onNodeWithContentDescription("搜索历史耳虫").performClick()
        waitForText("搜索历史耳虫")
        compose.onNode(hasSetTextAction()).performTextInput("旋律")
        Espresso.closeSoftKeyboard()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("40 首历史耳虫 · 仅检索本地记录").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("history-search-results").performScrollToIndex(10)
        val before = compose.onNodeWithText("旋律 10").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("旋律 10").performClick()
        waitForText("点类别批量修改 · 点日期回到日历")
        screenshot("sheet")
        val date = today.minusDays(10)
        compose.onNodeWithText(date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd E", Locale.SIMPLIFIED_CHINESE)))
            .performClick()
        waitForText("耳虫日历")
        compose.onNodeWithText("${date.year}年 ${date.monthValue}月").assertExists()
        compose.onNodeWithTag("calendar-month-${YearMonth.from(date)}").assertExists()
        if (YearMonth.from(date) != YearMonth.from(today)) {
            compose.onNodeWithTag("calendar-month-${YearMonth.from(today)}").assertDoesNotExist()
        }
        compose.onNodeWithText("旋律 10").assertExists()
        screenshot("calendar-from-search")
        compose.onNodeWithContentDescription("返回刚刚的列表").performClick()
        waitForText("搜索历史耳虫")
        compose.onNode(hasSetTextAction()).assertTextEquals("旋律")
        assertSamePosition(before, compose.onNodeWithText("旋律 10").fetchSemanticsNode().boundsInRoot)
        screenshot("search-returned")
        compose.onNodeWithContentDescription("关闭历史搜索").performClick()
        waitForText("今日旋律")
    }

    @Test fun uncategorizedStatsCanVisitCalendarAndReturnWithSortingAndPositionIntact() {
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithText("类别管理").performClick()
        waitForText("未分类")
        screenshot("categories")
        compose.onNodeWithText("未分类").performClick()
        waitForText("共 14 首歌曲，在此类别中出现 14 次。")
        compose.onNodeWithContentDescription("切换为按出现频次排序").performClick()
        compose.onNodeWithText("排序：出现频次（从高到低）").assertExists()
        compose.onNodeWithText("旋律 0").assertExists()
        val before = compose.onNodeWithText("旋律 0").fetchSemanticsNode().boundsInRoot
        screenshot("uncategorized-stats")
        compose.onNodeWithText("旋律 0").performClick()
        waitForText("点类别批量修改 · 点日期回到日历")
        compose.onNodeWithText(today.format(DateTimeFormatter.ofPattern("yyyy-MM-dd E", Locale.SIMPLIFIED_CHINESE)))
            .performClick()
        waitForText("耳虫日历")
        compose.onNodeWithContentDescription("返回刚刚的列表").performClick()
        waitForText("共 14 首歌曲，在此类别中出现 14 次。")
        compose.onNodeWithText("排序：出现频次（从高到低）").assertExists()
        assertSamePosition(before, compose.onNodeWithText("旋律 0").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun calendarHistoryJumpShowsMonthSlideAfterTheSheetHasClosed() {
        compose.onNodeWithContentDescription("日历").performClick()
        waitForText("耳虫日历")
        compose.onNodeWithText("旋律 0").performClick()
        waitForText("点类别批量修改 · 点日期回到日历")
        val targetDate = today.minusMonths(3)
        val beforeTag = "calendar-month-${YearMonth.from(today)}"
        val targetTag = "calendar-month-${YearMonth.from(targetDate)}"
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(targetDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd E", Locale.SIMPLIFIED_CHINESE)))
            .performClick()
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithTag(beforeTag).assertExists()
        compose.onNodeWithTag(targetTag).assertDoesNotExist()
        var started = false
        repeat(100) {
            if (!started) {
                compose.mainClock.advanceTimeBy(16)
                started = compose.onAllNodesWithTag(targetTag).fetchSemanticsNodes().isNotEmpty()
            }
        }
        assertTrue("The calendar month transition never started", started)
        compose.mainClock.advanceTimeBy(64)
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithTag(beforeTag).assertExists()
        compose.onNodeWithTag(targetTag).assertExists()
        val before = compose.onNodeWithTag(beforeTag).getUnclippedBoundsInRoot()
        val target = compose.onNodeWithTag(targetTag).getUnclippedBoundsInRoot()
        assertTrue("The older month should slide in from the left", target.left < before.left)
        screenshot("calendar-history-during")
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag(beforeTag).assertDoesNotExist()
        compose.onNodeWithTag(targetTag).assertExists()
        compose.onNodeWithText("${targetDate.year}年 ${targetDate.monthValue}月").assertExists()
        compose.onNodeWithText("旋律 0").assertExists()
        screenshot("calendar-history-after")
    }
}
