package com.example.data.lyrics

import android.content.Context
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class VerseEditorDraft(
  val trackId: String,
  val draftText: String,
  val baseRawText: String,
  val undoHistory: List<String> = emptyList(),
  val updatedAtMs: Long = 0L,
)

/**
 * Lightweight local draft persistence for the Verse lyrics editor.
 * Keeps unsaved edits and bounded step-by-step undo history completely separate from
 * permanently saved lyrics and general app backups.
 */
class VerseEditorDraftStore(context: Context) {

  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun loadDraft(trackId: String): VerseEditorDraft? {
    val cleanId = trackId.trim()
    if (cleanId.isEmpty()) return null
    val raw = prefs.getString(KEY_PREFIX + cleanId, null) ?: return null
    return runCatching {
      val obj = JSONObject(raw)
      val draftText = obj.optString("draftText", "")
      val baseRawText = obj.optString("baseRawText", "")
      val undoArr = obj.optJSONArray("undoHistory") ?: JSONArray()
      val history = buildList {
        for (i in 0 until undoArr.length()) {
          add(undoArr.optString(i, ""))
        }
      }.takeLast(MAX_UNDO_STEPS)
      VerseEditorDraft(
        trackId = cleanId,
        draftText = draftText,
        baseRawText = baseRawText,
        undoHistory = history,
        updatedAtMs = obj.optLong("updatedAtMs", 0L),
      )
    }.getOrNull()
  }

  fun saveDraft(
    trackId: String,
    draftText: String,
    baseRawText: String,
    undoHistory: List<String>,
  ) {
    val cleanId = trackId.trim()
    if (cleanId.isEmpty()) return
    if (draftText == baseRawText) {
      clearDraft(cleanId)
      return
    }
    val boundedUndo = undoHistory.takeLast(MAX_UNDO_STEPS)
    val obj = JSONObject().apply {
      put("draftText", draftText)
      put("baseRawText", baseRawText)
      put("undoHistory", JSONArray(boundedUndo))
      put("updatedAtMs", System.currentTimeMillis())
    }
    prefs.edit().putString(KEY_PREFIX + cleanId, obj.toString()).apply()
  }

  fun clearDraft(trackId: String) {
    val cleanId = trackId.trim()
    if (cleanId.isEmpty()) return
    prefs.edit().remove(KEY_PREFIX + cleanId).apply()
  }

  companion object {
    const val PREFS_NAME = "sonva_verse_editor_drafts_v1"
    private const val KEY_PREFIX = "draft_"
    const val MAX_UNDO_STEPS = 30

    private val LEADING_LRC_TAG_REGEX = Regex("""^\s*\[\d{1,3}:\d{2}(?:\.\d{1,3})?]\s*""")

    @Volatile
    private var instance: VerseEditorDraftStore? = null

    fun getInstance(context: Context): VerseEditorDraftStore {
      return instance ?: synchronized(this) {
        instance ?: VerseEditorDraftStore(context.applicationContext).also { instance = it }
      }
    }

    /**
     * Formats playback position in milliseconds into an LRC timestamp tag `[mm:ss.xx]`.
     */
    fun formatLrcTag(positionMs: Long): String {
      val safe = positionMs.coerceAtLeast(0L)
      val totalSec = safe / 1000L
      val min = totalSec / 60L
      val sec = totalSec % 60L
      val centi = (safe % 1000L) / 10L
      return String.format(Locale.US, "[%02d:%02d.%02d]", min, sec, centi)
    }

    /**
     * Formats playback position in milliseconds into `MM:SS` or `H:MM:SS`.
     */
    fun formatClock(ms: Long): String {
      val totalSec = ms.coerceAtLeast(0L) / 1000L
      val hours = totalSec / 3600L
      val mins = (totalSec % 3600L) / 60L
      val secs = totalSec % 60L
      return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
      } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
      }
    }

    /**
     * Inserts or updates the leading LRC timestamp on the line where the cursor sits,
     * keeping the line text intact without stacking duplicate timestamp tags.
     */
    fun applyTimestampToCurrentLine(
      currentValue: TextFieldValue,
      positionMs: Long,
    ): TextFieldValue {
      val tag = formatLrcTag(positionMs)
      val txt = currentValue.text
      val cursor = currentValue.selection.start.coerceIn(0, txt.length)
      val lineStart = if (cursor == 0) {
        0
      } else {
        (txt.lastIndexOf('\n', startIndex = cursor - 1) + 1).coerceIn(0, txt.length)
      }
      val lineEnd = txt.indexOf('\n', startIndex = lineStart).let { if (it == -1) txt.length else it }
      val currentLine = txt.substring(lineStart, lineEnd)

      val updatedLine = if (LEADING_LRC_TAG_REGEX.containsMatchIn(currentLine)) {
        val stripped = LEADING_LRC_TAG_REGEX.replaceFirst(currentLine, "")
        "$tag $stripped"
      } else {
        "$tag $currentLine"
      }

      val newText = txt.substring(0, lineStart) + updatedLine + txt.substring(lineEnd)
      val nextCursor = (lineStart + tag.length + 1).coerceAtMost(newText.length)
      return TextFieldValue(
        text = newText,
        selection = TextRange(nextCursor),
      )
    }
  }
}
