package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.LyricStyleConfig
import com.example.model.RubyPosition

data class PlayerStateCheckpoint(
    val trackId: String? = null,
    val positionMs: Long = 0L,
    val destination: String = "PLAYER",
    val showingLyrics: Boolean = true,
    val fontSizeSp: Float = 26f,
    val fontWeight: Int = 600,
    val rubySizeRatio: Float = 0.44f,
    val rubySpacingDp: Float = 0f,
    val rubyPosition: String = RubyPosition.OVER.name,
    val lineSpacingDp: Float = 26f,
    val glowIntensity: Float = 0.72f,
    val showSongPart: Boolean = true,
    val showRuby: Boolean = true,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = false,
    val karaokeSweepEnabled: Boolean = true,
    val blurInactiveLines: Boolean = true,
    val keepScreenOnOnLyrics: Boolean = false,
) {
    fun applyStyleOverrides(base: LyricStyleConfig): LyricStyleConfig = base.copy(
        fontSizeSp = fontSizeSp.coerceIn(18f, 75f),
        fontWeight = fontWeight.coerceIn(100, 900),
        rubySizeRatio = rubySizeRatio.coerceIn(0.25f, 1.0f),
        rubySpacingDp = rubySpacingDp.coerceIn(0f, 35f),
        rubyPosition = runCatching { RubyPosition.valueOf(rubyPosition) }.getOrDefault(RubyPosition.OVER),
        lineSpacingDp = lineSpacingDp.coerceIn(0f, 75f),
        glowIntensity = glowIntensity.coerceIn(0f, 2.0f),
        showSongPart = showSongPart,
        showRuby = showRuby,
        showTranslation = showTranslation,
        showRomanization = showRomanization,
        karaokeSweepEnabled = karaokeSweepEnabled,
        blurInactiveLines = blurInactiveLines,
        keepScreenOnOnLyrics = keepScreenOnOnLyrics,
    )

    companion object {
        fun fromStyle(
            trackId: String?,
            positionMs: Long,
            destination: String,
            showingLyrics: Boolean,
            style: LyricStyleConfig,
        ): PlayerStateCheckpoint = PlayerStateCheckpoint(
            trackId = trackId,
            positionMs = positionMs.coerceAtLeast(0L),
            destination = destination,
            showingLyrics = showingLyrics,
            fontSizeSp = style.fontSizeSp.coerceIn(18f, 75f),
            fontWeight = style.fontWeight.coerceIn(100, 900),
            rubySizeRatio = style.rubySizeRatio.coerceIn(0.25f, 1.0f),
            rubySpacingDp = style.rubySpacingDp.coerceIn(0f, 35f),
            rubyPosition = style.rubyPosition.name,
            lineSpacingDp = style.lineSpacingDp.coerceIn(0f, 75f),
            glowIntensity = style.glowIntensity.coerceIn(0f, 2.0f),
            showSongPart = style.showSongPart,
            showRuby = style.showRuby,
            showTranslation = style.showTranslation,
            showRomanization = style.showRomanization,
            karaokeSweepEnabled = style.karaokeSweepEnabled,
            blurInactiveLines = style.blurInactiveLines,
            keepScreenOnOnLyrics = style.keepScreenOnOnLyrics,
        )
    }
}

enum class RecoveryMode {
    NORMAL_RESUME,
    ROLLBACK_TO_LAST_GOOD,
    SAFE_RESET,
}

data class LaunchRecoveryResult(
    val mode: RecoveryMode,
    val checkpoint: PlayerStateCheckpoint,
)

/**
 * Synchronous checkpoint & crash-rollback store backed by SharedPreferences.commit()
 * so state survives immediate app exits and abnormal crashes reliably.
 */
class PlayerStateCheckpointStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Evaluates startup health, increments the unclean-launch counter synchronously,
     * and returns the checkpoint to resume or roll back to.
     */
    fun beginLaunchAndEvaluateRecovery(): LaunchRecoveryResult {
        val lastCrashed = prefs.getBoolean(KEY_CRASHED, false)
        val uncleanCount = prefs.getInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
        val consecutiveRollbacks = prefs.getInt(KEY_CONSECUTIVE_ROLLBACKS, 0)

        val currentCheckpoint = readCheckpoint(PREFIX_CURRENT)
        val lastGoodCheckpoint = readCheckpoint(PREFIX_LAST_GOOD)
        val hasLastGood = prefs.getBoolean(PREFIX_LAST_GOOD + KEY_EXISTS, false)

        val decision = resolveRecoveryMode(
            lastCrashed = lastCrashed,
            uncleanLaunchCount = uncleanCount,
            consecutiveRollbacks = consecutiveRollbacks,
            hasLastGood = hasLastGood,
        )

        val resolvedCheckpoint = when (decision) {
            RecoveryMode.NORMAL_RESUME -> currentCheckpoint
            RecoveryMode.ROLLBACK_TO_LAST_GOOD -> lastGoodCheckpoint
            RecoveryMode.SAFE_RESET -> PlayerStateCheckpoint()
        }

        prefs.edit().apply {
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, uncleanCount + 1)
            putBoolean(KEY_CRASHED, false)
            if (decision == RecoveryMode.NORMAL_RESUME) {
                putInt(KEY_CONSECUTIVE_ROLLBACKS, 0)
            } else {
                putInt(KEY_CONSECUTIVE_ROLLBACKS, consecutiveRollbacks + 1)
                writeCheckpoint(this, PREFIX_CURRENT, resolvedCheckpoint)
            }
            commit()
        }

        return LaunchRecoveryResult(
            mode = decision,
            checkpoint = resolvedCheckpoint,
        )
    }

    /**
     * Saves the live working state synchronously (called on pause, tab/view switch, close, onStop).
     */
    fun saveCurrentCheckpoint(checkpoint: PlayerStateCheckpoint) {
        prefs.edit().apply {
            writeCheckpoint(this, PREFIX_CURRENT, checkpoint)
            commit()
        }
    }

    /**
     * Saves the live working state asynchronously (used for periodic heartbeat during active playback)
     * to avoid blocking the main thread while rendering lyrics animations.
     */
    fun saveCurrentCheckpointAsync(checkpoint: PlayerStateCheckpoint) {
        prefs.edit().apply {
            writeCheckpoint(this, PREFIX_CURRENT, checkpoint)
            apply()
        }
    }

    /**
     * Marks the current session as healthy after rendering stably, resetting crash counters
     * and promoting the checkpoint to last_known_good.
     */
    fun markSessionHealthy(checkpoint: PlayerStateCheckpoint) {
        prefs.edit().apply {
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
            putInt(KEY_CONSECUTIVE_ROLLBACKS, 0)
            writeCheckpoint(this, PREFIX_CURRENT, checkpoint)
            writeCheckpoint(this, PREFIX_LAST_GOOD, checkpoint)
            commit()
        }
    }

    /**
     * Records an abnormal crash synchronously before delegating to the default handler.
     */
    fun markCrashedSync(throwable: Throwable) {
        prefs.edit().apply {
            putBoolean(KEY_CRASHED, true)
            putLong(KEY_LAST_CRASH_TIME_MS, System.currentTimeMillis())
            putString(KEY_LAST_CRASH_REASON, throwable.javaClass.simpleName + ": " + (throwable.message ?: ""))
            commit()
        }
    }

    /**
     * Clears crash flags on normal clean exit so next launch resumes smoothly.
     */
    fun markCleanExitSync(checkpoint: PlayerStateCheckpoint) {
        prefs.edit().apply {
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
            writeCheckpoint(this, PREFIX_CURRENT, checkpoint)
            commit()
        }
    }

    private fun writeCheckpoint(editor: SharedPreferences.Editor, prefix: String, cp: PlayerStateCheckpoint) {
        editor.putBoolean(prefix + KEY_EXISTS, true)
        editor.putString(prefix + KEY_TRACK_ID, cp.trackId)
        editor.putLong(prefix + KEY_POSITION_MS, cp.positionMs.coerceAtLeast(0L))
        editor.putString(prefix + KEY_DESTINATION, cp.destination)
        editor.putBoolean(prefix + KEY_SHOWING_LYRICS, cp.showingLyrics)
        editor.putFloat(prefix + KEY_FONT_SIZE_SP, cp.fontSizeSp.coerceIn(18f, 75f))
        editor.putInt(prefix + KEY_FONT_WEIGHT, cp.fontWeight.coerceIn(100, 900))
        editor.putFloat(prefix + KEY_RUBY_RATIO, cp.rubySizeRatio.coerceIn(0.25f, 1.0f))
        editor.putFloat(prefix + KEY_RUBY_SPACING_DP, cp.rubySpacingDp.coerceIn(0f, 35f))
        editor.putString(prefix + KEY_RUBY_POSITION, cp.rubyPosition)
        editor.putFloat(prefix + KEY_LINE_SPACING_DP, cp.lineSpacingDp.coerceIn(0f, 75f))
        editor.putFloat(prefix + KEY_GLOW_INTENSITY, cp.glowIntensity.coerceIn(0f, 2.0f))
        editor.putBoolean(prefix + KEY_SHOW_SONG_PART, cp.showSongPart)
        editor.putBoolean(prefix + KEY_SHOW_RUBY, cp.showRuby)
        editor.putBoolean(prefix + KEY_SHOW_TRANSLATION, cp.showTranslation)
        editor.putBoolean(prefix + KEY_SHOW_ROMANIZATION, cp.showRomanization)
        editor.putBoolean(prefix + KEY_KARAOKE_SWEEP, cp.karaokeSweepEnabled)
        editor.putBoolean(prefix + KEY_BLUR_INACTIVE, cp.blurInactiveLines)
        editor.putBoolean(prefix + KEY_KEEP_SCREEN_ON_LYRICS, cp.keepScreenOnOnLyrics)
    }

    private fun readCheckpoint(prefix: String): PlayerStateCheckpoint {
        if (!prefs.getBoolean(prefix + KEY_EXISTS, false)) {
            return PlayerStateCheckpoint()
        }
        return PlayerStateCheckpoint(
            trackId = prefs.getString(prefix + KEY_TRACK_ID, null)?.takeIf { it.isNotBlank() },
            positionMs = prefs.getLong(prefix + KEY_POSITION_MS, 0L).coerceAtLeast(0L),
            destination = prefs.getString(prefix + KEY_DESTINATION, "PLAYER") ?: "PLAYER",
            showingLyrics = prefs.getBoolean(prefix + KEY_SHOWING_LYRICS, true),
            fontSizeSp = prefs.getFloat(prefix + KEY_FONT_SIZE_SP, 26f).coerceIn(18f, 75f),
            fontWeight = prefs.getInt(prefix + KEY_FONT_WEIGHT, 600).coerceIn(100, 900),
            rubySizeRatio = prefs.getFloat(prefix + KEY_RUBY_RATIO, 0.44f).coerceIn(0.25f, 1.0f),
            rubySpacingDp = prefs.getFloat(prefix + KEY_RUBY_SPACING_DP, 0f).coerceIn(0f, 35f),
            rubyPosition = prefs.getString(prefix + KEY_RUBY_POSITION, RubyPosition.OVER.name) ?: RubyPosition.OVER.name,
            lineSpacingDp = prefs.getFloat(prefix + KEY_LINE_SPACING_DP, 26f).coerceIn(0f, 75f),
            glowIntensity = prefs.getFloat(prefix + KEY_GLOW_INTENSITY, 0.72f).coerceIn(0f, 2.0f),
            showSongPart = prefs.getBoolean(prefix + KEY_SHOW_SONG_PART, true),
            showRuby = prefs.getBoolean(prefix + KEY_SHOW_RUBY, true),
            showTranslation = prefs.getBoolean(prefix + KEY_SHOW_TRANSLATION, true),
            showRomanization = prefs.getBoolean(prefix + KEY_SHOW_ROMANIZATION, false),
            karaokeSweepEnabled = prefs.getBoolean(prefix + KEY_KARAOKE_SWEEP, true),
            blurInactiveLines = prefs.getBoolean(prefix + KEY_BLUR_INACTIVE, true),
            keepScreenOnOnLyrics = prefs.getBoolean(prefix + KEY_KEEP_SCREEN_ON_LYRICS, false),
        )
    }

    companion object {
        private const val PREFS_NAME = "fox_music_checkpoint"
        private const val PREFIX_CURRENT = "current_"
        private const val PREFIX_LAST_GOOD = "good_"

        private const val KEY_EXISTS = "exists"
        private const val KEY_TRACK_ID = "track_id"
        private const val KEY_POSITION_MS = "position_ms"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_SHOWING_LYRICS = "showing_lyrics"
        private const val KEY_FONT_SIZE_SP = "font_size_sp"
        private const val KEY_FONT_WEIGHT = "font_weight"
        private const val KEY_RUBY_RATIO = "ruby_ratio"
        private const val KEY_RUBY_SPACING_DP = "ruby_spacing_dp"
        private const val KEY_RUBY_POSITION = "ruby_position"
        private const val KEY_LINE_SPACING_DP = "line_spacing_dp"
        private const val KEY_GLOW_INTENSITY = "glow_intensity"
        private const val KEY_SHOW_SONG_PART = "show_song_part"
        private const val KEY_SHOW_RUBY = "show_ruby"
        private const val KEY_SHOW_TRANSLATION = "show_translation"
        private const val KEY_SHOW_ROMANIZATION = "show_romanization"
        private const val KEY_KARAOKE_SWEEP = "karaoke_sweep"
        private const val KEY_BLUR_INACTIVE = "blur_inactive"
        private const val KEY_KEEP_SCREEN_ON_LYRICS = "keep_screen_on_lyrics"

        private const val KEY_CRASHED = "crashed"
        private const val KEY_UNCLEAN_LAUNCH_COUNT = "unclean_launch_count"
        private const val KEY_CONSECUTIVE_ROLLBACKS = "consecutive_rollbacks"
        private const val KEY_LAST_CRASH_TIME_MS = "last_crash_time_ms"
        private const val KEY_LAST_CRASH_REASON = "last_crash_reason"

        internal fun resolveRecoveryMode(
            lastCrashed: Boolean,
            uncleanLaunchCount: Int,
            consecutiveRollbacks: Int,
            hasLastGood: Boolean,
        ): RecoveryMode {
            val isAbnormal = lastCrashed || uncleanLaunchCount >= 2
            if (!isAbnormal) return RecoveryMode.NORMAL_RESUME
            if (consecutiveRollbacks >= 1 || !hasLastGood) return RecoveryMode.SAFE_RESET
            return RecoveryMode.ROLLBACK_TO_LAST_GOOD
        }
    }
}
