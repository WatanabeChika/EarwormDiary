package com.example.earwormdiary.utils

import org.junit.Assert.*
import org.junit.Test

class LocalSongMatchingTest {
    @Test fun exactArtistWinsEvenWhenPartialAppearsFirst() {
        assertEquals(1, findArtistMatchIndex("周杰伦", listOf("周杰伦 / 费玉清", "周杰伦")))
    }

    @Test fun normalizeCaseWidthAndWhitespace() {
        assertEquals(1, findArtistMatchIndex("  ＡＲＴＩＳＴ  Name ", listOf("Another Artist", "Artist   name")))
    }

    @Test fun onlyOnePartialArtistIsAccepted() {
        assertEquals(0, findArtistMatchIndex("费玉清", listOf("周杰伦 / 费玉清", "周杰伦")))
        assertNull(findArtistMatchIndex("周杰伦", listOf("周杰伦 / 费玉清", "周杰伦 / 袁咏琳")))
    }

    @Test fun unknownArtistDoesNotPretendToBeAnArtistMatch() {
        listOf("", "无", "Unknown", "Unknown Artist", "未知歌手").forEach { artist ->
            assertNull(findArtistMatchIndex(artist, listOf(artist, "周杰伦")))
        }
    }

    @Test fun unrelatedArtistIsNotAMatch() {
        assertNull(findArtistMatchIndex("周杰伦", listOf("陈奕迅", "林俊杰")))
    }
}
