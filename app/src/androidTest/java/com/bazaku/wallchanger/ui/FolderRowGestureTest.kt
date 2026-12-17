package com.bazaku.wallchanger.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    fun longPressOffersFavoriteAndDeleteActions() {
        var opens = 0
        var removals = 0
        val favorite = mutableStateOf(false)
        composeRule.setContent {
            FolderRow(
                folder = WatchedFolder(
                    uri = "content://test/tree/Photos",
                    displayName = "Photos",
                    isFavorite = favorite.value,
                ),
                imageCount = 1,
                imageSource = LocalContext.current.wallChangerAppContainer().imageSource,
                isCurrent = false,
                onToggle = {},
                onFavoriteChange = { favorite.value = it },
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

        val star = composeRule.onNodeWithContentDescription("Favorite Photos", useUnmergedTree = true)
        val delete = composeRule.onNodeWithText("Delete folder")
        star.assertDoesNotExist()

        row.performTouchInput { swipeLeft() }
        delete.assertDoesNotExist()

        row.performTouchInput { longClick() }
        delete.assertExists()
        composeRule.runOnIdle {
            assertEquals(1, opens)
            assertEquals(0, removals)
        }

        composeRule.onNodeWithText("Add to favorites").performClick()
        star.assertExists()
        delete.assertDoesNotExist()

        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Remove favorite").performClick()
        star.assertDoesNotExist()

        row.performTouchInput { longClick() }
        delete.performClick()
        composeRule.runOnIdle {
            assertEquals(1, removals)
        }
    }
}
