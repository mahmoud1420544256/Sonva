package com.example.playback

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.example.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.Locale

enum class ExternalVideoErrorReason {
  INVALID_URI,
  UNSUPPORTED_FORMAT,
  PERMISSION_DENIED,
  FILE_UNREADABLE,
}

sealed interface ExternalVideoResolution {
  data class Success(
    val video: VideoItem,
  ) : ExternalVideoResolution

  data class Error(
    val reason: ExternalVideoErrorReason,
    val detail: String? = null,
  ) : ExternalVideoResolution
}

internal data class ExternalVideoProbeMetadata(
  val title: String? = null,
  val durationMs: Long = 0L,
  val width: Int = 0,
  val height: Int = 0,
  val hasVideo: Boolean? = null,
)

/**
 * Standalone resolver for external ACTION_VIEW video intents (content:// and file://).
 *
 * Intentionally separate from [ExternalAudioResolver]: never modifies the local library,
 * MediaStore, playlists, favorites, or Hidden Vault, and never loads/copies full videos
 * into memory or cacheDir.
 */
internal object ExternalVideoResolver {

  const val EXTERNAL_VIDEO_ID_PREFIX = "ext_vid_"

  val SUPPORTED_VIDEO_EXTENSIONS: Set<String> = setOf(
    "mp4",
    "m4v",
    "mkv",
    "webm",
    "avi",
    "mov",
    "3gp",
    "3gpp",
    "3g2",
    "ts",
    "mts",
    "m2ts",
    "flv",
    "wmv",
    "asf",
    "mpg",
    "mpeg",
    "ogv",
    "vob",
    "divx",
    "f4v",
  )

  private val KNOWN_AUDIO_CONTAINER_MIMES: Set<String> = setOf(
    "application/ogg",
    "application/x-ogg",
    "application/flac",
    "application/x-flac",
    "application/mp3",
    "application/x-mp3",
    "application/x-aac",
  )

  @VisibleForTesting
  internal var metadataProbeForTesting: ((Context, Uri, String?) -> ExternalVideoProbeMetadata?)? = null

  fun isExternalVideoId(videoId: String): Boolean = videoId.startsWith(EXTERNAL_VIDEO_ID_PREFIX)

  fun extractUri(intent: Intent?): Uri? {
    if (intent == null) return null
    intent.data?.let { return it }
    val clip = intent.clipData ?: return null
    for (i in 0 until clip.itemCount) {
      val uri = clip.getItemAt(i)?.uri
      if (uri != null) return uri
    }
    return null
  }

  /**
   * Lightweight main-thread-safe classification used by MainActivity to route video intents
   * exclusively to the video player without hijacking audio MIME intents or reading file bytes.
   */
  fun isExternalVideoIntent(context: Context?, intent: Intent?): Boolean {
    if (intent?.action != Intent.ACTION_VIEW) return false
    val uri = extractUri(intent) ?: return false

    val intentMime = normalizeMimeType(intent.type)
    if (intentMime != null && isExplicitAudioMime(intentMime)) return false
    if (intentMime != null && isSupportedVideoMimeType(intentMime)) return true

    val resolverMime = if (context != null && uri.scheme?.lowercase(Locale.ROOT) == ContentResolver.SCHEME_CONTENT) {
      runCatching { normalizeMimeType(context.applicationContext.contentResolver.getType(uri)) }.getOrNull()
    } else {
      null
    }
    if (resolverMime != null && isExplicitAudioMime(resolverMime)) return false
    if (resolverMime != null && isSupportedVideoMimeType(resolverMime)) return true

    // If an explicit non-video, non-generic MIME is present (e.g. image/png, text/plain), do not route to video.
    val effectiveMime = when {
      resolverMime != null && !isGenericMimeType(resolverMime) -> resolverMime
      intentMime != null && !isGenericMimeType(intentMime) -> intentMime
      else -> null
    }
    if (effectiveMime != null && !isSupportedVideoMimeType(effectiveMime)) {
      return false
    }

    val ext = extractFileExtension(uri.lastPathSegment, uri.path)
    return ext != null && ext in SUPPORTED_VIDEO_EXTENSIONS
  }

  /**
   * Persists read access ONLY when the caller explicitly granted FLAG_GRANT_PERSISTABLE_URI_PERMISSION.
   * Safe no-op for transient grants and non-content URIs.
   */
  fun preserveReadPermissionIfPersistable(context: Context, intent: Intent?) {
    val uri = extractUri(intent) ?: return
    if (uri.scheme?.lowercase(Locale.ROOT) != ContentResolver.SCHEME_CONTENT) return
    val flags = intent?.flags ?: 0
    if ((flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0) return
    runCatching {
      context.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION,
      )
    }
  }

  fun isSupportedVideoMimeType(rawMime: String?): Boolean {
    val mime = normalizeMimeType(rawMime) ?: return false
    return mime == "video/*" || mime.startsWith("video/")
  }

  fun isGenericMimeType(rawMime: String?): Boolean {
    val mime = normalizeMimeType(rawMime) ?: return true
    return mime == "*/*" || mime == "application/octet-stream"
  }

  private fun isExplicitAudioMime(mime: String): Boolean {
    return mime == "audio/*" || mime.startsWith("audio/") || mime in KNOWN_AUDIO_CONTAINER_MIMES
  }

  private fun normalizeMimeType(rawMime: String?): String? {
    val trimmed = rawMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
    return trimmed?.takeIf { it.isNotEmpty() }
  }

  private fun extractFileExtension(vararg candidates: String?): String? {
    for (candidate in candidates) {
      val clean = candidate?.substringBefore('?')?.substringBefore('#')?.trim().orEmpty()
      if (clean.isEmpty()) continue
      val leaf = clean.substringAfterLast('/')
      val dotIdx = leaf.lastIndexOf('.')
      if (dotIdx in 1 until leaf.length - 1) {
        val ext = leaf.substring(dotIdx + 1).trim().lowercase(Locale.ROOT)
        if (ext.isNotEmpty() && ext.length <= 8) {
          return ext
        }
      }
    }
    return null
  }

  suspend fun resolve(
    context: Context,
    intent: Intent,
  ): ExternalVideoResolution = withContext(Dispatchers.IO) {
    if (intent.action != Intent.ACTION_VIEW) {
      return@withContext ExternalVideoResolution.Error(ExternalVideoErrorReason.INVALID_URI)
    }
    val uri = extractUri(intent)
      ?: return@withContext ExternalVideoResolution.Error(ExternalVideoErrorReason.INVALID_URI)

    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != ContentResolver.SCHEME_CONTENT && scheme != ContentResolver.SCHEME_FILE) {
      return@withContext ExternalVideoResolution.Error(
        ExternalVideoErrorReason.UNSUPPORTED_FORMAT,
        detail = "Unsupported URI scheme: $scheme",
      )
    }

    val appCtx = context.applicationContext
    val resolver = appCtx.contentResolver

    val resolverMime = try {
      normalizeMimeType(resolver.getType(uri))
    } catch (se: SecurityException) {
      return@withContext ExternalVideoResolution.Error(
        ExternalVideoErrorReason.PERMISSION_DENIED,
        detail = se.message,
      )
    } catch (_: Throwable) {
      null
    }
    val intentMime = normalizeMimeType(intent.type)
    val effectiveMime = when {
      resolverMime != null && !isGenericMimeType(resolverMime) -> resolverMime
      intentMime != null && !isGenericMimeType(intentMime) -> intentMime
      else -> resolverMime ?: intentMime
    }

    if (effectiveMime != null &&
      !isGenericMimeType(effectiveMime) &&
      !isSupportedVideoMimeType(effectiveMime)
    ) {
      return@withContext ExternalVideoResolution.Error(
        ExternalVideoErrorReason.UNSUPPORTED_FORMAT,
        detail = "Unsupported MIME type: $effectiveMime",
      )
    }

    var displayName = ""
    var sizeBytes = 0L
    var queryTitle = ""
    var queryDurationMs = 0L
    var queryWidth = 0
    var queryHeight = 0
    var localFilePath: String? = null

    if (scheme == ContentResolver.SCHEME_CONTENT) {
      try {
        resolver.query(uri, null, null, null, null)?.use { cursor ->
          if (cursor.moveToFirst()) {
            val dispIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (dispIdx >= 0) displayName = cursor.getString(dispIdx).orEmpty()
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
              sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
            }
            val titleIdx = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
            if (titleIdx >= 0) queryTitle = cursor.getString(titleIdx).orEmpty()
            val durIdx = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            if (durIdx >= 0 && !cursor.isNull(durIdx)) {
              queryDurationMs = cursor.getLong(durIdx).coerceAtLeast(0L)
            }
            val widthIdx = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
            if (widthIdx >= 0 && !cursor.isNull(widthIdx)) {
              queryWidth = cursor.getInt(widthIdx).coerceAtLeast(0)
            }
            val heightIdx = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            if (heightIdx >= 0 && !cursor.isNull(heightIdx)) {
              queryHeight = cursor.getInt(heightIdx).coerceAtLeast(0)
            }
          }
        }
      } catch (se: SecurityException) {
        return@withContext ExternalVideoResolution.Error(
          ExternalVideoErrorReason.PERMISSION_DENIED,
          detail = se.message,
        )
      } catch (_: Throwable) {
        // Some SAF/virtual providers may not support full column queries.
      }
    } else {
      val path = uri.path?.takeIf { it.isNotBlank() }
        ?: return@withContext ExternalVideoResolution.Error(ExternalVideoErrorReason.INVALID_URI)
      val file = File(path)
      if (isInsideAppInternalSandbox(appCtx, file)) {
        return@withContext ExternalVideoResolution.Error(
          ExternalVideoErrorReason.PERMISSION_DENIED,
          detail = "Private app storage URI blocked",
        )
      }
      displayName = file.name
      localFilePath = path
      sizeBytes = runCatching { if (file.exists()) file.length() else 0L }.getOrDefault(0L)
    }

    val ext = extractFileExtension(displayName, uri.lastPathSegment, uri.path)
    val mimeSupported = isSupportedVideoMimeType(effectiveMime)
    val extSupported = ext != null && ext in SUPPORTED_VIDEO_EXTENSIONS

    if (!mimeSupported && ext != null && !extSupported) {
      return@withContext ExternalVideoResolution.Error(
        ExternalVideoErrorReason.UNSUPPORTED_FORMAT,
        detail = "Unsupported extension .$ext",
      )
    }

    val readCheckError = verifyReadable(resolver, uri, scheme)
    if (readCheckError != null) {
      return@withContext readCheckError
    }

    val probed = probeMetadata(appCtx, uri, localFilePath)
    if (!mimeSupported && !extSupported) {
      val confirmedVideo = probed?.hasVideo == true
      if (!confirmedVideo) {
        return@withContext ExternalVideoResolution.Error(
          ExternalVideoErrorReason.UNSUPPORTED_FORMAT,
          detail = "No video stream detected",
        )
      }
    }

    val resolvedDisplayName = displayName.ifBlank {
      uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }.orEmpty()
    }
    val fallbackTitle = resolvedDisplayName
      .substringBeforeLast('.')
      .trim()
      .ifEmpty { resolvedDisplayName.trim() }
      .ifEmpty { "Video" }

    val title = probed?.title?.trim()?.takeIf { it.isNotEmpty() }
      ?: queryTitle.trim().takeIf { it.isNotEmpty() }
      ?: fallbackTitle
    val durationMs = (probed?.durationMs ?: 0L).takeIf { it > 0L } ?: queryDurationMs
    val width = (probed?.width ?: 0).takeIf { it > 0 } ?: queryWidth
    val height = (probed?.height ?: 0).takeIf { it > 0 } ?: queryHeight
    val resolvedMime = when {
      effectiveMime != null && isSupportedVideoMimeType(effectiveMime) -> effectiveMime
      ext != null -> inferVideoMimeFromExtension(ext)
      else -> "video/*"
    }

    val video = VideoItem(
      id = buildExternalVideoId(uri),
      uri = uri.toString(),
      title = title,
      displayName = resolvedDisplayName,
      path = localFilePath?.takeIf { File(it).exists() },
      durationMs = durationMs.coerceAtLeast(0L),
      sizeBytes = sizeBytes.coerceAtLeast(0L),
      dateAddedSec = System.currentTimeMillis() / 1000L,
      width = width.coerceAtLeast(0),
      height = height.coerceAtLeast(0),
      mimeType = resolvedMime,
      isAccessible = true,
    )
    ExternalVideoResolution.Success(video)
  }

  private fun verifyReadable(
    resolver: ContentResolver,
    uri: Uri,
    scheme: String,
  ): ExternalVideoResolution.Error? {
    if (scheme == ContentResolver.SCHEME_FILE) {
      val path = uri.path?.takeIf { it.isNotBlank() }
        ?: return ExternalVideoResolution.Error(ExternalVideoErrorReason.INVALID_URI)
      val file = File(path)
      if (!file.exists() || !file.isFile) {
        return ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE)
      }
      return try {
        FileInputStream(file).use { stream ->
          if (file.length() == 0L || stream.read() == -1) {
            ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE)
          } else {
            null
          }
        }
      } catch (se: SecurityException) {
        ExternalVideoResolution.Error(ExternalVideoErrorReason.PERMISSION_DENIED, se.message)
      } catch (t: Throwable) {
        ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE, t.message)
      }
    }

    try {
      val afd = try {
        resolver.openAssetFileDescriptor(uri, "r")
      } catch (fnf: FileNotFoundException) {
        return verifyReadableViaInputStream(resolver, uri, fallbackError = fnf)
      }
      if (afd != null) {
        afd.use { descriptor ->
          if (descriptor.length == 0L) {
            return ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE)
          }
          // Probe only the first byte to verify readability without loading large videos into memory.
          descriptor.createInputStream().use { stream ->
            if (stream.read() == -1) {
              return ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE)
            }
          }
          return null
        }
      }
      return verifyReadableViaInputStream(resolver, uri, fallbackError = null)
    } catch (se: SecurityException) {
      return ExternalVideoResolution.Error(ExternalVideoErrorReason.PERMISSION_DENIED, se.message)
    } catch (t: Throwable) {
      return ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE, t.message)
    }
  }

  private fun verifyReadableViaInputStream(
    resolver: ContentResolver,
    uri: Uri,
    fallbackError: Throwable?,
  ): ExternalVideoResolution.Error? {
    return try {
      val stream = resolver.openInputStream(uri)
        ?: return ExternalVideoResolution.Error(
          ExternalVideoErrorReason.FILE_UNREADABLE,
          fallbackError?.message,
        )
      stream.use { input ->
        if (input.read() == -1) {
          ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE)
        } else {
          null
        }
      }
    } catch (se: SecurityException) {
      ExternalVideoResolution.Error(ExternalVideoErrorReason.PERMISSION_DENIED, se.message)
    } catch (t: Throwable) {
      ExternalVideoResolution.Error(ExternalVideoErrorReason.FILE_UNREADABLE, t.message)
    }
  }

  private fun probeMetadata(
    context: Context,
    uri: Uri,
    localPath: String?,
  ): ExternalVideoProbeMetadata? {
    metadataProbeForTesting?.let { probe ->
      return probe(context, uri, localPath)
    }
    val mmr = MediaMetadataRetriever()
    return try {
      val readableLocal = localPath?.takeIf { File(it).exists() && File(it).canRead() }
      if (readableLocal != null) {
        mmr.setDataSource(readableLocal)
      } else {
        mmr.setDataSource(context, uri)
      }
      val title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
      val durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        ?.toLongOrNull()
        ?.coerceAtLeast(0L)
        ?: 0L
      val width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        ?.toIntOrNull()
        ?.coerceAtLeast(0)
        ?: 0
      val height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        ?.toIntOrNull()
        ?.coerceAtLeast(0)
        ?: 0
      val hasVideo = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
        ?.equals("yes", ignoreCase = true)
      ExternalVideoProbeMetadata(
        title = title,
        durationMs = durationMs,
        width = width,
        height = height,
        hasVideo = hasVideo,
      )
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { mmr.release() }
    }
  }

  private fun inferVideoMimeFromExtension(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
    "mp4", "m4v" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "avi" -> "video/x-msvideo"
    "mov" -> "video/quicktime"
    "3gp", "3gpp" -> "video/3gpp"
    "3g2" -> "video/3gpp2"
    "ts", "mts", "m2ts" -> "video/mp2t"
    "flv" -> "video/x-flv"
    "wmv" -> "video/x-ms-wmv"
    "mpg", "mpeg" -> "video/mpeg"
    "ogv" -> "video/ogg"
    else -> "video/*"
  }

  private fun isInsideAppInternalSandbox(context: Context, candidate: File): Boolean {
    val candidatePath = runCatching { candidate.canonicalFile.path }.getOrNull() ?: return true
    val privateRoots = listOfNotNull(
      ContextCompat.getDataDir(context),
      context.filesDir,
      context.cacheDir,
      context.noBackupFilesDir,
    )
    return privateRoots.any { root ->
      val rootPath = runCatching { root.canonicalFile.path }.getOrNull() ?: return@any false
      candidatePath == rootPath || candidatePath.startsWith(rootPath + File.separator)
    }
  }

  internal fun buildExternalVideoId(uri: Uri): String {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(uri.toString().toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it) }.take(20)
    return "$EXTERNAL_VIDEO_ID_PREFIX$hex"
  }
}
