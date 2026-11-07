package com.example.earwormdiary.data.local

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.earwormdiary.data.model.*
import com.example.earwormdiary.utils.repairRecordIndex
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

/** Every file, including the index and categories, lives in an isolated temporary directory. */
class RecordImportTest {
    private lateinit var directory: File
    private lateinit var context: Context
    private val date = LocalDate.of(2026, 10, 15)

    @Before fun setup() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        directory = Files.createTempDirectory(base.cacheDir.toPath(), "record-import-").toFile()
        context = object : ContextWrapper(base) {
            override fun getFilesDir(): File = directory
            override fun getApplicationContext(): Context = this
        }
    }

    @After fun cleanup() { directory.deleteRecursively() }

    private fun import(json: String) = runBlocking {
        val file = File(directory, "import.json").apply { writeText(json) }
        RecordStorage.importDataFromUri(context, Uri.fromFile(file))
    }

    private fun local(artist: String, id: Long) = LocalSong(id, "同名", artist, 0,
        Uri.parse("content://test/$id"), Uri.EMPTY)

    @Test fun importBeforeIndexKeepsAllArtistsAcrossSaveReloadAndRefresh() {
        val (imported, _, warnings) = import("""[
            {"date":"$date","songCount":3,"title":"同名","artist":"歌手 B","sourceType":"LOCAL",
             "title2":"同名","artist2":"歌手 A","sourceType2":"LOCAL",
             "title3":"同名","artist3":"歌手 C","sourceType3":"TEXT"}
        ]""")
        assertTrue(warnings.isEmpty())
        assertEquals(listOf("歌手 B", "歌手 A", "歌手 C"), imported[date]!!.songs.map { it.artist })
        assertTrue(imported[date]!!.songs.all { it.isText })
        RecordStorage.saveRecords(context, imported)
        val reloaded = RecordStorage.loadRecords(context)
        val candidates = listOf(local("歌手 A", 1), local("歌手 B", 2), local("歌手 C", 3))
        val fixed = repairRecordIndex(reloaded, candidates)
        assertEquals(3, fixed.fixCount)
        assertTrue(fixed.warnings.isEmpty())
        assertEquals(listOf(2L, 1L, 3L), fixed.records[date]!!.songs.map { it.id })
    }

    @Test fun exportAndReimportWithoutIndexRetainsArtist() {
        val original = mapOf(date to DailyRecord.single(date, local("歌手 B", 2)))
        val file = File(directory, "export.json")
        assertTrue(RecordStorage.exportDataToUri(context, Uri.fromFile(file), original, emptyList()))
        val (imported, _, _) = runBlocking { RecordStorage.importDataFromUri(context, Uri.fromFile(file)) }
        assertEquals("歌手 B", imported[date]!!.primaryEntry.song.artist)
        assertEquals(original[date]!!.primaryEntry.song.historyKey(), imported[date]!!.primaryEntry.song.historyKey())
    }

    @Test fun missingArtistStillWarnsForAmbiguousIndexAndNoneIsPreserved() {
        val (imported, _, _) = import("""[
            {"date":"$date","title":"同名"},
            {"date":"${date.plusDays(1)}","title":"无","sourceType":"NONE"}
        ]""")
        val fixed = repairRecordIndex(imported, listOf(local("歌手 A", 1), local("歌手 B", 2)))
        assertEquals(1, fixed.warnings.size)
        assertTrue(fixed.records[date.plusDays(1)]!!.primaryEntry.song.isNone)
    }

    @Test fun existingIndexUsesExactArtistAndUncategorizedIsNotPersistedAsCategory() {
        File(directory, "music_index_cache.txt").writeText(
            "1|同名|歌手 A|content://test/1|1\n2|同名|歌手 B|content://test/2|1\n")
        val (imported, categories, warnings) = import("""[
            {"date":"$date","title":"同名","artist":"歌手 B","category":"未分类"}
        ]""")
        assertEquals(2L, imported[date]!!.primaryEntry.song.id)
        assertNull(imported[date]!!.primaryEntry.categoryId)
        assertTrue(categories.isEmpty())
        assertTrue(warnings.isEmpty())
    }

    @Test fun rapidQueuedSavesKeepNewestSnapshotInMemoryAndOnDisk() = runBlocking {
        repeat(50) { index ->
            RecordStorage.enqueueSave(context, mapOf(date to DailyRecord.single(date,
                LocalSong.createText("版本 $index", "歌手 B"))))
        }
        assertEquals("版本 49", RecordStorage.loadRecords(context)[date]!!.primaryEntry.song.title)
        val file = File(directory, "daily_records.json")
        withTimeout(5_000) {
            while (runCatching { file.readText().contains("版本 49") }.getOrDefault(false).not()) delay(10)
        }
        assertEquals("歌手 B", RecordStorage.loadRecords(context)[date]!!.primaryEntry.song.artist)
    }
}
