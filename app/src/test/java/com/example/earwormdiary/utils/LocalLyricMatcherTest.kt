package com.example.earwormdiary.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLyricMatcherTest {
    @Test
    fun exactFileNamesWinEvenWhenNormalizationMakesThemIdentical() {
        val index = LocalLyricIndex(
            listOf(
                LocalLyricDocument("folder/∞.lrc", "君と / 相伴"),
                LocalLyricDocument("folder/￥.lrc", "運命 / 命运"),
                LocalLyricDocument("folder/X!.lrc", "昼 / 白天"),
                LocalLyricDocument("folder/X.lrc", "夜 / 夜晚")
            ),
            listOf(
                LocalLyricTrack("a", "∞", "folder/∞.flac"),
                LocalLyricTrack("b", "￥", "folder/￥.flac"),
                LocalLyricTrack("c", "X", "folder/X!.flac"),
                LocalLyricTrack("d", "X", "folder/X.mp3")
            )
        )

        assertEquals(4, index.songCount)
        assertEquals("b", index.search("運命").single().trackKey)
        assertEquals("c", index.search("白天").single().trackKey)
        assertEquals("d", index.search("夜晚").single().trackKey)
    }

    @Test
    fun matchesLocalLrcToAudioFilenameAndReturnsSnippet() {
        val matches = LocalLyricMatcher.search(
            documents = listOf(
                LocalLyricDocument(
                    fileName = "Morning-Light.lrc",
                    contents = "[00:01.20]quiet intro\n[00:02.40]The morning light is calling\n[00:03.60]I follow it home"
                )
            ),
            tracks = listOf(
                LocalLyricTrack("track-1", "Different metadata title", "Music/Ｍｏｒｎｉｎｇ－Ｌｉｇｈｔ.flac"),
                LocalLyricTrack("track-2", "Unrelated song", "unrelated.mp3")
            ),
            query = "MORNING calling"
        )

        assertEquals(1, matches.size)
        assertEquals("track-1", matches.single().trackKey)
        assertEquals("The morning light is calling\nI follow it home", matches.single().snippet.text)
        assertEquals(listOf(4..10, 21..27), matches.single().snippet.matchedRanges)
    }

    @Test
    fun fallsBackToSongTitleWhenAudioPathDoesNotMatchLrcName() {
        val matches = LocalLyricMatcher.search(
            documents = listOf(LocalLyricDocument("月光.lrc", "月光洒在窗边\n等待黎明")),
            tracks = listOf(LocalLyricTrack("track-1", "月光", "tree://provider/opaque-id")),
            query = "窗边"
        )

        assertEquals(1, matches.size)
        assertTrue(matches.single().snippet.text.contains("月光洒在窗边"))
    }

    @Test
    fun searchesJapaneseLyricsAndTheirChineseTranslationWithArtistSuffixFilename() {
        val document = LocalLyricDocument(
            fileName = "Destiny - Aimer.lrc",
            contents = "[ti:運命 / Destiny]\n" +
                "[00:01.00]僕らの運命を信じて\n" +
                "[00:02.00]相信我们共同的命运"
        )
        val tracks = listOf(
            LocalLyricTrack(
                key = "track-1",
                title = "Destiny",
                fileName = "Music/Aimer/Destiny.flac",
                artist = "Aimer"
            ),
            LocalLyricTrack("track-2", "Unrelated", "Music/Other.flac", "Other")
        )

        val japaneseMatches = LocalLyricMatcher.search(listOf(document), tracks, "運命")
        val translatedMatches = LocalLyricMatcher.search(listOf(document), tracks, "命运")

        assertEquals(listOf("track-1"), japaneseMatches.map { it.trackKey })
        assertTrue(japaneseMatches.single().snippet.text.contains("僕らの運命を信じて"))
        assertEquals(listOf("track-1"), translatedMatches.map { it.trackKey })
        assertTrue(translatedMatches.single().snippet.text.contains("相信我们共同的命运"))
    }

    @Test
    fun matchesLrcTitleMetadataWhenFileNameIsOpaque() {
        val matches = LocalLyricMatcher.search(
            documents = listOf(
                LocalLyricDocument("123.lrc", "\uFEFF[ti:命运]\n[ar:歌手乙]\n[00:01.00]歌詞の本文")
            ),
            tracks = listOf(
                LocalLyricTrack("track-1", "命运", "567.flac", "歌手甲"),
                LocalLyricTrack("track-2", "命运", "890.flac", "歌手乙")
            ),
            query = "本文"
        )

        assertEquals(listOf("track-2"), matches.map { it.trackKey })
    }

    @Test
    fun indexesBothSidesOfBilingualLinesAndHighlightsTheMatchingSideFirst() {
        val index = LocalLyricIndex(
            documents = listOf(
                LocalLyricDocument(
                    "album/a.b.lrc",
                    "\uFEFF[id:42]\r\n[ti:運命]\r\n[00:00.00]前奏\r\n" +
                        "[00:22.33]この運命を信じて / 我们相信命运的指引\r\n"
                ),
                LocalLyricDocument("album/a.c.LRC", "[00:01.00]風と運命 ／ 风与宿命"),
                LocalLyricDocument("other/a.b.lrc", "[ti:運命]\n[00:00.00]別の曲 / 另一首歌")
            ),
            tracks = listOf(
                LocalLyricTrack("a", "one", "album/a.b.flac"),
                LocalLyricTrack("b", "two", "album/a.c.mp3"),
                LocalLyricTrack("c", "three", "other/a.b.flac")
            )
        )

        val japanese = index.search("運命")
        assertEquals(listOf("a", "b"), japanese.map { it.trackKey })
        assertEquals("この運命を信じて\n我们相信命运的指引", japanese.first().snippet.text)
        assertEquals(listOf(2..3), japanese.first().snippet.matchedRanges)
        val chinese = index.search("命运").single()
        assertEquals("a", chinese.trackKey)
        assertEquals("我们相信命运的指引\nこの運命を信じて", chinese.snippet.text)
        assertEquals(listOf(4..5), chinese.snippet.matchedRanges)
        assertEquals("b", index.search("宿命").single().trackKey)
        assertTrue(index.search("没有这个词").isEmpty())
        assertTrue(index.search("   ").isEmpty())
    }

    @Test
    fun searchesSeparateTranslationsWithoutDuplicatingSongsOrMatchingPartialTitles() {
        val index = LocalLyricIndex(
            listOf(
                LocalLyricDocument("album/song.lrc", "[00:01.00]運命とｶﾞﾗｽ"),
                LocalLyricDocument("album/song.zh-CN.lrc", "[00:01.00]命运与玻璃"),
                LocalLyricDocument("another song.lrc", "[00:01.00]无关歌词")
            ),
            listOf(LocalLyricTrack("song", "song", "album/song.flac"))
        )

        assertEquals("song", index.search("玻璃").single().trackKey)
        assertEquals("song", index.search("運命 命运").single().trackKey)
        assertEquals(listOf(3..6), index.search("ガラス").single().snippet.matchedRanges)
        assertTrue(index.search("无关").isEmpty())
    }

    @Test
    fun searchesLongTranslationWithoutUsingNormalizedOffsetsInOriginalText() {
        val matches = LocalLyricMatcher.search(
            listOf(LocalLyricDocument(
                "a.lrc", "[00:01.00]ｶﾞﾗｽ，ABC\n[00:02.00]雨 / " +
                    "前".repeat(80) + "🙂命运" + "后".repeat(80)
            )),
            listOf(LocalLyricTrack("a", "a", "a.mp3")),
            "命运"
        )

        val snippet = matches.single().snippet
        assertTrue(snippet.text.lineSequence().first().contains("命运"))
        assertEquals("命运", snippet.text.substring(snippet.matchedRanges.single()))
    }
}
