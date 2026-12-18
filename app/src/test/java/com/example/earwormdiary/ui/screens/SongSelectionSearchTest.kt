package com.example.earwormdiary.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongSelectionSearchTest {
    private val netease = OnlineSearchProvider.NETEASE
    private val qq = OnlineSearchProvider.QQ_MUSIC

    @Test
    fun blankOrPendingLocalSearchNeverStartsNetworkSearch() {
        assertNull(resolveSearchProvider(" ", 0, null, netease))
        assertNull(resolveSearchProvider("運命", null, null, netease))
        assertNull(resolveSearchProvider("運命", null, qq, netease))
    }

    @Test
    fun localMatchesWaitForExplicitProviderIncludingAfterModeChange() {
        assertNull(resolveSearchProvider("運命", 80, null, qq))
        assertEquals(qq, resolveSearchProvider("運命", 80, qq, netease))
        assertEquals(netease, resolveSearchProvider("運命", 80, netease, qq))
        assertNull(resolveSearchProvider("命运", 96, null, netease))
    }

    @Test
    fun completedEmptySearchAutomaticallyUsesOnlyThePreferredSource() {
        assertEquals(netease, resolveSearchProvider("no result", 0, null, netease))
        assertEquals(qq, resolveSearchProvider("no result", 0, null, qq))
        assertEquals(qq, resolveSearchProvider("no result", 0, qq, netease))
    }
}
