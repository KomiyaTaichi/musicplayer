package com.example.model

import androidx.compose.runtime.Immutable

enum class RubyPosition {
    OVER,
    UNDER,
}

/**
 * A single ruby annotation pair (e.g. kanji/hanzi base text + furigana/zhuyin/pinyin reading).
 */
@Immutable
data class RubyAnnotation(
    val base: String,
    val ruby: String,
    val position: RubyPosition = RubyPosition.OVER,
)

/**
 * A timed lyric segment inside a line. It may represent:
 * - A plain text chunk or word/syllable with optional word-by-word timing.
 * - A ruby-annotated chunk where [ruby] sits aligned directly above/below [text].
 */
@Immutable
data class LyricSegment(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val ruby: String? = null,
    val rubyPosition: RubyPosition = RubyPosition.OVER,
    val isWhitespace: Boolean = false,
) {
    val hasRuby: Boolean get() = !ruby.isNullOrBlank()
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)
}

/**
 * Represents one timed line in a TTML document, including word/ruby segments,
 * optional translation, romanization, background vocal line, and vocalist agent info.
 */
@Immutable
data class LyricLine(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val segments: List<LyricSegment>,
    val translation: String? = null,
    val romanization: String? = null,
    val romanizationSegments: List<LyricSegment> = emptyList(),
    val songPart: String? = null,
    val agentId: String? = null,
    val agentLabel: String? = null,
    val isRightAligned: Boolean = false,
    val isCentered: Boolean = false,
    val isBackground: Boolean = false,
    val backgroundSegments: List<LyricSegment> = emptyList(),
    val backgroundTranslation: String? = null,
    val isWordTimed: Boolean = false,
    val isCredit: Boolean = false,
) {
    val plainText: String
        get() = segments.joinToString(separator = "") { it.text }

    val backgroundPlainText: String
        get() = backgroundSegments.joinToString(separator = "") { it.text }

    val rubyAnnotatedText: String
        get() = segments.joinToString(separator = "") { seg ->
            if (seg.hasRuby) "${seg.text}(${seg.ruby})" else seg.text
        }

    val rubyCount: Int
        get() = segments.count { it.hasRuby } + backgroundSegments.count { it.hasRuby }

    val hasWordTiming: Boolean
        get() = isWordTimed || (segments.size > 1 && segments.any { it.startMs != startMs || it.endMs != endMs })

    val hasTimedRomanization: Boolean
        get() = romanizationSegments.any { !it.isWhitespace && (it.startMs != startMs || it.endMs != endMs) }

    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)

    /** End time extending to cover any trailing harmony (`x-bg`) segment. */
    val effectiveEndMs: Long
        get() {
            val bgMax = backgroundSegments.maxOfOrNull { it.endMs } ?: 0L
            return maxOf(endMs, bgMax)
        }

    /** Returns [translation] unless it is blank or identical to [plainText]. */
    val distinctTranslation: String?
        get() {
            val trimmedTranslation = translation?.trim().takeIf { !it.isNullOrEmpty() } ?: return null
            return if (trimmedTranslation == plainText.trim()) null else translation
        }

    /** Returns [backgroundTranslation] unless it is blank or identical to [backgroundPlainText]. */
    val distinctBackgroundTranslation: String?
        get() {
            val trimmedTranslation = backgroundTranslation?.trim().takeIf { !it.isNullOrEmpty() } ?: return null
            return if (trimmedTranslation == backgroundPlainText.trim()) null else trimmedTranslation
        }
}

@Immutable
data class TtmlMetadata(
    val title: String? = null,
    val artist: String? = null,
    val language: String? = null,
    val copyright: String? = null,
    val durationMs: Long? = null,
    val agents: Map<String, String> = emptyMap(),
    val primaryAgentId: String? = null,
)

@Immutable
data class TtmlDocument(
    val metadata: TtmlMetadata,
    val lines: List<LyricLine>,
    val rawXml: String = "",
) {
    val totalRubyAnnotations: Int
        get() = lines.sumOf { it.rubyCount }

    val hasWordTiming: Boolean
        get() = lines.any { it.hasWordTiming }

    val hasTranslations: Boolean
        get() = lines.any { !it.translation.isNullOrBlank() }

    val hasRomanization: Boolean
        get() = lines.any { !it.romanization.isNullOrBlank() }

    /**
     * True when the document contains at least two distinct solo vocalist agent IDs
     * (excluding centered chorus/group/multi-agent lines).
     */
    val hasMultipleSoloArtists: Boolean
        get() {
            var firstAgent: String? = null
            for (line in lines) {
                if (line.isCentered || line.isCredit) continue
                val agent = line.agentId?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                if (firstAgent == null) {
                    firstAgent = agent
                } else if (agent != firstAgent) {
                    return true
                }
            }
            return false
        }

    /**
     * Finds the active line index for a given playback position in milliseconds.
     * Returns -1 before the first line starts.
     */
    fun findActiveLineIndex(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lastStarted = -1
        for (i in lines.indices) {
            val line = lines[i]
            if (positionMs in line.startMs until line.effectiveEndMs) {
                return i
            }
            if (line.startMs <= positionMs) {
                lastStarted = i
            } else {
                break
            }
        }
        return lastStarted
    }

    /**
     * Finds ALL active line indices overlapping [positionMs] so simultaneous/duet/overlapping
     * lyrics are all highlighted at once. Falls back to an empty list when between lines.
     */
    fun findActiveLineIndices(positionMs: Long): List<Int> {
        if (lines.isEmpty()) return emptyList()
        val active = mutableListOf<Int>()
        for (i in lines.indices) {
            val line = lines[i]
            if (positionMs in line.startMs until line.effectiveEndMs) {
                active.add(i)
            }
        }
        return active
    }

    /**
     * Detects a blank lyric interval of at least [minGapMs] (default 5 seconds)
     * either before the first line (intro) or between consecutive lines (interlude).
     */
    fun findActiveGap(positionMs: Long, minGapMs: Long = DEFAULT_COUNTDOWN_GAP_MS): LyricGap? {
        if (lines.isEmpty() || positionMs < 0L) return null

        val first = lines.first()
        if (first.startMs >= minGapMs && positionMs < first.startMs) {
            return LyricGap(
                startMs = 0L,
                endMs = first.startMs,
                nextLineIndex = 0,
            )
        }

        var prevMaxEnd = first.effectiveEndMs
        for (i in 0 until lines.lastIndex) {
            prevMaxEnd = maxOf(prevMaxEnd, lines[i].effectiveEndMs)
            val nextStart = lines[i + 1].startMs
            val gapDuration = nextStart - prevMaxEnd
            if (gapDuration >= minGapMs && positionMs in prevMaxEnd until nextStart) {
                return LyricGap(
                    startMs = prevMaxEnd,
                    endMs = nextStart,
                    nextLineIndex = i + 1,
                )
            }
        }
        return null
    }

    companion object {
        const val DEFAULT_COUNTDOWN_GAP_MS = 5_000L
    }
}

@Immutable
data class LyricGap(
    val startMs: Long,
    val endMs: Long,
    val nextLineIndex: Int,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)

    fun remainingMs(positionMs: Long): Long = (endMs - positionMs).coerceAtLeast(0L)

    fun remainingSeconds(positionMs: Long): Int =
        kotlin.math.ceil(remainingMs(positionMs) / 1000.0).toInt().coerceAtLeast(1)

    fun progress(positionMs: Long): Float =
        if (durationMs <= 0L) 1f else ((positionMs - startMs).toFloat() / durationMs).coerceIn(0f, 1f)
}

sealed interface TtmlParseResult {
    data class Success(val document: TtmlDocument) : TtmlParseResult
    data class Error(val message: String, val cause: Throwable? = null) : TtmlParseResult
}

enum class LyricAlignment {
    START,
    CENTER,
}

enum class LyricPresetId {
    COVER_DYNAMIC,
    AURORA_CYAN,
    MIDNIGHT_MAGENTA,
    WARM_VINYL,
    PURE_FROST,
}

enum class LibrarySortField {
    NAME,
    CREATED_TIME,
    MODIFIED_TIME,
    IMPORTED_TIME,
    FILE_SIZE,
}

enum class SortDirection {
    ASC,
    DESC,
}

@Immutable
data class LibrarySortOption(
    val field: LibrarySortField = LibrarySortField.IMPORTED_TIME,
    val direction: SortDirection = SortDirection.DESC,
)

enum class ArtistSortField {
    NAME,
    TRACK_COUNT,
    ALBUM_COUNT,
    TOTAL_DURATION,
    LATEST_IMPORTED,
}

@Immutable
data class ArtistSortOption(
    val field: ArtistSortField = ArtistSortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
)

enum class AlbumSortField {
    NAME,
    ARTIST,
    TRACK_COUNT,
    TOTAL_DURATION,
    LATEST_IMPORTED,
}

@Immutable
data class AlbumSortOption(
    val field: AlbumSortField = AlbumSortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
)

enum class PlaybackMode {
    SINGLE_LOOP,
    SEQUENTIAL,
    LIST_LOOP,
    SMART_SHUFFLE,
    TRUE_RANDOM,
}

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

enum class MonetColorSource {
    WALLPAPER,
    COVER,
}

enum class ScreenOrientationMode {
    SYSTEM,
    FULL_SENSOR,
    LANDSCAPE,
    PORTRAIT,
}

enum class AudioDecoderMode {
    HARDWARE,
    SOFTWARE,
}

enum class StartupScreenMode {
    LAST_EXIT,
    FULLSCREEN_MV,
    COVER,
    LYRICS,
    LIBRARY,
}

@Immutable
data class ResolvedHarmonyTypography(
    val fontSizeSp: Float,
    val rubyFontSizeSp: Float,
    val translationFontSizeSp: Float,
    val rubySpacingDp: Float,
    val fontWeight: Int,
)

@Immutable
data class LyricVisualStyle(
    val fontSizeSp: Float = 26f,
    val translationFontSizeSp: Float = DEFAULT_TRANSLATION_FONT_SIZE_SP,
    val fontWeight: Int = 600,
    val rubySizeRatio: Float = 0.44f,
    val rubySpacingDp: Float = 0f,
    val rubyPosition: RubyPosition = RubyPosition.OVER,
    val lineSpacingDp: Float = 26f,
    val showRuby: Boolean = true,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = false,
    val showSongPart: Boolean = true,
    val showAgentLabel: Boolean = true,
    val karaokeSweepEnabled: Boolean = true,
    val enhancedSweepContrast: Boolean = false,
    val sweepBlurDp: Float = DEFAULT_SWEEP_BLUR_DP,
    val sweepFeatherDp: Float = DEFAULT_SWEEP_FEATHER_DP,
    val blurInactiveLines: Boolean = true,
    val glowIntensity: Float = 0.72f,
    val alignment: LyricAlignment = LyricAlignment.START,
    val preset: LyricPresetId = LyricPresetId.COVER_DYNAMIC,
    val lyricOffsetMs: Long = 0L,
    val activeLinePositionFraction: Float = DEFAULT_ACTIVE_LINE_POS,
    val harmonyFollowMainStyle: Boolean = true,
    val harmonyScale: Float = DEFAULT_HARMONY_SCALE,
    val harmonyFontSizeSp: Float = DEFAULT_HARMONY_FONT_SIZE_SP,
    val harmonyTranslationFontSizeSp: Float = DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP,
    val harmonyFontWeight: Int = DEFAULT_HARMONY_FONT_WEIGHT,
    val harmonyRubySizeRatio: Float = DEFAULT_HARMONY_RUBY_RATIO,
    val harmonyRubySpacingDp: Float = DEFAULT_HARMONY_RUBY_SPACING_DP,
) {
    companion object {
        const val MIN_FONT_SIZE_SP = 18f
        const val MIN_MINI_FONT_SIZE_SP = 12f
        const val MAX_FONT_SIZE_SP = 75f
        const val DEFAULT_TRANSLATION_FONT_SIZE_SP = 18f
        const val DEFAULT_MINI_TRANSLATION_FONT_SIZE_SP = 12f
        const val MIN_FONT_WEIGHT = 100
        const val MAX_FONT_WEIGHT = 900
        const val MIN_RUBY_RATIO = 0.25f
        const val MAX_RUBY_RATIO = 1.0f
        const val MIN_RUBY_SPACING_DP = -20f
        const val MAX_RUBY_SPACING_DP = 20f
        const val RUBY_SPACING_REFERENCE_FONT_SIZE_SP = 26f
        const val MIN_LINE_SPACING_DP = 0f

        const val MIN_HARMONY_SCALE = 0.35f
        const val MAX_HARMONY_SCALE = 1.00f
        const val DEFAULT_HARMONY_SCALE = 0.62f
        const val DEFAULT_MV_HARMONY_SCALE = 0.52f
        const val MIN_HARMONY_FONT_SIZE_SP = 10f
        const val DEFAULT_HARMONY_FONT_SIZE_SP = 16f
        const val DEFAULT_MINI_HARMONY_FONT_SIZE_SP = 12f
        const val MIN_HARMONY_TRANSLATION_FONT_SIZE_SP = 10f
        const val DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP = 14f
        const val DEFAULT_MINI_HARMONY_TRANSLATION_FONT_SIZE_SP = 10f
        const val DEFAULT_HARMONY_FONT_WEIGHT = 500
        const val DEFAULT_HARMONY_RUBY_RATIO = 0.44f
        const val DEFAULT_HARMONY_RUBY_SPACING_DP = 0f

        /**
         * Scales the stored ruby-to-base spacing value proportionally with the rendered lyric font size
         * relative to [RUBY_SPACING_REFERENCE_FONT_SIZE_SP] (26 sp), while keeping the user-visible
         * setting value unchanged.
         */
        fun computeScaledRubySpacingDp(
            rubySpacingDp: Float,
            effectiveFontSizeSp: Float,
        ): Float {
            val clamped = rubySpacingDp.coerceIn(MIN_RUBY_SPACING_DP, MAX_RUBY_SPACING_DP)
            val fontScale = (effectiveFontSizeSp / RUBY_SPACING_REFERENCE_FONT_SIZE_SP)
                .coerceAtLeast(0.1f)
            return clamped * fontScale
        }

        /**
         * Computes rendered harmony (x-bg) typography for either proportional follow-main mode
         * ([followMainScale] in 0.35..1.00) or independent manual mode.
         */
        fun resolveHarmonyTypography(
            followMainStyle: Boolean,
            followMainScale: Float,
            mainFontSizeSp: Float,
            mainRubySizeRatio: Float,
            mainTranslationFontSizeSp: Float,
            mainRubySpacingDp: Float,
            mainFontWeight: Int,
            customFontSizeSp: Float,
            customRubySizeRatio: Float,
            customTranslationFontSizeSp: Float,
            customRubySpacingDp: Float,
            customFontWeight: Int,
            maxFontSizeSp: Float = MAX_FONT_SIZE_SP,
            minCustomFontSizeSp: Float = MIN_HARMONY_FONT_SIZE_SP,
            minTranslationFontSizeSp: Float = MIN_HARMONY_TRANSLATION_FONT_SIZE_SP,
        ): ResolvedHarmonyTypography {
            val safeMax = maxFontSizeSp.coerceAtLeast(10f)
            return if (followMainStyle) {
                val scale = followMainScale.coerceIn(MIN_HARMONY_SCALE, MAX_HARMONY_SCALE)
                val safeMainFont = mainFontSizeSp.coerceAtLeast(1f)
                val safeMainRubyRatio = mainRubySizeRatio.coerceIn(MIN_RUBY_RATIO, MAX_RUBY_RATIO)
                val safeMainTrans = mainTranslationFontSizeSp.coerceAtLeast(1f)
                val baseSp = (safeMainFont * scale).coerceIn(8f, safeMax)
                val rubySp = (baseSp * safeMainRubyRatio).coerceIn(6f, baseSp.coerceAtLeast(6f))
                val transSp = (safeMainTrans * scale).coerceIn(8f, safeMax)
                val scaledRubySpacing = computeScaledRubySpacingDp(
                    rubySpacingDp = mainRubySpacingDp,
                    effectiveFontSizeSp = baseSp,
                )
                ResolvedHarmonyTypography(
                    fontSizeSp = baseSp,
                    rubyFontSizeSp = rubySp,
                    translationFontSizeSp = transSp,
                    rubySpacingDp = scaledRubySpacing,
                    fontWeight = mainFontWeight.coerceIn(MIN_FONT_WEIGHT, MAX_FONT_WEIGHT),
                )
            } else {
                val baseSp = customFontSizeSp.coerceIn(minCustomFontSizeSp, safeMax)
                val rubyRatio = customRubySizeRatio.coerceIn(MIN_RUBY_RATIO, MAX_RUBY_RATIO)
                val rubySp = (baseSp * rubyRatio).coerceIn(6f, baseSp.coerceAtLeast(6f))
                val transSp = customTranslationFontSizeSp.coerceIn(minTranslationFontSizeSp, safeMax)
                val scaledRubySpacing = computeScaledRubySpacingDp(
                    rubySpacingDp = customRubySpacingDp,
                    effectiveFontSizeSp = baseSp,
                )
                ResolvedHarmonyTypography(
                    fontSizeSp = baseSp,
                    rubyFontSizeSp = rubySp,
                    translationFontSizeSp = transSp,
                    rubySpacingDp = scaledRubySpacing,
                    fontWeight = customFontWeight.coerceIn(MIN_FONT_WEIGHT, MAX_FONT_WEIGHT),
                )
            }
        }

        const val MAX_LINE_SPACING_DP = 75f
        const val MIN_GLOW_INTENSITY = 0f
        const val MAX_GLOW_INTENSITY = 2.0f
        const val MIN_SWEEP_BLUR_DP = 0f
        const val MAX_SWEEP_BLUR_DP = 12f
        const val DEFAULT_SWEEP_BLUR_DP = 0f
        const val MIN_SWEEP_FEATHER_DP = 0f
        const val MAX_SWEEP_FEATHER_DP = 24f
        const val DEFAULT_SWEEP_FEATHER_DP = 0f
        const val MIN_ACTIVE_LINE_POS = 0.05f
        const val MAX_ACTIVE_LINE_POS = 0.75f
        const val DEFAULT_ACTIVE_LINE_POS = 0.34f
        const val DEFAULT_MINI_ACTIVE_LINE_POS = 0.26f
        const val MIN_OFFSET_MS = -5000L
        const val MAX_OFFSET_MS = 5000L

        fun defaultMini(): LyricVisualStyle = LyricVisualStyle(
            fontSizeSp = 19f,
            translationFontSizeSp = DEFAULT_MINI_TRANSLATION_FONT_SIZE_SP,
            lineSpacingDp = 12f,
            showSongPart = false,
            blurInactiveLines = false,
            activeLinePositionFraction = DEFAULT_MINI_ACTIVE_LINE_POS,
            harmonyFontSizeSp = DEFAULT_MINI_HARMONY_FONT_SIZE_SP,
            harmonyTranslationFontSizeSp = DEFAULT_MINI_HARMONY_TRANSLATION_FONT_SIZE_SP,
        )
    }
}

@Immutable
data class LyricStyleConfig(
    val fontSizeSp: Float = 26f,
    val translationFontSizeSp: Float = LyricVisualStyle.DEFAULT_TRANSLATION_FONT_SIZE_SP,
    val fontWeight: Int = 600,
    val rubySizeRatio: Float = 0.44f,
    val rubySpacingDp: Float = 0f,
    val rubyPosition: RubyPosition = RubyPosition.OVER,
    val lineSpacingDp: Float = 26f,
    val showRuby: Boolean = true,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = false,
    val showSongPart: Boolean = true,
    val showAgentLabel: Boolean = true,
    val karaokeSweepEnabled: Boolean = true,
    val enhancedSweepContrast: Boolean = false,
    val sweepBlurDp: Float = LyricVisualStyle.DEFAULT_SWEEP_BLUR_DP,
    val sweepFeatherDp: Float = LyricVisualStyle.DEFAULT_SWEEP_FEATHER_DP,
    val blurInactiveLines: Boolean = true,
    val keepScreenOnOnLyrics: Boolean = false,
    val playButtonSolidColor: Boolean = false,
    val loadOriginalCover: Boolean = false,
    val glowIntensity: Float = 0.72f,
    val alignment: LyricAlignment = LyricAlignment.START,
    val preset: LyricPresetId = LyricPresetId.COVER_DYNAMIC,
    val lyriconEnabled: Boolean = true,
    val lyriconPushRuby: Boolean = false,
    val lyriconPushTranslation: Boolean = true,
    val lyriconWordByWord: Boolean = true,
    val lyricOffsetMs: Long = 0L,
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
    val showExternalLyrico: Boolean = true,
    val showExternalMusicTag: Boolean = true,
    val showExternalSaltAnalyzer: Boolean = true,
    val showExternalHearusySpectrum: Boolean = true,
) {
    fun extractFullVisualStyle(): LyricVisualStyle = LyricVisualStyle(
        fontSizeSp = fontSizeSp,
        translationFontSizeSp = translationFontSizeSp,
        fontWeight = fontWeight,
        rubySizeRatio = rubySizeRatio,
        rubySpacingDp = rubySpacingDp,
        rubyPosition = rubyPosition,
        lineSpacingDp = lineSpacingDp,
        showRuby = showRuby,
        showTranslation = showTranslation,
        showRomanization = showRomanization,
        showSongPart = showSongPart,
        showAgentLabel = showAgentLabel,
        karaokeSweepEnabled = karaokeSweepEnabled,
        enhancedSweepContrast = enhancedSweepContrast,
        sweepBlurDp = sweepBlurDp,
        sweepFeatherDp = sweepFeatherDp,
        blurInactiveLines = blurInactiveLines,
        glowIntensity = glowIntensity,
        alignment = alignment,
        preset = preset,
        lyricOffsetMs = lyricOffsetMs,
        activeLinePositionFraction = activeLinePositionFraction,
        harmonyFollowMainStyle = harmonyFollowMainStyle,
        harmonyScale = harmonyScale,
        harmonyFontSizeSp = harmonyFontSizeSp,
        harmonyTranslationFontSizeSp = harmonyTranslationFontSizeSp,
        harmonyFontWeight = harmonyFontWeight,
        harmonyRubySizeRatio = harmonyRubySizeRatio,
        harmonyRubySpacingDp = harmonyRubySpacingDp,
    )

    fun withFullVisualStyle(style: LyricVisualStyle): LyricStyleConfig = copy(
        fontSizeSp = style.fontSizeSp,
        translationFontSizeSp = style.translationFontSizeSp,
        fontWeight = style.fontWeight,
        rubySizeRatio = style.rubySizeRatio,
        rubySpacingDp = style.rubySpacingDp,
        rubyPosition = style.rubyPosition,
        lineSpacingDp = style.lineSpacingDp,
        showRuby = style.showRuby,
        showTranslation = style.showTranslation,
        showRomanization = style.showRomanization,
        showSongPart = style.showSongPart,
        showAgentLabel = style.showAgentLabel,
        karaokeSweepEnabled = style.karaokeSweepEnabled,
        enhancedSweepContrast = style.enhancedSweepContrast,
        sweepBlurDp = style.sweepBlurDp,
        sweepFeatherDp = style.sweepFeatherDp,
        blurInactiveLines = style.blurInactiveLines,
        glowIntensity = style.glowIntensity,
        alignment = style.alignment,
        preset = style.preset,
        lyricOffsetMs = style.lyricOffsetMs,
        activeLinePositionFraction = style.activeLinePositionFraction,
        harmonyFollowMainStyle = style.harmonyFollowMainStyle,
        harmonyScale = style.harmonyScale,
        harmonyFontSizeSp = style.harmonyFontSizeSp,
        harmonyTranslationFontSizeSp = style.harmonyTranslationFontSizeSp,
        harmonyFontWeight = style.harmonyFontWeight,
        harmonyRubySizeRatio = style.harmonyRubySizeRatio,
        harmonyRubySpacingDp = style.harmonyRubySpacingDp,
    )

    fun effectiveMiniStyleConfig(): LyricStyleConfig = if (miniFollowFullStyle) {
        this
    } else {
        withFullVisualStyle(miniStyle)
    }
}

@Immutable
data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumArtist: String = "",
    val audioUri: String? = null,
    val coverUri: String? = null,
    val coverDrawableKey: String? = null,
    val ttmlXml: String? = null,
    val isDemo: Boolean = false,
    val accentHex: Long = 0xFF5CE1E6,
    val secondaryAccentHex: Long = 0xFF9F7AEA,
    val createdAtMs: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val importedAtMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val filePath: String = "",
    val audioFormat: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val replayGainDb: Float? = null,
    val replayGainPeak: Float? = null,
    val lyricsSource: String = "",
    val preferredDecoder: String? = null,
    val decoderFingerprint: String? = null,
    val instrumentalUri: String? = null,
    val instrumentalTitle: String? = null,
    val instrumentalOffsetMs: Long = 0L,
) {
    fun computeDecoderFingerprint(): String {
        val raw = listOf(
            filePath,
            fileSizeBytes.toString(),
            modifiedAtMs.toString(),
            audioFormat,
            bitrateKbps.toString(),
            sampleRateHz.toString(),
            bitDepth.toString(),
            title,
            artist,
            album,
        ).joinToString("|")
        return raw.hashCode().toUInt().toString(16) + "_" + raw.length
    }

    companion object {
        const val LYRICS_SOURCE_EMBEDDED = "EMBEDDED"
        const val LYRICS_SOURCE_EXTERNAL = "EXTERNAL"
    }
}

enum class LyriconConnectionState {
    CONNECTED,
    WAITING_FOR_HOST,
    NOT_INSTALLED,
    DISABLED,
}

@Immutable
data class LyriconStatus(
    val connectionState: LyriconConnectionState = LyriconConnectionState.WAITING_FOR_HOST,
    val lastPushedText: String = "",
    val lastPushedTranslation: String = "",
    val lastPushTimestampMs: Long = 0L,
    val pushCount: Int = 0,
    val isLyriconPackageDetected: Boolean = false,
    val isPushPaused: Boolean = false,
    val statusDetail: String = "",
)

/**
 * Global lyric alignment rule based on singing artist:
 * - Chorus / group / multi-agent lines (`isCentered`) are ALWAYS centered.
 * - When solo lines have artist annotations ([LyricLine.agentLabel] is non-blank), the first/primary
 *   solo artist ([primaryAgentId] when present among solo lines, otherwise the first solo artist
 *   appearing in [lines]) is locked to left-aligned (`isRightAligned = false`).
 * - Without artist annotations (e.g. raw `v1`/`v2` alignment-only markers), solo lines simply
 *   alternate left/right starting from left on the first solo line.
 * - Other solo lines alternate left/right (`Start <-> End`) every time the active solo artist changes;
 *   consecutive lines by the same artist stay on the same side.
 */
fun applyArtistAlternatingAlignment(
    lines: List<LyricLine>,
    primaryAgentId: String? = null,
): List<LyricLine> {
    if (lines.isEmpty()) return lines
    val hasAnnotatedArtist = lines.any { !it.isCentered && !it.isCredit && !it.agentLabel.isNullOrBlank() }
    val lockedLeftAgentKey = if (!hasAnnotatedArtist) {
        null
    } else {
        val trimmedPrimary = primaryAgentId?.trim()?.takeIf { it.isNotEmpty() }
        if (
            trimmedPrimary != null &&
            lines.any { !it.isCentered && !it.isCredit && it.agentId?.trim() == trimmedPrimary }
        ) {
            trimmedPrimary
        } else {
            lines.firstOrNull { !it.isCentered && !it.isCredit && !it.agentId.isNullOrBlank() }?.agentId?.trim()
        }
    }
    var lastSoloAgentKey: String? = null
    var lastSoloRightAligned = false
    return lines.map { line ->
        if (line.isCentered) {
            if (line.isRightAligned) line.copy(isRightAligned = false) else line
        } else if (line.isCredit) {
            // Preserve the parser's right-aligned flag (e.g. TTML ttm:agent="v2") while skipping credits from duet alternation.
            line
        } else {
            val agentKey = line.agentId?.trim()?.takeIf { it.isNotEmpty() }
            if (agentKey == null) {
                if (line.isRightAligned) line.copy(isRightAligned = false) else line
            } else {
                val nextRightAligned = when {
                    lockedLeftAgentKey != null && agentKey == lockedLeftAgentKey -> false
                    lastSoloAgentKey == null -> lockedLeftAgentKey != null
                    agentKey != lastSoloAgentKey -> !lastSoloRightAligned
                    else -> lastSoloRightAligned
                }
                lastSoloAgentKey = agentKey
                lastSoloRightAligned = nextRightAligned
                if (line.isRightAligned != nextRightAligned) {
                    line.copy(isRightAligned = nextRightAligned)
                } else {
                    line
                }
            }
        }
    }
}

/**
 * Threshold below which single-span metadata/credit lines are considered rapid bursts
 * and should render calmly without word-by-word kinetic sweeps or chromatic strobing.
 */
const val RAPID_LYRIC_LINE_MS: Long = 600L

/**
 * Returns true when [line] is a credit/metadata line shorter than [rapidThresholdMs].
 */
fun isRapidCreditLine(
    line: LyricLine,
    rapidThresholdMs: Long = RAPID_LYRIC_LINE_MS,
): Boolean = line.isCredit && line.durationMs < rapidThresholdMs

/**
 * Returns true only when document-level word timing should be forced onto [line].
 * Credit lines and ultra-short lines stay line-timed so rapid metadata bursts do not strobe.
 */
fun shouldForceWordTimingForLine(
    line: LyricLine,
    docHasWordTiming: Boolean,
    rapidThresholdMs: Long = RAPID_LYRIC_LINE_MS,
): Boolean = docHasWordTiming && !line.isCredit && line.durationMs >= rapidThresholdMs

/**
 * Returns true only when [lines]`[index]` carries a non-blank [LyricLine.agentLabel] and it differs
 * from the immediately preceding line's vocalist label (first annotated line or after a vocalist switch).
 */
fun shouldShowAgentLabelAt(lines: List<LyricLine>, index: Int): Boolean {
    if (index !in lines.indices) return false
    val current = lines[index].agentLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val previous = lines.getOrNull(index - 1)?.agentLabel?.trim()?.takeIf { it.isNotEmpty() }
    return current != previous
}

/**
 * Strips one pair of matching outer parentheses (`(...)` or `（...）`) wrapping [text].
 */
fun stripOuterParentheses(text: String): String {
    val trimmed = text.trim()
    if (trimmed.length < 2) return trimmed
    val openChar = trimmed.first()
    val closeChar = when (openChar) {
        '(' -> ')'
        '（' -> '）'
        else -> return trimmed
    }
    if (trimmed.last() != closeChar) return trimmed
    var depth = 0
    for (i in trimmed.indices) {
        val ch = trimmed[i]
        if (ch == openChar) {
            depth++
        } else if (ch == closeChar) {
            depth--
            if (depth == 0 && i < trimmed.lastIndex) {
                return trimmed
            }
        }
    }
    return if (depth == 0) trimmed.substring(1, trimmed.lastIndex).trim() else trimmed
}

/**
 * Strips one pair of matching outer parentheses (`(...)` or `（...）`) wrapping a harmony segment list
 * while preserving per-segment timing metadata.
 */
fun stripOuterParenthesesFromSegments(segments: List<LyricSegment>): List<LyricSegment> {
    if (segments.isEmpty()) return segments
    val firstIdx = segments.indexOfFirst { !it.isWhitespace && it.text.isNotBlank() }
    val lastIdx = segments.indexOfLast { !it.isWhitespace && it.text.isNotBlank() }
    if (firstIdx < 0 || lastIdx < firstIdx) return segments

    val firstText = segments[firstIdx].text
    val firstCharIdx = firstText.indexOfFirst { !it.isWhitespace() }
    if (firstCharIdx < 0) return segments
    val openChar = firstText[firstCharIdx]
    val expectedClose = when (openChar) {
        '(' -> ')'
        '（' -> '）'
        else -> return segments
    }

    val lastText = segments[lastIdx].text
    val lastCharIdx = lastText.indexOfLast { !it.isWhitespace() }
    if (lastCharIdx < 0) return segments
    if (firstIdx == lastIdx && lastCharIdx <= firstCharIdx) return segments
    if (lastText[lastCharIdx] != expectedClose) return segments

    val combined = segments.subList(firstIdx, lastIdx + 1).joinToString("") { it.text }.trim()
    var depth = 0
    for (i in combined.indices) {
        val ch = combined[i]
        if (ch == openChar) {
            depth++
        } else if (ch == expectedClose) {
            depth--
            if (depth == 0 && i < combined.lastIndex) {
                return segments
            }
        }
    }
    if (depth != 0) return segments

    val updated = segments.toMutableList()
    if (firstIdx == lastIdx) {
        val stripped = firstText.removeRange(lastCharIdx, lastCharIdx + 1)
            .removeRange(firstCharIdx, firstCharIdx + 1)
        if (stripped.isEmpty()) {
            updated.removeAt(firstIdx)
        } else {
            updated[firstIdx] = updated[firstIdx].copy(
                text = stripped,
                isWhitespace = stripped.isBlank(),
            )
        }
    } else {
        val newLast = lastText.removeRange(lastCharIdx, lastCharIdx + 1)
        if (newLast.isEmpty()) {
            updated.removeAt(lastIdx)
        } else {
            updated[lastIdx] = updated[lastIdx].copy(
                text = newLast,
                isWhitespace = newLast.isBlank(),
            )
        }
        val newFirst = firstText.removeRange(firstCharIdx, firstCharIdx + 1)
        if (newFirst.isEmpty()) {
            updated.removeAt(firstIdx)
        } else {
            updated[firstIdx] = updated[firstIdx].copy(
                text = newFirst,
                isWhitespace = newFirst.isBlank(),
            )
        }
    }
    var start = 0
    var end = updated.size
    while (start < end && (updated[start].isWhitespace || updated[start].text.isBlank())) start++
    while (end > start && (updated[end - 1].isWhitespace || updated[end - 1].text.isBlank())) end--
    return if (start == 0 && end == updated.size) updated else updated.subList(start, end).toList()
}

/**
 * Expands harmony (`x-bg`) background segments into standalone main lyric lines with outer
 * parentheses stripped so non-Karaoke fullscreen MV can present them using the main lyric style.
 */
fun expandHarmonyLinesAsMain(lines: List<LyricLine>): List<LyricLine> {
    if (lines.isEmpty()) return lines
    val hasAnyWork = lines.any { it.backgroundSegments.isNotEmpty() || it.isBackground }
    if (!hasAnyWork) return lines

    val expanded = ArrayList<LyricLine>(lines.size + 8)
    lines.forEach { line ->
        val bgSegs = line.backgroundSegments
        if (bgSegs.isNotEmpty()) {
            if (line.segments.isNotEmpty()) {
                val leadEndMs = if (line.hasWordTiming) {
                    line.segments.maxOf { it.endMs }.coerceAtLeast(line.startMs + 100L)
                } else {
                    line.endMs
                }
                expanded.add(
                    line.copy(
                        endMs = leadEndMs,
                        backgroundSegments = emptyList(),
                        backgroundTranslation = null,
                    ),
                )
            }
            val cleanedBgSegs = stripOuterParenthesesFromSegments(bgSegs)
            if (cleanedBgSegs.isNotEmpty()) {
                val nonWs = cleanedBgSegs.filter { !it.isWhitespace && it.text.isNotBlank() }
                val bgStartMs = (nonWs.minOfOrNull { it.startMs } ?: cleanedBgSegs.minOf { it.startMs })
                val bgEndMs = cleanedBgSegs.maxOf { it.endMs }.coerceAtLeast(bgStartMs + 100L)
                val bgHasWordTiming = cleanedBgSegs.size > 1 &&
                    cleanedBgSegs.any { it.startMs != line.startMs || it.endMs != line.endMs }
                expanded.add(
                    line.copy(
                        startMs = bgStartMs,
                        endMs = bgEndMs,
                        segments = cleanedBgSegs,
                        translation = line.distinctBackgroundTranslation?.let(::stripOuterParentheses)?.takeIf { it.isNotBlank() },
                        romanization = null,
                        isBackground = true,
                        backgroundSegments = emptyList(),
                        backgroundTranslation = null,
                        isWordTimed = line.isWordTimed || bgHasWordTiming,
                        isCredit = false,
                    ),
                )
            }
        } else if (line.isBackground) {
            val cleanedSegs = stripOuterParenthesesFromSegments(line.segments)
            if (cleanedSegs.isNotEmpty()) {
                expanded.add(
                    line.copy(
                        segments = cleanedSegs,
                        translation = line.translation?.let(::stripOuterParentheses)?.takeIf { it.isNotBlank() },
                    ),
                )
            }
        } else {
            expanded.add(line)
        }
    }

    return expanded
        .sortedWith(
            compareBy<LyricLine> { it.startMs }
                .thenBy { if (it.isBackground) 1 else 0 }
                .thenBy { it.index },
        )
        .mapIndexed { idx, line ->
            if (line.index == idx) line else line.copy(index = idx)
        }
}
