package com.example.earwormdiary.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSnippetUtilsTest {
    @Test
    fun cleanLyricsRemovesLrcMarkupAndDecodesHtmlEntities() {
        val cleaned = LyricSnippetUtils.cleanLyrics(
            "[00:12.34][01:02.345]<b>你好</b>&#10;It&apos;s &quot;me&quot; &amp; you&#39;s"
        )

        assertEquals("你好\nIt's \"me\" & you's", cleaned.text)
        assertEquals(listOf(0..1), cleaned.serverMatchedRanges)
    }

    @Test
    fun extractsMatchingChineseLineAndFollowingLyricLine() {
        val snippet = LyricSnippetUtils.extractSnippet(
            "前奏\n月光洒在窗边\n你是我的唯一\n最后一行",
            "我的 唯一"
        )

        assertNotNull(snippet)
        assertEquals("你是我的唯一\n最后一行", snippet?.text)
        assertEquals(listOf(2..5), snippet?.matchedRanges)
    }

    @Test
    fun matchesEnglishIgnoringCaseAndFullWidthAndPunctuation() {
        val text = "ＡＢＣ，Hello—WORLD!"
        val ranges = LyricSnippetUtils.matchRanges(text, "abc hello world")

        assertEquals(listOf(0..2, 4..8, 10..14), ranges)
        ranges.forEach { assertTrue(it.first >= 0 && it.last < text.length) }
    }

    @Test
    fun matchesJapaneseHalfWidthKanaAndMixedKanjiKana() {
        val text = "夜空にｶﾞﾗｽの靴が光る"
        val ranges = LyricSnippetUtils.matchRanges(text, "ガラス 靴")

        assertEquals(listOf(3..6, 8..8), ranges)
        ranges.forEach { assertTrue(it.first >= 0 && it.last < text.length) }
    }

    @Test
    fun usesServerHighlightWhenLocalQueryCannotMatchAndBoundsRanges() {
        val text = "歌詞🙂片段"
        val ranges = LyricSnippetUtils.matchRanges(
            text = text,
            query = "no local match",
            fallbackRanges = listOf(-8..-2, 2..99, 12..30)
        )

        assertEquals(listOf(2..text.lastIndex), ranges)
        ranges.forEach { assertTrue(it.first >= 0 && it.last < text.length) }
    }

    @Test
    fun truncatesLongLyricAroundFirstMatchWithSafeHighlightedOffsets() {
        val text = "前綴" + "甲".repeat(40) + "記憶的歌詞" + "乙".repeat(50)
        val snippet = LyricSnippetUtils.extractSnippet(text, "記憶的歌詞", maxLines = 1, maxLineLength = 24)

        assertNotNull(snippet)
        assertTrue(snippet!!.text.startsWith("…"))
        assertTrue(snippet.text.endsWith("…"))
        assertTrue(snippet.text.contains("記憶的歌詞"))
        assertEquals(listOf(snippet.text.indexOf("記憶")..(snippet.text.indexOf("記憶") + 4)), snippet.matchedRanges)
        snippet.matchedRanges.forEach { assertTrue(it.first >= 0 && it.last < snippet.text.length) }
    }

    @Test
    fun fallsBackToServiceRangesWhenSearchNormalizationDoesNotMatch() {
        val text = "歌词🙂片段"
        val cleaned = LyricSnippetUtils.cleanLyrics("<em>$text</em>")
        val ranges = LyricSnippetUtils.matchRanges(
            cleaned.text,
            "missing",
            cleaned.serverMatchedRanges + listOf(-8..-2, 12..30)
        )

        assertEquals(listOf(0..text.lastIndex), ranges)
        ranges.forEach { assertTrue(it.first >= 0 && it.last < text.length) }
    }
}
