package com.example.earwormdiary.utils

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HistorySearchTest {
    private val readings = File("src/main/assets/search/han_readings.tsv").readLines()
        .filterNot { it.startsWith('#') }.associate { line ->
            val (code, reading) = line.split('\t')
            code.toInt(16).toChar() to reading
        }
    private val search = HistorySearch(readings)

    @Test fun chineseTitleArtistPinyinAndInitials() {
        val terms = search.terms("晴天", "周杰伦")
        listOf("晴", "杰伦", "qing tian", "QINGTIAN", "zhoujielun", "zjl", "qing 周杰").forEach {
            assertTrue("Query should match: $it", search.matches(terms, it))
        }
        assertFalse(search.matches(terms, "陈奕迅"))
        assertFalse(search.matches(terms, "qing unrelated"))
    }

    @Test fun hiraganaAndKatakanaRomaji() {
        val terms = search.terms("きゃりーぱみゅぱみゅ", "ヨルシカ")
        listOf("kyari", "kyariipamyupamyu", "yorushika", "ヨル", "ぱみゅ").forEach {
            assertTrue("Query should match: $it", search.matches(terms, it))
        }
    }

    @Test fun voicedHalfWidthLongVowelsAndSmallTsu() {
        assertTrue(search.matches(search.terms("がっこう", "ｶﾞｯｺｳ"), "gakkou"))
        assertTrue(search.matches(search.terms("スーパー", ""), "supa"))
        assertTrue(search.matches(search.terms("まっちゃ", ""), "matcha"))
        assertTrue(search.matches(search.terms("しょうじょ", ""), "shōjo"))
        assertTrue(search.matches(search.terms("シティ", ""), "siti"))
    }

    @Test fun caseAccentsPunctuationWhitespaceAndMixedTokens() {
        val terms = search.terms("ＤＲＥＡＭ — Café", "宇多田ヒカル")
        assertTrue(search.matches(terms, "dream cafe"))
        assertTrue(search.matches(terms, "CAFE hikaru"))
        assertTrue(search.matches(terms, "   "))
        assertFalse(search.matches(terms, "dream queen"))
    }

    @Test fun bundledReadingsAreNotAnEmptyFallback() {
        assertTrue(readings.size > 26000)
        assertEquals("zhou", readings['周'])
        assertEquals("qing", readings['晴'])
    }

    @Test fun commonPolyphonicMusicTitlesAndSurnames() {
        assertTrue(search.matches(search.terms("音乐之声", "单依纯"), "yinyue"))
        assertTrue(search.matches(search.terms("音乐之声", "单依纯"), "shanyichun"))
        assertTrue(search.matches(search.terms("重庆", "曾轶可"), "chongqing zeng"))
        assertTrue(search.matches(search.terms("平凡之路", "朴树"), "piaoshu"))
    }
}
