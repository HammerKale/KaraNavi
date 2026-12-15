package com.karanavi.app.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.components.EmptyStateView
import com.karanavi.app.ui.components.SongCard
import com.karanavi.app.ui.components.SongListContent
import com.karanavi.app.ui.theme.KaraNaviTheme
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun songCard_displaysSongNameAndArtist() {
        val sample = SongItem(
            id = 1L,
            bvid = "BV1test",
            pageNum = 1,
            cid = 100L,
            partTitle = "晴天",
            duration = 250,
            cleanSongName = "晴天",
            cleanArtist = "周杰伦",
            language = SongLanguage.MANDARIN.label,
            isManuallyEdited = false,
            duplicateGroupId = null,
            isStarred = true,
            hasVocalVariants = true,
            offVocalPageNum = 2,
            onVocalPageNum = 1,
            videoTitle = "晴天 KTV",
            videoCoverUrl = "",
            upperName = "测试UP",
            pageCount = 2,
            favTime = 1700000000L,
            minCategoryName = null
        )

        composeTestRule.setContent {
            KaraNaviTheme {
                SongCard(
                    song = sample,
                    onPlayDefault = {},
                    onStarClick = {},
                    onEditClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText("晴天").assertExists()
        composeTestRule.onNodeWithText("周杰伦").assertExists()
    }

    @Test
    fun emptyStateView_displaysTitle() {
        composeTestRule.setContent {
            KaraNaviTheme {
                EmptyStateView(
                    icon = Icons.Rounded.MusicNote,
                    title = "暂无曲目",
                    subtitle = "点击右上角同步收藏夹"
                )
            }
        }

        composeTestRule.onNodeWithText("暂无曲目").assertExists()
    }

    @Test
    fun songListContent_handlesDuplicateSongIdsWithoutCrashing() {
        val sample = SongItem(
            id = 42L,
            bvid = "BV1dup",
            pageNum = 1,
            cid = 420L,
            partTitle = "晴天",
            duration = 250,
            cleanSongName = "晴天",
            cleanArtist = "周杰伦",
            language = SongLanguage.MANDARIN.label,
            isManuallyEdited = false,
            duplicateGroupId = null,
            isStarred = false,
            hasVocalVariants = false,
            offVocalPageNum = null,
            onVocalPageNum = null,
            videoTitle = "晴天 KTV",
            videoCoverUrl = "",
            upperName = "测试UP",
            pageCount = 1,
            favTime = 1700000000L,
            minCategoryName = null
        )

        composeTestRule.setContent {
            KaraNaviTheme {
                SongListContent(
                    songs = listOf(sample, sample.copy()),
                    onPlaySong = { _, _ -> },
                    onStarClick = {},
                    onEditClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText("晴天").assertExists()
    }
}
