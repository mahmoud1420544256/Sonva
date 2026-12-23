package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration as WorkConfiguration
import androidx.work.WorkManager
import com.example.data.model.AppLanguage
import com.example.data.model.AudioTrack
import androidx.lifecycle.ViewModelProvider
import com.example.data.preferences.LegacyFlutterPrefsMigrator
import com.example.data.preferences.UserPreferencesRepository
import com.example.ui.viewmodel.SonvaLibraryViewModel
import com.example.playback.ExternalAudioResolution
import com.example.playback.ExternalAudioResolver
import com.example.playback.ExternalVideoErrorReason
import com.example.playback.ExternalVideoProbeMetadata
import com.example.playback.ExternalVideoResolution
import com.example.playback.ExternalVideoResolver
import com.example.playback.MediaEngineHolder
import com.example.playback.VideoPlaybackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(UnstableApi::class)
class ExternalVideoIntentIntegrationTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  @get:Rule
  val composeRule = createEmptyComposeRule()

  private lateinit var app: Application
  private var storeJob: Job? = null

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    if (!WorkManager.isInitialized()) {
      WorkManager.initialize(app, WorkConfiguration.Builder().build())
    }
    VideoPlaybackEngine.stopAndReleaseSession(app)
    MediaEngineHolder.resetForTesting()
    ExternalVideoResolver.metadataProbeForTesting = null
    ExternalAudioResolver.metadataProbeForTesting = null
    FakeExternalVideoProvider.reset()
    UserPreferencesRepository.setInstanceForTesting(null)
    app.getSharedPreferences("media_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences(LegacyFlutterPrefsMigrator.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .clear()
      .commit()
    Shadows.shadowOf(app).grantPermissions(
      android.Manifest.permission.READ_MEDIA_AUDIO,
      android.Manifest.permission.READ_MEDIA_VIDEO,
      android.Manifest.permission.POST_NOTIFICATIONS,
      android.Manifest.permission.READ_EXTERNAL_STORAGE,
    )
    Robolectric.buildContentProvider(FakeExternalVideoProvider::class.java)
      .create(FakeExternalVideoProvider.AUTHORITY)
  }

  @After
  fun tearDown() {
    ExternalVideoResolver.metadataProbeForTesting = null
    ExternalAudioResolver.metadataProbeForTesting = null
    FakeExternalVideoProvider.reset()
    VideoPlaybackEngine.stopAndReleaseSession(app)
    MediaEngineHolder.resetForTesting()
    UserPreferencesRepository.setInstanceForTesting(null)
    Shadows.shadowOf(app.mainLooper).idle()
    val job = storeJob
    storeJob = null
    if (job != null) {
      closeStoreJob(job)
    }
  }

  private fun closeStoreJob(job: Job) {
    job.cancel()
    val drainDeadline = System.currentTimeMillis() + 500L
    while (!job.isCompleted && System.currentTimeMillis() < drainDeadline) {
      Shadows.shadowOf(app.mainLooper).idle()
      Thread.sleep(5L)
    }
    val completed = runBlocking {
      kotlinx.coroutines.withTimeoutOrNull(3_000L) {
        job.cancelAndJoin()
        true
      }
    }
    if (completed != true) {
      throw AssertionError("DataStore storeJob failed to complete cleanly")
    }
  }

  private fun createCompletedUserRepo(
    fileName: String = "external_video.preferences_pb",
    language: AppLanguage = AppLanguage.AR,
  ): UserPreferencesRepository {
    val storeFile = File(tempFolder.root, fileName)
    val job = SupervisorJob()
    storeJob = job
    val repo = UserPreferencesRepository.createForTesting(
      appContext = app,
      dataStore = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(job + Dispatchers.IO),
      ) { storeFile },
    )
    runBlocking {
      repo.setWelcomeCompleted("Viewer", language, 0xFFE86C4AL)
      repo.setMinAudioDurationSec(0)
    }
    UserPreferencesRepository.setInstanceForTesting(repo)
    return repo
  }

  private fun awaitCondition(
    timeoutMs: Long = 5_000L,
    advanceCompose: Boolean = true,
    condition: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition() && System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(app.mainLooper).idle()
      if (advanceCompose) {
        composeRule.mainClock.advanceTimeByFrame()
      }
      Thread.sleep(10L)
    }
    assertTrue("Timed out waiting for condition", condition())
  }

  private fun createDummyVideoFile(name: String, bytes: ByteArray = byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112)): File {
    return File(tempFolder.root, name).apply { writeBytes(bytes) }
  }

  @Test
  fun `manifest_registers_action_view_for_video_content_and_file_without_touching_audio_or_launcher`() {
    val pm = app.packageManager
    val videoContentIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("content://com.example.provider/clip.mp4"), "video/mp4")
    }
    val videoFileIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("file:///storage/emulated/0/Movies/clip.mkv"), "video/x-matroska")
    }
    val audioContentIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("content://com.example.provider/song.mp3"), "audio/mpeg")
    }
    val pdfIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("content://com.example.provider/doc.pdf"), "application/pdf")
    }
    val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
      addCategory(Intent.CATEGORY_LAUNCHER)
      setPackage(app.packageName)
    }

    val videoContentMatches = pm.queryIntentActivities(videoContentIntent, PackageManager.MATCH_DEFAULT_ONLY)
    val videoFileMatches = pm.queryIntentActivities(videoFileIntent, PackageManager.MATCH_DEFAULT_ONLY)
    val audioMatches = pm.queryIntentActivities(audioContentIntent, PackageManager.MATCH_DEFAULT_ONLY)
    val pdfMatches = pm.queryIntentActivities(pdfIntent, PackageManager.MATCH_DEFAULT_ONLY)
    val launcherMatches = pm.queryIntentActivities(launcherIntent, 0)

    assertTrue(videoContentMatches.any { it.activityInfo.packageName == app.packageName })
    assertTrue(videoFileMatches.any { it.activityInfo.packageName == app.packageName })
    assertTrue(audioMatches.any { it.activityInfo.packageName == app.packageName })
    assertFalse(pdfMatches.any { it.activityInfo.packageName == app.packageName })
    assertTrue(launcherMatches.any { it.activityInfo.packageName == app.packageName })
  }

  @Test
  fun `1_action_view_content_uri_video_mp4_resolves_metadata_and_large_long_size`() {
    val file = createDummyVideoFile("holiday.mp4")
    val uri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/videos/holiday.mp4")
    val fiveGb = 5_368_709_120L
    FakeExternalVideoProvider.entries[uri] = FakeExternalVideoProvider.Entry(
      file = file,
      displayName = "Holiday_4K.mp4",
      mimeType = "video/mp4",
      reportedSize = fiveGb,
      durationMs = 125_000L,
      width = 3840,
      height = 2160,
    )
    ExternalVideoResolver.metadataProbeForTesting = { _, _, _ ->
      ExternalVideoProbeMetadata(
        title = "Holiday Clip",
        durationMs = 125_000L,
        width = 3840,
        height = 2160,
        hasVideo = true,
      )
    }

    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "video/mp4")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    assertTrue(ExternalVideoResolver.isExternalVideoIntent(app, intent))

    val resolution = runBlocking { ExternalVideoResolver.resolve(app, intent) }
    assertTrue(resolution is ExternalVideoResolution.Success)
    val video = (resolution as ExternalVideoResolution.Success).video
    assertTrue(ExternalVideoResolver.isExternalVideoId(video.id))
    assertEquals(uri.toString(), video.uri)
    assertEquals("Holiday Clip", video.title)
    assertEquals("Holiday_4K.mp4", video.displayName)
    assertEquals("video/mp4", video.mimeType)
    assertEquals(fiveGb, video.sizeBytes)
    assertEquals(125_000L, video.durationMs)
    assertEquals(3840, video.width)
    assertEquals(2160, video.height)
  }

  @Test
  fun `2_action_view_content_uri_video_mkv_resolves_successfully`() {
    val file = createDummyVideoFile("movie.mkv")
    val uri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/videos/movie.mkv")
    FakeExternalVideoProvider.entries[uri] = FakeExternalVideoProvider.Entry(
      file = file,
      displayName = "Documentary.mkv",
      mimeType = "video/x-matroska",
      durationMs = 5_400_000L,
      width = 1920,
      height = 1080,
    )

    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "video/x-matroska")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val resolution = runBlocking { ExternalVideoResolver.resolve(app, intent) }
    assertTrue(resolution is ExternalVideoResolution.Success)
    val video = (resolution as ExternalVideoResolution.Success).video
    assertEquals("video/x-matroska", video.mimeType)
    assertEquals("Documentary", video.title)
    assertEquals(5_400_000L, video.durationMs)
  }

  @Test
  fun `3_valid_file_uri_resolves_and_private_sandbox_file_uri_is_blocked`() {
    val externalFile = createDummyVideoFile("clip_external.mp4")
    val externalIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.fromFile(externalFile), "video/mp4")
    }
    val okResult = runBlocking { ExternalVideoResolver.resolve(app, externalIntent) }
    assertTrue(okResult is ExternalVideoResolution.Success)
    val video = (okResult as ExternalVideoResolution.Success).video
    assertEquals(externalFile.absolutePath, video.path)
    assertEquals("clip_external", video.title)

    val privateFile = File(app.filesDir, "secret_private.mp4").apply {
      writeBytes(byteArrayOf(1, 2, 3, 4))
    }
    val privateIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.fromFile(privateFile), "video/mp4")
    }
    val blockedResult = runBlocking { ExternalVideoResolver.resolve(app, privateIntent) }
    assertTrue(blockedResult is ExternalVideoResolution.Error)
    assertEquals(
      ExternalVideoErrorReason.PERMISSION_DENIED,
      (blockedResult as ExternalVideoResolution.Error).reason,
    )
    privateFile.delete()
  }

  @Test
  fun `4_missing_or_generic_mime_resolves_via_extension_and_metadata_probe`() {
    val extFile = createDummyVideoFile("sample.webm")
    val extUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/generic/sample.webm")
    FakeExternalVideoProvider.entries[extUri] = FakeExternalVideoProvider.Entry(
      file = extFile,
      displayName = "sample.webm",
      mimeType = "application/octet-stream",
    )
    val extIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(extUri, "application/octet-stream")
    }
    assertTrue(ExternalVideoResolver.isExternalVideoIntent(app, extIntent))
    val extResult = runBlocking { ExternalVideoResolver.resolve(app, extIntent) }
    assertTrue(extResult is ExternalVideoResolution.Success)
    assertEquals("video/webm", (extResult as ExternalVideoResolution.Success).video.mimeType)

    // Extensionless generic URI confirmed by metadata probe as having a video stream.
    val probedFile = createDummyVideoFile("stream_blob")
    val probedUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/blob/9876")
    FakeExternalVideoProvider.entries[probedUri] = FakeExternalVideoProvider.Entry(
      file = probedFile,
      displayName = "camera_export",
      mimeType = "*/*",
    )
    ExternalVideoResolver.metadataProbeForTesting = { _, _, _ ->
      ExternalVideoProbeMetadata(title = "Probed Video", durationMs = 42_000L, width = 1280, height = 720, hasVideo = true)
    }
    val probedIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(probedUri, "*/*")
    }
    val probedResult = runBlocking { ExternalVideoResolver.resolve(app, probedIntent) }
    assertTrue(probedResult is ExternalVideoResolution.Success)
    val probedVideo = (probedResult as ExternalVideoResolution.Success).video
    assertEquals("Probed Video", probedVideo.title)
    assertEquals(42_000L, probedVideo.durationMs)
  }

  @Test
  fun `5_audio_intent_is_never_routed_to_external_video_resolver`() {
    val audioUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/audio/song.mp3")
    val audioIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(audioUri, "audio/mpeg")
    }
    val oggIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/audio/voice.ogg"), "application/ogg")
    }
    assertFalse(ExternalVideoResolver.isExternalVideoIntent(app, audioIntent))
    assertFalse(ExternalVideoResolver.isExternalVideoIntent(app, oggIntent))
    val audioResolution = runBlocking { ExternalVideoResolver.resolve(app, audioIntent) }
    assertTrue(audioResolution is ExternalVideoResolution.Error)
    assertEquals(
      ExternalVideoErrorReason.UNSUPPORTED_FORMAT,
      (audioResolution as ExternalVideoResolution.Error).reason,
    )
  }

  @Test
  fun `6_preserve_read_permission_only_when_persistable_flag_is_present`() {
    val transientUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/transient/a.mp4")
    val transientIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(transientUri, "video/mp4")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ExternalVideoResolver.preserveReadPermissionIfPersistable(app, transientIntent)
    assertTrue(
      app.contentResolver.persistedUriPermissions.none { it.uri == transientUri },
    )

    val persistableUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/persistable/b.mp4")
    val persistableIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(persistableUri, "video/mp4")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }
    ExternalVideoResolver.preserveReadPermissionIfPersistable(app, persistableIntent)
    assertTrue(
      app.contentResolver.persistedUriPermissions.any { it.uri == persistableUri && it.isReadPermission },
    )
  }

  @Test
  fun `7_invalid_security_exception_and_empty_uris_fail_gracefully_without_crash`() {
    val nullDataIntent = Intent(Intent.ACTION_VIEW)
    val nullResult = runBlocking { ExternalVideoResolver.resolve(app, nullDataIntent) }
    assertEquals(ExternalVideoErrorReason.INVALID_URI, (nullResult as ExternalVideoResolution.Error).reason)

    val badSchemeIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse("ftp://example.com/movie.mp4"), "video/mp4")
    }
    val badSchemeResult = runBlocking { ExternalVideoResolver.resolve(app, badSchemeIntent) }
    assertEquals(ExternalVideoErrorReason.UNSUPPORTED_FORMAT, (badSchemeResult as ExternalVideoResolution.Error).reason)

    val deniedUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/denied/secret.mp4")
    FakeExternalVideoProvider.entries[deniedUri] = FakeExternalVideoProvider.Entry(
      file = createDummyVideoFile("secret.mp4"),
      displayName = "secret.mp4",
      mimeType = "video/mp4",
      throwSecurity = true,
    )
    val deniedIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(deniedUri, "video/mp4")
    }
    val deniedResult = runBlocking { ExternalVideoResolver.resolve(app, deniedIntent) }
    assertEquals(ExternalVideoErrorReason.PERMISSION_DENIED, (deniedResult as ExternalVideoResolution.Error).reason)

    val emptyUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/empty/zero.mp4")
    FakeExternalVideoProvider.entries[emptyUri] = FakeExternalVideoProvider.Entry(
      file = createDummyVideoFile("zero.mp4", bytes = ByteArray(0)),
      displayName = "zero.mp4",
      mimeType = "video/mp4",
    )
    val emptyIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(emptyUri, "video/mp4")
    }
    val emptyResult = runBlocking { ExternalVideoResolver.resolve(app, emptyIntent) }
    assertEquals(ExternalVideoErrorReason.FILE_UNREADABLE, (emptyResult as ExternalVideoResolution.Error).reason)
  }

  @Test
  fun `8_9_10_11_12_main_activity_onCreate_onNewIntent_single_queue_isolation_and_deduplication`() {
    createCompletedUserRepo(fileName = "ext_video_nav.preferences_pb", language = AppLanguage.AR)

    val firstUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/videos/first.mp4")
    val secondUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/videos/second.mkv")
    FakeExternalVideoProvider.entries[firstUri] = FakeExternalVideoProvider.Entry(
      file = createDummyVideoFile("first.mp4"),
      displayName = "First_Video.mp4",
      mimeType = "video/mp4",
      durationMs = 60_000L,
    )
    FakeExternalVideoProvider.entries[secondUri] = FakeExternalVideoProvider.Entry(
      file = createDummyVideoFile("second.mkv"),
      displayName = "Second_Video.mkv",
      mimeType = "video/x-matroska",
      durationMs = 90_000L,
    )

    val initialBgPlay = VideoPlaybackEngine.state.value.backgroundPlayEnabled
    composeRule.mainClock.autoAdvance = false

    val firstIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(firstUri, "video/mp4")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val controller = Robolectric.buildActivity(MainActivity::class.java, firstIntent).setup()

    // Test 8 & 10: Direct navigation to VideoPlayerRoute with isolated single-item queue.
    awaitCondition {
      VideoPlaybackEngine.state.value.currentVideo?.uri == firstUri.toString() &&
        composeRule.onAllNodesWithTag("video_player_root").fetchSemanticsNodes().isNotEmpty()
    }
    val firstState = VideoPlaybackEngine.state.value
    assertEquals(1, firstState.queue.size)
    assertFalse(firstState.hasNext)
    assertFalse(firstState.hasPrevious)
    assertEquals(initialBgPlay, firstState.backgroundPlayEnabled)
    val firstVideo = firstState.currentVideo ?: throw AssertionError("Expected active external video")
    assertTrue(ExternalVideoResolver.isExternalVideoId(firstVideo.id))

    // Test 11: Not stored in Hidden Vault or app library/favorites/playlists.
    val libraryVm = ViewModelProvider(controller.get())[SonvaLibraryViewModel::class.java]
    assertTrue(libraryVm.filteredVideos.value.none { it.id == firstVideo.id || it.uri == firstUri.toString() })
    assertTrue(libraryVm.hiddenVideos.value.none { it.id == firstVideo.id || it.uri == firstUri.toString() })
    assertTrue(app.getSharedPreferences("media_prefs", Context.MODE_PRIVATE).all.isEmpty())

    // Test 12: Re-delivering the exact same consumed Intent must NOT open a second session.
    val firstVideoId = firstVideo.id
    val cacheDirSnapshot = app.cacheDir.list()?.toSet().orEmpty()
    controller.newIntent(firstIntent)
    Shadows.shadowOf(app.mainLooper).idle()
    composeRule.mainClock.advanceTimeByFrame()
    assertEquals(firstVideoId, VideoPlaybackEngine.state.value.currentVideo?.id)
    assertEquals(1, VideoPlaybackEngine.state.value.queue.size)
    assertEquals(cacheDirSnapshot, app.cacheDir.list()?.toSet().orEmpty())

    // Test 9: New ACTION_VIEW video intent via onNewIntent switches cleanly to the new single-item video.
    val secondIntent = Intent(app, MainActivity::class.java).apply {
      action = Intent.ACTION_VIEW
      setDataAndType(secondUri, "video/x-matroska")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    controller.newIntent(secondIntent)

    awaitCondition {
      VideoPlaybackEngine.state.value.currentVideo?.uri == secondUri.toString() &&
        composeRule.onAllNodesWithTag("video_player_root").fetchSemanticsNodes().isNotEmpty()
    }
    val secondState = VideoPlaybackEngine.state.value
    assertEquals(1, secondState.queue.size)
    assertFalse(secondState.hasNext)
    assertFalse(secondState.hasPrevious)
    assertEquals("video/x-matroska", secondState.currentVideo?.mimeType)

    controller.pause().stop().destroy()
  }

  @Test
  fun `13_external_audio_resolver_remains_unaffected`() {
    val audioFile = createDummyVideoFile("track.mp3", bytes = byteArrayOf(73, 68, 51, 3, 0, 0, 0, 0))
    val audioUri = Uri.parse("content://${FakeExternalVideoProvider.AUTHORITY}/audio/track.mp3")
    FakeExternalVideoProvider.entries[audioUri] = FakeExternalVideoProvider.Entry(
      file = audioFile,
      displayName = "Unaffected_Song.mp3",
      mimeType = "audio/mpeg",
    )
    val audioIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(audioUri, "audio/mpeg")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    assertFalse(ExternalVideoResolver.isExternalVideoIntent(app, audioIntent))
    assertTrue(ExternalAudioResolver.isExternalAudioIntent(audioIntent))
    val resolved = runBlocking {
      ExternalAudioResolver.resolve(app, audioIntent, emptyList<AudioTrack>())
    }
    assertTrue(resolved is ExternalAudioResolution.Success)
    assertNotNull((resolved as ExternalAudioResolution.Success).track)
    assertEquals(audioUri.toString(), resolved.track.uri)
    assertEquals("Unaffected_Song.mp3", resolved.track.displayName)
  }

  class FakeExternalVideoProvider : ContentProvider() {
    data class Entry(
      val file: File,
      val displayName: String,
      val mimeType: String,
      val reportedSize: Long? = null,
      val durationMs: Long = 0L,
      val width: Int = 0,
      val height: Int = 0,
      val throwSecurity: Boolean = false,
    )

    companion object {
      const val AUTHORITY = "com.external.video.provider"
      val entries = mutableMapOf<Uri, Entry>()

      fun reset() {
        entries.clear()
      }
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? {
      val entry = entries[uri] ?: return null
      if (entry.throwSecurity) throw SecurityException("Read grant expired for $uri")
      return entry.mimeType
    }

    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?,
    ): Cursor? {
      val entry = entries[uri] ?: return null
      if (entry.throwSecurity) throw SecurityException("Permission denied querying $uri")
      val cursor = MatrixCursor(
        arrayOf(
          OpenableColumns.DISPLAY_NAME,
          OpenableColumns.SIZE,
          MediaStore.Video.Media.DURATION,
          MediaStore.Video.Media.WIDTH,
          MediaStore.Video.Media.HEIGHT,
        ),
      )
      cursor.addRow(
        arrayOf<Any>(
          entry.displayName,
          entry.reportedSize ?: entry.file.length(),
          entry.durationMs,
          entry.width,
          entry.height,
        ),
      )
      return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
      val entry = entries[uri] ?: throw FileNotFoundException("Missing $uri")
      if (entry.throwSecurity) throw SecurityException("Permission denied opening $uri")
      if (!entry.file.exists()) throw FileNotFoundException("Deleted file ${entry.file}")
      return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
      uri: Uri,
      values: ContentValues?,
      selection: String?,
      selectionArgs: Array<out String>?,
    ): Int = 0
  }
}
