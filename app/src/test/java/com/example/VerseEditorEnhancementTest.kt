package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.example.data.lyrics.VerseEditorDraftStore
import com.example.data.model.AppLanguage
import com.example.data.model.AudioTrack
import com.example.data.model.PlaybackSnapshot
import com.example.data.model.SonvaThemeMode
import com.example.ui.screens.EditLyricsScreen
import com.example.ui.theme.SonvaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VerseEditorEnhancementTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var draftStore: VerseEditorDraftStore

  private val sampleTrack = AudioTrack(
    id = "track_verse_editor_1",
    uri = "content://media/external/audio/media/501",
    title = "ذكرينا",
    artist = "عبد الله جابر",
    album = "SONVA Sessions",
    durationMs = 225_000L,
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    context.getSharedPreferences(VerseEditorDraftStore.PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .clear()
      .commit()
    draftStore = VerseEditorDraftStore(context)
  }

  @Test
  fun `draft store formats LRC tags and clocks accurately`() {
    assertEquals("[00:00.00]", VerseEditorDraftStore.formatLrcTag(0L))
    assertEquals("[00:20.26]", VerseEditorDraftStore.formatLrcTag(20_265L))
    assertEquals("[02:05.09]", VerseEditorDraftStore.formatLrcTag(125_099L))

    assertEquals("00:00", VerseEditorDraftStore.formatClock(0L))
    assertEquals("01:23", VerseEditorDraftStore.formatClock(83_400L))
    assertEquals("03:45", VerseEditorDraftStore.formatClock(225_000L))
    assertEquals("1:01:05", VerseEditorDraftStore.formatClock(3_665_000L))
  }

  @Test
  fun `applyTimestampToCurrentLine inserts and replaces tags cleanly without duplicates`() {
    val line1 = "ذكرينا كيف مرَّ الحزنُ فينا"
    val line2 = "وامضِ بنا نحو الصباح"
    val multi = "$line1\n$line2"

    // Insert on first line
    val afterFirst = VerseEditorDraftStore.applyTimestampToCurrentLine(
      currentValue = TextFieldValue(multi, TextRange(5)),
      positionMs = 12_340L,
    )
    assertEquals("[00:12.34] $line1\n$line2", afterFirst.text)

    // Re-insert on first line -> replaces tag instead of stacking duplicates
    val afterReplace = VerseEditorDraftStore.applyTimestampToCurrentLine(
      currentValue = TextFieldValue(afterFirst.text, TextRange(15)),
      positionMs = 15_670L,
    )
    assertEquals("[00:15.67] $line1\n$line2", afterReplace.text)
    assertFalse("Should not duplicate LRC tag", afterReplace.text.contains("[00:12.34]"))

    // Replace short [mm:ss] format as well
    val afterShortReplace = VerseEditorDraftStore.applyTimestampToCurrentLine(
      currentValue = TextFieldValue("[01:02] $line1", TextRange(0)),
      positionMs = 64_080L,
    )
    assertEquals("[01:04.08] $line1", afterShortReplace.text)

    // Insert on second line leaves first line untouched
    val cursorOnLine2 = afterReplace.text.indexOf(line2) + 3
    val afterSecond = VerseEditorDraftStore.applyTimestampToCurrentLine(
      currentValue = TextFieldValue(afterReplace.text, TextRange(cursorOnLine2)),
      positionMs = 42_500L,
    )
    assertEquals("[00:15.67] $line1\n[00:42.50] $line2", afterSecond.text)
  }

  @Test
  fun `draft store isolates drafts bounds undo history and clears when reverted to base`() {
    val history = (1..45).map { "step_$it" }
    draftStore.saveDraft(
      trackId = sampleTrack.id,
      draftText = "draft final",
      baseRawText = "original",
      undoHistory = history,
    )

    val loaded = draftStore.loadDraft(sampleTrack.id)
    assertNotNull(loaded)
    assertEquals("draft final", loaded!!.draftText)
    assertEquals("original", loaded.baseRawText)
    assertEquals(VerseEditorDraftStore.MAX_UNDO_STEPS, loaded.undoHistory.size)
    assertEquals("step_45", loaded.undoHistory.last())

    // Saving identical text to base clears the draft automatically
    draftStore.saveDraft(
      trackId = sampleTrack.id,
      draftText = "original",
      baseRawText = "original",
      undoHistory = emptyList(),
    )
    assertNull(draftStore.loadDraft(sampleTrack.id))
  }

  @Test
  fun `mini player clock play pause toggle and live timestamp insertion work without losing position`() {
    var playbackState by mutableStateOf(
      PlaybackSnapshot(
        currentTrack = sampleTrack,
        playing = true,
        positionMs = 18_000L, // intentionally stale snapshot
        durationMs = sampleTrack.durationMs,
      )
    )
    var livePositionMs by mutableLongStateOf(20_260L)
    var playPauseCalls = 0
    var savedText = ""

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
        EditLyricsScreen(
          track = sampleTrack,
          initialRawText = "السطر الأول\nالسطر الثاني",
          onSave = { _, txt -> savedText = txt },
          onClear = {},
          onBack = {},
          currentPositionMs = playbackState.positionMs,
          playbackState = playbackState,
          onPlayPause = {
            playPauseCalls++
            playbackState = playbackState.copy(playing = !playbackState.playing)
          },
          onNext = {},
          onPrevious = {},
          onOpenPlayer = {},
          getCurrentPositionMs = { livePositionMs },
          draftStore = draftStore,
        )
      }
    }

    // MiniPlayer and compact clock strip are displayed with live time & total duration
    composeRule.onNodeWithTag("mini_player_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_lyrics_playback_time").assertIsDisplayed()
    composeRule.onNodeWithText("00:20").assertIsDisplayed()
    composeRule.onNodeWithText("03:45").assertIsDisplayed()

    // Pause then resume without losing playback position
    composeRule.onNodeWithTag("mini_play_pause_button").performClick()
    composeRule.waitForIdle()
    assertEquals(1, playPauseCalls)
    assertFalse(playbackState.playing)
    assertEquals(18_000L, playbackState.positionMs)

    // Move live position forward and resume
    livePositionMs = 45_890L
    composeRule.onNodeWithTag("mini_play_pause_button").performClick()
    composeRule.waitForIdle()
    assertEquals(2, playPauseCalls)
    assertTrue(playbackState.playing)

    // Move cursor to line 1 and insert timestamp using live millisecond position (not stale 18s!)
    composeRule.onNodeWithTag("edit_lyrics_field").performTextInputSelection(TextRange(0))
    composeRule.onNodeWithTag("edit_lyrics_insert_ts_btn").performClick()
    composeRule.waitForIdle()

    // Re-insert at a newer timestamp on the SAME line -> replaces cleanly without duplicating
    livePositionMs = 52_110L
    composeRule.onNodeWithTag("edit_lyrics_insert_ts_btn").performClick()
    composeRule.waitForIdle()

    // Move cursor to line 2 and insert timestamp
    val line2Cursor = "[00:52.11] السطر الأول\n".length + 2
    composeRule.onNodeWithTag("edit_lyrics_field").performTextInputSelection(TextRange(line2Cursor))
    livePositionMs = 63_450L
    composeRule.onNodeWithTag("edit_lyrics_insert_ts_btn").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("edit_lyrics_save_btn").performClick()
    assertEquals("[00:52.11] السطر الأول\n[01:03.45] السطر الثاني", savedText)
    assertFalse("Should not contain replaced timestamp", savedText.contains("[00:45.89]"))
    assertNull("Draft should be cleared after saving", draftStore.loadDraft(sampleTrack.id))
  }

  @Test
  fun `draft persists across exit and reopen and supports step by step undo without wiping original`() {
    var mounted by mutableStateOf(true)
    var savedCount = 0
    var savedText = ""
    var livePositionMs = 10_200L
    val original = "Original line"

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
        if (mounted) {
          EditLyricsScreen(
            track = sampleTrack,
            initialRawText = original,
            onSave = { _, txt ->
              savedCount++
              savedText = txt
            },
            onClear = {},
            onBack = { mounted = false },
            currentPositionMs = 0L,
            getCurrentPositionMs = { livePositionMs },
            draftStore = draftStore,
          )
        }
      }
    }

    // Step 1: Undo starts disabled
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").assertIsNotEnabled()
    composeRule.onNodeWithTag("edit_lyrics_draft_banner").assertDoesNotExist()

    // Step 2: Paste / replace with unsynced lyrics
    composeRule.onNodeWithTag("edit_lyrics_field").performTextReplacement("Line A\nLine B")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("edit_lyrics_draft_banner").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").assertIsEnabled()

    // Step 3: Insert timestamp on line 1, then replace it
    composeRule.onNodeWithTag("edit_lyrics_field").performTextInputSelection(TextRange(0))
    composeRule.onNodeWithTag("edit_lyrics_insert_ts_btn").performClick()
    livePositionMs = 15_500L
    composeRule.onNodeWithTag("edit_lyrics_insert_ts_btn").performClick()
    composeRule.waitForIdle()

    // Leave editor without saving (simulate back navigation / unmount)
    mounted = false
    composeRule.waitForIdle()
    assertEquals(0, savedCount)
    assertNotNull("Unsaved draft must survive leaving editor", draftStore.loadDraft(sampleTrack.id))

    // Reopen editor with original saved text -> draft & undo history restore automatically
    mounted = true
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("edit_lyrics_draft_banner").assertIsDisplayed()
    composeRule.onNodeWithText("[00:15.50] Line A\nLine B").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").assertIsEnabled()

    // Undo 1: reverts timestamp edit [00:15.50] -> [00:10.20]
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("[00:10.20] Line A\nLine B").assertIsDisplayed()

    // Undo 2: reverts timestamp insert -> Line A\nLine B
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Line A\nLine B").assertIsDisplayed()

    // Undo 3: reverts text edit -> Original line (never wiped blank!)
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText(original).assertIsDisplayed()
    composeRule.onNodeWithTag("edit_lyrics_undo_btn").assertIsNotEnabled()
    assertNull("Reverting back to original clears draft", draftStore.loadDraft(sampleTrack.id))

    // Make one edit and save permanently
    composeRule.onNodeWithTag("edit_lyrics_field").performTextInput("!")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("edit_lyrics_save_btn").performClick()
    assertEquals(1, savedCount)
    assertTrue(savedText.contains(original))
    assertNull(draftStore.loadDraft(sampleTrack.id))
  }

  @Test
  fun `discard confirmation supports reverting in place and discarding on exit`() {
    var mounted by mutableStateOf(true)
    var backCalls = 0
    val original = "First verse"

    composeRule.setContent {
      SonvaTheme(themeMode = SonvaThemeMode.DARK, language = AppLanguage.AR) {
        if (mounted) {
          EditLyricsScreen(
            track = sampleTrack,
            initialRawText = original,
            onSave = { _, _ -> },
            onClear = {},
            onBack = {
              backCalls++
              mounted = false
            },
            draftStore = draftStore,
          )
        }
      }
    }

    // Edit to create draft
    composeRule.onNodeWithTag("edit_lyrics_field").performTextReplacement("Modified verse")
    composeRule.waitForIdle()
    assertNotNull(draftStore.loadDraft(sampleTrack.id))

    // Discard & revert inside editor
    composeRule.onNodeWithTag("edit_lyrics_discard_btn").performClick()
    composeRule.onNodeWithTag("confirm_discard_draft_revert_btn").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText(original).assertIsDisplayed()
    composeRule.onNodeWithTag("edit_lyrics_draft_banner").assertDoesNotExist()
    assertNull(draftStore.loadDraft(sampleTrack.id))
    assertEquals(0, backCalls)

    // Edit again, then Discard & Exit
    composeRule.onNodeWithTag("edit_lyrics_field").performTextReplacement("Temp discard exit")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("edit_lyrics_discard_btn").performClick()
    composeRule.onNodeWithTag("confirm_discard_draft_exit_btn").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals(1, backCalls)
    assertNull("onDispose must NOT resurrect a discarded draft", draftStore.loadDraft(sampleTrack.id))
  }
}
