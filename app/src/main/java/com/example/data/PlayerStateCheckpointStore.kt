package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import com.example.model.LyricVisualStyle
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
    val playButtonSolidColor: Boolean = false,
    val loadOriginalCover: Boolean = false,
    val activeLinePositionFraction: Float = LyricVisualStyle.DEFAULT_ACTIVE_LINE_POS,
    val miniFollowFullStyle: Boolean = true,
    val miniStyle: LyricVisualStyle = LyricVisualStyle.defaultMini(),
) {
    fun applyStyleOverrides(base: LyricStyleConfig): LyricStyleConfig = base.copy(
        fontSizeSp = fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
        fontWeight = fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
        rubySizeRatio = rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
        rubySpacingDp = rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
        rubyPosition = runCatching { RubyPosition.valueOf(rubyPosition) }.getOrDefault(RubyPosition.OVER),
        lineSpacingDp = lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
        glowIntensity = glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY),
        showSongPart = showSongPart,
        showRuby = showRuby,
        showTranslation = showTranslation,
        showRomanization = showRomanization,
        karaokeSweepEnabled = karaokeSweepEnabled,
        blurInactiveLines = blurInactiveLines,
        keepScreenOnOnLyrics = keepScreenOnOnLyrics,
        playButtonSolidColor = playButtonSolidColor,
        loadOriginalCover = loadOriginalCover,
        activeLinePositionFraction = activeLinePositionFraction
            .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
        miniFollowFullStyle = miniFollowFullStyle,
        miniStyle = miniStyle.copy(
            fontSizeSp = miniStyle.fontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = miniStyle.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = miniStyle.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = miniStyle.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            lineSpacingDp = miniStyle.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = miniStyle.glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY),
            lyricOffsetMs = miniStyle.lyricOffsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS),
            activeLinePositionFraction = miniStyle.activeLinePositionFraction
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
        ),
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
            fontSizeSp = style.fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = style.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = style.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = style.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            rubyPosition = style.rubyPosition.name,
            lineSpacingDp = style.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = style.glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY),
            showSongPart = style.showSongPart,
            showRuby = style.showRuby,
            showTranslation = style.showTranslation,
            showRomanization = style.showRomanization,
            karaokeSweepEnabled = style.karaokeSweepEnabled,
            blurInactiveLines = style.blurInactiveLines,
            keepScreenOnOnLyrics = style.keepScreenOnOnLyrics,
            playButtonSolidColor = style.playButtonSolidColor,
            loadOriginalCover = style.loadOriginalCover,
            activeLinePositionFraction = style.activeLinePositionFraction
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
            miniFollowFullStyle = style.miniFollowFullStyle,
            miniStyle = style.miniStyle,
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
        val mini = cp.miniStyle
        editor.putBoolean(prefix + KEY_EXISTS, true)
        editor.putString(prefix + KEY_TRACK_ID, cp.trackId)
        editor.putLong(prefix + KEY_POSITION_MS, cp.positionMs.coerceAtLeast(0L))
        editor.putString(prefix + KEY_DESTINATION, cp.destination)
        editor.putBoolean(prefix + KEY_SHOWING_LYRICS, cp.showingLyrics)
        editor.putFloat(prefix + KEY_FONT_SIZE_SP, cp.fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_FONT_WEIGHT, cp.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_RUBY_RATIO, cp.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_RUBY_SPACING_DP, cp.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
        editor.putString(prefix + KEY_RUBY_POSITION, cp.rubyPosition)
        editor.putFloat(prefix + KEY_LINE_SPACING_DP, cp.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP))
        editor.putFloat(prefix + KEY_GLOW_INTENSITY, cp.glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY))
        editor.putBoolean(prefix + KEY_SHOW_SONG_PART, cp.showSongPart)
        editor.putBoolean(prefix + KEY_SHOW_RUBY, cp.showRuby)
        editor.putBoolean(prefix + KEY_SHOW_TRANSLATION, cp.showTranslation)
        editor.putBoolean(prefix + KEY_SHOW_ROMANIZATION, cp.showRomanization)
        editor.putBoolean(prefix + KEY_KARAOKE_SWEEP, cp.karaokeSweepEnabled)
        editor.putBoolean(prefix + KEY_BLUR_INACTIVE, cp.blurInactiveLines)
        editor.putBoolean(prefix + KEY_KEEP_SCREEN_ON_LYRICS, cp.keepScreenOnOnLyrics)
        editor.putBoolean(prefix + KEY_PLAY_BUTTON_SOLID_COLOR, cp.playButtonSolidColor)
        editor.putBoolean(prefix + KEY_LOAD_ORIGINAL_COVER, cp.loadOriginalCover)
        editor.putFloat(
            prefix + KEY_ACTIVE_LINE_POS,
            cp.activeLinePositionFraction.coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
        )
        editor.putBoolean(prefix + KEY_MINI_FOLLOW_FULL, cp.miniFollowFullStyle)
        editor.putFloat(prefix + KEY_MINI_FONT_SIZE_SP, mini.fontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_MINI_FONT_WEIGHT, mini.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_MINI_RUBY_RATIO, mini.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_MINI_RUBY_SPACING_DP, mini.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
        editor.putString(prefix + KEY_MINI_RUBY_POSITION, mini.rubyPosition.name)
        editor.putFloat(prefix + KEY_MINI_LINE_SPACING_DP, mini.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP))
        editor.putFloat(prefix + KEY_MINI_GLOW_INTENSITY, mini.glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY))
        editor.putBoolean(prefix + KEY_MINI_SHOW_SONG_PART, mini.showSongPart)
        editor.putBoolean(prefix + KEY_MINI_SHOW_RUBY, mini.showRuby)
        editor.putBoolean(prefix + KEY_MINI_SHOW_TRANSLATION, mini.showTranslation)
        editor.putBoolean(prefix + KEY_MINI_SHOW_ROMANIZATION, mini.showRomanization)
        editor.putBoolean(prefix + KEY_MINI_KARAOKE_SWEEP, mini.karaokeSweepEnabled)
        editor.putBoolean(prefix + KEY_MINI_BLUR_INACTIVE, mini.blurInactiveLines)
        editor.putString(prefix + KEY_MINI_ALIGNMENT, mini.alignment.name)
        editor.putString(prefix + KEY_MINI_PRESET, mini.preset.name)
        editor.putLong(prefix + KEY_MINI_LYRIC_OFFSET_MS, mini.lyricOffsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS))
        editor.putFloat(
            prefix + KEY_MINI_ACTIVE_LINE_POS,
            mini.activeLinePositionFraction.coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
        )
    }

    private fun readCheckpoint(prefix: String): PlayerStateCheckpoint {
        if (!prefs.getBoolean(prefix + KEY_EXISTS, false)) {
            return PlayerStateCheckpoint()
        }
        val defaultMini = LyricVisualStyle.defaultMini()
        return PlayerStateCheckpoint(
            trackId = prefs.getString(prefix + KEY_TRACK_ID, null)?.takeIf { it.isNotBlank() },
            positionMs = prefs.getLong(prefix + KEY_POSITION_MS, 0L).coerceAtLeast(0L),
            destination = prefs.getString(prefix + KEY_DESTINATION, "PLAYER") ?: "PLAYER",
            showingLyrics = prefs.getBoolean(prefix + KEY_SHOWING_LYRICS, true),
            fontSizeSp = prefs.getFloat(prefix + KEY_FONT_SIZE_SP, 26f).coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = prefs.getInt(prefix + KEY_FONT_WEIGHT, 600).coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = prefs.getFloat(prefix + KEY_RUBY_RATIO, 0.44f).coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = prefs.getFloat(prefix + KEY_RUBY_SPACING_DP, 0f).coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            rubyPosition = prefs.getString(prefix + KEY_RUBY_POSITION, RubyPosition.OVER.name) ?: RubyPosition.OVER.name,
            lineSpacingDp = prefs.getFloat(prefix + KEY_LINE_SPACING_DP, 26f).coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = prefs.getFloat(prefix + KEY_GLOW_INTENSITY, 0.72f).coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY),
            showSongPart = prefs.getBoolean(prefix + KEY_SHOW_SONG_PART, true),
            showRuby = prefs.getBoolean(prefix + KEY_SHOW_RUBY, true),
            showTranslation = prefs.getBoolean(prefix + KEY_SHOW_TRANSLATION, true),
            showRomanization = prefs.getBoolean(prefix + KEY_SHOW_ROMANIZATION, false),
            karaokeSweepEnabled = prefs.getBoolean(prefix + KEY_KARAOKE_SWEEP, true),
            blurInactiveLines = prefs.getBoolean(prefix + KEY_BLUR_INACTIVE, true),
            keepScreenOnOnLyrics = prefs.getBoolean(prefix + KEY_KEEP_SCREEN_ON_LYRICS, false),
            playButtonSolidColor = prefs.getBoolean(prefix + KEY_PLAY_BUTTON_SOLID_COLOR, false),
            loadOriginalCover = prefs.getBoolean(prefix + KEY_LOAD_ORIGINAL_COVER, false),
            activeLinePositionFraction = prefs.getFloat(prefix + KEY_ACTIVE_LINE_POS, LyricVisualStyle.DEFAULT_ACTIVE_LINE_POS)
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
            miniFollowFullStyle = prefs.getBoolean(prefix + KEY_MINI_FOLLOW_FULL, true),
            miniStyle = LyricVisualStyle(
                fontSizeSp = prefs.getFloat(prefix + KEY_MINI_FONT_SIZE_SP, defaultMini.fontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                fontWeight = prefs.getInt(prefix + KEY_MINI_FONT_WEIGHT, defaultMini.fontWeight)
                    .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
                rubySizeRatio = prefs.getFloat(prefix + KEY_MINI_RUBY_RATIO, defaultMini.rubySizeRatio)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
                rubySpacingDp = prefs.getFloat(prefix + KEY_MINI_RUBY_SPACING_DP, defaultMini.rubySpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
                rubyPosition = runCatching {
                    RubyPosition.valueOf(prefs.getString(prefix + KEY_MINI_RUBY_POSITION, defaultMini.rubyPosition.name) ?: defaultMini.rubyPosition.name)
                }.getOrDefault(defaultMini.rubyPosition),
                lineSpacingDp = prefs.getFloat(prefix + KEY_MINI_LINE_SPACING_DP, defaultMini.lineSpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
                glowIntensity = prefs.getFloat(prefix + KEY_MINI_GLOW_INTENSITY, defaultMini.glowIntensity)
                    .coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY),
                showSongPart = prefs.getBoolean(prefix + KEY_MINI_SHOW_SONG_PART, defaultMini.showSongPart),
                showRuby = prefs.getBoolean(prefix + KEY_MINI_SHOW_RUBY, defaultMini.showRuby),
                showTranslation = prefs.getBoolean(prefix + KEY_MINI_SHOW_TRANSLATION, defaultMini.showTranslation),
                showRomanization = prefs.getBoolean(prefix + KEY_MINI_SHOW_ROMANIZATION, defaultMini.showRomanization),
                karaokeSweepEnabled = prefs.getBoolean(prefix + KEY_MINI_KARAOKE_SWEEP, defaultMini.karaokeSweepEnabled),
                blurInactiveLines = prefs.getBoolean(prefix + KEY_MINI_BLUR_INACTIVE, defaultMini.blurInactiveLines),
                alignment = runCatching {
                    LyricAlignment.valueOf(prefs.getString(prefix + KEY_MINI_ALIGNMENT, defaultMini.alignment.name) ?: defaultMini.alignment.name)
                }.getOrDefault(defaultMini.alignment),
                preset = runCatching {
                    LyricPresetId.valueOf(prefs.getString(prefix + KEY_MINI_PRESET, defaultMini.preset.name) ?: defaultMini.preset.name)
                }.getOrDefault(defaultMini.preset),
                lyricOffsetMs = prefs.getLong(prefix + KEY_MINI_LYRIC_OFFSET_MS, defaultMini.lyricOffsetMs)
                    .coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS),
                activeLinePositionFraction = prefs.getFloat(prefix + KEY_MINI_ACTIVE_LINE_POS, defaultMini.activeLinePositionFraction)
                    .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
            ),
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
        private const val KEY_PLAY_BUTTON_SOLID_COLOR = "play_button_solid_color"
        private const val KEY_LOAD_ORIGINAL_COVER = "load_original_cover"
        private const val KEY_ACTIVE_LINE_POS = "active_line_pos"

        private const val KEY_MINI_FOLLOW_FULL = "mini_follow_full"
        private const val KEY_MINI_FONT_SIZE_SP = "mini_font_size_sp"
        private const val KEY_MINI_FONT_WEIGHT = "mini_font_weight"
        private const val KEY_MINI_RUBY_RATIO = "mini_ruby_ratio"
        private const val KEY_MINI_RUBY_SPACING_DP = "mini_ruby_spacing_dp"
        private const val KEY_MINI_RUBY_POSITION = "mini_ruby_position"
        private const val KEY_MINI_LINE_SPACING_DP = "mini_line_spacing_dp"
        private const val KEY_MINI_GLOW_INTENSITY = "mini_glow_intensity"
        private const val KEY_MINI_SHOW_SONG_PART = "mini_show_song_part"
        private const val KEY_MINI_SHOW_RUBY = "mini_show_ruby"
        private const val KEY_MINI_SHOW_TRANSLATION = "mini_show_translation"
        private const val KEY_MINI_SHOW_ROMANIZATION = "mini_show_romanization"
        private const val KEY_MINI_KARAOKE_SWEEP = "mini_karaoke_sweep"
        private const val KEY_MINI_BLUR_INACTIVE = "mini_blur_inactive"
        private const val KEY_MINI_ALIGNMENT = "mini_alignment"
        private const val KEY_MINI_PRESET = "mini_preset"
        private const val KEY_MINI_LYRIC_OFFSET_MS = "mini_lyric_offset_ms"
        private const val KEY_MINI_ACTIVE_LINE_POS = "mini_active_line_pos"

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
