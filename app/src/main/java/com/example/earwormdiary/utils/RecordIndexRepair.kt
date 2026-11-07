package com.example.earwormdiary.utils

import com.example.earwormdiary.data.model.DailyRecord
import com.example.earwormdiary.data.model.LocalSong
import java.time.LocalDate

data class IndexRepairResult(
    val records: Map<LocalDate, DailyRecord>,
    val fixCount: Int,
    val warnings: List<String>
)

/** Shared, testable repair step, run away from the UI thread after scanning. */
fun repairRecordIndex(
    records: Map<LocalDate, DailyRecord>,
    songs: List<LocalSong>
): IndexRepairResult {
    val groups = songs.groupBy { it.title }
    val warnings = mutableListOf<String>()
    var fixCount = 0
    val repaired = records.mapValues { (date, record) ->
        val entries = record.entries.mapIndexed { index, entry ->
            val song = entry.song
            if (!song.isText && !song.isRemote && !song.uri.toString().startsWith("http")) return@mapIndexed entry
            val matches = groups[song.title]?.takeIf { it.isNotEmpty() } ?: return@mapIndexed entry
            val replacement = if (matches.size == 1) matches[0] else {
                findArtistMatchIndex(song.artist, matches.map { it.artist })?.let { matches[it] }
                    ?: matches[0].also { fallback ->
                        val type = if (song.isText) "纯文字" else "网络歌曲"
                        warnings += "日期 $date 第 ${index + 1} 首《${song.title}》($type) 匹配到多个本地文件，已默认关联到 ${fallback.artist}"
                    }
            }
            if (replacement == song) entry else {
                fixCount++
                entry.copy(song = replacement)
            }
        }
        if (entries == record.entries) record else record.copy(entries = entries)
    }
    return IndexRepairResult(repaired, fixCount, warnings)
}
