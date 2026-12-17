package com.bazaku.wallchanger.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun navigationBarShowsFoldersBeforeSettings() {
        composeRule.setContent {
            AppNavigationBar(
                selectedTab = AppTab.FOLDERS,
                onTabSelected = {},
            )
        }

        composeRule.onNodeWithText("Folders").assertIsDisplayed()
        composeRule.onNodeWithText("Preview").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun selectingPreviewNotifiesTheSelectedTab() {
        var selectedTab = AppTab.FOLDERS
        composeRule.setContent {
            AppNavigationBar(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
            )
        }

        composeRule.onNodeWithText("Preview").performClick()

        assertEquals(AppTab.PREVIEW, selectedTab)
    }

    @Test
    fun selectingSettingsNotifiesTheSelectedTab() {
        var selectedTab = AppTab.FOLDERS
        composeRule.setContent {
            AppNavigationBar(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
            )
        }

        composeRule.onNodeWithText("Settings").performClick()

        assertEquals(AppTab.SETTINGS, selectedTab)
    }

    @Test
    fun settingsScreenShowsSettingsTitle() {
        composeRule.setContent {
            SettingsScreen()
        }

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun settingsScreenShowsWallpaperRotationOptions() {
        composeRule.setContent {
            SettingsScreen()
        }

        composeRule.onNodeWithText("Change wallpaper on unlock").assertIsDisplayed()
        composeRule.onNodeWithText("Auto change wallpaper").assertIsDisplayed()
        composeRule.onNodeWithText("1 hour").assertIsDisplayed()
    }

    @Test
    fun settingsScreenOpensWallpaperDebug() {
        var opened = false
        composeRule.setContent {
            SettingsScreen(onOpenDebug = { opened = true })
        }

        composeRule.onNodeWithText("Wallpaper debug").performScrollTo().performClick()

        assertTrue(opened)
    }
}
