package com.example.earwormdiary.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.LocalSong
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class CalendarExportTest {
    @Test fun streamingExportKeepsSingleMonthDimensionsAndVisibleContent() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val month = YearMonth.of(2026, 11)
        val bitmap = CalendarImageExporter.renderMonthsBitmap(context, listOf(month),
            mapOf(month.atDay(1) to DailyRecord.single(month.atDay(1), LocalSong.createText("测试封面"))), 1880)
        try {
            assertEquals(2064, bitmap.width)
            assertEquals(2058, bitmap.height)
            assertFalse(bitmap.isRecycled)
            assertNotEquals(bitmap.getPixel(0, 0), bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
        } finally { bitmap.recycle() }
    }

    @Test fun streamingExportKeepsFourMonthGridIncludingLeapMonth() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val months = (1..4).map { YearMonth.of(2024, it) }
        val bitmap = CalendarImageExporter.renderMonthsBitmap(context, months, emptyMap(), 1440)
        try {
            assertEquals(3096, bitmap.width)
            assertEquals(3210, bitmap.height)
            // Every month card is present in its original two-by-two arrangement.
            listOf(92 to 92, 1564 to 92, 92 to 1621, 1564 to 1621).forEach { (left, top) ->
                assertEquals(android.graphics.Color.WHITE, bitmap.getPixel(left + 300, top + 100))
            }
        } finally { bitmap.recycle() }
    }
}
