package com.example.earwormdiary.utils

import java.text.Normalizer
import java.util.Locale

data class LocalLyricDocument(
    val fileName: String,
    val contents: String
)

data class LocalLyricTrack(
    val key: String,
    val title: String,
    val fileName: String,
    val artist: String = ""
)

data class LocalLyricMatch(
    val trackKey: String,
    val snippet: LyricSnippet
)

private val titleTag = Regex("(?im)^\\s*\\[ti:([^\\]\\r\\n]*)]")
private val artistTag = Regex("(?im)^\\s*\\[ar:([^\\]\\r\\n]*)]")
private val translationSuffix = Regex(
    "(?i)(?:[. _-]|[（(\\[])(?:zh(?:[-_]?(?:cn|tw|hans|hant))?|ja|jp|en|trans(?:lation)?|翻译|译文|中文)[）)\\]]?$"
)

private fun normalizeName(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT)
    .filter(Char::isLetterOrDigit)

private fun stem(path: String): String = path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

private fun pathKey(path: String): String = path.substringBeforeLast('/', "") + "/" + stem(path)

/** 同目录同名优先。目录外的歌词用完整标题和歌手消歧，避免把同名歌的歌词互相套用。 */
private class TrackLookup(tracks: List<LocalLyricTrack>) {
    private val byPath = tracks.groupBy { pathKey(it.fileName) }
    private val byNormalizedPath = tracks.groupBy {
        it.fileName.substringBeforeLast('/', "") to normalizeName(stem(it.fileName))
    }
    private val byFile = tracks.groupBy { normalizeName(stem(it.fileName)) }
    private val byTitle = tracks.groupBy { normalizeName(it.title) }
    private val byArtistTitle = buildMap<String, MutableList<LocalLyricTrack>> {
        for (track in tracks) {
            val artist = normalizeName(track.artist)
            val title = normalizeName(track.title)
            if (artist.isEmpty() || title.isEmpty()) continue
            getOrPut(artist + title) { mutableListOf() }.add(track)
            getOrPut(title + artist) { mutableListOf() }.add(track)
        }
    }

    fun find(document: LocalLyricDocument): LocalLyricTrack? {
        byPath[pathKey(document.fileName)]?.singleOrNull()?.let { return it }
        val name = stem(document.fileName)
        val base = name.replace(translationSuffix, "")
        val folder = document.fileName.substringBeforeLast('/', "")
        if (name != base) byPath["$folder/$base"]?.singleOrNull()?.let { return it }
        val artist = normalizeName(artistTag.find(document.contents)?.groupValues?.get(1).orEmpty())
        fun choose(candidates: List<LocalLyricTrack>?): LocalLyricTrack? {
            if (candidates.isNullOrEmpty()) return null
            if (candidates.size == 1) return candidates.first()
            if (artist.isEmpty()) return null
            return candidates.singleOrNull { normalizeName(it.artist) == artist }
        }
        for (alias in listOf(name, base).distinct()) {
            val key = normalizeName(alias)
            if (key.isEmpty()) continue
            choose(byNormalizedPath[folder to key])?.let { return it }
            choose(byFile[key])?.let { return it }
            choose(byArtistTitle[key])?.let { return it }
            choose(byTitle[key])?.let { return it }
        }
        val title = titleTag.find(document.contents)?.groupValues?.get(1) ?: return null
        return choose(byTitle[normalizeName(title)])
    }
}

class LocalLyricIndex(
    documents: List<LocalLyricDocument>,
    tracks: List<LocalLyricTrack>,
    checkActive: () -> Unit = {}
) {
    private data class Entry(val trackKey: String, val text: String, val searchable: String)

    private val entries = buildList {
        val lookup = TrackLookup(tracks)
        for (file in documents) {
            checkActive()
            val document = file.copy(contents = file.contents.removePrefix("\uFEFF"))
            val track = lookup.find(document) ?: continue
            val text = prepareLyrics(document.contents)
            val searchable = LyricSnippetUtils.searchableText(LyricSnippetUtils.timestampPattern.replace(text, ""))
            if (searchable.isNotBlank()) add(Entry(track.key, text, searchable))
        }
    }

    val songCount: Int = entries.map { it.trackKey }.distinct().size

    fun matchesForTrack(trackKey: String, query: String): List<LyricMatchLine> =
        matchingLyricLines(entries.filter { it.trackKey == trackKey }.map { it.text }, query)

    fun search(query: String, checkActive: () -> Unit = {}): List<LocalLyricMatch> {
        val keywords = LyricSnippetUtils.keywords(query)
        if (keywords.isEmpty()) return emptyList()
        val results = LinkedHashMap<String, LocalLyricMatch>()
        for (entry in entries) {
            checkActive()
            if (entry.trackKey in results) continue
            val firstHit = keywords.minOf { keyword ->
                entry.searchable.indexOf(keyword).takeIf { it >= 0 } ?: Int.MAX_VALUE
            }
            if (firstHit == Int.MAX_VALUE) continue
            // 归一化可能改变字符长度，用行号定位原文，绝不把归一化后的下标用于裁剪。
            var start = 0
            var normalizedStart = 0
            while (true) {
                val end = entry.searchable.indexOf('\n', normalizedStart)
                if (end < 0 || end >= firstHit) break
                normalizedStart = end + 1
                start = entry.text.indexOf('\n', start) + 1
            }
            val lines = entry.text.substring(start).lineSequence()
                .map { LyricSnippetUtils.timestampPattern.replace(it, "").trim() }
                .filter(String::isNotEmpty)
                .take(2)
                .toList()
            val parts = lines.firstOrNull()?.split(translationSeparator, limit = 2) ?: continue
            val snippet = LyricSnippetUtils.preview(if (parts.size == 2) parts else lines, keywords) ?: continue
            results[entry.trackKey] = LocalLyricMatch(entry.trackKey, snippet)
        }
        return results.values.toList()
    }
}

object LocalLyricMatcher {
    fun search(
        documents: List<LocalLyricDocument>,
        tracks: List<LocalLyricTrack>,
        query: String
    ): List<LocalLyricMatch> = LocalLyricIndex(documents, tracks).search(query)
}
