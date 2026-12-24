package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.AppLanguage
import com.example.data.model.SonvaThemeMode
import com.example.ui.screens.AuraPreviewFormat
import com.example.ui.screens.AuraPreviewLabScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SonvaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class AuraPreviewLabRobolectricTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `settings screen shows temporary Aura Preview Lab entry and triggers callback`() {
    var opened = false
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        SettingsScreen(
          language = AppLanguage.EN,
          themeMode = SonvaThemeMode.DARK,
          onOpenAppearance = {},
          onOpenLibraryStorage = {},
          onOpenEqualizer = {},
          onOpenPlaybackVideo = {},
          onOpenAura = {},
          onOpenNotificationSettings = {},
          onOpenPrivacySecurity = {},
          onOpenBackupAbout = {},
          onBack = {},
          onOpenAuraPreviewLab = { opened = true },
        )
      }
    }

    composeRule.onNodeWithTag("settings_entry_aura_preview_lab")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()

    assertTrue(opened)
  }

  @Test
  fun `settings screen hides Aura Preview Lab entry when callback is omitted`() {
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        SettingsScreen(
          language = AppLanguage.EN,
          themeMode = SonvaThemeMode.DARK,
          onOpenAppearance = {},
          onOpenLibraryStorage = {},
          onOpenEqualizer = {},
          onOpenPlaybackVideo = {},
          onOpenAura = {},
          onOpenNotificationSettings = {},
          onOpenPrivacySecurity = {},
          onOpenBackupAbout = {},
          onBack = {},
        )
      }
    }

    composeRule.onNodeWithTag("settings_entry_aura_preview_lab").assertDoesNotExist()
  }

  @Test
  fun `preview lab controls toggle play pause restart loop and backdrops`() {
    var backPressed = false
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.EN) {
        AuraPreviewLabScreen(
          onBack = { backPressed = true },
          initialFormat = AuraPreviewFormat.WEBP_ALPHA,
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_lab_root").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_preview_stage").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_preview_backdrop_sonva").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_preview_status_pill").assertTextEquals("Playing")

    // Pause control
    composeRule.onNodeWithTag("aura_preview_pause_btn").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_status_pill").assertTextEquals("Paused")

    // Play control
    composeRule.onNodeWithTag("aura_preview_play_btn").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_status_pill").assertTextEquals("Playing")

    // Restart control
    composeRule.onNodeWithTag("aura_preview_restart_btn").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_status_pill").assertTextEquals("Playing")

    // Loop toggle
    composeRule.onNodeWithTag("aura_preview_loop_switch").performScrollTo().assertIsOn().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_loop_switch").assertIsOff()

    // Backdrop switching: Dark & Light
    composeRule.onNodeWithTag("aura_preview_bg_dark_btn").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_backdrop_dark").assertIsDisplayed()

    composeRule.onNodeWithTag("aura_preview_bg_light_btn").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_backdrop_light").assertIsDisplayed()

    // Specs card visible
    composeRule.onNodeWithTag("aura_preview_specs_card").performScrollTo().assertIsDisplayed()

    // Back button works
    composeRule.onNodeWithTag("appbar_back_button").performClick()
    assertTrue(backPressed)
  }

  @Test
  @Config(sdk = [24], qualifiers = "w411dp-h915dp")
  fun `preview lab handles API 24 gracefully when WebP alpha mode is selected`() {
    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
        AuraPreviewLabScreen(
          onBack = {},
          initialFormat = AuraPreviewFormat.WEBP_ALPHA,
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("aura_preview_lab_root").assertIsDisplayed()
    composeRule.onNodeWithTag("aura_preview_stage").assertIsDisplayed()
  }
}
