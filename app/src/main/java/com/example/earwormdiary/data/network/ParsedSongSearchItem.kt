package com.example.earwormdiary.data.network

import androidx.core.net.toUri
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.data.model.SongSearchResult
import com.example.earwormdiary.utils.LyricSnippet

internal data class ParsedSongSearchItem(
    val id: Long,
    val title: String,
    val artist: String,
    val albumArtUrl: String,
    val songUrl: String,
    val remoteSource: String,
    val remoteId: String,
    val lyricSnippet: LyricSnippet? = null
) {
    fun toSearchResult(): SongSearchResult {
        val song = LocalSong(
            id = id,
            title = title,
            artist = artist,
            albumId = 0L,
            uri = songUrl.toUri(),
            albumArtUri = albumArtUrl.toUri(),
            lastModified = System.currentTimeMillis(),
            remoteSource = remoteSource,
            remoteId = remoteId
        )
        return SongSearchResult(
            song = song,
            matchedLyricSnippet = lyricSnippet?.text,
            matchedLyricRanges = lyricSnippet?.matchedRanges.orEmpty()
        )
    }
}
