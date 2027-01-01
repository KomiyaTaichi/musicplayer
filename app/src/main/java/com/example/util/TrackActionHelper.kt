package com.example.util

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.AppLanguageManager
import com.example.data.CoverCacheStorageManager
import com.example.model.LyricStyleConfig
import com.example.model.TrackItem
import com.example.parser.EmbeddedMediaMetadataExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ExternalAudioApp(
    val packageName: String,
    @param:StringRes val displayNameRes: Int?,
    private val fixedDisplayName: String?,
    @param:StringRes val menuLabelRes: Int,
    val isEditor: Boolean,
) {
    LYRICO(
        packageName = "com.lonx.lyrico",
        displayNameRes = null,
        fixedDisplayName = "Lyrico",
        menuLabelRes = R.string.lyricon_ext_lyrico,
        isEditor = true,
    ),
    MUSIC_TAG(
        packageName = "com.xjcheng.musictageditor",
        displayNameRes = R.string.ext_app_music_tag_name,
        fixedDisplayName = null,
        menuLabelRes = R.string.lyricon_ext_music_tag,
        isEditor = true,
    ),
    SALT_ANALYZER(
        packageName = "com.xuncorp.saltaudioanalyzer",
        displayNameRes = R.string.ext_app_salt_analyzer_name,
        fixedDisplayName = null,
        menuLabelRes = R.string.lyricon_ext_salt_analyzer,
        isEditor = false,
    ),
    HEARUSY_SPECTRUM(
        packageName = "com.hearusy.spectrum",
        displayNameRes = null,
        fixedDisplayName = "Hearusy Spectrum",
        menuLabelRes = R.string.lyricon_ext_hearusy,
        isEditor = false,
    ),
    ;

    fun localizedDisplayName(context: Context): String =
        displayNameRes?.let { context.getString(it) } ?: fixedDisplayName.orEmpty()

    fun isEnabled(config: LyricStyleConfig): Boolean = when (this) {
        LYRICO -> config.showExternalLyrico
        MUSIC_TAG -> config.showExternalMusicTag
        SALT_ANALYZER -> config.showExternalSaltAnalyzer
        HEARUSY_SPECTRUM -> config.showExternalHearusySpectrum
    }
}

object TrackActionHelper {

    private fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    fun resolveDisplayFileName(track: TrackItem): String {
        val path = track.filePath.trim()
        if (path.isNotEmpty()) {
            val name = path.substringAfterLast('/').substringAfterLast('\\').trim()
            if (name.isNotEmpty()) return name
        }
        val rawUri = track.audioUri?.trim().orEmpty()
        if (rawUri.isNotEmpty()) {
            val decoded = runCatching { Uri.decode(rawUri) }.getOrDefault(rawUri)
            val tail = decoded.substringAfterLast('/').substringAfterLast(':').trim()
            if (tail.isNotEmpty()) return tail
        }
        return track.title
    }

    fun resolveAudioMimeType(track: TrackItem): String {
        val format = track.audioFormat.trim().lowercase()
        val extFromName = resolveDisplayFileName(track).substringAfterLast('.', "").lowercase()
        val key = format.ifEmpty { extFromName }
        return when (key) {
            "mp3", "mpeg" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a", "aac", "alac", "mp4" -> "audio/mp4"
            "wav", "wave", "pcm" -> "audio/wav"
            "ogg", "vorbis" -> "audio/ogg"
            "opus" -> "audio/opus"
            "dsf", "dff", "dsd" -> "audio/dsd"
            "ape" -> "audio/ape"
            "wv", "wavpack" -> "audio/wavpack"
            "wma" -> "audio/x-ms-wma"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(key) ?: "audio/*"
        }
    }

    private fun resolveMediaStoreUriByPath(context: Context, filePath: String): Uri? {
        if (filePath.isBlank()) return null
        val projection = arrayOf(MediaStore.Audio.Media._ID)
        return runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.DATA} = ?",
                arrayOf(filePath),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun resolveShareableAudioUri(context: Context, track: TrackItem): Uri? {
        val rawUri = track.audioUri?.trim().orEmpty()
        if (rawUri.startsWith("content://")) {
            return runCatching { Uri.parse(rawUri) }.getOrNull()
        }
        val path = when {
            rawUri.startsWith("file://") -> runCatching { Uri.parse(rawUri).path }.getOrNull().orEmpty()
            track.filePath.isNotBlank() -> track.filePath
            else -> ""
        }
        if (path.isBlank()) return null

        resolveMediaStoreUriByPath(context, path)?.let { return it }

        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
        }.getOrNull()
    }

    fun shareTrack(context: Context, track: TrackItem): String? {
        val localized = AppLanguageManager.wrapContext(context)
        val uri = resolveShareableAudioUri(context, track)
            ?: return localized.getString(R.string.track_action_share_no_file)
        val mimeType = resolveAudioMimeType(track)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, track.title)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            val chooser = Intent.createChooser(intent, localized.getString(R.string.track_action_share_title, track.title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            null
        }.getOrElse {
            localized.getString(R.string.track_action_share_open_failed, it.localizedMessage.orEmpty())
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun openInExternalApp(
        context: Context,
        track: TrackItem,
        app: ExternalAudioApp,
    ): String? {
        val localized = AppLanguageManager.wrapContext(context)
        val appName = app.localizedDisplayName(localized)
        if (!isPackageInstalled(context, app.packageName)) {
            return localized.getString(R.string.track_action_external_not_installed, appName, app.packageName)
        }
        val uri = resolveShareableAudioUri(context, track)
            ?: return localized.getString(R.string.track_action_external_no_file, appName)
        val mimeType = resolveAudioMimeType(track)
        val pm = context.packageManager

        val candidates = buildList {
            if (app.isEditor) {
                add(
                    Intent(Intent.ACTION_EDIT).apply {
                        setDataAndType(uri, mimeType)
                        setPackage(app.packageName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            add(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType)
                    setPackage(app.packageName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TITLE, track.title)
                    setPackage(app.packageName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "audio/*")
                    setPackage(app.packageName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    setPackage(app.packageName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }

        val resolvedIntent = candidates.firstOrNull { intent ->
            intent.resolveActivity(pm) != null
        }

        if (resolvedIntent != null) {
            return runCatching {
                context.grantUriPermission(app.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(resolvedIntent)
                null
            }.getOrElse {
                localized.getString(R.string.track_action_external_open_failed_reason, appName, it.localizedMessage.orEmpty())
            }
        }

        // Last-resort launch of the app's main screen if it doesn't declare matching file filters
        val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
        return if (launchIntent != null) {
            runCatching {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                localized.getString(R.string.track_action_external_opened_no_direct, appName)
            }.getOrElse { localized.getString(R.string.track_action_external_open_failed, appName) }
        } else {
            localized.getString(R.string.track_action_external_cannot_open_file, appName)
        }
    }

    suspend fun resolveOriginalCoverUri(context: Context, track: TrackItem): String? = withContext(Dispatchers.IO) {
        val raw = track.coverUri?.trim()?.takeIf { it.isNotEmpty() }
        if (!track.audioUri.isNullOrBlank() &&
            (raw == null || raw.startsWith("content://media/external/audio/albumart"))
        ) {
            val extracted = EmbeddedMediaMetadataExtractor.extractOriginalCover(
                context = context,
                uri = Uri.parse(track.audioUri),
                trackId = track.id,
                sourceModifiedMs = track.modifiedAtMs,
            )
            if (!extracted.isNullOrBlank()) {
                return@withContext extracted
            }
        }
        raw
    }

    private fun readCoverBytesAndMime(context: Context, coverUriString: String): Pair<ByteArray, String>? {
        val uri = runCatching { Uri.parse(coverUriString) }.getOrNull() ?: return null
        val bytes = runCatching {
            if (coverUriString.startsWith("file://") || coverUriString.startsWith("/")) {
                val path = if (coverUriString.startsWith("file://")) uri.path.orEmpty() else coverUriString
                File(path).takeIf { it.exists() }?.readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null

        val mimeType = detectImageMimeType(bytes)
            ?: context.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"
        return bytes to mimeType
    }

    private fun detectImageMimeType(bytes: ByteArray): String? {
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) return "image/png"
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) return "image/jpeg"
        if (bytes.size >= 12 &&
            bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" &&
            bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WEBP"
        ) return "image/webp"
        return null
    }

    private fun extensionForImageMime(mime: String): String = when (mime.lowercase()) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> "jpg"
    }

    private val invalidFileNameCharsRegex = Regex("""[\\/:*?"<>|]+""")

    private fun sanitizeFileName(name: String): String =
        name.replace(invalidFileNameCharsRegex, "_")
            .trim()
            .take(64)
            .ifEmpty { "cover" }

    suspend fun saveCoverToGallery(
        context: Context,
        track: TrackItem,
        coverUriString: String,
    ): String = withContext(Dispatchers.IO) {
        val localized = AppLanguageManager.wrapContext(context)
        val (bytes, mimeType) = readCoverBytesAndMime(context, coverUriString)
            ?: return@withContext localized.getString(R.string.track_action_cover_read_failed)
        val ext = extensionForImageMime(mimeType)
        val fileName = "${sanitizeFileName(track.title)}_${System.currentTimeMillis()}.$ext"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FoxMusicPlayer")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val insertedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext localized.getString(R.string.track_action_cover_create_failed)
            val writeOk = runCatching {
                resolver.openOutputStream(insertedUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("OutputStream is null")
            }.isSuccess
            if (writeOk) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(insertedUri, values, null, null)
                localized.getString(R.string.track_action_cover_saved_gallery)
            } else {
                resolver.delete(insertedUri, null, null)
                localized.getString(R.string.track_action_cover_save_failed)
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "FoxMusicPlayer")
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, fileName)
            runCatching {
                FileOutputStream(target).use { it.write(bytes) }
                localized.getString(R.string.track_action_cover_saved_path, target.absolutePath)
            }.getOrElse { localized.getString(R.string.track_action_cover_save_failed) }
        }
    }

    suspend fun shareCover(
        context: Context,
        track: TrackItem,
        coverUriString: String,
    ): String? = withContext(Dispatchers.IO) {
        val localized = AppLanguageManager.wrapContext(context)
        val (bytes, mimeType) = readCoverBytesAndMime(context, coverUriString)
            ?: return@withContext localized.getString(R.string.track_action_cover_read_failed)
        val ext = extensionForImageMime(mimeType)
        val dir = CoverCacheStorageManager.resolveSharedCoversDir(context)
        val file = File(dir, "${sanitizeFileName(track.title)}.$ext")
        runCatching {
            FileOutputStream(file).use { it.write(bytes) }
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, localized.getString(R.string.track_action_cover_share_subject, track.title))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                val chooser = Intent.createChooser(intent, localized.getString(R.string.track_action_cover_share_title, track.title)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            null
        }.getOrElse { localized.getString(R.string.track_action_cover_share_failed, it.localizedMessage.orEmpty()) }
    }
}
