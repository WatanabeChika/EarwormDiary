package com.example.earwormdiary.data.model

enum class SongSearchMode {
    SONG,
    LYRIC
}

/** A transient selection-page result. Only [song] is passed to record storage. */
data class SongSearchResult(
    val song: LocalSong,
    val matchedLyricSnippet: String? = null,
    val matchedLyricRanges: List<IntRange> = emptyList()
)
