package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import com.example.model.LyricVisualStyle
import com.example.model.RubyPosition
import org.json.JSONObject

data class PlayerStateCheckpoint(
    val trackId: String? = null,
    val positionMs: Long = 0L,
    val destination: String = "PLAYER",
    val showingLyrics: Boolean = true,
    val showMvMode: Boolean = false,
    val fontSizeSp: Float = 26f,
    val translationFontSizeSp: Float = LyricVisualStyle.DEFAULT_TRANSLATION_FONT_SIZE_SP,
    val fontWeight: Int = 600,
    val rubySizeRatio: Float = 0.44f,
    val rubySpacingDp: Float = 0f,
    val rubyPosition: String = RubyPosition.OVER.name,
    val lineSpacingDp: Float = 26f,
    val glowIntensity: Float = 0.72f,
    val showSongPart: Boolean = true,
    val showAgentLabel: Boolean = true,
    val showRuby: Boolean = true,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = false,
    val karaokeSweepEnabled: Boolean = true,
    val blurInactiveLines: Boolean = true,
    val keepScreenOnOnLyrics: Boolean = false,
    val playButtonSolidColor: Boolean = false,
    val loadOriginalCover: Boolean = false,
    val activeLinePositionFraction: Float = LyricVisualStyle.DEFAULT_ACTIVE_LINE_POS,
    val harmonyFollowMainStyle: Boolean = true,
    val harmonyScale: Float = LyricVisualStyle.DEFAULT_HARMONY_SCALE,
    val harmonyFontSizeSp: Float = LyricVisualStyle.DEFAULT_HARMONY_FONT_SIZE_SP,
    val harmonyTranslationFontSizeSp: Float = LyricVisualStyle.DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP,
    val harmonyFontWeight: Int = LyricVisualStyle.DEFAULT_HARMONY_FONT_WEIGHT,
    val harmonyRubySizeRatio: Float = LyricVisualStyle.DEFAULT_HARMONY_RUBY_RATIO,
    val harmonyRubySpacingDp: Float = LyricVisualStyle.DEFAULT_HARMONY_RUBY_SPACING_DP,
    val miniFollowFullStyle: Boolean = true,
    val miniStyle: LyricVisualStyle = LyricVisualStyle.defaultMini(),
) {
    fun applyStyleOverrides(base: LyricStyleConfig): LyricStyleConfig = base.copy(
        fontSizeSp = fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
        translationFontSizeSp = translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
        fontWeight = fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
        rubySizeRatio = rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
        rubySpacingDp = rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
        rubyPosition = runCatching { RubyPosition.valueOf(rubyPosition) }.getOrDefault(RubyPosition.OVER),
        lineSpacingDp = lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
        glowIntensity = glowIntensity.takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f,
        showSongPart = showSongPart,
        showAgentLabel = showAgentLabel,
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
        harmonyFollowMainStyle = harmonyFollowMainStyle,
        harmonyScale = harmonyScale.coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
        harmonyFontSizeSp = harmonyFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
        harmonyTranslationFontSizeSp = harmonyTranslationFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
        harmonyFontWeight = harmonyFontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
        harmonyRubySizeRatio = harmonyRubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
        harmonyRubySpacingDp = harmonyRubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
        miniFollowFullStyle = miniFollowFullStyle,
        miniStyle = miniStyle.copy(
            fontSizeSp = miniStyle.fontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            translationFontSizeSp = miniStyle.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = miniStyle.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = miniStyle.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = miniStyle.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            lineSpacingDp = miniStyle.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = miniStyle.glowIntensity.takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f,
            lyricOffsetMs = miniStyle.lyricOffsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS),
            activeLinePositionFraction = miniStyle.activeLinePositionFraction
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
            harmonyScale = miniStyle.harmonyScale.coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
            harmonyFontSizeSp = miniStyle.harmonyFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyTranslationFontSizeSp = miniStyle.harmonyTranslationFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyFontWeight = miniStyle.harmonyFontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            harmonyRubySizeRatio = miniStyle.harmonyRubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            harmonyRubySpacingDp = miniStyle.harmonyRubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
        ),
    )

    companion object {
        fun fromStyle(
            trackId: String?,
            positionMs: Long,
            destination: String,
            showingLyrics: Boolean,
            showMvMode: Boolean = false,
            style: LyricStyleConfig,
        ): PlayerStateCheckpoint = PlayerStateCheckpoint(
            trackId = trackId,
            positionMs = positionMs.coerceAtLeast(0L),
            destination = destination,
            showingLyrics = showingLyrics,
            showMvMode = showMvMode,
            fontSizeSp = style.fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            translationFontSizeSp = style.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = style.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = style.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = style.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            rubyPosition = style.rubyPosition.name,
            lineSpacingDp = style.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = style.glowIntensity.takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f,
            showSongPart = style.showSongPart,
            showAgentLabel = style.showAgentLabel,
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
            harmonyFollowMainStyle = style.harmonyFollowMainStyle,
            harmonyScale = style.harmonyScale.coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
            harmonyFontSizeSp = style.harmonyFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyTranslationFontSizeSp = style.harmonyTranslationFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyFontWeight = style.harmonyFontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            harmonyRubySizeRatio = style.harmonyRubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            harmonyRubySpacingDp = style.harmonyRubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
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
     * Evaluates startup health: ONLY triggers rollback if crash recovery is enabled AND the
     * previous launch crashed/failed before finishing startup initialization.
     */
    fun beginLaunchAndEvaluateRecovery(): LaunchRecoveryResult {
        val recoveryEnabled = prefs.getBoolean(KEY_CRASH_RECOVERY_ENABLED, true)
        val startupFailed = prefs.getBoolean(KEY_STARTUP_IN_PROGRESS, false)
        val consecutiveRollbacks = prefs.getInt(KEY_CONSECUTIVE_ROLLBACKS, 0)

        val currentCheckpoint = readCheckpoint(PREFIX_CURRENT)
        val lastGoodCheckpoint = readCheckpoint(PREFIX_LAST_GOOD)
        val hasLastGood = prefs.getBoolean(PREFIX_LAST_GOOD + KEY_EXISTS, false)

        val decision = resolveRecoveryMode(
            startupFailed = startupFailed,
            recoveryEnabled = recoveryEnabled,
            consecutiveRollbacks = consecutiveRollbacks,
            hasLastGood = hasLastGood,
        )

        val resolvedCheckpoint = when (decision) {
            RecoveryMode.NORMAL_RESUME -> currentCheckpoint
            RecoveryMode.ROLLBACK_TO_LAST_GOOD -> lastGoodCheckpoint
            RecoveryMode.SAFE_RESET -> PlayerStateCheckpoint()
        }

        prefs.edit().apply {
            putBoolean(KEY_STARTUP_IN_PROGRESS, true)
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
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

    fun isCrashRecoveryEnabled(): Boolean = prefs.getBoolean(KEY_CRASH_RECOVERY_ENABLED, true)

    fun setCrashRecoveryEnabled(enabled: Boolean) {
        prefs.edit().apply {
            putBoolean(KEY_CRASH_RECOVERY_ENABLED, enabled)
            if (!enabled) {
                putBoolean(KEY_STARTUP_IN_PROGRESS, false)
                putInt(KEY_CONSECUTIVE_ROLLBACKS, 0)
            }
            commit()
        }
    }

    fun getStartupScreenMode(): com.example.model.StartupScreenMode {
        val raw = prefs.getString(KEY_STARTUP_SCREEN_MODE, null)
        return runCatching {
            if (raw != null) com.example.model.StartupScreenMode.valueOf(raw)
            else com.example.model.StartupScreenMode.LYRICS
        }.getOrDefault(com.example.model.StartupScreenMode.LYRICS)
    }

    fun setStartupScreenMode(mode: com.example.model.StartupScreenMode) {
        prefs.edit().putString(KEY_STARTUP_SCREEN_MODE, mode.name).commit()
    }

    fun getScreenOrientationMode(): com.example.model.ScreenOrientationMode {
        val raw = prefs.getString(KEY_SCREEN_ORIENTATION_MODE, null)
        return runCatching {
            if (raw != null) com.example.model.ScreenOrientationMode.valueOf(raw)
            else com.example.model.ScreenOrientationMode.SYSTEM
        }.getOrDefault(com.example.model.ScreenOrientationMode.SYSTEM)
    }

    fun setScreenOrientationMode(mode: com.example.model.ScreenOrientationMode) {
        if (prefs.getString(KEY_SCREEN_ORIENTATION_MODE, null) == mode.name) return
        prefs.edit().putString(KEY_SCREEN_ORIENTATION_MODE, mode.name).commit()
    }

    fun getMvOrientationMode(): com.example.model.ScreenOrientationMode {
        val raw = prefs.getString(KEY_MV_ORIENTATION_MODE, null)
        return runCatching {
            if (raw != null) com.example.model.ScreenOrientationMode.valueOf(raw)
            else com.example.model.ScreenOrientationMode.LANDSCAPE
        }.getOrDefault(com.example.model.ScreenOrientationMode.LANDSCAPE)
    }

    fun setMvOrientationMode(mode: com.example.model.ScreenOrientationMode) {
        if (prefs.getString(KEY_MV_ORIENTATION_MODE, null) == mode.name) return
        prefs.edit().putString(KEY_MV_ORIENTATION_MODE, mode.name).commit()
    }

    /**
     * Clears the startup-in-progress guard once the UI has successfully mounted.
     * Any exit/kill after this point will always resume the exact last song and position.
     */
    fun markStartupComplete() {
        prefs.edit().apply {
            putBoolean(KEY_STARTUP_IN_PROGRESS, false)
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
            putInt(KEY_CONSECUTIVE_ROLLBACKS, 0)
            commit()
        }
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
            putBoolean(KEY_STARTUP_IN_PROGRESS, false)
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
     * Note: KEY_STARTUP_IN_PROGRESS is intentionally left untouched so rollback only
     * triggers if the crash happened during startup itself.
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
     * Clears startup/crash flags on normal clean exit so next launch resumes smoothly.
     */
    fun markCleanExitSync(checkpoint: PlayerStateCheckpoint) {
        prefs.edit().apply {
            putBoolean(KEY_STARTUP_IN_PROGRESS, false)
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
            writeCheckpoint(this, PREFIX_CURRENT, checkpoint)
            commit()
        }
    }

    fun exportToJson(): JSONObject {
        val out = JSONObject()
        out.put("crashRecoveryEnabled", prefs.getBoolean(KEY_CRASH_RECOVERY_ENABLED, true))
        out.put("current", checkpointToJson(readCheckpoint(PREFIX_CURRENT)))
        if (prefs.getBoolean(PREFIX_LAST_GOOD + KEY_EXISTS, false)) {
            out.put("lastGood", checkpointToJson(readCheckpoint(PREFIX_LAST_GOOD)))
        }
        return out
    }

    fun importFromJson(json: JSONObject) {
        val recoveryEnabled = json.optBoolean("crashRecoveryEnabled", true)
        val currentJson = json.optJSONObject("current")
        val lastGoodJson = json.optJSONObject("lastGood")
        prefs.edit().apply {
            putBoolean(KEY_CRASH_RECOVERY_ENABLED, recoveryEnabled)
            putBoolean(KEY_STARTUP_IN_PROGRESS, false)
            putBoolean(KEY_CRASHED, false)
            putInt(KEY_UNCLEAN_LAUNCH_COUNT, 0)
            putInt(KEY_CONSECUTIVE_ROLLBACKS, 0)
            if (currentJson != null) {
                writeCheckpoint(this, PREFIX_CURRENT, checkpointFromJson(currentJson))
            }
            if (lastGoodJson != null) {
                writeCheckpoint(this, PREFIX_LAST_GOOD, checkpointFromJson(lastGoodJson))
            }
            commit()
        }
    }

    private fun checkpointToJson(cp: PlayerStateCheckpoint): JSONObject {
        val mini = cp.miniStyle
        val miniJson = JSONObject().apply {
            put("fontSizeSp", mini.fontSizeSp.toDouble())
            put("translationFontSizeSp", mini.translationFontSizeSp.toDouble())
            put("fontWeight", mini.fontWeight)
            put("rubySizeRatio", mini.rubySizeRatio.toDouble())
            put("rubySpacingDp", mini.rubySpacingDp.toDouble())
            put("rubyPosition", mini.rubyPosition.name)
            put("lineSpacingDp", mini.lineSpacingDp.toDouble())
            put("glowIntensity", mini.glowIntensity.toDouble())
            put("showSongPart", mini.showSongPart)
            put("showAgentLabel", mini.showAgentLabel)
            put("showRuby", mini.showRuby)
            put("showTranslation", mini.showTranslation)
            put("showRomanization", mini.showRomanization)
            put("karaokeSweepEnabled", mini.karaokeSweepEnabled)
            put("blurInactiveLines", mini.blurInactiveLines)
            put("alignment", mini.alignment.name)
            put("preset", mini.preset.name)
            put("lyricOffsetMs", mini.lyricOffsetMs)
            put("activeLinePositionFraction", mini.activeLinePositionFraction.toDouble())
            put("harmonyFollowMainStyle", mini.harmonyFollowMainStyle)
            put("harmonyScale", mini.harmonyScale.toDouble())
            put("harmonyFontSizeSp", mini.harmonyFontSizeSp.toDouble())
            put("harmonyTranslationFontSizeSp", mini.harmonyTranslationFontSizeSp.toDouble())
            put("harmonyFontWeight", mini.harmonyFontWeight)
            put("harmonyRubySizeRatio", mini.harmonyRubySizeRatio.toDouble())
            put("harmonyRubySpacingDp", mini.harmonyRubySpacingDp.toDouble())
        }
        return JSONObject().apply {
            if (!cp.trackId.isNullOrBlank()) put("trackId", cp.trackId)
            put("positionMs", cp.positionMs.coerceAtLeast(0L))
            put("destination", cp.destination)
            put("showingLyrics", cp.showingLyrics)
            put("showMvMode", cp.showMvMode)
            put("fontSizeSp", cp.fontSizeSp.toDouble())
            put("translationFontSizeSp", cp.translationFontSizeSp.toDouble())
            put("fontWeight", cp.fontWeight)
            put("rubySizeRatio", cp.rubySizeRatio.toDouble())
            put("rubySpacingDp", cp.rubySpacingDp.toDouble())
            put("rubyPosition", cp.rubyPosition)
            put("lineSpacingDp", cp.lineSpacingDp.toDouble())
            put("glowIntensity", cp.glowIntensity.toDouble())
            put("showSongPart", cp.showSongPart)
            put("showAgentLabel", cp.showAgentLabel)
            put("showRuby", cp.showRuby)
            put("showTranslation", cp.showTranslation)
            put("showRomanization", cp.showRomanization)
            put("karaokeSweepEnabled", cp.karaokeSweepEnabled)
            put("blurInactiveLines", cp.blurInactiveLines)
            put("keepScreenOnOnLyrics", cp.keepScreenOnOnLyrics)
            put("playButtonSolidColor", cp.playButtonSolidColor)
            put("loadOriginalCover", cp.loadOriginalCover)
            put("activeLinePositionFraction", cp.activeLinePositionFraction.toDouble())
            put("harmonyFollowMainStyle", cp.harmonyFollowMainStyle)
            put("harmonyScale", cp.harmonyScale.toDouble())
            put("harmonyFontSizeSp", cp.harmonyFontSizeSp.toDouble())
            put("harmonyTranslationFontSizeSp", cp.harmonyTranslationFontSizeSp.toDouble())
            put("harmonyFontWeight", cp.harmonyFontWeight)
            put("harmonyRubySizeRatio", cp.harmonyRubySizeRatio.toDouble())
            put("harmonyRubySpacingDp", cp.harmonyRubySpacingDp.toDouble())
            put("miniFollowFullStyle", cp.miniFollowFullStyle)
            put("miniStyle", miniJson)
        }
    }

    private fun checkpointFromJson(obj: JSONObject): PlayerStateCheckpoint {
        val defaultMini = LyricVisualStyle.defaultMini()
        val miniObj = obj.optJSONObject("miniStyle")
        val mini = if (miniObj != null) {
            LyricVisualStyle(
                fontSizeSp = miniObj.optDouble("fontSizeSp", defaultMini.fontSizeSp.toDouble()).toFloat(),
                translationFontSizeSp = miniObj.optDouble("translationFontSizeSp", defaultMini.translationFontSizeSp.toDouble()).toFloat(),
                fontWeight = miniObj.optInt("fontWeight", defaultMini.fontWeight),
                rubySizeRatio = miniObj.optDouble("rubySizeRatio", defaultMini.rubySizeRatio.toDouble()).toFloat(),
                rubySpacingDp = miniObj.optDouble("rubySpacingDp", defaultMini.rubySpacingDp.toDouble()).toFloat(),
                rubyPosition = runCatching {
                    RubyPosition.valueOf(miniObj.optString("rubyPosition", defaultMini.rubyPosition.name))
                }.getOrDefault(defaultMini.rubyPosition),
                lineSpacingDp = miniObj.optDouble("lineSpacingDp", defaultMini.lineSpacingDp.toDouble()).toFloat(),
                glowIntensity = miniObj.optDouble("glowIntensity", defaultMini.glowIntensity.toDouble()).toFloat(),
                showSongPart = miniObj.optBoolean("showSongPart", defaultMini.showSongPart),
                showAgentLabel = miniObj.optBoolean("showAgentLabel", defaultMini.showAgentLabel),
                showRuby = miniObj.optBoolean("showRuby", defaultMini.showRuby),
                showTranslation = miniObj.optBoolean("showTranslation", defaultMini.showTranslation),
                showRomanization = miniObj.optBoolean("showRomanization", defaultMini.showRomanization),
                karaokeSweepEnabled = miniObj.optBoolean("karaokeSweepEnabled", defaultMini.karaokeSweepEnabled),
                blurInactiveLines = miniObj.optBoolean("blurInactiveLines", defaultMini.blurInactiveLines),
                alignment = runCatching {
                    LyricAlignment.valueOf(miniObj.optString("alignment", defaultMini.alignment.name))
                }.getOrDefault(defaultMini.alignment),
                preset = runCatching {
                    LyricPresetId.valueOf(miniObj.optString("preset", defaultMini.preset.name))
                }.getOrDefault(defaultMini.preset),
                lyricOffsetMs = miniObj.optLong("lyricOffsetMs", defaultMini.lyricOffsetMs),
                activeLinePositionFraction = miniObj.optDouble(
                    "activeLinePositionFraction",
                    defaultMini.activeLinePositionFraction.toDouble(),
                ).toFloat(),
                harmonyFollowMainStyle = miniObj.optBoolean("harmonyFollowMainStyle", defaultMini.harmonyFollowMainStyle),
                harmonyScale = miniObj.optDouble("harmonyScale", defaultMini.harmonyScale.toDouble()).toFloat(),
                harmonyFontSizeSp = miniObj.optDouble("harmonyFontSizeSp", defaultMini.harmonyFontSizeSp.toDouble()).toFloat(),
                harmonyTranslationFontSizeSp = miniObj.optDouble("harmonyTranslationFontSizeSp", defaultMini.harmonyTranslationFontSizeSp.toDouble()).toFloat(),
                harmonyFontWeight = miniObj.optInt("harmonyFontWeight", defaultMini.harmonyFontWeight),
                harmonyRubySizeRatio = miniObj.optDouble("harmonyRubySizeRatio", defaultMini.harmonyRubySizeRatio.toDouble()).toFloat(),
                harmonyRubySpacingDp = miniObj.optDouble("harmonyRubySpacingDp", defaultMini.harmonyRubySpacingDp.toDouble()).toFloat(),
            )
        } else {
            defaultMini
        }
        return PlayerStateCheckpoint(
            trackId = obj.optString("trackId", "").takeIf { it.isNotBlank() },
            positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
            destination = obj.optString("destination", "PLAYER").ifBlank { "PLAYER" },
            showingLyrics = obj.optBoolean("showingLyrics", true),
            showMvMode = obj.optBoolean("showMvMode", false),
            fontSizeSp = obj.optDouble("fontSizeSp", 26.0).toFloat(),
            translationFontSizeSp = obj.optDouble("translationFontSizeSp", LyricVisualStyle.DEFAULT_TRANSLATION_FONT_SIZE_SP.toDouble()).toFloat(),
            fontWeight = obj.optInt("fontWeight", 600),
            rubySizeRatio = obj.optDouble("rubySizeRatio", 0.44).toFloat(),
            rubySpacingDp = obj.optDouble("rubySpacingDp", 0.0).toFloat(),
            rubyPosition = obj.optString("rubyPosition", RubyPosition.OVER.name).ifBlank { RubyPosition.OVER.name },
            lineSpacingDp = obj.optDouble("lineSpacingDp", 26.0).toFloat(),
            glowIntensity = obj.optDouble("glowIntensity", 0.72).toFloat(),
            showSongPart = obj.optBoolean("showSongPart", true),
            showAgentLabel = obj.optBoolean("showAgentLabel", true),
            showRuby = obj.optBoolean("showRuby", true),
            showTranslation = obj.optBoolean("showTranslation", true),
            showRomanization = obj.optBoolean("showRomanization", false),
            karaokeSweepEnabled = obj.optBoolean("karaokeSweepEnabled", true),
            blurInactiveLines = obj.optBoolean("blurInactiveLines", true),
            keepScreenOnOnLyrics = obj.optBoolean("keepScreenOnOnLyrics", false),
            playButtonSolidColor = obj.optBoolean("playButtonSolidColor", false),
            loadOriginalCover = obj.optBoolean("loadOriginalCover", false),
            activeLinePositionFraction = obj.optDouble(
                "activeLinePositionFraction",
                LyricVisualStyle.DEFAULT_ACTIVE_LINE_POS.toDouble(),
            ).toFloat(),
            harmonyFollowMainStyle = obj.optBoolean("harmonyFollowMainStyle", true),
            harmonyScale = obj.optDouble("harmonyScale", LyricVisualStyle.DEFAULT_HARMONY_SCALE.toDouble()).toFloat(),
            harmonyFontSizeSp = obj.optDouble("harmonyFontSizeSp", LyricVisualStyle.DEFAULT_HARMONY_FONT_SIZE_SP.toDouble()).toFloat(),
            harmonyTranslationFontSizeSp = obj.optDouble("harmonyTranslationFontSizeSp", LyricVisualStyle.DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP.toDouble()).toFloat(),
            harmonyFontWeight = obj.optInt("harmonyFontWeight", LyricVisualStyle.DEFAULT_HARMONY_FONT_WEIGHT),
            harmonyRubySizeRatio = obj.optDouble("harmonyRubySizeRatio", LyricVisualStyle.DEFAULT_HARMONY_RUBY_RATIO.toDouble()).toFloat(),
            harmonyRubySpacingDp = obj.optDouble("harmonyRubySpacingDp", LyricVisualStyle.DEFAULT_HARMONY_RUBY_SPACING_DP.toDouble()).toFloat(),
            miniFollowFullStyle = obj.optBoolean("miniFollowFullStyle", true),
            miniStyle = mini,
        )
    }

    private fun writeCheckpoint(editor: SharedPreferences.Editor, prefix: String, cp: PlayerStateCheckpoint) {
        val mini = cp.miniStyle
        editor.putBoolean(prefix + KEY_EXISTS, true)
        editor.putString(prefix + KEY_TRACK_ID, cp.trackId)
        editor.putLong(prefix + KEY_POSITION_MS, cp.positionMs.coerceAtLeast(0L))
        editor.putString(prefix + KEY_DESTINATION, cp.destination)
        editor.putBoolean(prefix + KEY_SHOWING_LYRICS, cp.showingLyrics)
        editor.putBoolean(prefix + KEY_SHOW_MV_MODE, cp.showMvMode)
        editor.putFloat(prefix + KEY_FONT_SIZE_SP, cp.fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putFloat(prefix + KEY_TRANSLATION_FONT_SIZE_SP, cp.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_FONT_WEIGHT, cp.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_RUBY_RATIO, cp.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_RUBY_SPACING_DP, cp.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
        editor.putString(prefix + KEY_RUBY_POSITION, cp.rubyPosition)
        editor.putFloat(prefix + KEY_LINE_SPACING_DP, cp.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP))
        editor.putFloat(prefix + KEY_GLOW_INTENSITY, cp.glowIntensity.takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f)
        editor.putBoolean(prefix + KEY_SHOW_SONG_PART, cp.showSongPart)
        editor.putBoolean(prefix + KEY_SHOW_AGENT_LABEL, cp.showAgentLabel)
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
        editor.putBoolean(prefix + KEY_HARMONY_FOLLOW_MAIN, cp.harmonyFollowMainStyle)
        editor.putFloat(prefix + KEY_HARMONY_SCALE, cp.harmonyScale.coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE))
        editor.putFloat(prefix + KEY_HARMONY_FONT_SIZE_SP, cp.harmonyFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putFloat(prefix + KEY_HARMONY_TRANSLATION_FONT_SIZE_SP, cp.harmonyTranslationFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_HARMONY_FONT_WEIGHT, cp.harmonyFontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_HARMONY_RUBY_RATIO, cp.harmonyRubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_HARMONY_RUBY_SPACING_DP, cp.harmonyRubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
        editor.putBoolean(prefix + KEY_MINI_FOLLOW_FULL, cp.miniFollowFullStyle)
        editor.putFloat(prefix + KEY_MINI_FONT_SIZE_SP, mini.fontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putFloat(prefix + KEY_MINI_TRANSLATION_FONT_SIZE_SP, mini.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_MINI_FONT_WEIGHT, mini.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_MINI_RUBY_RATIO, mini.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_MINI_RUBY_SPACING_DP, mini.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
        editor.putString(prefix + KEY_MINI_RUBY_POSITION, mini.rubyPosition.name)
        editor.putFloat(prefix + KEY_MINI_LINE_SPACING_DP, mini.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP))
        editor.putFloat(prefix + KEY_MINI_GLOW_INTENSITY, mini.glowIntensity.takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f)
        editor.putBoolean(prefix + KEY_MINI_SHOW_SONG_PART, mini.showSongPart)
        editor.putBoolean(prefix + KEY_MINI_SHOW_AGENT_LABEL, mini.showAgentLabel)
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
        editor.putBoolean(prefix + KEY_MINI_HARMONY_FOLLOW_MAIN, mini.harmonyFollowMainStyle)
        editor.putFloat(prefix + KEY_MINI_HARMONY_SCALE, mini.harmonyScale.coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE))
        editor.putFloat(prefix + KEY_MINI_HARMONY_FONT_SIZE_SP, mini.harmonyFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putFloat(prefix + KEY_MINI_HARMONY_TRANSLATION_FONT_SIZE_SP, mini.harmonyTranslationFontSizeSp.coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP))
        editor.putInt(prefix + KEY_MINI_HARMONY_FONT_WEIGHT, mini.harmonyFontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT))
        editor.putFloat(prefix + KEY_MINI_HARMONY_RUBY_RATIO, mini.harmonyRubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO))
        editor.putFloat(prefix + KEY_MINI_HARMONY_RUBY_SPACING_DP, mini.harmonyRubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP))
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
            showMvMode = prefs.getBoolean(prefix + KEY_SHOW_MV_MODE, false),
            fontSizeSp = prefs.getFloat(prefix + KEY_FONT_SIZE_SP, 26f).coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            translationFontSizeSp = prefs.getFloat(prefix + KEY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.DEFAULT_TRANSLATION_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = prefs.getInt(prefix + KEY_FONT_WEIGHT, 600).coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = prefs.getFloat(prefix + KEY_RUBY_RATIO, 0.44f).coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = prefs.getFloat(prefix + KEY_RUBY_SPACING_DP, 0f).coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            rubyPosition = prefs.getString(prefix + KEY_RUBY_POSITION, RubyPosition.OVER.name) ?: RubyPosition.OVER.name,
            lineSpacingDp = prefs.getFloat(prefix + KEY_LINE_SPACING_DP, 26f).coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            glowIntensity = prefs.getFloat(prefix + KEY_GLOW_INTENSITY, 0.72f).takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: 0.72f,
            showSongPart = prefs.getBoolean(prefix + KEY_SHOW_SONG_PART, true),
            showAgentLabel = prefs.getBoolean(prefix + KEY_SHOW_AGENT_LABEL, true),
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
            harmonyFollowMainStyle = prefs.getBoolean(prefix + KEY_HARMONY_FOLLOW_MAIN, true),
            harmonyScale = prefs.getFloat(prefix + KEY_HARMONY_SCALE, LyricVisualStyle.DEFAULT_HARMONY_SCALE)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
            harmonyFontSizeSp = prefs.getFloat(prefix + KEY_HARMONY_FONT_SIZE_SP, LyricVisualStyle.DEFAULT_HARMONY_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyTranslationFontSizeSp = prefs.getFloat(prefix + KEY_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyFontWeight = prefs.getInt(prefix + KEY_HARMONY_FONT_WEIGHT, LyricVisualStyle.DEFAULT_HARMONY_FONT_WEIGHT)
                .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            harmonyRubySizeRatio = prefs.getFloat(prefix + KEY_HARMONY_RUBY_RATIO, LyricVisualStyle.DEFAULT_HARMONY_RUBY_RATIO)
                .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            harmonyRubySpacingDp = prefs.getFloat(prefix + KEY_HARMONY_RUBY_SPACING_DP, LyricVisualStyle.DEFAULT_HARMONY_RUBY_SPACING_DP)
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            miniFollowFullStyle = prefs.getBoolean(prefix + KEY_MINI_FOLLOW_FULL, true),
            miniStyle = LyricVisualStyle(
                fontSizeSp = prefs.getFloat(prefix + KEY_MINI_FONT_SIZE_SP, defaultMini.fontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                translationFontSizeSp = prefs.getFloat(prefix + KEY_MINI_TRANSLATION_FONT_SIZE_SP, defaultMini.translationFontSizeSp)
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
                    .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY) ?: defaultMini.glowIntensity,
                showSongPart = prefs.getBoolean(prefix + KEY_MINI_SHOW_SONG_PART, defaultMini.showSongPart),
                showAgentLabel = prefs.getBoolean(prefix + KEY_MINI_SHOW_AGENT_LABEL, defaultMini.showAgentLabel),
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
                harmonyFollowMainStyle = prefs.getBoolean(prefix + KEY_MINI_HARMONY_FOLLOW_MAIN, defaultMini.harmonyFollowMainStyle),
                harmonyScale = prefs.getFloat(prefix + KEY_MINI_HARMONY_SCALE, defaultMini.harmonyScale)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
                harmonyFontSizeSp = prefs.getFloat(prefix + KEY_MINI_HARMONY_FONT_SIZE_SP, defaultMini.harmonyFontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                harmonyTranslationFontSizeSp = prefs.getFloat(prefix + KEY_MINI_HARMONY_TRANSLATION_FONT_SIZE_SP, defaultMini.harmonyTranslationFontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                harmonyFontWeight = prefs.getInt(prefix + KEY_MINI_HARMONY_FONT_WEIGHT, defaultMini.harmonyFontWeight)
                    .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
                harmonyRubySizeRatio = prefs.getFloat(prefix + KEY_MINI_HARMONY_RUBY_RATIO, defaultMini.harmonyRubySizeRatio)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
                harmonyRubySpacingDp = prefs.getFloat(prefix + KEY_MINI_HARMONY_RUBY_SPACING_DP, defaultMini.harmonyRubySpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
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
        private const val KEY_SHOW_MV_MODE = "show_mv_mode"
        private const val KEY_FONT_SIZE_SP = "font_size_sp"
        private const val KEY_TRANSLATION_FONT_SIZE_SP = "translation_font_size_sp"
        private const val KEY_FONT_WEIGHT = "font_weight"
        private const val KEY_RUBY_RATIO = "ruby_ratio"
        private const val KEY_RUBY_SPACING_DP = "ruby_spacing_dp"
        private const val KEY_RUBY_POSITION = "ruby_position"
        private const val KEY_LINE_SPACING_DP = "line_spacing_dp"
        private const val KEY_GLOW_INTENSITY = "glow_intensity"
        private const val KEY_SHOW_SONG_PART = "show_song_part"
        private const val KEY_SHOW_AGENT_LABEL = "show_agent_label"
        private const val KEY_SHOW_RUBY = "show_ruby"
        private const val KEY_SHOW_TRANSLATION = "show_translation"
        private const val KEY_SHOW_ROMANIZATION = "show_romanization"
        private const val KEY_KARAOKE_SWEEP = "karaoke_sweep"
        private const val KEY_BLUR_INACTIVE = "blur_inactive"
        private const val KEY_KEEP_SCREEN_ON_LYRICS = "keep_screen_on_lyrics"
        private const val KEY_PLAY_BUTTON_SOLID_COLOR = "play_button_solid_color"
        private const val KEY_LOAD_ORIGINAL_COVER = "load_original_cover"
        private const val KEY_ACTIVE_LINE_POS = "active_line_pos"
        private const val KEY_HARMONY_FOLLOW_MAIN = "harmony_follow_main"
        private const val KEY_HARMONY_SCALE = "harmony_scale"
        private const val KEY_HARMONY_FONT_SIZE_SP = "harmony_font_size_sp"
        private const val KEY_HARMONY_TRANSLATION_FONT_SIZE_SP = "harmony_translation_font_size_sp"
        private const val KEY_HARMONY_FONT_WEIGHT = "harmony_font_weight"
        private const val KEY_HARMONY_RUBY_RATIO = "harmony_ruby_ratio"
        private const val KEY_HARMONY_RUBY_SPACING_DP = "harmony_ruby_spacing_dp"

        private const val KEY_MINI_FOLLOW_FULL = "mini_follow_full"
        private const val KEY_MINI_FONT_SIZE_SP = "mini_font_size_sp"
        private const val KEY_MINI_TRANSLATION_FONT_SIZE_SP = "mini_translation_font_size_sp"
        private const val KEY_MINI_FONT_WEIGHT = "mini_font_weight"
        private const val KEY_MINI_RUBY_RATIO = "mini_ruby_ratio"
        private const val KEY_MINI_RUBY_SPACING_DP = "mini_ruby_spacing_dp"
        private const val KEY_MINI_RUBY_POSITION = "mini_ruby_position"
        private const val KEY_MINI_LINE_SPACING_DP = "mini_line_spacing_dp"
        private const val KEY_MINI_GLOW_INTENSITY = "mini_glow_intensity"
        private const val KEY_MINI_SHOW_SONG_PART = "mini_show_song_part"
        private const val KEY_MINI_SHOW_AGENT_LABEL = "mini_show_agent_label"
        private const val KEY_MINI_SHOW_RUBY = "mini_show_ruby"
        private const val KEY_MINI_SHOW_TRANSLATION = "mini_show_translation"
        private const val KEY_MINI_SHOW_ROMANIZATION = "mini_show_romanization"
        private const val KEY_MINI_KARAOKE_SWEEP = "mini_karaoke_sweep"
        private const val KEY_MINI_BLUR_INACTIVE = "mini_blur_inactive"
        private const val KEY_MINI_ALIGNMENT = "mini_alignment"
        private const val KEY_MINI_PRESET = "mini_preset"
        private const val KEY_MINI_LYRIC_OFFSET_MS = "mini_lyric_offset_ms"
        private const val KEY_MINI_ACTIVE_LINE_POS = "mini_active_line_pos"
        private const val KEY_MINI_HARMONY_FOLLOW_MAIN = "mini_harmony_follow_main"
        private const val KEY_MINI_HARMONY_SCALE = "mini_harmony_scale"
        private const val KEY_MINI_HARMONY_FONT_SIZE_SP = "mini_harmony_font_size_sp"
        private const val KEY_MINI_HARMONY_TRANSLATION_FONT_SIZE_SP = "mini_harmony_translation_font_size_sp"
        private const val KEY_MINI_HARMONY_FONT_WEIGHT = "mini_harmony_font_weight"
        private const val KEY_MINI_HARMONY_RUBY_RATIO = "mini_harmony_ruby_ratio"
        private const val KEY_MINI_HARMONY_RUBY_SPACING_DP = "mini_harmony_ruby_spacing_dp"

        private const val KEY_CRASHED = "crashed"
        private const val KEY_STARTUP_IN_PROGRESS = "startup_in_progress"
        private const val KEY_CRASH_RECOVERY_ENABLED = "crash_recovery_enabled"
        private const val KEY_STARTUP_SCREEN_MODE = "startup_screen_mode"
        private const val KEY_SCREEN_ORIENTATION_MODE = "screen_orientation_mode"
        private const val KEY_MV_ORIENTATION_MODE = "mv_orientation_mode"
        private const val KEY_UNCLEAN_LAUNCH_COUNT = "unclean_launch_count"
        private const val KEY_CONSECUTIVE_ROLLBACKS = "consecutive_rollbacks"
        private const val KEY_LAST_CRASH_TIME_MS = "last_crash_time_ms"
        private const val KEY_LAST_CRASH_REASON = "last_crash_reason"

        internal fun resolveRecoveryMode(
            startupFailed: Boolean,
            recoveryEnabled: Boolean,
            consecutiveRollbacks: Int,
            hasLastGood: Boolean,
        ): RecoveryMode {
            if (!recoveryEnabled || !startupFailed) return RecoveryMode.NORMAL_RESUME
            if (consecutiveRollbacks >= 1 || !hasLastGood) return RecoveryMode.SAFE_RESET
            return RecoveryMode.ROLLBACK_TO_LAST_GOOD
        }
    }
}
