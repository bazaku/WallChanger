package com.bazaku.wallchanger.ui

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bazaku.wallchanger.data.WatchedFolder
import com.bazaku.wallchanger.wallChangerAppContainer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderRowGestureTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun longPressRequestsRemovalAndSwipeDoesNot() {
        var opens = 0
        var removals = 0
        composeRule.setContent {
            FolderRow(
                folder = WatchedFolder(uri = "content://test/tree/Photos", displayName = "Photos"),
                imageCount = 1,
                imageSource = LocalContext.current.wallChangerAppContainer().imageSource,
                isCurrent = false,
                onToggle = {},
                onFavoriteChange = {},
                onRemove = { removals++ },
                onClick = { opens++ },
            )
        }

        val row = composeRule.onNodeWithText("Photos (1)")
        row.performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(1, opens)
            assertEquals(0, removals)
        }

        row.performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals(1, opens)
            assertEquals(1, removals)
        }

        row.performTouchInput { swipeLeft() }
        composeRule.runOnIdle {
            assertEquals(1, removals)
        }
    }
}
