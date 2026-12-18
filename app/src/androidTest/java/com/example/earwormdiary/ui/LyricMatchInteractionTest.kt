package com.example.earwormdiary.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.ui.screens.SongListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LyricMatchInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun detailActionIsBesideTheTitleAndDoesNotSelectTheSong() {
        var selected = 0
        var opened = 0
        compose.setContent {
            MaterialTheme {
                SongListItem(
                    song = LocalSong.createText("测试歌曲"),
                    onClick = { selected++ },
                    matchedLyricSnippet = "運命と未来",
                    matchedLyricRanges = listOf(0..1),
                    onDetails = { opened++ }
                )
            }
        }
        val action = compose.onNodeWithText("详情")
        action.assertHeightIsAtLeast(48.dp)
        val preview = compose.onNodeWithText("運命と未来", useUnmergedTree = true)
        val title = compose.onAllNodesWithText("测试歌曲", useUnmergedTree = true).fetchSemanticsNodes()
        val bounds = action.fetchSemanticsNode().boundsInRoot
        assertTrue(title.any { it.boundsInRoot.right <= bounds.left })
        assertTrue(bounds.bottom <= preview.fetchSemanticsNode().boundsInRoot.top + 1)
        action.performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(0, selected)
        }
    }
}
