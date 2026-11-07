package com.example.earwormdiary.ui

import android.net.Uri
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.ui.components.preloadCalendarArtwork
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class CalendarArtworkPreloaderTest {
    private val month = YearMonth.of(2026, 10)
    private fun song(id: Long) = LocalSong(id, "歌曲 $id", "歌手", 0L,
        Uri.parse("content://preload/$id"), Uri.EMPTY)

    @Test fun allThreeMonthsArePreloadedWithoutThePrevious24SongLimit() = runBlocking {
        val months = listOf(month, month.minusMonths(1), month.plusMonths(1))
        val records = months.flatMapIndexed { index, item ->
            (1..28).map { day ->
                val date = item.atDay(day)
                date to DailyRecord.single(date, song(index * 28L + day))
            }
        }.toMap()
        val loaded = Collections.synchronizedList(mutableListOf<Long>())
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        preloadCalendarArtwork(records, months) { cover ->
            val count = active.incrementAndGet()
            maximum.updateAndGet { maxOf(it, count) }
            delay(1)
            loaded.add(cover.id)
            active.decrementAndGet()
        }
        assertEquals((1L..84L).toSet(), loaded.toSet())
        assertTrue(maximum.get() in 2..4)
        assertEquals((1L..28L).toSet(), loaded.take(28).toSet())
    }

    @Test fun historyMonthsWarmEveryCoverAndShareDuplicatesWithoutLoadingNotesOrNone() = runBlocking {
        val selected = month.atDay(15)
        val otherDay = selected.plusDays(1)
        val outside = selected.plusMonths(1)
        val repeated = song(1)
        val updated = repeated.copy(lastModified = 2)
        val records = mapOf(
            selected to DailyRecord(selected, listOf(
                com.example.earwormdiary.data.model.RecordEntry(repeated),
                com.example.earwormdiary.data.model.RecordEntry(song(2)))),
            otherDay to DailyRecord(otherDay, listOf(
                com.example.earwormdiary.data.model.RecordEntry(repeated),
                com.example.earwormdiary.data.model.RecordEntry(updated),
                com.example.earwormdiary.data.model.RecordEntry(LocalSong.createText("便笺")))),
            selected.plusDays(2) to DailyRecord.single(selected.plusDays(2), LocalSong.createNone()),
            outside to DailyRecord.single(outside, song(3))
        )
        val loaded = Collections.synchronizedList(mutableListOf<LocalSong>())
        preloadCalendarArtwork(records, listOf(month, month)) { loaded.add(it); Unit }
        assertEquals(setOf(repeated, updated, song(2)), loaded.toSet())
        assertEquals(3, loaded.size)
    }
}
