package com.example.earwormdiary.data.model

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class SongHistoryIdentityTest {
    @Test fun sameTitleAndArtistAreIndependentOfCaseAndOuterWhitespace() {
        assertEquals(songHistoryKey(" Song ", "ARTIST", false, false),
            songHistoryKey("song", "artist ", false, false))
        assertNotEquals(songHistoryKey("song", "artist", false, false),
            songHistoryKey("song", "another artist", false, false))
    }

    @Test fun textNotesAndNoSongHaveSeparateIdentities() {
        assertNotEquals(songHistoryKey("Song", "无", true, false),
            songHistoryKey("Song", "无", false, false))
        assertEquals("none", songHistoryKey("anything", "anyone", false, true))
    }

    @Test fun deviceLocaleDoesNotChangeSongIdentity() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals(songHistoryKey("INDIGO", "IRIS", false, false),
                songHistoryKey("indigo", "iris", false, false))
        } finally { Locale.setDefault(previous) }
    }

    @Test fun importedTextWithArtistKeepsSongIdentityAndDistinguishesNamesakes() {
        assertEquals(songHistoryKey("同名", "歌手 A", true, false),
            songHistoryKey("同名", "歌手 A", false, false))
        assertNotEquals(songHistoryKey("同名", "歌手 A", true, false),
            songHistoryKey("同名", "歌手 B", true, false))
        assertEquals(songHistoryKey("便笺", "无", true, false),
            songHistoryKey("便笺", "Unknown Artist", true, false))
    }
}
