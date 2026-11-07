package com.example.earwormdiary.data.model

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SongHistoryTest {
    private val first = LocalDate.of(2026, 9, 3)
    private val second = LocalDate.of(2026, 10, 15)
    private val third = LocalDate.of(2026, 11, 1)
    private val song = LocalSong(1L, "晴天", "周杰伦", 0L, Uri.parse("content://music/1"), Uri.EMPTY)
    private val another = song.copy(id = 3L, title = "夜曲")
    private val records = linkedMapOf(
        first to DailyRecord(first, listOf(RecordEntry(song, "a"), RecordEntry(another, "a"))),
        third to DailyRecord.single(third, song.copy(id = 99L, uri = Uri.parse("https://music/99")), "b"),
        second to DailyRecord.single(second, song, "a")
    )

    @Test fun deduplicateAcrossSourcesAndSortDatesDescending() {
        val histories = buildSongHistories(records)
        assertEquals(2, histories.size)
        val history = histories.first { it.key == song.historyKey() }
        assertEquals(listOf(third, second, first), history.dates)
        assertEquals(3, history.count)
        assertEquals(2, history.inCategory("a")!!.count)
        assertEquals(second, history.inCategory("a")!!.latest.date)
        assertEquals(1, history.inCategory("b")!!.count)
    }

    @Test fun bulkEditChangesOnlyThisSongAndTheSelectedOldCategory() {
        val changed = recategorizeSongHistory(records, song.historyKey(), HistoryCategoryEdit("a"), "c")
        assertEquals(setOf(first, second), changed.keys)
        assertEquals("c", changed[first]!!.entries[0].categoryId)
        assertEquals("a", changed[first]!!.entries[1].categoryId)
        assertFalse(changed.containsKey(third))
        assertEquals("a", records[first]!!.entries[0].categoryId)
    }

    @Test fun dateEditAndUncategorizedEditRemainScoped() {
        val changed = recategorizeSongHistory(records, song.historyKey(), HistoryCategoryEdit("a", second), null)
        assertEquals(setOf(second), changed.keys)
        assertNull(changed[second]!!.primaryEntry.categoryId)
        val merged = records + changed
        val reclassified = recategorizeSongHistory(merged, song.historyKey(), HistoryCategoryEdit(null), "b")
        assertEquals(setOf(second), reclassified.keys)
        assertEquals("b", reclassified[second]!!.primaryEntry.categoryId)
    }

    @Test fun duplicateImportedEntriesCountAsOneDayAndNoSongIsExcluded() {
        val imported = records + (first to DailyRecord(first, listOf(RecordEntry(song, "a"), RecordEntry(song, "b")))) +
            (LocalDate.of(2026, 8, 1) to DailyRecord.single(LocalDate.of(2026, 8, 1), LocalSong.createNone()))
        val history = buildSongHistories(imported).single()
        assertEquals(3, history.count)
        assertEquals(4, history.occurrences.size)
        assertEquals(setOf("a", "b"), history.categoryIds.toSet())
    }

    @Test fun uncategorizedIncludesMissingCategoriesAndExcludesNoneAndCountsDates() {
        val unclassified = mapOf(
            first to DailyRecord(first, listOf(RecordEntry(song), RecordEntry(song, "deleted"))),
            second to DailyRecord.single(second, song),
            third to DailyRecord.single(third, LocalSong.createNone())
        )
        assertTrue(unclassified[first]!!.entries.all { it.isUncategorized(setOf("a")) })
        assertFalse(unclassified[third]!!.primaryEntry.isUncategorized(setOf("a")))
        val history = buildSongHistories(unclassified).single().inCategory(UNCATEGORIZED_CATEGORY_ID, setOf("a"))!!
        assertEquals(2, history.count)
        assertEquals(3, history.occurrences.size)
    }
}
