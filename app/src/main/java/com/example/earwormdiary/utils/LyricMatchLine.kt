package com.example.earwormdiary.utils

import java.util.Locale

data class LyricMatchLine(
    val position: String,
    val snippet: LyricSnippet
)

private val metadata = Regex("(?im)^\\s*\\[(?:id|ti|ar|al|by|offset|length|re|ve|tool):[^\\]\\r\\n]*]")
internal val translationSeparator = Regex(" +[/／] +")

internal fun prepareLyrics(raw: String): String = LyricSnippetUtils.cleanLyrics(
    raw.removePrefix("\uFEFF").replace(metadata, ""),
    keepTimestamps = true
).text

private fun parseTime(tag: String): Int {
    val time = tag.removeSurrounding("[", "]")
    val minutes = time.substringBefore(':').toInt()
    val seconds = time.substringAfter(':').substringBefore('.').toInt()
    val millis = time.substringAfter('.', "").padEnd(3, '0').toInt()
    return (minutes * 60 + seconds) * 1000 + millis
}

/** 同一时间的原文和翻译放在一起。副歌的多个时间标签分别对应不同位置。 */
internal fun matchingLyricLines(documents: List<String>, query: String): List<LyricMatchLine> {
    val keywords = LyricSnippetUtils.keywords(query)
    if (keywords.isEmpty()) return emptyList()
    val timed = sortedMapOf<Int, MutableList<String>>()
    val untimed = mutableListOf<LyricMatchLine>()
    val timestamps = LyricSnippetUtils.timestampPattern

    fun match(position: String, text: String): LyricMatchLine? {
        val ranges = LyricSnippetUtils.matchRanges(text, keywords)
        if (ranges.isEmpty()) return null
        return LyricMatchLine(position, LyricSnippet(text, ranges))
    }

    for (document in documents) {
        document.lineSequence().forEachIndexed { i, line ->
            val text = timestamps.replace(line, "").trim().replace(translationSeparator, "\n")
            if (text.isEmpty()) return@forEachIndexed
            val times = timestamps.findAll(line).map { parseTime(it.value) }.distinct().toList()
            if (times.isEmpty()) {
                match("第${i + 1}行", text)?.let(untimed::add)
            } else {
                for (time in times) timed.getOrPut(time) { mutableListOf() }.add(text)
            }
        }
    }
    return timed.mapNotNull { (time, lyrics) ->
        val position = String.format(Locale.ROOT, "%02d:%02d", time / 60000, time / 1000 % 60)
        match(position, lyrics.joinToString("\n"))
    } + untimed
}
