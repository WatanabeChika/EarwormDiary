package com.example.earwormdiary.utils

import java.text.Normalizer
import java.util.Locale

private val artistWhitespace = Regex("\\s+")
private val unknownArtists = setOf("", "无", "未知", "未知歌手", "unknown", "unknown artist", "<unknown>")
private fun normalizeArtist(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .trim().lowercase(Locale.ROOT).replace(artistWhitespace, " ")

internal fun hasKnownArtist(artist: String): Boolean = normalizeArtist(artist) !in unknownArtists

/** Exact artist matches take precedence over partial matches, regardless of scan order. */
internal fun findArtistMatchIndex(artist: String, candidates: List<String>): Int? {
    val target = normalizeArtist(artist)
    if (target in unknownArtists) return null
    val normalized = candidates.map(::normalizeArtist)
    normalized.indexOfFirst { it == target }.takeIf { it >= 0 }?.let { return it }
    return normalized.indices.filter { normalized[it] !in unknownArtists && normalized[it].contains(target) }.singleOrNull()
}
