package com.example.earwormdiary.utils

import java.text.Normalizer
import java.util.Locale

data class LyricSnippet(
    val text: String,
    val matchedRanges: List<IntRange>
)

data class CleanLyricText(
    val text: String,
    val serverMatchedRanges: List<IntRange>
)

object LyricSnippetUtils {
    internal val timestampPattern = Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]")
    private val entityPattern = Regex("&(#x[0-9a-fA-F]+|#\\d+|[A-Za-z]+);?")
    private val whitespacePattern = Regex("[\\s\\u00a0\\u3000]+")

    fun cleanLyrics(rawLyrics: String, keepTimestamps: Boolean = false): CleanLyricText {
        if (rawLyrics.isBlank()) return CleanLyricText("", emptyList())

        val parsed = StringBuilder()
        val highlightedRanges = mutableListOf<IntRange>()
        val openHighlights = mutableListOf<Int>()
        var index = 0

        while (index < rawLyrics.length) {
            val timestamp = if (!keepTimestamps && rawLyrics[index] == '[') timestampPattern.matchAt(rawLyrics, index) else null
            if (timestamp != null) {
                index = timestamp.range.last + 1
                continue
            }

            if (rawLyrics[index] == '\\') {
                var escapeEnd = index
                while (escapeEnd < rawLyrics.length && rawLyrics[escapeEnd] == '\\') escapeEnd++
                if (escapeEnd < rawLyrics.length) {
                    when (rawLyrics[escapeEnd]) {
                        'n' -> {
                            parsed.append('\n')
                            index = escapeEnd + 1
                            continue
                        }
                        'r' -> {
                            parsed.append('\n')
                            index = escapeEnd + 1
                            if (index < rawLyrics.length && rawLyrics[index] == 'n') index++
                            continue
                        }
                        't' -> {
                            parsed.append(' ')
                            index = escapeEnd + 1
                            continue
                        }
                    }
                }
            }

            if (rawLyrics[index] == '<') {
                val end = rawLyrics.indexOf('>', index + 1)
                if (end > index && end - index <= 80) {
                    val tag = rawLyrics.substring(index + 1, end).trim()
                    val closing = tag.startsWith('/')
                    val name = tag.removePrefix("/").takeWhile { it.isLetterOrDigit() }.lowercase(Locale.ROOT)
                    when (name) {
                        "em", "b", "strong" -> {
                            if (closing) {
                                val start = openHighlights.removeLastOrNull()
                                if (start != null && parsed.length > start) {
                                    highlightedRanges += start until parsed.length
                                }
                            } else {
                                openHighlights += parsed.length
                            }
                        }
                        "br" -> parsed.append('\n')
                    }
                    index = end + 1
                    continue
                }
            }

            if (rawLyrics[index] == '&') {
                val entity = entityPattern.matchAt(rawLyrics, index)
                if (entity != null) {
                    val decoded = decodeHtmlEntity(entity.groupValues[1])
                    if (decoded != null) {
                        parsed.append(decoded)
                        index = entity.range.last + 1
                        continue
                    }
                }
            }

            parsed.append(rawLyrics[index])
            index++
        }

        while (openHighlights.isNotEmpty()) {
            val start = openHighlights.removeAt(openHighlights.lastIndex)
            if (parsed.length > start) highlightedRanges += start until parsed.length
        }

        return normalizeWhitespace(parsed.toString(), highlightedRanges)
    }

    fun extractSnippet(
        rawLyrics: String,
        query: String,
        maxLines: Int = 2,
        maxLineLength: Int = 120
    ): LyricSnippet? = extractCleanSnippet(cleanLyrics(rawLyrics), query, maxLines, maxLineLength)

    internal fun extractCleanSnippet(
        cleaned: CleanLyricText,
        query: String,
        maxLines: Int,
        maxLineLength: Int
    ): LyricSnippet? {
        if (maxLines <= 0 || maxLineLength <= 0 || cleaned.text.isBlank()) return null

        val lines = lyricLines(cleaned.text)
        if (lines.isEmpty()) return null

        val chosenIndex = lines.indices.firstOrNull { lineIndex ->
            val line = lines[lineIndex]
            matchRanges(cleaned.text.substring(line.start, line.endExclusive), query).isNotEmpty()
        } ?: lines.indices.firstOrNull { lineIndex ->
            val line = lines[lineIndex]
            cleaned.serverMatchedRanges.any { range -> range.first < line.endExclusive && range.last + 1 > line.start }
        } ?: 0

        val endIndex = minOf(lines.lastIndex, chosenIndex + maxLines - 1)
        val startIndex = if (endIndex == chosenIndex && chosenIndex > 0 && maxLines > 1) chosenIndex - 1 else chosenIndex
        val output = StringBuilder()
        val outputServerRanges = mutableListOf<IntRange>()

        for (lineIndex in startIndex..endIndex) {
            if (output.isNotEmpty()) output.append('\n')
            val line = lines[lineIndex]
            val lineText = cleaned.text.substring(line.start, line.endExclusive)
            val localRanges = matchRanges(lineText, query)
            val serviceRanges = cleaned.serverMatchedRanges.mapNotNull { range ->
                val start = maxOf(range.first, line.start)
                val endExclusive = minOf(range.last + 1, line.endExclusive)
                if (start < endExclusive) (start - line.start) until (endExclusive - line.start) else null
            }
            val preferredRanges = localRanges.ifEmpty { serviceRanges }
            val cropped = cropLine(lineText, preferredRanges, maxLineLength)
            val offset = output.length
            output.append(cropped.text)
            cropped.ranges.forEach { outputServerRanges += (it.first + offset)..(it.last + offset) }
        }

        val snippetText = output.toString()
        val matches = matchRanges(snippetText, query).ifEmpty {
            validRanges(outputServerRanges, snippetText.length)
        }
        return LyricSnippet(snippetText, matches)
    }

    // 整库预筛只需文本。命中后才在预览行内计算原文的高亮下标。
    internal fun searchableText(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        return buildString(normalized.length) {
            var index = 0
            while (index < normalized.length) {
                val codePoint = Character.codePointAt(normalized, index)
                if (!isPunctuation(codePoint)) appendCodePoint(codePoint)
                index += Character.charCount(codePoint)
            }
        }
    }

    internal fun keywords(query: String): List<String> = query.split(whitespacePattern)
        .map(::normalizeKeyword)
        .filter(String::isNotEmpty)
        .distinct()

    /** Returns ranges in the original string, so callers can safely apply them to displayed text. */
    fun matchRanges(
        text: String,
        query: String,
        fallbackRanges: List<IntRange> = emptyList()
    ): List<IntRange> = matchRanges(text, keywords(query), fallbackRanges)

    internal fun matchRanges(
        text: String,
        keywords: List<String>,
        fallbackRanges: List<IntRange> = emptyList()
    ): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val normalizedText = normalizeForMatching(text)
        val localRanges = mutableListOf<IntRange>()

        for (keyword in keywords) {
            var searchFrom = 0
            while (searchFrom < normalizedText.value.length) {
                val foundAt = normalizedText.value.indexOf(keyword, searchFrom)
                if (foundAt < 0) break
                val lastIndex = foundAt + keyword.length - 1
                if (foundAt < normalizedText.starts.size && lastIndex in normalizedText.ends.indices) {
                    val start = normalizedText.starts[foundAt]
                    val endExclusive = normalizedText.ends[lastIndex]
                    if (start < endExclusive && endExclusive <= text.length) {
                        localRanges += start until endExclusive
                    }
                }
                searchFrom = foundAt + 1
            }
        }

        return mergeRanges(localRanges).ifEmpty { validRanges(fallbackRanges, text.length) }
    }

    // 索引已定位命中行，预览只计算两行的高亮，不再反复扫描整首歌曲。
    internal fun preview(lines: List<String>, keywords: List<String>): LyricSnippet? {
        val parts = lines.map { line -> cropLine(line, matchRanges(line, keywords), maxLength = 28) }
        val ordered = if (parts.firstOrNull()?.ranges.isNullOrEmpty()) parts.reversed() else parts
        if (ordered.firstOrNull()?.ranges.isNullOrEmpty()) return null
        val text = StringBuilder()
        val ranges = mutableListOf<IntRange>()
        for (part in ordered) {
            if (text.isNotEmpty()) text.append('\n')
            val offset = text.length
            text.append(part.text)
            for (range in part.ranges) ranges.add(range.first + offset..range.last + offset)
        }
        return LyricSnippet(text.toString(), ranges)
    }

    private fun decodeHtmlEntity(entity: String): String? {
        return when (entity.lowercase(Locale.ROOT)) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            "nbsp" -> " "
            else -> {
                val codePoint = when {
                    entity.startsWith("#x", ignoreCase = true) -> entity.drop(2).toIntOrNull(16)
                    entity.startsWith('#') -> entity.drop(1).toIntOrNull()
                    else -> null
                }
                if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                    String(Character.toChars(codePoint))
                } else {
                    null
                }
            }
        }
    }

    private fun normalizeWhitespace(text: String, ranges: List<IntRange>): CleanLyricText {
        if (ranges.isEmpty()) {
            val cleaned = text.lineSequence()
                .map { it.trim().replace(whitespacePattern, " ") }
                .filter(String::isNotEmpty)
                .joinToString("\n")
            return CleanLyricText(cleaned, emptyList())
        }

        val output = StringBuilder()
        val outputOrigins = mutableListOf<Int>()
        val lines = mutableListOf<Pair<Int, Int>>()
        var lineStart = 0

        for (index in 0..text.length) {
            if (index == text.length || text[index] == '\n' || text[index] == '\r') {
                lines += lineStart to index
                lineStart = index + 1
            }
        }

        var wroteLine = false
        for ((start, end) in lines) {
            val lineOutput = StringBuilder()
            val lineOrigins = mutableListOf<Int>()
            var pendingWhitespace = -1
            for (index in start until end) {
                val character = text[index]
                if (character.isWhitespace() || character == '\u00a0') {
                    if (lineOutput.isNotEmpty() && pendingWhitespace < 0) pendingWhitespace = index
                } else {
                    if (pendingWhitespace >= 0) {
                        lineOutput.append(' ')
                        lineOrigins += pendingWhitespace
                        pendingWhitespace = -1
                    }
                    lineOutput.append(character)
                    lineOrigins += index
                }
            }

            if (lineOutput.isNotEmpty()) {
                if (wroteLine) {
                    output.append('\n')
                    outputOrigins += -1
                }
                output.append(lineOutput)
                outputOrigins += lineOrigins
                wroteLine = true
            }
        }

        val normalizedRanges = ranges.mapNotNull { range ->
            val start = range.first.coerceAtLeast(0)
            val endExclusive = range.last.toLong().plus(1).coerceIn(0L, text.length.toLong()).toInt()
            if (start >= endExclusive) return@mapNotNull null
            val positions = outputOrigins.indices.filter { outputIndex ->
                val origin = outputOrigins[outputIndex]
                origin >= start && origin < endExclusive
            }
            if (positions.isEmpty()) null else positions.first()..positions.last()
        }
        return CleanLyricText(output.toString(), mergeRanges(normalizedRanges))
    }

    private data class LineRange(val start: Int, val endExclusive: Int)

    private fun lyricLines(text: String): List<LineRange> {
        val result = mutableListOf<LineRange>()
        var start = 0
        for (index in 0..text.length) {
            if (index == text.length || text[index] == '\n') {
                if (index > start) result += LineRange(start, index)
                start = index + 1
            }
        }
        return result
    }

    private data class CroppedLine(val text: String, val ranges: List<IntRange>)

    private fun cropLine(text: String, ranges: List<IntRange>, maxLength: Int): CroppedLine {
        if (text.length <= maxLength) return CroppedLine(text, validRanges(ranges, text.length))

        val range = validRanges(ranges, text.length).firstOrNull()
        val center = range?.let { (it.first + it.last + 1) / 2 } ?: 0
        val start = (center - maxLength / 2).coerceIn(0, text.length - maxLength)
        val end = (start + maxLength).coerceAtMost(text.length)
        var safeStart = start
        var safeEnd = end
        if (safeStart > 0 && safeStart < text.length && Character.isLowSurrogate(text[safeStart])) safeStart--
        if (safeEnd > 0 && safeEnd < text.length && Character.isLowSurrogate(text[safeEnd])) safeEnd++

        val prefix = if (safeStart > 0) "…" else ""
        val suffix = if (safeEnd < text.length) "…" else ""
        val croppedText = prefix + text.substring(safeStart, safeEnd) + suffix
        val adjustedRanges = validRanges(ranges, text.length).mapNotNull { original ->
            val clippedStart = maxOf(original.first, safeStart)
            val clippedEnd = minOf(original.last + 1, safeEnd)
            if (clippedStart >= clippedEnd) null
            else (clippedStart - safeStart + prefix.length) until (clippedEnd - safeStart + prefix.length)
        }
        return CroppedLine(croppedText, adjustedRanges)
    }

    private data class NormalizedText(
        val value: String,
        val starts: List<Int>,
        val ends: List<Int>
    )

    private fun normalizeForMatching(text: String): NormalizedText {
        val value = StringBuilder()
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        var index = 0

        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val sourceStart = index
            var sourceEnd = index + Character.charCount(codePoint)
            while (sourceEnd < text.length) {
                val nextCodePoint = Character.codePointAt(text, sourceEnd)
                if (!isCombiningMark(nextCodePoint) && nextCodePoint !in 0xFF9E..0xFF9F) break
                sourceEnd += Character.charCount(nextCodePoint)
            }

            val normalized = Normalizer.normalize(text.substring(sourceStart, sourceEnd), Normalizer.Form.NFKC)
                .lowercase(Locale.ROOT)
            var normalizedIndex = 0
            while (normalizedIndex < normalized.length) {
                val normalizedCodePoint = Character.codePointAt(normalized, normalizedIndex)
                val normalizedEnd = normalizedIndex + Character.charCount(normalizedCodePoint)
                when {
                    Character.isWhitespace(normalizedCodePoint) || normalizedCodePoint == 0x00A0 -> {
                        value.append(' ')
                        starts += sourceStart
                        ends += sourceEnd
                    }
                    !isPunctuation(normalizedCodePoint) -> {
                        value.appendCodePoint(normalizedCodePoint)
                        repeat(Character.charCount(normalizedCodePoint)) {
                            starts += sourceStart
                            ends += sourceEnd
                        }
                    }
                }
                normalizedIndex = normalizedEnd
            }
            index = sourceEnd
        }

        return NormalizedText(value.toString(), starts, ends)
    }

    private fun normalizeKeyword(keyword: String): String = normalizeForMatching(keyword).value.trim()

    private fun isCombiningMark(codePoint: Int): Boolean {
        return when (Character.getType(codePoint)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }
    }

    private fun isPunctuation(codePoint: Int): Boolean {
        return when (Character.getType(codePoint)) {
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt() -> true
            else -> false
        }
    }

    private fun validRanges(ranges: List<IntRange>, textLength: Int): List<IntRange> {
        if (textLength <= 0) return emptyList()
        return mergeRanges(ranges.mapNotNull { range ->
            if (range.isEmpty()) return@mapNotNull null
            val start = range.first.coerceIn(0, textLength)
            val endExclusive = range.last.toLong().plus(1).coerceIn(0L, textLength.toLong()).toInt()
            if (start >= endExclusive) null else start until endExclusive
        })
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.filterNot(IntRange::isEmpty).sortedBy(IntRange::first)
        if (sorted.isEmpty()) return emptyList()

        val merged = mutableListOf<IntRange>()
        var start = sorted.first().first
        var endExclusive = sorted.first().last.toLong() + 1L
        for (range in sorted.drop(1)) {
            val nextEndExclusive = range.last.toLong() + 1L
            if (range.first.toLong() <= endExclusive) {
                endExclusive = maxOf(endExclusive, nextEndExclusive)
            } else {
                merged += start until endExclusive.toInt()
                start = range.first
                endExclusive = nextEndExclusive
            }
        }
        merged += start until endExclusive.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return merged
    }
}
