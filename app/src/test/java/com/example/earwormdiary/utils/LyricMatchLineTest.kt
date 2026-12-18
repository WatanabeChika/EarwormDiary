package com.example.earwormdiary.utils

import com.example.earwormdiary.data.network.NeteaseApi
import com.example.earwormdiary.data.network.QqMusicApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricMatchLineTest {
    private fun index(vararg documents: LocalLyricDocument) = LocalLyricIndex(
        documents.toList(),
        listOf(LocalLyricTrack("a", "Song", "Song.flac"), LocalLyricTrack("b", "Other", "Other.mp3"))
    )

    @Test
    fun showsRepeatedChorusAndAllMatchesInOriginalAndTranslatedLines() {
        val library = index(
            LocalLyricDocument("Song.lrc",
                "[ti:運命]\n[01:20.123][00:05.2]運命と運命 / 命运\n[00:32.11]未来\n[00:38.00]運命"),
            LocalLyricDocument("Song.zh-CN.lrc", "[00:32.110]相信命运\n[00:38.0]命运"),
            LocalLyricDocument("Other.lrc", "[00:10]運命")
        )
        val matches = library.matchesForTrack("a", "運命 命运")
        assertEquals(listOf("00:05", "00:32", "00:38", "01:20"), matches.map { it.position })
        assertEquals(listOf(0..1, 3..4, 6..7), matches.first().snippet.matchedRanges)
        assertEquals("未来\n相信命运", matches[1].snippet.text)
        assertEquals(listOf(5..6), matches[1].snippet.matchedRanges)
        assertEquals("運命\n命运", matches[2].snippet.text)
        assertEquals(matches.first().snippet, matches.last().snippet)
        assertTrue(library.matchesForTrack("missing", "運命").isEmpty())
    }

    @Test
    fun untimedLinesKeepTheirPositionsAndDoNotCropLongMatches() {
        val line = "a".repeat(180) + "🙂ｶﾞﾗｽ Test, ＴＥＳＴ"
        val library = index(LocalLyricDocument("Song.lrc", "intro\n$line\n$line"))
        val matches = library.matchesForTrack("a", "ガラス test")
        assertEquals(listOf("第2行", "第3行"), matches.map { it.position })
        assertEquals(line, matches.first().snippet.text)
        assertEquals(listOf("ｶﾞﾗｽ", "Test", "ＴＥＳＴ"),
            matches.first().snippet.matchedRanges.map(line::substring))
        assertTrue(library.matchesForTrack("a", "").isEmpty())
    }

    @Test
    fun timestampsAndMetadataAreNotSearchHitsAndPreviewSkipsEmptyTimedLines() {
        val library = index(LocalLyricDocument("Song.lrc",
            "[ar:artist]\n[00:01.12]Hello\n[00:06.20]\n[00:15.00]world"))
        assertTrue(library.search("artist").isEmpty())
        assertTrue(library.search("15").isEmpty())
        assertEquals("Hello\nworld", library.search("hello").single().snippet.text)
        assertTrue(library.matchesForTrack("a", "15").isEmpty())
    }

    @Test
    fun providerResponsesIncludeTranslationsAndAllChorusLines() {
        val netease = NeteaseApi.parseLyrics(
            """{"code":200,"lrc":{"lyric":"[00:12.00]Hi\n[00:20.00]Hi"},"tlyric":{"lyric":"[00:12]你好"}}"""
        )
        val qq = QqMusicApi.parseLyrics(
            """{"code":0,"retcode":0,"lyric":"[00:12.00]Hi&#10;[00:20.00]Hi","trans":"[00:12]你好"}"""
        )
        for (documents in listOf(netease, qq)) {
            val lines = matchingLyricLines(documents.map(::prepareLyrics), "hi 你好")
            assertEquals(listOf("00:12", "00:20"), lines.map { it.position })
            assertEquals("Hi\n你好", lines.first().snippet.text)
            assertEquals(listOf(0..1, 3..4), lines.first().snippet.matchedRanges)
        }
        assertTrue(NeteaseApi.parseLyrics("""{"code":200,"nolyric":true}""").isEmpty())
        assertTrue(QqMusicApi.parseLyrics("""{"retcode":1,"lyric":"error"}""").isEmpty())
    }
}
