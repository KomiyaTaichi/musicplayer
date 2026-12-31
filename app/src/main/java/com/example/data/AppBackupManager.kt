package com.example.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.MainActivity
import com.example.R
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val trackCount: Int,
    val removedCount: Int,
    val settingsCount: Int,
    val exportedAtMs: Long,
)

/**
 * Exports and imports a versioned JSON backup containing:
 * - All DataStore settings & style preferences
 * - Playback checkpoint / last-played track, position & recovery settings
 * - Full Room library (active + removed/trash tracks, lyrics source, ReplayGain, decoder memory)
 */
object AppBackupManager {

    private const val BACKUP_FORMAT = "fox_music_backup"
    private const val BACKUP_VERSION = 1

    suspend fun exportBackup(
        context: Context,
        uri: Uri,
        styleRepository: StylePreferencesRepository,
        checkpointStore: PlayerStateCheckpointStore,
        trackRepository: TrackRepository,
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val exportedAtMs = System.currentTimeMillis()
            val settingsJson = styleRepository.exportAllToJson()
            val checkpointJson = checkpointStore.exportToJson()
            val entities = trackRepository.getAllEntitiesIncludingRemoved()

            val tracksArray = JSONArray()
            var removedCount = 0
            for (entity in entities) {
                if (entity.isRemoved) removedCount++
                tracksArray.put(trackEntityToJson(entity))
            }

            val root = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("version", BACKUP_VERSION)
                put("exportedAtMs", exportedAtMs)
                put("settings", settingsJson)
                put("checkpoint", checkpointJson)
                put("tracks", tracksArray)
            }

            val localized = AppLanguageManager.wrapContext(context)
            val outputStream = context.contentResolver.openOutputStream(uri)
                ?: error(localized.getString(R.string.backup_err_cannot_write))
            outputStream.use { stream ->
                stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(root.toString(2))
                }
            }

            BackupSummary(
                trackCount = entities.size - removedCount,
                removedCount = removedCount,
                settingsCount = settingsJson.length(),
                exportedAtMs = exportedAtMs,
            )
        }
    }

    suspend fun importBackup(
        context: Context,
        uri: Uri,
        styleRepository: StylePreferencesRepository,
        checkpointStore: PlayerStateCheckpointStore,
        trackRepository: TrackRepository,
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val localized = AppLanguageManager.wrapContext(context)
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: error(localized.getString(R.string.backup_err_cannot_read))
            val rawText = inputStream.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            }
            if (rawText.isBlank()) error(localized.getString(R.string.backup_err_empty_file))

            val root = JSONObject(rawText)
            val format = root.optString("format", "")
            val version = root.optInt("version", 0)
            if (format != BACKUP_FORMAT || version <= 0) {
                error(localized.getString(R.string.backup_err_unsupported_format))
            }

            val settingsJson = root.optJSONObject("settings") ?: JSONObject()
            val checkpointJson = root.optJSONObject("checkpoint")
            val tracksArray = root.optJSONArray("tracks") ?: JSONArray()

            val entities = mutableListOf<TrackEntity>()
            var removedCount = 0
            for (i in 0 until tracksArray.length()) {
                val obj = tracksArray.optJSONObject(i) ?: continue
                val entity = trackEntityFromJson(obj) ?: continue
                if (entity.isRemoved) removedCount++
                entities.add(entity)
            }

            styleRepository.importAllFromJson(settingsJson)
            if (checkpointJson != null) {
                checkpointStore.importFromJson(checkpointJson)
            }
            if (root.has("tracks")) {
                trackRepository.replaceAllFromBackup(entities)
            }

            BackupSummary(
                trackCount = entities.size - removedCount,
                removedCount = removedCount,
                settingsCount = settingsJson.length(),
                exportedAtMs = root.optLong("exportedAtMs", 0L),
            )
        }
    }

    fun restartApp(activity: Activity) {
        val intent = Intent(activity, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        activity.startActivity(intent)
        activity.finishAffinity()
        exitProcess(0)
    }

    private fun trackEntityToJson(e: TrackEntity): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("artist", e.artist)
        put("album", e.album)
        put("durationMs", e.durationMs)
        e.audioUri?.let { put("audioUri", it) }
        e.coverUri?.let { put("coverUri", it) }
        e.coverDrawableKey?.let { put("coverDrawableKey", it) }
        e.ttmlXml?.let { put("ttmlXml", it) }
        put("isDemo", e.isDemo)
        put("accentHex", e.accentHex)
        put("secondaryAccentHex", e.secondaryAccentHex)
        put("addedAtMs", e.addedAtMs)
        put("createdAtMs", e.createdAtMs)
        put("modifiedAtMs", e.modifiedAtMs)
        put("fileSizeBytes", e.fileSizeBytes)
        put("isRemoved", e.isRemoved)
        put("filePath", e.filePath)
        put("audioFormat", e.audioFormat)
        put("bitrateKbps", e.bitrateKbps)
        put("sampleRateHz", e.sampleRateHz)
        put("bitDepth", e.bitDepth)
        put("albumArtist", e.albumArtist)
        put("trackNumber", e.trackNumber)
        put("discNumber", e.discNumber)
        e.replayGainDb?.takeIf { it.isFinite() }?.let { put("replayGainDb", it.toDouble()) }
        e.replayGainPeak?.takeIf { it.isFinite() }?.let { put("replayGainPeak", it.toDouble()) }
        put("lyricsSource", e.lyricsSource)
        e.preferredDecoder?.let { put("preferredDecoder", it) }
        e.decoderFingerprint?.let { put("decoderFingerprint", it) }
        e.instrumentalUri?.let { put("instrumentalUri", it) }
        e.instrumentalTitle?.let { put("instrumentalTitle", it) }
        put("instrumentalOffsetMs", e.instrumentalOffsetMs)
    }

    private fun trackEntityFromJson(obj: JSONObject): TrackEntity? {
        val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: return null
        return TrackEntity(
            id = id,
            title = obj.optString("title", "Unknown"),
            artist = obj.optString("artist", "Unknown Artist"),
            album = obj.optString("album", "Local Import"),
            durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
            audioUri = obj.optString("audioUri", "").takeIf { it.isNotBlank() },
            coverUri = obj.optString("coverUri", "").takeIf { it.isNotBlank() },
            coverDrawableKey = obj.optString("coverDrawableKey", "").takeIf { it.isNotBlank() },
            ttmlXml = obj.optString("ttmlXml", "").takeIf { it.isNotEmpty() },
            isDemo = obj.optBoolean("isDemo", false),
            accentHex = obj.optLong("accentHex", 0xFF5CE1E6),
            secondaryAccentHex = obj.optLong("secondaryAccentHex", 0xFF9F7AEA),
            addedAtMs = obj.optLong("addedAtMs", System.currentTimeMillis()),
            createdAtMs = obj.optLong("createdAtMs", 0L),
            modifiedAtMs = obj.optLong("modifiedAtMs", 0L),
            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
            isRemoved = obj.optBoolean("isRemoved", false),
            filePath = obj.optString("filePath", ""),
            audioFormat = obj.optString("audioFormat", ""),
            bitrateKbps = obj.optInt("bitrateKbps", 0),
            sampleRateHz = obj.optInt("sampleRateHz", 0),
            bitDepth = obj.optInt("bitDepth", 0),
            albumArtist = obj.optString("albumArtist", ""),
            trackNumber = obj.optInt("trackNumber", 0),
            discNumber = obj.optInt("discNumber", 0),
            replayGainDb = if (obj.has("replayGainDb") && !obj.isNull("replayGainDb")) {
                obj.optDouble("replayGainDb").toFloat().takeIf { it.isFinite() }
            } else null,
            replayGainPeak = if (obj.has("replayGainPeak") && !obj.isNull("replayGainPeak")) {
                obj.optDouble("replayGainPeak").toFloat().takeIf { it.isFinite() }
            } else null,
            lyricsSource = obj.optString("lyricsSource", ""),
            preferredDecoder = obj.optString("preferredDecoder", "").takeIf { it.isNotBlank() },
            decoderFingerprint = obj.optString("decoderFingerprint", "").takeIf { it.isNotBlank() },
            instrumentalUri = obj.optString("instrumentalUri", "").takeIf { it.isNotBlank() },
            instrumentalTitle = obj.optString("instrumentalTitle", "").takeIf { it.isNotBlank() },
            instrumentalOffsetMs = obj.optLong("instrumentalOffsetMs", 0L),
        )
    }
}
