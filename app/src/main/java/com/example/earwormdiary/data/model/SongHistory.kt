package com.example.earwormdiary.data.model

import java.time.LocalDate
import java.util.Locale
import com.example.earwormdiary.utils.hasKnownArtist

/** Same identity as the add-song duplicate check, independent of file/provider IDs. */
fun LocalSong.historyKey(): String = songHistoryKey(title, artist, isText, isNone)

internal fun songHistoryKey(title: String, artist: String, isText: Boolean, isNone: Boolean): String {
    fun String.normalized() = trim().lowercase(Locale.ROOT)
    return when {
        isNone -> "none"
        isText && !hasKnownArtist(artist) -> "text:${title.normalized()}"
        else -> "song:${title.normalized()}::${artist.normalized()}"
    }
}

data class SongOccurrence(val date: LocalDate, val entry: RecordEntry)

data class SongHistory(val key: String, val occurrences: List<SongOccurrence>) {
    val latest: SongOccurrence get() = occurrences.first()
    val song: LocalSong get() = latest.entry.song
    val dates: List<LocalDate> = occurrences.map { it.date }.distinct()
    val count: Int = dates.size
    val categoryIds: List<String?> = occurrences.map { it.entry.categoryId }.distinct()

    fun inCategory(categoryId: String, knownCategoryIds: Set<String> = emptySet()): SongHistory? = occurrences
        .filter {
            if (categoryId == UNCATEGORIZED_CATEGORY_ID) it.entry.isUncategorized(knownCategoryIds)
            else it.entry.categoryId == categoryId
        }
        .takeIf { it.isNotEmpty() }
        ?.let { copy(occurrences = it) }
}

fun buildSongHistories(records: Map<LocalDate, DailyRecord>): List<SongHistory> = records
    .flatMap { (date, record) -> record.entries.filterNot { it.song.isNone }.map { SongOccurrence(date, it) } }
    .sortedByDescending { it.date }
    .groupBy { it.entry.song.historyKey() }
    .map { (key, occurrences) -> SongHistory(key, occurrences) }

/** A null date means every occurrence currently using the selected category. */
data class HistoryCategoryEdit(val fromCategoryId: String?, val date: LocalDate? = null)

fun recategorizeSongHistory(
    records: Map<LocalDate, DailyRecord>,
    songKey: String,
    target: HistoryCategoryEdit,
    categoryId: String?
): Map<LocalDate, DailyRecord> = buildMap {
    records.forEach { (date, record) ->
        if (target.date == null || date == target.date) {
            val entries = record.entries.map { entry ->
                if (entry.song.historyKey() == songKey && entry.categoryId == target.fromCategoryId) {
                    entry.copy(categoryId = categoryId)
                } else entry
            }
            if (entries != record.entries) put(date, record.copy(entries = entries))
        }
    }
}
