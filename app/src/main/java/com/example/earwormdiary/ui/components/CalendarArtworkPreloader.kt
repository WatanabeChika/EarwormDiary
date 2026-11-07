package com.example.earwormdiary.ui.components

import android.content.Context
import coil.imageLoader
import coil.request.ImageRequest
import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.LocalSong
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val remotePreloadLocks = Array(16) { Mutex() }

/** Warm every recorded cover in the requested months, in priority order, without a song limit. */
suspend fun preloadCalendarArtwork(
    context: Context,
    records: Map<LocalDate, DailyRecord>,
    months: List<YearMonth>
) = preloadCalendarArtwork(records, months) { song ->
    val artwork = song.albumArtUri.toString()
    if (artwork.startsWith("http")) {
        remotePreloadLocks[(artwork.hashCode() and Int.MAX_VALUE) % remotePreloadLocks.size].withLock {
            context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(200).build())
        }
    } else {
        loadLocalAudioCover(context, song.uri, song.lastModified)
    }
    Unit
}

internal suspend fun preloadCalendarArtwork(
    records: Map<LocalDate, DailyRecord>,
    months: List<YearMonth>,
    loadCover: suspend (LocalSong) -> Unit
) = withContext(Dispatchers.IO) {
    val recordsByMonth = records.entries.groupBy { YearMonth.from(it.key) }
    val songs = months.distinct().flatMap { month ->
        recordsByMonth[month].orEmpty().flatMap { it.value.entries }.map { it.song }
    }.filterNot { it.isNone || it.isText }.distinctBy {
        if (it.albumArtUri.toString().startsWith("http")) it.albumArtUri.toString()
        else "${it.uri}#${it.lastModified}"
    }
    // Limit simultaneous work, rather than dropping covers from the requested months.
    for (offset in songs.indices step 4) {
        (offset until minOf(offset + 4, songs.size)).map { index ->
            async { loadCover(songs[index]) }
        }.awaitAll()
    }
}
