package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.StylePreferencesRepository
import com.example.model.LyricLine
import com.example.model.LyricPresetId
import com.example.model.LyricSegment
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
import com.example.model.MonetColorSource
import com.example.model.RubyPosition
import com.example.model.TtmlDocument
import com.example.model.shouldShowAgentLabelAt
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.LocalLyricFontFamily
import com.example.ui.theme.LocalIsDarkTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.StateFlow

private const val KTV_INTRO_PRELOAD_MS = 4_500L
internal const val KTV_CLEAR_GAP_THRESHOLD_MS = 5_000L
internal const val KTV_INTRO_CARD_MAX_DURATION_MS = 5_000L
internal const val KTV_MID_CARD_MAX_DURATION_MS = 4_000L
internal const val KTV_INTRO_CARD_MIN_DURATION_MS = 1_800L
private const val KTV_MID_CARD_LEAD_BUFFER_MS = 420L
private const val KTV_MID_CARD_TAIL_BUFFER_MS = 350L
private const val KTV_RAPID_BURST_MAX_LINE_MS = 600L
private const val KTV_RAPID_BURST_MIN_COUNT = 3

internal const val KTV_COUNTDOWN_WINDOW_MS = 3_500L
internal const val KTV_COUNTDOWN_LEAD_IN_MS = 1_100L
internal const val KTV_COUNTDOWN_STAR_DURATION_MS = 800L
internal const val KTV_COUNTDOWN_STAR_COUNT = 3
internal const val KTV_COUNTDOWN_FADE_IN_MS = 400L
internal const val KTV_COUNTDOWN_BASE_SIZE_DP = 20f
internal const val KTV_COUNTDOWN_STAR_SIZE_DP = 30f
internal const val KTV_COUNTDOWN_STAR_SPACING_DP = 15f

private const val KTV_FADE_OUT_MS = 360
private const val KTV_FADE_IN_MS = 460
private val KTV_CLASSIC_SOLID_BLUE = Color(0xFF1E90FF)

val KARAOKE_SOLID_PRESETS: List<Int> = listOf(
    0xFF1E90FF.toInt(), // Classic KTV blue
    0xFF2F6BFF.toInt(), // Royal blue
    0xFF00D4FF.toInt(), // Electric cyan
    0xFF2EE6A6.toInt(), // Mint green
    0xFF22C55E.toInt(), // Emerald
    0xFFFFE033.toInt(), // Classic KTV yellow
    0xFFFFB300.toInt(), // Amber gold
    0xFFFF6D00.toInt(), // Vivid orange
    0xFFFF4D5A.toInt(), // Coral red
    0xFFFF6BB5.toInt(), // Sakura pink
    0xFFA855F7.toInt(), // Violet purple
    0xFFF5F7FF.toInt(), // Pure white
)

val KARAOKE_BORDER_PRESETS: List<Int> = listOf(
    0xFF0A0F1B.toInt(), // Classic KTV deep navy-black (default)
    0xFF000000.toInt(), // Pure black
    0xFF1F2937.toInt(), // Charcoal gray
    0xFFFFFFFF.toInt(), // Pure white
    0xFF1E90FF.toInt(), // Classic KTV blue
    0xFF00D4FF.toInt(), // Electric cyan
    0xFF22C55E.toInt(), // Emerald
    0xFFFFE033.toInt(), // Classic KTV yellow
    0xFFFF6D00.toInt(), // Vivid orange
    0xFFFF4D5A.toInt(), // Coral red
    0xFFFF6BB5.toInt(), // Sakura pink
    0xFFA855F7.toInt(), // Violet purple
)

enum class KaraokeColorSource(val labelRes: Int) {
    FOLLOW_GLOBAL(R.string.mv_karaoke_color_follow_global),
    COVER(R.string.mv_karaoke_color_cover),
    SYSTEM(R.string.mv_karaoke_color_system),
    CUSTOM(R.string.mv_karaoke_color_custom),
    ;

    companion object {
        fun fromId(raw: String?): KaraokeColorSource {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FOLLOW_GLOBAL
        }
    }
}

enum class KaraokeCountdownColorSource(val labelRes: Int) {
    FOLLOW_KARAOKE(R.string.mv_karaoke_countdown_color_follow_karaoke),
    COVER(R.string.mv_karaoke_color_cover),
    SYSTEM(R.string.mv_karaoke_color_system),
    CUSTOM(R.string.mv_karaoke_color_custom),
    ;

    companion object {
        fun fromId(raw: String?): KaraokeCountdownColorSource {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FOLLOW_KARAOKE
        }
    }
}

enum class KaraokeOverflowMode(val labelRes: Int) {
    WRAP(R.string.mv_karaoke_overflow_wrap),
    SHRINK(R.string.mv_karaoke_overflow_shrink),
    ;

    companion object {
        fun fromId(raw: String?): KaraokeOverflowMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WRAP
        }
    }
}

enum class KaraokeCountdownStyle(val labelRes: Int) {
    STAR(R.string.mv_karaoke_countdown_star),
    HEART(R.string.mv_karaoke_countdown_heart),
    CLUB(R.string.mv_karaoke_countdown_club),
    SPADE(R.string.mv_karaoke_countdown_spade),
    NOTE(R.string.mv_karaoke_countdown_note),
    DIAMOND(R.string.mv_karaoke_countdown_diamond),
    APP_ICON(R.string.mv_karaoke_countdown_app_icon),
    ;

    companion object {
        fun fromId(raw: String?): KaraokeCountdownStyle {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STAR
        }
    }
}

internal fun computeKaraokeCountdownSizeDp(scale: Float): Float {
    val clamped = scale.coerceIn(
        StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_SCALE,
        StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_SCALE,
    )
    return KTV_COUNTDOWN_BASE_SIZE_DP * clamped
}

internal fun computeKaraokeCountdownSpacingDp(scale: Float): Float {
    val clamped = scale.coerceIn(
        StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_SCALE,
        StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_SCALE,
    )
    return (10f * clamped).coerceIn(8f, 36f)
}

internal const val MIN_KARAOKE_AUTO_SHRINK_SCALE = 0.50f

/**
 * Computes the largest scale factor in [[minScale], 1.0f] that keeps a Karaoke line on a single row
 * inside [availableWidthPx]. Returns exact `1.0f` whenever the full-size line already fits.
 */
internal fun computeKaraokeWidthFitScale(
    measuredTextWidthPx: Float,
    fixedPaddingPx: Float,
    availableWidthPx: Float,
    minScale: Float = MIN_KARAOKE_AUTO_SHRINK_SCALE,
): Float {
    if (measuredTextWidthPx <= 0f || availableWidthPx <= 0f) return 1.0f
    if (measuredTextWidthPx + fixedPaddingPx <= availableWidthPx) return 1.0f
    val remainingForText = (availableWidthPx - fixedPaddingPx).coerceAtLeast(1f)
    // Tiny safety cushion accounts for per-atom integer width rounding so a fitted line never wraps by 1px
    return ((remainingForText / measuredTextWidthPx) * 0.985f).coerceIn(minScale, 1.0f)
}

/**
 * Computes effective (mainSp, rubySp, translationSp) for a Karaoke line.
 * - WRAP: keeps exact configured font sizes (no shrinking) so long lyrics wrap naturally only when overflowing.
 * - SHRINK: uses measured [widthFitScale] (1.0f whenever space suffices) to shrink main, ruby, and
 *   translation strictly proportionally only when the line genuinely exceeds the available width.
 */
internal fun computeKaraokeScaledFontSizes(
    heroFontSp: Float,
    rubyFontSp: Float,
    translationFontSp: Float,
    plainText: String,
    overflowMode: KaraokeOverflowMode,
    widthFitScale: Float? = null,
): Triple<Float, Float, Float> {
    val lengthScale = when (overflowMode) {
        KaraokeOverflowMode.WRAP -> 1.0f
        KaraokeOverflowMode.SHRINK -> widthFitScale?.coerceIn(MIN_KARAOKE_AUTO_SHRINK_SCALE, 1.0f)
            ?: computeMvLineLengthScale(plainText)
    }
    val baseSp = (heroFontSp * 0.90f * lengthScale).coerceIn(18f, 160f)
    val rubySp = (rubyFontSp * lengthScale).coerceIn(4f, 96f)
    val transSp = (translationFontSp * 0.72f * lengthScale).coerceIn(10f, 120f)
    return Triple(baseSp, rubySp, transSp)
}

internal data class KaraokeClassicSlotState(
    val topLineIndex: Int = -1,
    val bottomLineIndex: Int = -1,
    val primaryLineIndex: Int = -1,
    val countdownTargetIndex: Int = -1,
    val countdownRemainingMs: Long = 0L,
    val isLineTimedMode: Boolean = false,
)

internal data class KaraokeIntroCardData(
    val title: String,
    val versionNote: String = "",
    val artist: String,
    val tieInNote: String = "",
    val credits: List<String>,
    val displayStartMs: Long = 0L,
    val displayEndMs: Long,
)

private val TRAILING_PAREN_VERSION_REGEX = Regex("^(.*?)\\s*(?:\\(([^()]+)\\)|（([^（）]+)）)\\s*$")

/**
 * Splits one or more trailing full-width `（…）` or half-width `(…)` parenthetical annotations
 * from a song title so the intro card can render them cleanly as a version subtitle beneath
 * the main title. Leaves titles untouched when no non-empty base title remains.
 */
internal fun splitTitleAndVersionNote(rawTitle: String): Pair<String, String> {
    var base = rawTitle.trim()
    val notes = ArrayDeque<String>()
    while (base.isNotEmpty()) {
        val match = TRAILING_PAREN_VERSION_REGEX.matchEntire(base) ?: break
        val candidateBase = match.groupValues[1].trim()
        val note = (match.groupValues[2].ifEmpty { match.groupValues[3] }).trim()
        if (candidateBase.isEmpty() || note.isEmpty()) break
        notes.addFirst(note)
        base = candidateBase
    }
    return base to notes.joinToString(separator = " · ")
}

/**
 * Excludes parser-tagged credit lines and (defensively) any leading rapid burst of >= 3
 * ultra-short lines (<= 600ms each) that classic KTV 820ms fade transitions cannot render.
 * Falls back to [lines] unchanged if filtering would leave no singable lines.
 */
internal fun filterKaraokeSingableLines(lines: List<LyricLine>): List<LyricLine> {
    if (lines.isEmpty()) return emptyList()
    val nonCredit = lines.filterNot { it.isCredit }
    val base = if (nonCredit.isNotEmpty()) nonCredit else return lines

    var burstEnd = -1
    for (i in base.indices) {
        if (base[i].durationMs <= KTV_RAPID_BURST_MAX_LINE_MS) {
            burstEnd = i
        } else {
            break
        }
    }
    return if (burstEnd + 1 >= KTV_RAPID_BURST_MIN_COUNT && burstEnd < base.lastIndex) {
        base.subList(burstEnd + 1, base.size)
    } else {
        base
    }
}

private const val KTV_MAX_CARD_CREDITS = 6
private val KTV_CORE_CREDIT_PATTERNS: List<Regex> = listOf(
    Regex("^[^:：]{0,12}(?:作?词|作?詞|歌?词|歌?詞|填词|填詞|改詞|改词|訳詞|譯詞|译词|lyrics?)[^:：]{0,12}[:：]", RegexOption.IGNORE_CASE),
    Regex("^[^:：]{0,12}(?:作?曲|music|composed?)[^:：]{0,12}[:：]", RegexOption.IGNORE_CASE),
    Regex("^[^:：]{0,12}(?:编曲|編曲|arranged?)[^:：]{0,12}[:：]", RegexOption.IGNORE_CASE),
    Regex("^[^:：]{0,12}(?:制作人?|製作人?|produced?)[^:：]{0,12}[:：]", RegexOption.IGNORE_CASE),
)
private val KTV_BRACKETED_TITLE_REGEX = Regex("^[「『《【]([^」』》】]{1,40})[」』》】]$")
private val KTV_VOCALIST_CREDIT_REGEX = Regex("^(?:歌|唄|主唱|演唱|vocals?)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE)
private val KTV_NON_CORE_CREDIT_REGEX = Regex(
    "(?:版权|版權|权利|權利|授权|授權|代理|出版|" +
        "出品|发行|發行|营销|行銷|推广方|推廣方|统筹|統籌|策划|策劃|" +
        "管理方?|归属|歸屬|顾问|顧問|鸣谢|鳴謝|法律|声明|聲明|" +
        "\\b(?:OP|SP|publisher|publishing|copyright|rights|license|licensing|label|distributor)\\b)",
    RegexOption.IGNORE_CASE,
)
private val KTV_TIEIN_DISPLAY_REGEX = Regex(
    "(?:TVアニメ|アニメ[「『《]|劇場版|ドラマ[「『《]|映画[「『《]|ゲーム[「『《]|OVA[「『《]|" +
        "OPテーマ|EDテーマ|オープニング(?:テーマ)?|エンディング(?:テーマ)?|テーマソング|イメージソング|キャラクターソング|主題歌|主题曲|" +
        "電視劇[《「『]|电视剧[《「『]|電影[《「『]|电影[《「『]|動畫[《「『]|动画[《「『]|動漫[《「『]|动漫[《「『]|" +
        "網劇[《「『]|网剧[《「『]|影視劇|影视剧|遊戲[《「『]|游戏[《「『]|手遊[《「『]|手游[《「『]|" +
        "片頭曲|片头曲|片尾曲|挿入歌|插入歌|插曲|推廣曲|推广曲|概念曲|宣傳曲|宣传曲|印象曲|角色曲|\\bOST\\b|" +
        "(?:[」』》\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]\\s*|\\s)(?:OP|ED)\\d*(?:\\s*テーマ|\\s*主題歌|\\s*主题曲|\\s*曲)?(?:\\s|$|[/・、,]|版|Ver\\.?))",
)
private val KTV_VERSION_NOTE_REGEX = Regex(
    "^(?:(?:TV|Anime|Game|Movie|Drama|OVA|Short|Full|Original|Live|Album|Single|Opening|Ending)[\\s-]+)*(?:OP|ED)\\d*(?:[\\s-]*(?:Version|Ver\\.?|Size|Edit|Cut|Mix|Short|Full|Length|版))?$",
    RegexOption.IGNORE_CASE,
)

private val KTV_CREDIT_AT_AFFILIATION_REGEX = Regex(
    "(?<=[^\\s:/／、,，&＆+＋・(（])\\s*@(?!\\S*\\.[A-Za-z]{2,}\\b)[^\\s/／、,，&＆+＋・(（)）]+",
)
private val KTV_MULTI_WHITESPACE_REGEX = Regex("\\s{2,}")

/**
 * Strips redundant `@studio` / `@company` affiliation tags from KTV credit values
 * (e.g. `词：应晓璃@SoundJoin词曲` -> `词：应晓璃`) while preserving emails and empty values.
 */
internal fun sanitizeKaraokeCreditText(raw: String): String {
    val trimmed = raw.replace('\u00A0', ' ').trim()
    val colonIdx = trimmed.indexOfAny(charArrayOf('：', ':'))
    if (colonIdx <= 0 || colonIdx >= trimmed.lastIndex) return trimmed
    val prefix = trimmed.substring(0, colonIdx + 1)
    val value = trimmed.substring(colonIdx + 1)
    val leadWs = if (trimmed[colonIdx] == ':' && value.firstOrNull()?.isWhitespace() == true) " " else ""
    val cleanedValue = KTV_CREDIT_AT_AFFILIATION_REGEX.replace(value, "")
        .replace(KTV_MULTI_WHITESPACE_REGEX, " ")
        .trim()
    if (cleanedValue.isEmpty()) return trimmed
    return "$prefix$leadWs$cleanedValue"
}

private fun buildKaraokeInfoCard(
    creditPool: List<LyricLine>,
    fallbackCreditPool: List<LyricLine>,
    trackTitle: String,
    trackArtist: String,
    metadataTitle: String?,
    metadataArtist: String?,
    displayStartMs: Long,
    displayEndMs: Long,
): KaraokeIntroCardData? {
    fun splitHeaderLine(txt: String): List<String>? {
        val pair = com.example.parser.TtmlParser.splitDashedTitleBanner(txt) ?: return null
        return listOf(pair.first, pair.second)
    }

    fun findHeaderParts(pool: List<LyricLine>): List<String>? =
        pool.firstNotNullOfOrNull { line -> splitHeaderLine(line.plainText.trim()) }

    val parsedHeaderParts = findHeaderParts(creditPool) ?: findHeaderParts(fallbackCreditPool)

    fun findBracketedTitle(pool: List<LyricLine>): String? =
        pool.firstNotNullOfOrNull { line ->
            KTV_BRACKETED_TITLE_REGEX.matchEntire(line.plainText.trim())?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }

    fun findVocalistArtist(pool: List<LyricLine>): String? =
        pool.firstNotNullOfOrNull { line ->
            KTV_VOCALIST_CREDIT_REGEX.matchEntire(line.plainText.trim())?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }

    val rawTitle = trackTitle.trim().takeIf { it.isNotEmpty() }
        ?: metadataTitle?.trim()?.takeIf { it.isNotEmpty() }
        ?: parsedHeaderParts?.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() }
        ?: findBracketedTitle(creditPool)
        ?: findBracketedTitle(fallbackCreditPool).orEmpty()
    fun partitionTitleNotes(rawNote: String): Pair<List<String>, List<String>> {
        if (rawNote.isEmpty()) return emptyList<String>() to emptyList()
        val versionParts = mutableListOf<String>()
        val tieInParts = mutableListOf<String>()
        for (part in rawNote.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }) {
            if (!KTV_VERSION_NOTE_REGEX.matches(part) && KTV_TIEIN_DISPLAY_REGEX.containsMatchIn(part)) {
                tieInParts.add(part)
            } else {
                versionParts.add(part)
            }
        }
        return versionParts to tieInParts
    }

    val (baseTitle, rawTitleNote) = splitTitleAndVersionNote(rawTitle)
    val (titleVersionParts, titleTieInParts) = partitionTitleNotes(rawTitleNote)
    val headerTitle = parsedHeaderParts?.getOrNull(0)?.trim().orEmpty()
    val (headerVersionParts, headerTieInParts) = if (headerTitle.isNotEmpty()) {
        val (headerBase, headerNote) = splitTitleAndVersionNote(headerTitle)
        if (headerNote.isNotEmpty() && headerBase.equals(baseTitle, ignoreCase = true)) {
            partitionTitleNotes(headerNote)
        } else {
            emptyList<String>() to emptyList()
        }
    } else {
        emptyList<String>() to emptyList()
    }
    val resolvedVersionNote = titleVersionParts
        .ifEmpty { headerVersionParts }
        .joinToString(separator = " · ")
    val titleDerivedTieInNotes = titleTieInParts.ifEmpty { headerTieInParts }

    val resolvedArtist = trackArtist.trim().takeIf { it.isNotEmpty() }
        ?: metadataArtist?.trim()?.takeIf { it.isNotEmpty() }
        ?: parsedHeaderParts?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        ?: findVocalistArtist(creditPool)
        ?: findVocalistArtist(fallbackCreditPool).orEmpty()

    fun isNonCoreCreditLabel(txt: String): Boolean {
        val colonIdx = txt.indexOfAny(charArrayOf('：', ':'))
        if (colonIdx <= 0) return false
        val label = txt.substring(0, colonIdx).trim()
        return KTV_NON_CORE_CREDIT_REGEX.containsMatchIn(label)
    }

    fun extractCoreCredits(pool: List<LyricLine>): List<String> {
        val result = mutableListOf<String>()
        for (pattern in KTV_CORE_CREDIT_PATTERNS) {
            for (line in pool) {
                if (result.size >= KTV_MAX_CARD_CREDITS) return result
                val txt = line.plainText.trim()
                if (txt.length in 3..56 && pattern.containsMatchIn(txt) && !isNonCoreCreditLabel(txt)) {
                    val cleaned = sanitizeKaraokeCreditText(txt)
                    if (cleaned !in result) {
                        result.add(cleaned)
                    }
                }
            }
        }
        return result
    }

    fun findHeaderLineText(pool: List<LyricLine>): String? =
        pool.firstNotNullOfOrNull { line ->
            val txt = line.plainText.trim()
            txt.takeIf { splitHeaderLine(it) != null }
        }

    val headerLineText = findHeaderLineText(creditPool) ?: findHeaderLineText(fallbackCreditPool)

    fun extractTieInNotes(pool: List<LyricLine>): List<String> {
        val result = mutableListOf<String>()
        for (line in pool) {
            if (result.size >= 2) break
            val txt = line.plainText.trim()
            if (txt.length !in 3..64) continue
            if (headerLineText != null && txt == headerLineText) continue
            if (KTV_CORE_CREDIT_PATTERNS.any { it.containsMatchIn(txt) }) continue
            if (isNonCoreCreditLabel(txt)) continue
            if (KTV_VOCALIST_CREDIT_REGEX.matches(txt)) continue
            if (KTV_TIEIN_DISPLAY_REGEX.containsMatchIn(txt) &&
                !KTV_VERSION_NOTE_REGEX.matches(txt) &&
                txt !in result
            ) {
                result.add(txt)
            }
        }
        return result
    }

    val extractedTieIns = extractTieInNotes(creditPool)
        .ifEmpty { extractTieInNotes(fallbackCreditPool) }
    val tieInNote = buildList {
        for (note in titleDerivedTieInNotes + extractedTieIns) {
            if (size >= 2) break
            if (note.isNotEmpty() && note !in this) add(note)
        }
    }.joinToString(separator = "  ·  ")

    val coreCredits = extractCoreCredits(creditPool).ifEmpty { extractCoreCredits(fallbackCreditPool) }
    if (baseTitle.isEmpty() && coreCredits.isEmpty() && tieInNote.isEmpty()) return null
    return KaraokeIntroCardData(
        title = baseTitle,
        versionNote = resolvedVersionNote,
        artist = resolvedArtist,
        tieInNote = tieInNote,
        credits = coreCredits,
        displayStartMs = displayStartMs,
        displayEndMs = displayEndMs,
    )
}

internal data class KaraokeInfoCardsResult(
    val cards: List<KaraokeIntroCardData>,
    val coveredLineIndices: Set<Int>,
)

/**
 * Builds both the classic KTV intro title card (when the opening has enough room before the
 * `T - 4.5s` lyric preload) and any mid-song info cards for credit runs seated inside roomy
 * interlude gaps (after the previous line fades out and before the `T - 3.5s` countdown).
 * Every card is strictly capped to [KTV_INTRO_CARD_MAX_DURATION_MS] (5.0s).
 * Also returns [KaraokeInfoCardsResult.coveredLineIndices] so credit lines NOT represented
 * by any generated info card can fall back to default Karaoke sweeping.
 */
internal fun computeKaraokeInfoCardsWithCoverage(
    allLines: List<LyricLine>,
    singableLines: List<LyricLine>,
    trackTitle: String,
    trackArtist: String,
    metadataTitle: String? = null,
    metadataArtist: String? = null,
): KaraokeInfoCardsResult {
    val firstSingable = singableLines.firstOrNull() ?: return KaraokeInfoCardsResult(emptyList(), emptySet())
    val singableIndices = singableLines.mapTo(hashSetOf()) { it.index }
    val allCreditLines = allLines.filter { it.isCredit || it.index !in singableIndices }
    val cards = mutableListOf<KaraokeIntroCardData>()
    val coveredLineIndices = mutableSetOf<Int>()

    val midCards = mutableListOf<KaraokeIntroCardData>()

    // 1. Mid-song cards for credit runs inside interlude gaps between singable lines
    var prevSingable: LyricLine? = null
    val pendingRun = mutableListOf<LyricLine>()
    for (line in allLines) {
        val isSingable = !line.isCredit && line.index in singableIndices
        if (!isSingable) {
            if (prevSingable != null) {
                pendingRun.add(line)
            }
            continue
        }
        if (prevSingable != null && pendingRun.isNotEmpty()) {
            val gapMs = line.startMs - prevSingable.endMs
            if (gapMs >= KTV_CLEAR_GAP_THRESHOLD_MS) {
                val windowStartMs = prevSingable.endMs + KTV_MID_CARD_LEAD_BUFFER_MS
                val windowEndMs = line.startMs - KTV_COUNTDOWN_WINDOW_MS - KTV_MID_CARD_TAIL_BUFFER_MS
                val availableMs = windowEndMs - windowStartMs
                if (availableMs >= KTV_INTRO_CARD_MIN_DURATION_MS) {
                    val durationMs = availableMs.coerceAtMost(KTV_MID_CARD_MAX_DURATION_MS)
                    val latestStartMs = windowEndMs - durationMs
                    val displayStartMs = pendingRun.first().startMs.coerceIn(windowStartMs, latestStartMs)
                    val card = buildKaraokeInfoCard(
                        creditPool = pendingRun.toList(),
                        fallbackCreditPool = allCreditLines,
                        trackTitle = trackTitle,
                        trackArtist = trackArtist,
                        metadataTitle = metadataTitle,
                        metadataArtist = metadataArtist,
                        displayStartMs = displayStartMs,
                        displayEndMs = displayStartMs + durationMs,
                    )
                    if (card != null) {
                        midCards.add(card)
                        pendingRun.forEach { coveredLineIndices.add(it.index) }
                    }
                }
            }
            pendingRun.clear()
        }
        prevSingable = line
    }

    // 2. Intro card before the first singable line.
    // Skip when there are no leading credits and a mid-song info card already covers the song's
    // credit block (e.g. cold-open hook -> credits -> verse), preventing duplicate info cards.
    val leadingCredits = allLines.takeWhile { it.isCredit || it.index !in singableIndices }
    val skipIntroForMidSongCard = leadingCredits.isEmpty() && midCards.isNotEmpty()
    val introDisplayEndMs = (firstSingable.startMs - KTV_INTRO_PRELOAD_MS)
        .coerceAtMost(KTV_INTRO_CARD_MAX_DURATION_MS)
    if (!skipIntroForMidSongCard && introDisplayEndMs >= KTV_INTRO_CARD_MIN_DURATION_MS) {
        val card = buildKaraokeInfoCard(
            creditPool = leadingCredits.ifEmpty { allCreditLines },
            fallbackCreditPool = allCreditLines,
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            metadataTitle = metadataTitle,
            metadataArtist = metadataArtist,
            displayStartMs = 0L,
            displayEndMs = introDisplayEndMs,
        )
        if (card != null) {
            cards.add(card)
            leadingCredits.forEach { coveredLineIndices.add(it.index) }
        }
    }

    cards.addAll(midCards)

    return KaraokeInfoCardsResult(
        cards = cards,
        coveredLineIndices = coveredLineIndices,
    )
}

internal fun computeKaraokeInfoCards(
    allLines: List<LyricLine>,
    singableLines: List<LyricLine>,
    trackTitle: String,
    trackArtist: String,
    metadataTitle: String? = null,
    metadataArtist: String? = null,
): List<KaraokeIntroCardData> = computeKaraokeInfoCardsWithCoverage(
    allLines = allLines,
    singableLines = singableLines,
    trackTitle = trackTitle,
    trackArtist = trackArtist,
    metadataTitle = metadataTitle,
    metadataArtist = metadataArtist,
).cards

/**
 * Resolves the lines rendered by the Karaoke stage:
 * - Credit/metadata runs covered by a generated info card stay hidden so the card owns that window.
 * - Unmatched rapid-fire credit bursts (average line duration <= [KTV_RAPID_BURST_MAX_LINE_MS],
 *   or a single credit line shorter than [KTV_FADE_IN_MS]) in word-timed songs stay hidden because
 *   classic KTV fade transitions cannot render them legibly.
 * - Other unmatched credit/metadata lines (long enough to read, when no info card fits) stay in
 *   the timeline and sweep using the default Karaoke rendering rules (promoted to word-timed
 *   sweep when the song itself is word-timed).
 */
internal fun resolveKaraokeDisplayLines(
    allLines: List<LyricLine>,
    singableLines: List<LyricLine>,
    coveredLineIndices: Set<Int>,
): List<LyricLine> {
    if (allLines.isEmpty()) return emptyList()
    val hasWordTimedSingable = singableLines.any { it.hasWordTiming }
    val singableIndices = singableLines.mapTo(hashSetOf()) { it.index }
    val resolved = mutableListOf<LyricLine>()
    var syntheticBgIndex = 0

    var i = 0
    while (i < allLines.size) {
        val line = allLines[i]
        if (line.index in coveredLineIndices) {
            i++
            continue
        }
        val isSingable = line.index in singableIndices && !line.isCredit
        if (isSingable) {
            val bgSegs = line.backgroundSegments
            val bgHasWordTiming = bgSegs.size > 1 && bgSegs.any { it.startMs != line.startMs || it.endMs != line.endMs }
            if (bgSegs.isNotEmpty() && (hasWordTimedSingable || bgHasWordTiming)) {
                if (line.segments.isNotEmpty()) {
                    val leadEndMs = line.segments.maxOf { it.endMs }.coerceAtLeast(line.startMs + 100L)
                    resolved.add(
                        line.copy(
                            endMs = leadEndMs,
                            backgroundSegments = emptyList(),
                            backgroundTranslation = null,
                            isWordTimed = if (hasWordTimedSingable && !line.hasWordTiming) true else line.isWordTimed,
                        ),
                    )
                }
                val bgStartMs = bgSegs.first().startMs
                val bgEndMs = bgSegs.maxOf { it.endMs }.coerceAtLeast(bgStartMs + 100L)
                resolved.add(
                    line.copy(
                        index = -(++syntheticBgIndex),
                        startMs = bgStartMs,
                        endMs = bgEndMs,
                        segments = bgSegs,
                        translation = line.distinctBackgroundTranslation,
                        romanization = null,
                        isBackground = true,
                        backgroundSegments = emptyList(),
                        backgroundTranslation = null,
                        isWordTimed = hasWordTimedSingable || bgHasWordTiming,
                        isCredit = false,
                    ),
                )
            } else {
                resolved.add(
                    if (hasWordTimedSingable && !line.hasWordTiming) {
                        line.copy(isWordTimed = true)
                    } else {
                        line
                    },
                )
            }
            i++
            continue
        }
        val runStart = i
        while (i < allLines.size) {
            val candidate = allLines[i]
            if (candidate.index in coveredLineIndices) break
            if (candidate.index in singableIndices && !candidate.isCredit) break
            i++
        }
        val run = allLines.subList(runStart, i)
        val isUnrenderableRapidBurst = hasWordTimedSingable && (
            (run.size >= 2 && run.map { it.durationMs }.average() <= KTV_RAPID_BURST_MAX_LINE_MS.toDouble()) ||
                (run.size == 1 && run[0].durationMs < KTV_FADE_IN_MS)
            )
        if (!isUnrenderableRapidBurst) {
            for (creditLine in run) {
                resolved.add(
                    if (hasWordTimedSingable && !creditLine.hasWordTiming) {
                        creditLine.copy(isWordTimed = true)
                    } else {
                        creditLine
                    },
                )
            }
        }
    }
    if (syntheticBgIndex > 0) {
        resolved.sortWith(compareBy<LyricLine>({ it.startMs }, { it.isBackground }))
    }
    return resolved.ifEmpty { singableLines }
}

/**
 * Builds data for the classic KTV intro title card (Option A), capped strictly to
 * [KTV_INTRO_CARD_MAX_DURATION_MS] (5.0s) and always ending before the first lyric line preloads
 * at `firstSingable.startMs - 4.5s`.
 */
internal fun computeKaraokeIntroCardData(
    allLines: List<LyricLine>,
    singableLines: List<LyricLine>,
    trackTitle: String,
    trackArtist: String,
    metadataTitle: String? = null,
    metadataArtist: String? = null,
): KaraokeIntroCardData? = computeKaraokeInfoCards(
    allLines = allLines,
    singableLines = singableLines,
    trackTitle = trackTitle,
    trackArtist = trackArtist,
    metadataTitle = metadataTitle,
    metadataArtist = metadataArtist,
).firstOrNull { it.displayStartMs == 0L }

/**
 * Computes per-star opacity for the 3-star 3.5-second KTV countdown:
 * - Total duration: exactly 3,500ms before line start (`remainingMs` in `1..3500`).
 * - Lead-in (`elapsed` in `0..1100ms`): all 3 stars fade in together over 400ms and hold at 1.0.
 * - Countdown (`elapsed` in `1100..3500ms`): stars fade out one by one from right to left (800ms each):
 *   - star[2] (rightmost): fades out during `1100..1900ms`
 *   - star[1] (middle):    fades out during `1900..2700ms`
 *   - star[0] (leftmost):  fades out during `2700..3500ms`
 */
internal fun computeKaraokeStarAlphas(remainingMs: Long): List<Float> {
    if (remainingMs <= 0L || remainingMs > KTV_COUNTDOWN_WINDOW_MS) {
        return List(KTV_COUNTDOWN_STAR_COUNT) { 0f }
    }
    val elapsedMs = (KTV_COUNTDOWN_WINDOW_MS - remainingMs).coerceIn(0L, KTV_COUNTDOWN_WINDOW_MS)
    if (elapsedMs < KTV_COUNTDOWN_LEAD_IN_MS) {
        val rawIn = (elapsedMs.toFloat() / KTV_COUNTDOWN_FADE_IN_MS.toFloat()).coerceIn(0f, 1f)
        val easedIn = 1f - (1f - rawIn) * (1f - rawIn)
        return List(KTV_COUNTDOWN_STAR_COUNT) { easedIn }
    }
    return List(KTV_COUNTDOWN_STAR_COUNT) { idx ->
        val fadeStartMs = KTV_COUNTDOWN_LEAD_IN_MS + (KTV_COUNTDOWN_STAR_COUNT - 1 - idx) * KTV_COUNTDOWN_STAR_DURATION_MS
        val fadeEndMs = fadeStartMs + KTV_COUNTDOWN_STAR_DURATION_MS
        when {
            elapsedMs <= fadeStartMs -> 1f
            elapsedMs >= fadeEndMs -> 0f
            else -> {
                val t = ((elapsedMs - fadeStartMs).toFloat() / KTV_COUNTDOWN_STAR_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                (1f - t * t).coerceIn(0f, 1f)
            }
        }
    }
}

private fun computeKaraokePhraseBounds(
    lines: List<LyricLine>,
    lineIdx: Int,
): Pair<Int, Int> {
    if (lines.isEmpty()) return 0 to 0
    val safeIdx = lineIdx.coerceIn(0, lines.lastIndex)
    var phraseStart = 0
    var maxEnd = lines[0].endMs
    for (i in 1 until lines.size) {
        val prev = lines[i - 1]
        val cur = lines[i]
        val isBreak = !prev.hasWordTiming || !cur.hasWordTiming || (cur.startMs - maxEnd >= KTV_COUNTDOWN_WINDOW_MS)
        if (isBreak) {
            if (i > safeIdx) return phraseStart to (i - 1)
            phraseStart = i
            maxEnd = cur.endMs
        } else {
            if (cur.endMs > maxEnd) maxEnd = cur.endMs
        }
    }
    return phraseStart to lines.lastIndex
}

/**
 * Returns the start index of the current alternating phrase.
 * Line 0 starts a phrase; any line preceded by a gap >= [KTV_COUNTDOWN_WINDOW_MS] (countdown break)
 * resets the phrase so that countdown stars and their corresponding lyric line ALWAYS appear on the left.
 */
internal fun findKaraokePhraseStartIndex(
    lines: List<LyricLine>,
    lineIdx: Int,
): Int = computeKaraokePhraseBounds(lines, lineIdx).first

internal fun findKaraokePhraseEndIndex(
    lines: List<LyricLine>,
    lineIdx: Int,
): Int = computeKaraokePhraseBounds(lines, lineIdx).second

internal fun isKaraokeLeftSlot(
    lines: List<LyricLine>,
    lineIdx: Int,
): Boolean {
    val phraseStart = findKaraokePhraseStartIndex(lines, lineIdx)
    return (lineIdx - phraseStart) % 2 == 0
}

/**
 * Deterministically assigns the dual (topLeft, bottomRight) slots for a phrase at [adjustedPosMs]:
 * - Preserves slot assignment so lines never jump from Right to Left mid-song.
 * - Handles overlapping lyrics where the companion line finishes while the other line is still singing:
 *   fades out the finished line and immediately fades in the next upcoming line in the SAME slot.
 * - Only replaces an ended line when the companion line has already started singing, avoiding
 *   premature turnover during normal short breath gaps.
 * - On the final 2 lines of a phrase, holds both together until the phrase clears.
 */
private fun computeSlotsForPhraseAtTime(
    lines: List<LyricLine>,
    phraseStart: Int,
    phraseEnd: Int,
    adjustedPosMs: Long,
): Pair<Int, Int> {
    if (phraseStart !in lines.indices || phraseEnd < phraseStart) return -1 to -1
    var slotLeft = phraseStart
    var slotRight = if (phraseStart + 1 <= phraseEnd) phraseStart + 1 else -1
    var nextCursor = if (slotRight >= 0) phraseStart + 2 else phraseStart + 1

    while (nextCursor <= phraseEnd && slotRight >= 0) {
        val leftEnded = lines[slotLeft].endMs < adjustedPosMs
        val rightEnded = lines[slotRight].endMs < adjustedPosMs
        if (!leftEnded && !rightEnded) break

        val leftCanYield = leftEnded && lines[slotRight].startMs <= adjustedPosMs
        val rightCanYield = rightEnded && lines[slotLeft].startMs <= adjustedPosMs
        if (!leftCanYield && !rightCanYield) break

        val replaceLeft = when {
            leftCanYield && rightCanYield -> {
                if (lines[slotLeft].endMs != lines[slotRight].endMs) {
                    lines[slotLeft].endMs < lines[slotRight].endMs
                } else {
                    slotLeft < slotRight
                }
            }
            leftCanYield -> true
            else -> false
        }

        if (replaceLeft) {
            slotLeft = nextCursor
        } else {
            slotRight = nextCursor
        }
        nextCursor++
    }
    return slotLeft to slotRight
}

/**
 * Computes (topLeftIdx, bottomRightIdx) for a word-timed line using classic alternating KTV slots:
 * - While more lines remain in the same phrase (`lineIdx < phraseEnd`), preloads `lineIdx + 1` in the opposite slot.
 * - On the final line of any >=2-line phrase (`lineIdx == phraseEnd && lineIdx > phraseStart`), KEEPS
 *   `lineIdx - 1` visible in the opposite slot so the last line NEVER sits alone and BOTH lines always
 *   fade out together before a countdown or at the end of the song.
 */
private fun computeAlternatingSlotsForLine(
    lines: List<LyricLine>,
    lineIdx: Int,
): Pair<Int, Int> {
    if (lineIdx !in lines.indices) return -1 to -1
    val (phraseStart, phraseEnd) = computeKaraokePhraseBounds(lines, lineIdx)
    val isLeft = (lineIdx - phraseStart) % 2 == 0
    val companionIdx = when {
        lineIdx < phraseEnd -> lineIdx + 1
        lineIdx > phraseStart -> lineIdx - 1
        else -> -1
    }
    return if (isLeft) lineIdx to companionIdx else companionIdx to lineIdx
}

/**
 * Pure dual-buffer KTV slot scheduler:
 * - First line (index 0) and EVERY line following a countdown break (gap >= 3.5s) -> Top-Left slot
 *   so countdown stars and their lyric ALWAYS appear on the left.
 * - Subsequent lines within the same phrase alternate strictly Left -> Right -> Left -> Right.
 * - On the final line of any >=2-line phrase (before a countdown gap or song end), the previous line
 *   is retained in the opposite slot so BOTH lines always disappear together instead of 1 line.
 */
internal fun computeKaraokeClassicSlots(
    lines: List<LyricLine>,
    adjustedPosMs: Long,
): KaraokeClassicSlotState {
    if (lines.isEmpty()) return KaraokeClassicSlotState()

    val activeIdx = lines.indexOfFirst { adjustedPosMs in it.startMs..it.endMs }
        .takeIf { it >= 0 }
        ?: -1

    val prevIdx = lines.indexOfLast { it.endMs < adjustedPosMs }
    val nextIdx = lines.indexOfFirst { it.startMs > adjustedPosMs }

    val lineTimedMode = lines.none { it.hasWordTiming }

    // Line-timed lyrics render strictly centered
    if (lineTimedMode) {
        val currentIdx = when {
            activeIdx >= 0 -> activeIdx
            nextIdx < 0 -> -1 // Finished all lyrics -> fade out
            prevIdx >= 0 -> {
                val gapToNext = lines[nextIdx].startMs - lines[prevIdx].endMs
                val timeToNext = lines[nextIdx].startMs - adjustedPosMs
                when {
                    gapToNext >= KTV_CLEAR_GAP_THRESHOLD_MS && timeToNext > KTV_COUNTDOWN_WINDOW_MS -> -1
                    gapToNext >= KTV_CLEAR_GAP_THRESHOLD_MS -> nextIdx
                    else -> prevIdx
                }
            }
            nextIdx == 0 && lines[0].startMs - adjustedPosMs <= KTV_INTRO_PRELOAD_MS -> 0
            else -> -1
        }
        val nextPreviewIdx = if (currentIdx >= 0 && currentIdx + 1 < lines.size &&
            lines[currentIdx + 1].startMs - lines[currentIdx].endMs < KTV_COUNTDOWN_WINDOW_MS
        ) {
            currentIdx + 1
        } else {
            -1
        }
        return KaraokeClassicSlotState(
            topLineIndex = currentIdx,
            bottomLineIndex = nextPreviewIdx,
            primaryLineIndex = activeIdx,
            isLineTimedMode = true,
        )
    }

    // Word-timed classic KTV dual-line alternating stage (always keeps 2 lines at phrase end/countdown/song end)
    if (activeIdx >= 0) {
        val (phraseStart, phraseEnd) = computeKaraokePhraseBounds(lines, activeIdx)
        val (topIdx, bottomIdx) = computeSlotsForPhraseAtTime(lines, phraseStart, phraseEnd, adjustedPosMs)
        return KaraokeClassicSlotState(
            topLineIndex = topIdx,
            bottomLineIndex = bottomIdx,
            primaryLineIndex = activeIdx,
            isLineTimedMode = false,
        )
    }

    // Intro before first line (locked strictly to Top-Left slot)
    if (prevIdx < 0 && nextIdx == 0) {
        val firstLine = lines[0]
        val timeToStart = firstLine.startMs - adjustedPosMs
        if (timeToStart > KTV_INTRO_PRELOAD_MS) {
            return KaraokeClassicSlotState(isLineTimedMode = false)
        }
        val (topIdx, bottomIdx) = computeAlternatingSlotsForLine(lines, 0)
        return KaraokeClassicSlotState(
            topLineIndex = topIdx,
            bottomLineIndex = bottomIdx,
            primaryLineIndex = -1,
            countdownTargetIndex = if (timeToStart in 1L..KTV_COUNTDOWN_WINDOW_MS) 0 else -1,
            countdownRemainingMs = timeToStart.coerceAtLeast(0L),
            isLineTimedMode = false,
        )
    }

    // After last line finishes -> fade out BOTH retained final lines together
    if (nextIdx < 0 && prevIdx >= 0) {
        return KaraokeClassicSlotState(isLineTimedMode = false)
    }

    // Between lines (short breath, 3.5s..5s countdown, or >=5s full fade-out break)
    if (prevIdx >= 0 && nextIdx >= 0) {
        val prevEndMs = lines.take(prevIdx + 1).maxOf { it.endMs }
        val nextLine = lines[nextIdx]
        val gapMs = nextLine.startMs - prevEndMs
        val timeToNext = nextLine.startMs - adjustedPosMs

        // >= 5s gap: immediately fade out BOTH retained lines together until T-3.5s countdown
        if (gapMs >= KTV_CLEAR_GAP_THRESHOLD_MS) {
            if (timeToNext > KTV_COUNTDOWN_WINDOW_MS) {
                return KaraokeClassicSlotState(isLineTimedMode = false)
            }
            val (topIdx, bottomIdx) = computeAlternatingSlotsForLine(lines, nextIdx)
            return KaraokeClassicSlotState(
                topLineIndex = topIdx,
                bottomLineIndex = bottomIdx,
                primaryLineIndex = -1,
                countdownTargetIndex = if (timeToNext in 1L..KTV_COUNTDOWN_WINDOW_MS) nextIdx else -1,
                countdownRemainingMs = timeToNext.coerceAtLeast(0L),
                isLineTimedMode = false,
            )
        }

        // 3.5s <= gap < 5s: hold the previous phrase's final 2 lines together, then swap at T-3.5s (countdown on Top-Left)
        if (gapMs >= KTV_COUNTDOWN_WINDOW_MS) {
            if (timeToNext <= KTV_COUNTDOWN_WINDOW_MS) {
                val (topIdx, bottomIdx) = computeAlternatingSlotsForLine(lines, nextIdx)
                return KaraokeClassicSlotState(
                    topLineIndex = topIdx,
                    bottomLineIndex = bottomIdx,
                    primaryLineIndex = -1,
                    countdownTargetIndex = if (timeToNext in 1L..KTV_COUNTDOWN_WINDOW_MS) nextIdx else -1,
                    countdownRemainingMs = timeToNext.coerceAtLeast(0L),
                    isLineTimedMode = false,
                )
            }
            val (phraseStart, phraseEnd) = computeKaraokePhraseBounds(lines, prevIdx)
            val (topIdx, bottomIdx) = computeSlotsForPhraseAtTime(lines, phraseStart, phraseEnd, adjustedPosMs)
            return KaraokeClassicSlotState(
                topLineIndex = topIdx,
                bottomLineIndex = bottomIdx,
                primaryLineIndex = prevIdx,
                isLineTimedMode = false,
            )
        }

        // Normal short gap (< 3.5s): keep just-sung line + next line using stable phrase slot assignment (no countdown)
        val (phraseStart, phraseEnd) = computeKaraokePhraseBounds(lines, prevIdx)
        val (topIdx, bottomIdx) = computeSlotsForPhraseAtTime(lines, phraseStart, phraseEnd, adjustedPosMs)
        return KaraokeClassicSlotState(
            topLineIndex = topIdx,
            bottomLineIndex = bottomIdx,
            primaryLineIndex = prevIdx,
            countdownTargetIndex = -1,
            countdownRemainingMs = 0L,
            isLineTimedMode = false,
        )
    }

    return KaraokeClassicSlotState(isLineTimedMode = false)
}

@Composable
fun MvKaraokeClassicStage(
    document: TtmlDocument,
    positionMsFlow: StateFlow<Long>,
    lyricOffsetMs: Long,
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    karaokeFontSizeSp: Float,
    karaokeTranslationFontSizeSp: Float,
    karaokeRubyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_RUBY_FONT_SIZE_SP,
    karaokeFontWeight: Int,
    karaokeBorderWidthDp: Float,
    karaokeSungBorderColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_SUNG_BORDER_COLOR_ARGB,
    karaokeUnsungBorderColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_UNSUNG_BORDER_COLOR_ARGB,
    karaokeRubySpacingDp: Float,
    karaokeRubyPosition: RubyPosition,
    karaokeColorSource: KaraokeColorSource,
    karaokeEnhancedColorContrast: Boolean = false,
    karaokeCustomColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB,
    karaokeOverflowMode: KaraokeOverflowMode = KaraokeOverflowMode.WRAP,
    karaokeCountdownStyle: KaraokeCountdownStyle = KaraokeCountdownStyle.STAR,
    karaokeCountdownScale: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_SCALE,
    karaokeCountdownBorderWidthDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    karaokeCountdownColorSource: KaraokeCountdownColorSource = KaraokeCountdownColorSource.FOLLOW_KARAOKE,
    karaokeCountdownCustomColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    globalMonetEnabled: Boolean,
    globalMonetSource: MonetColorSource,
    coverColors: com.example.ui.theme.ExtractedCoverColors? = null,
    palette: LyricThemePalette,
    controlsVisible: Boolean,
    controlsStacked: Boolean = false,
    isPlaying: Boolean = true,
    trackTitle: String = "",
    trackArtist: String = "",
    modifier: Modifier = Modifier,
    lineTimedFallback: (@Composable () -> Unit)? = null,
    lineTimedFallbackWithDocument: (@Composable (TtmlDocument) -> Unit)? = null,
    onOccupiedBoundsChanged: (List<Rect>) -> Unit = {},
) {
    val context = LocalContext.current
    val isDarkTheme = LocalIsDarkTheme.current
    val rawPos by positionMsFlow.collectAsStateWithLifecycle()
    val adjustedPos = (rawPos + lyricOffsetMs).coerceAtLeast(0L)
    val smoothPosMsState = rememberSmoothPlaybackPositionMs(
        rawPosMs = rawPos,
        isPlaying = isPlaying,
    )
    val latestOffsetMs by rememberUpdatedState(lyricOffsetMs)
    val smoothAdjustedPosProvider = remember(smoothPosMsState) {
        { (smoothPosMsState.doubleValue + latestOffsetMs.toDouble()).coerceAtLeast(0.0) }
    }

    val allLines = document.lines
    val singableLines = remember(allLines) { filterKaraokeSingableLines(allLines) }
    val infoCardsResult = remember(allLines, singableLines, trackTitle, trackArtist, document.metadata.title, document.metadata.artist) {
        computeKaraokeInfoCardsWithCoverage(
            allLines = allLines,
            singableLines = singableLines,
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            metadataTitle = document.metadata.title,
            metadataArtist = document.metadata.artist,
        )
    }
    val infoCards = infoCardsResult.cards
    val lines = remember(allLines, singableLines, infoCardsResult.coveredLineIndices) {
        resolveKaraokeDisplayLines(
            allLines = allLines,
            singableLines = singableLines,
            coveredLineIndices = infoCardsResult.coveredLineIndices,
        )
    }
    val slotState = remember(lines, adjustedPos) {
        computeKaraokeClassicSlots(lines, adjustedPos)
    }
    val activeInfoCard = infoCards.firstOrNull { adjustedPos in it.displayStartMs until it.displayEndMs }
    var lastDisplayedInfoCard by remember(lines) { mutableStateOf<KaraokeIntroCardData?>(null) }
    if (activeInfoCard != null) {
        lastDisplayedInfoCard = activeInfoCard
    }
    val showInfoCard = activeInfoCard != null
    val forceHideSlotsInstant = showInfoCard && activeInfoCard.displayStartMs == 0L
    val lineTimedDocument = remember(document, lines, infoCardsResult.coveredLineIndices) {
        if (infoCardsResult.coveredLineIndices.isEmpty()) document else document.copy(lines = lines)
    }
    val lineTimedAlphaTarget = if (showInfoCard) 0f else 1f
    val lineTimedFallbackAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = lineTimedAlphaTarget,
        animationSpec = tween(
            durationMillis = if (forceHideSlotsInstant) 0 else 280,
            easing = LinearOutSlowInEasing,
        ),
        label = "ktv_line_timed_card_fade",
    )

    val heroFontSp = karaokeFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
    )
    val clampedTranslationSp = karaokeTranslationFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
    )
    val clampedRubySp = karaokeRubyFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_KARAOKE_RUBY_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_KARAOKE_RUBY_FONT_SIZE_SP,
    )
    val clampedBorderDp = karaokeBorderWidthDp.coerceIn(
        StylePreferencesRepository.MIN_KARAOKE_BORDER_WIDTH_DP,
        StylePreferencesRepository.MAX_KARAOKE_BORDER_WIDTH_DP,
    )
    val sungBorderColor = remember(karaokeSungBorderColorArgb) {
        Color(karaokeSungBorderColorArgb or 0xFF000000.toInt())
    }
    val unsungBorderColor = remember(karaokeUnsungBorderColorArgb) {
        Color(karaokeUnsungBorderColorArgb or 0xFF000000.toInt())
    }
    val baseWeight = remember(karaokeFontWeight) { FontWeight(karaokeFontWeight.coerceIn(100, 900)) }
    val rubyWeight = remember(karaokeFontWeight) {
        FontWeight((karaokeFontWeight.coerceIn(100, 900) - 100).coerceIn(100, 800))
    }

    // Pure solid fill color (NO gradient) resolved from Karaoke color source selector.
    // Enhanced contrast reuses the exact same vibrant hue-preserving sweep color algorithm
    // (LyricStylePresets.sweepAccentColor / CoverPaletteExtractor.ensureVibrantSweepColor)
    // as the Lyrics page and Cover mini lyrics.
    val rawCoverPalette = remember(coverColors, palette, isDarkTheme) {
        if (coverColors != null) {
            LyricStylePresets.resolve(LyricPresetId.COVER_DYNAMIC, coverColors, isDark = isDarkTheme)
        } else {
            palette
        }
    }
    val coverSolidColor = remember(rawCoverPalette, karaokeEnhancedColorContrast) {
        if (karaokeEnhancedColorContrast) {
            rawCoverPalette.sweepAccentColor
        } else {
            rawCoverPalette.activeStart
        }
    }
    val rawSystemColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(context, isDarkTheme) {
            val scheme = if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme.primary
        }
    } else {
        MaterialTheme.colorScheme.primary
    }
    val systemSolidColor = remember(rawSystemColor, isDarkTheme, karaokeEnhancedColorContrast) {
        if (karaokeEnhancedColorContrast) {
            CoverPaletteExtractor.ensureVibrantSweepColor(
                baseColor = rawSystemColor,
                isDark = isDarkTheme,
            )
        } else {
            rawSystemColor
        }
    }
    val playerSolidColor = remember(palette, karaokeEnhancedColorContrast) {
        if (karaokeEnhancedColorContrast) {
            palette.sweepAccentColor
        } else {
            palette.activeStart
        }
    }
    val fillColor = remember(
        karaokeColorSource,
        karaokeCustomColorArgb,
        coverSolidColor,
        systemSolidColor,
        playerSolidColor,
    ) {
        when (karaokeColorSource) {
            KaraokeColorSource.COVER -> coverSolidColor
            KaraokeColorSource.SYSTEM -> systemSolidColor
            KaraokeColorSource.CUSTOM -> Color(karaokeCustomColorArgb or 0xFF000000.toInt())
            KaraokeColorSource.FOLLOW_GLOBAL -> playerSolidColor
        }
    }
    val countdownFillColor = remember(
        karaokeCountdownColorSource,
        karaokeCountdownCustomColorArgb,
        fillColor,
        coverSolidColor,
        systemSolidColor,
    ) {
        when (karaokeCountdownColorSource) {
            KaraokeCountdownColorSource.FOLLOW_KARAOKE -> fillColor
            KaraokeCountdownColorSource.COVER -> coverSolidColor
            KaraokeCountdownColorSource.SYSTEM -> systemSolidColor
            KaraokeCountdownColorSource.CUSTOM -> Color(karaokeCountdownCustomColorArgb or 0xFF000000.toInt())
        }
    }

    // GPU-accelerated smooth vertical elevation/descent in sync with the bottom bar (no relayout stutter)
    // Compensates for the tighter 22dp resting bottom margin so lifted lyrics preserve clean bar clearance
    val targetSubtitleLiftDp = if (controlsVisible) {
        if (controlsStacked) 150.dp else 86.dp
    } else {
        0.dp
    }
    val subtitleLiftDp by animateDpAsState(
        targetValue = targetSubtitleLiftDp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 260f),
        label = "ktv_subtitle_lift",
    )

    val density = LocalDensity.current
    val padStartPx = with(density) { 28.dp.toPx() }
    val padTopPx = with(density) { 16.dp.toPx() }
    val targetLiftPx = with(density) { targetSubtitleLiftDp.toPx() }

    val latestOnOccupiedBoundsChanged by rememberUpdatedState(onOccupiedBoundsChanged)
    var outerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var innerStageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var staticStageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val occupiedLocalBounds = remember { androidx.compose.runtime.mutableStateMapOf<Int, Rect>() }

    val emitOccupiedBounds: () -> Unit = {
        val activeKeys = if (showInfoCard) {
            listOf(2)
        } else if (slotState.isLineTimedMode) {
            emptyList()
        } else {
            buildList {
                if (slotState.topLineIndex >= 0) add(0)
                if (slotState.bottomLineIndex >= 0) add(1)
            }
        }
        val rects = activeKeys.mapNotNull { key ->
            val liftOffsetPx = if (key == 2) 0f else targetLiftPx
            occupiedLocalBounds[key]?.takeIf { !it.isEmpty }?.translate(
                translateX = outerOriginInRoot.x + padStartPx,
                translateY = outerOriginInRoot.y + padTopPx - liftOffsetPx,
            )
        }
        latestOnOccupiedBoundsChanged(rects)
    }

    LaunchedEffect(
        showInfoCard,
        slotState.isLineTimedMode,
        slotState.topLineIndex,
        slotState.bottomLineIndex,
        outerOriginInRoot,
        targetLiftPx,
    ) {
        emitOccupiedBounds()
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            latestOnOccupiedBoundsChanged(emptyList())
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                outerOriginInRoot = coords.positionInRoot()
            }
            .testTag("mv_karaoke_classic_stage"),
    ) {
        val stageMaxHeight = maxHeight
        val isCompactStage = stageMaxHeight < 300.dp
        val availableLineWidthDp = (maxWidth - 56.dp).coerceAtLeast(120.dp)

        AnimatedContent(
            targetState = slotState.isLineTimedMode,
            transitionSpec = {
                (fadeIn(tween(KTV_FADE_IN_MS, easing = LinearOutSlowInEasing)) togetherWith
                    fadeOut(tween(KTV_FADE_OUT_MS, easing = FastOutLinearInEasing)))
                    .using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier.fillMaxSize(),
            label = "ktv_layout_mode_fade",
        ) { isLineTimed ->
            if (isLineTimed && (lineTimedFallbackWithDocument != null || lineTimedFallback != null)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (forceHideSlotsInstant) 0f else lineTimedFallbackAlpha
                        },
                ) {
                    if (lineTimedFallbackWithDocument != null) {
                        lineTimedFallbackWithDocument(lineTimedDocument)
                    } else {
                        lineTimedFallback?.invoke()
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 20.dp)
                            .graphicsLayer {
                                translationY = -subtitleLiftDp.toPx()
                            }
                            .onGloballyPositioned { coords ->
                                innerStageCoords = coords
                            },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                    if (isLineTimed) {
                        // Fallback centered line-timed display if no default stage lambda is supplied
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (isCompactStage) 0.dp else 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (isCompactStage) 10.dp else 16.dp),
                        ) {
                            KaraokeFadeSlot(
                                targetLineIndex = slotState.topLineIndex,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth(),
                            ) { idx ->
                                val line = lines.getOrNull(idx)
                                if (line != null) {
                                    KaraokeClassicLineBlock(
                                        line = line,
                                        lineIndex = idx,
                                        allLines = lines,
                                        adjustedPosMs = adjustedPos,
                                        isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                                        isLineTimedCentered = true,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        showRuby = showRuby,
                                        showTranslation = showTranslation,
                                        showAgentLabel = showAgentLabel,
                                        rubyPosition = karaokeRubyPosition,
                                        heroFontSp = heroFontSp,
                                        translationFontSp = clampedTranslationSp,
                                        rubyFontSp = clampedRubySp,
                                        borderWidthDp = clampedBorderDp,
                                        sungBorderColor = sungBorderColor,
                                        unsungBorderColor = unsungBorderColor,
                                        rubySpacingDp = karaokeRubySpacingDp,
                                        baseWeight = baseWeight,
                                        rubyWeight = rubyWeight,
                                        fillColor = fillColor,
                                        showCountdownStars = false,
                                        countdownRemainingMs = 0L,
                                        overflowMode = karaokeOverflowMode,
                                        availableLineWidthDp = availableLineWidthDp,
                                        countdownStyle = karaokeCountdownStyle,
                                        countdownScale = karaokeCountdownScale,
                                        countdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                                        sweepBlurDp = sweepBlurDp,
                                        sweepFeatherDp = sweepFeatherDp,
                                        smoothPosMsProvider = smoothAdjustedPosProvider,
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(1.dp))
                                }
                            }

                            KaraokeFadeSlot(
                                targetLineIndex = slotState.bottomLineIndex,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth(),
                            ) { idx ->
                                val nextLine = lines.getOrNull(idx)
                                if (nextLine != null) {
                                    KaraokeClassicLineBlock(
                                        line = nextLine,
                                        lineIndex = idx,
                                        allLines = lines,
                                        adjustedPosMs = adjustedPos,
                                        isActiveSlot = false,
                                        isLineTimedCentered = true,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        showRuby = showRuby,
                                        showTranslation = showTranslation,
                                        showAgentLabel = showAgentLabel,
                                        rubyPosition = karaokeRubyPosition,
                                        heroFontSp = heroFontSp * 0.72f,
                                        translationFontSp = clampedTranslationSp * 0.72f,
                                        rubyFontSp = clampedRubySp * 0.72f,
                                        borderWidthDp = clampedBorderDp * 0.85f,
                                        sungBorderColor = sungBorderColor,
                                        unsungBorderColor = unsungBorderColor,
                                        rubySpacingDp = karaokeRubySpacingDp,
                                        baseWeight = baseWeight,
                                        rubyWeight = rubyWeight,
                                        fillColor = fillColor,
                                        showCountdownStars = false,
                                        countdownRemainingMs = 0L,
                                        previewAlpha = 0.76f,
                                        overflowMode = karaokeOverflowMode,
                                        availableLineWidthDp = availableLineWidthDp,
                                        countdownStyle = karaokeCountdownStyle,
                                        countdownScale = karaokeCountdownScale,
                                        countdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                                        sweepBlurDp = sweepBlurDp,
                                        sweepFeatherDp = sweepFeatherDp,
                                        smoothPosMsProvider = smoothAdjustedPosProvider,
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(1.dp))
                                }
                            }
                        }
                    } else {
                        // Word-timed lyrics: classic alternating Left / Right; both lines stay at phrase end so they disappear together
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (isCompactStage) 0.dp else 2.dp)
                                .graphicsLayer {
                                    alpha = if (showInfoCard) 0f else 1f
                                },
                            verticalArrangement = Arrangement.spacedBy(if (isCompactStage) 12.dp else 22.dp),
                        ) {
                            // Slot 0: ALWAYS Left-aligned (index 0 + every countdown line + alternating even offsets)
                            KaraokeFadeSlot(
                                targetLineIndex = if (showInfoCard) -1 else slotState.topLineIndex,
                                resetKey = lines,
                                forceHideInstant = forceHideSlotsInstant,
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.fillMaxWidth(),
                            ) { idx ->
                                val line = lines.getOrNull(idx)
                                if (line != null) {
                                    androidx.compose.runtime.DisposableEffect(idx) {
                                        onDispose {
                                            if (occupiedLocalBounds.remove(0) != null) {
                                                emitOccupiedBounds()
                                            }
                                        }
                                    }
                                    KaraokeClassicLineBlock(
                                        line = line,
                                        lineIndex = idx,
                                        allLines = lines,
                                        adjustedPosMs = adjustedPos,
                                        isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                                        isLineTimedCentered = false,
                                        horizontalAlignment = Alignment.Start,
                                        showRuby = showRuby,
                                        showTranslation = showTranslation,
                                        showAgentLabel = showAgentLabel,
                                        rubyPosition = karaokeRubyPosition,
                                        heroFontSp = heroFontSp,
                                        translationFontSp = clampedTranslationSp,
                                        rubyFontSp = clampedRubySp,
                                        borderWidthDp = clampedBorderDp,
                                        sungBorderColor = sungBorderColor,
                                        unsungBorderColor = unsungBorderColor,
                                        rubySpacingDp = karaokeRubySpacingDp,
                                        baseWeight = baseWeight,
                                        rubyWeight = rubyWeight,
                                        fillColor = fillColor,
                                        showCountdownStars = slotState.countdownTargetIndex == idx,
                                        countdownRemainingMs = if (slotState.countdownTargetIndex == idx) slotState.countdownRemainingMs else 0L,
                                        overflowMode = karaokeOverflowMode,
                                        availableLineWidthDp = availableLineWidthDp,
                                        countdownStyle = karaokeCountdownStyle,
                                        countdownScale = karaokeCountdownScale,
                                        countdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                                        countdownFillColor = countdownFillColor,
                                        sweepBlurDp = sweepBlurDp,
                                        sweepFeatherDp = sweepFeatherDp,
                                        smoothPosMsProvider = smoothAdjustedPosProvider,
                                        modifier = Modifier.onGloballyPositioned { childCoords ->
                                            val stageCoords = innerStageCoords
                                            if (stageCoords != null && stageCoords.isAttached && childCoords.isAttached) {
                                                occupiedLocalBounds[0] = stageCoords.localBoundingBoxOf(childCoords, clipBounds = false)
                                                emitOccupiedBounds()
                                            }
                                        },
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(1.dp))
                                }
                            }

                            // Slot 1: ALWAYS Right-aligned (never displays countdown stars)
                            KaraokeFadeSlot(
                                targetLineIndex = if (showInfoCard) -1 else slotState.bottomLineIndex,
                                resetKey = lines,
                                forceHideInstant = forceHideSlotsInstant,
                                contentAlignment = Alignment.CenterEnd,
                                modifier = Modifier.fillMaxWidth(),
                            ) { idx ->
                                val line = lines.getOrNull(idx)
                                if (line != null) {
                                    androidx.compose.runtime.DisposableEffect(idx) {
                                        onDispose {
                                            if (occupiedLocalBounds.remove(1) != null) {
                                                emitOccupiedBounds()
                                            }
                                        }
                                    }
                                    KaraokeClassicLineBlock(
                                        line = line,
                                        lineIndex = idx,
                                        allLines = lines,
                                        adjustedPosMs = adjustedPos,
                                        isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                                        isLineTimedCentered = false,
                                        horizontalAlignment = Alignment.End,
                                        showRuby = showRuby,
                                        showTranslation = showTranslation,
                                        showAgentLabel = showAgentLabel,
                                        rubyPosition = karaokeRubyPosition,
                                        heroFontSp = heroFontSp,
                                        translationFontSp = clampedTranslationSp,
                                        rubyFontSp = clampedRubySp,
                                        borderWidthDp = clampedBorderDp,
                                        sungBorderColor = sungBorderColor,
                                        unsungBorderColor = unsungBorderColor,
                                        rubySpacingDp = karaokeRubySpacingDp,
                                        baseWeight = baseWeight,
                                        rubyWeight = rubyWeight,
                                        fillColor = fillColor,
                                        showCountdownStars = false,
                                        countdownRemainingMs = 0L,
                                        overflowMode = karaokeOverflowMode,
                                        availableLineWidthDp = availableLineWidthDp,
                                        countdownStyle = karaokeCountdownStyle,
                                        countdownScale = karaokeCountdownScale,
                                        countdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                                        sweepBlurDp = sweepBlurDp,
                                        sweepFeatherDp = sweepFeatherDp,
                                        smoothPosMsProvider = smoothAdjustedPosProvider,
                                        modifier = Modifier.onGloballyPositioned { childCoords ->
                                            val stageCoords = innerStageCoords
                                            if (stageCoords != null && stageCoords.isAttached && childCoords.isAttached) {
                                                occupiedLocalBounds[1] = stageCoords.localBoundingBoxOf(childCoords, clipBounds = false)
                                                emitOccupiedBounds()
                                            }
                                        },
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(1.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Static, un-lifted info card overlay shared by both word-timed and line-timed Karaoke lyrics
        val isNarrowStage = maxWidth < 520.dp
        val isPortraitStage = maxHeight > maxWidth
        val introOuterHorizontalPad = when {
            isPortraitStage && isNarrowStage -> 16.dp
            isPortraitStage -> 20.dp
            isNarrowStage -> 16.dp
            else -> 28.dp
        }
        val introInnerHorizontalPad = when {
            isPortraitStage -> 0.dp
            isNarrowStage -> 4.dp
            else -> 20.dp
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = introOuterHorizontalPad,
                    end = introOuterHorizontalPad,
                    top = 16.dp,
                    bottom = if (isNarrowStage) 16.dp else 20.dp,
                )
                .onGloballyPositioned { coords ->
                    staticStageCoords = coords
                },
        ) {
            AnimatedVisibility(
                visible = showInfoCard,
                enter = fadeIn(tween(420, easing = LinearOutSlowInEasing)) +
                    scaleIn(tween(420, easing = LinearOutSlowInEasing), initialScale = 0.96f),
                exit = fadeOut(tween(380, easing = FastOutLinearInEasing)) +
                    scaleOut(tween(380, easing = FastOutLinearInEasing), targetScale = 1.02f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = introInnerHorizontalPad),
            ) {
                val cardToShow = activeInfoCard ?: lastDisplayedInfoCard
                if (cardToShow != null) {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        onDispose {
                            if (occupiedLocalBounds.remove(2) != null) {
                                emitOccupiedBounds()
                            }
                        }
                    }
                    KaraokeIntroCard(
                        data = cardToShow,
                        accentColor = fillColor,
                        borderColor = unsungBorderColor,
                        borderWidthDp = clampedBorderDp,
                        heroFontSp = heroFontSp,
                        fontWeight = baseWeight,
                        isCompactStage = isCompactStage,
                        isPortraitStage = isPortraitStage,
                        modifier = Modifier.onGloballyPositioned { childCoords ->
                            val stageCoords = staticStageCoords
                            if (stageCoords != null && stageCoords.isAttached && childCoords.isAttached) {
                                occupiedLocalBounds[2] = stageCoords.localBoundingBoxOf(childCoords, clipBounds = false)
                                emitOccupiedBounds()
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun introTextVisualWidthEm(text: String): Float {
    var width = 0f
    for (ch in text) {
        width += when {
            ch == ' ' -> 0.34f
            ch == '\u3000' -> 1.00f
            ch.isWhitespace() -> 0.30f
            ch.code > 0x7F -> 1.04f
            ch in 'i'..'l' || ch == 'I' || ch == '!' || ch == '.' || ch == ',' || ch == ':' || ch == ';' || ch == '\'' -> 0.36f
            ch == 'W' || ch == 'M' || ch == 'm' || ch == 'w' -> 0.88f
            ch.isUpperCase() -> 0.72f
            else -> 0.58f
        }
    }
    return width
}

internal fun packKaraokeIntroCreditRows(
    credits: List<String>,
    maxRowEm: Float,
): List<List<String>> {
    if (credits.isEmpty()) return emptyList()
    val safeMaxEm = maxRowEm.coerceAtLeast(10f)
    val separatorEm = 2.8f // "  ·  "
    val rows = mutableListOf<List<String>>()
    var i = 0
    while (i < credits.size) {
        val current = credits[i]
        val next = credits.getOrNull(i + 1)
        if (next != null) {
            val combinedEm = introTextVisualWidthEm(current) + separatorEm + introTextVisualWidthEm(next)
            if (combinedEm <= safeMaxEm) {
                rows.add(listOf(current, next))
                i += 2
                continue
            }
        }
        rows.add(listOf(current))
        i += 1
    }
    return rows
}

internal fun wrapTextPreferringSpaces(
    text: String,
    maxWidth: Float,
    measureWidth: (String) -> Float,
): List<String> {
    if (text.isEmpty()) return emptyList()
    if (maxWidth <= 0f || measureWidth(text) <= maxWidth) return listOf(text)

    data class Chunk(val text: String, val isSpace: Boolean)

    val chunks = mutableListOf<Chunk>()
    var i = 0
    while (i < text.length) {
        val isWs = text[i] == ' ' || text[i] == '\u3000' || text[i].isWhitespace()
        val start = i
        while (i < text.length && (text[i] == ' ' || text[i] == '\u3000' || text[i].isWhitespace()) == isWs) {
            i++
        }
        chunks.add(Chunk(text.substring(start, i), isWs))
    }

    val lines = mutableListOf<String>()
    val current = StringBuilder()
    val pendingSpaces = StringBuilder()

    fun flushLine() {
        if (current.isNotEmpty()) {
            lines.add(current.toString())
            current.clear()
        }
        pendingSpaces.clear()
    }

    for (chunk in chunks) {
        if (chunk.isSpace) {
            if (current.isNotEmpty()) {
                pendingSpaces.append(chunk.text)
            }
            continue
        }

        val candidate = if (current.isNotEmpty()) {
            "${current}${pendingSpaces}${chunk.text}"
        } else {
            chunk.text
        }
        if (current.isNotEmpty() && measureWidth(candidate) <= maxWidth) {
            current.append(pendingSpaces).append(chunk.text)
            pendingSpaces.clear()
        } else {
            if (current.isNotEmpty()) {
                flushLine()
            }
            if (measureWidth(chunk.text) <= maxWidth) {
                current.append(chunk.text)
            } else {
                val units = splitIntoFloatUnits(chunk.text)
                for (unit in units) {
                    val unitCandidate = "${current}${unit.text}"
                    if (current.isNotEmpty() && measureWidth(unitCandidate) > maxWidth) {
                        flushLine()
                    }
                    current.append(unit.text)
                }
            }
        }
    }

    flushLine()
    return if (lines.isEmpty()) listOf(text) else lines
}

internal data class KaraokeIntroCardLayoutMetrics(
    val titleSp: Float,
    val versionSp: Float,
    val artistSp: Float,
    val tieInSp: Float,
    val creditSp: Float,
    val sectionGapDp: Float,
    val creditGapDp: Float,
    val fitScale: Float,
    val creditRows: List<List<String>>,
)

internal fun computeKaraokeIntroCardLayoutMetrics(
    data: KaraokeIntroCardData,
    heroFontSp: Float,
    isCompactStage: Boolean,
    availableWidthDp: Float,
    availableHeightDp: Float,
    fontScale: Float = 1f,
): KaraokeIntroCardLayoutMetrics {
    val safeWidthDp = availableWidthDp.coerceAtLeast(160f)
    val safeFontScale = fontScale.coerceIn(0.8f, 2.0f)
    val isNarrowWidth = safeWidthDp < 520f

    val baseTitleSp = (heroFontSp * if (isCompactStage) 0.78f else if (isNarrowWidth) 0.76f else 0.92f)
        .coerceIn(22f, 64f)
    val baseVersionSp = (baseTitleSp * 0.36f).coerceIn(11f, 20f)
    val baseArtistSp = (baseTitleSp * 0.44f).coerceIn(13f, 26f)
    val baseCreditSp = (baseTitleSp * 0.34f).coerceIn(11f, 20f)
    val baseTieInSp = (baseCreditSp * 1.05f).coerceIn(11f, 22f)
    val baseSectionGapDp = if (isCompactStage) 8f else 12f
    val baseCreditGapDp = 4f
    val titleVersionGapDp = if (isCompactStage) 2f else 4f

    val effectiveWidthDp = (safeWidthDp * if (isNarrowWidth) 0.97f else 0.94f).coerceAtLeast(120f)
    val maxRowEmForPairing = effectiveWidthDp / (baseCreditSp * safeFontScale).coerceAtLeast(8f)
    val creditRows = packKaraokeIntroCreditRows(
        credits = data.credits,
        maxRowEm = if (isNarrowWidth) maxRowEmForPairing * 0.94f else maxRowEmForPairing,
    )
    val joinedCreditRows = creditRows.map { it.joinToString(separator = "  ·  ") }

    fun estimateWrappedLines(text: String, sp: Float, preferSpaceBreaks: Boolean = false): Int {
        if (text.isEmpty()) return 0
        if (preferSpaceBreaks && text.any { it == ' ' || it == '\u3000' || it.isWhitespace() }) {
            return wrapTextPreferringSpaces(
                text = text,
                maxWidth = effectiveWidthDp,
                measureWidth = { s -> introTextVisualWidthEm(s) * sp * safeFontScale * 1.08f },
            ).size.coerceAtLeast(1)
        }
        val lineWidthPxEm = introTextVisualWidthEm(text) * sp * safeFontScale * 1.08f
        return kotlin.math.ceil((lineWidthPxEm / effectiveWidthDp).toDouble()).toInt().coerceAtLeast(1)
    }

    fun buildMetrics(scale: Float): KaraokeIntroCardLayoutMetrics {
        val clampedScale = scale.coerceIn(0.45f, 1.0f)
        val titleSp = (baseTitleSp * clampedScale).coerceAtLeast(minOf(baseTitleSp, 18f))
        val versionSp = (baseVersionSp * clampedScale).coerceAtLeast(minOf(baseVersionSp, 10f))
        val artistSp = (baseArtistSp * clampedScale).coerceAtLeast(minOf(baseArtistSp, 12f))
        val creditSp = (baseCreditSp * clampedScale).coerceAtLeast(minOf(baseCreditSp, 9.5f))
        val tieInSp = (baseTieInSp * clampedScale).coerceAtLeast(minOf(baseTieInSp, 10f))
        val sectionGapDp = (baseSectionGapDp * clampedScale).coerceAtLeast(4f)
        val creditGapDp = (baseCreditGapDp * clampedScale).coerceAtLeast(2f)
        return KaraokeIntroCardLayoutMetrics(
            titleSp = titleSp,
            versionSp = versionSp,
            artistSp = artistSp,
            tieInSp = tieInSp,
            creditSp = creditSp,
            sectionGapDp = sectionGapDp,
            creditGapDp = creditGapDp,
            fitScale = clampedScale,
            creditRows = creditRows,
        )
    }

    fun estimateTotalHeightDp(m: KaraokeIntroCardLayoutMetrics): Float {
        var sectionCount = 1 // accent divider bar
        var height = 3f // accent divider bar height

        val hasTitleBlock = data.title.isNotEmpty() || data.versionNote.isNotEmpty()
        if (hasTitleBlock) {
            sectionCount++
            if (data.title.isNotEmpty()) {
                height += estimateWrappedLines(data.title, m.titleSp, preferSpaceBreaks = true) * m.titleSp * safeFontScale * 1.22f
            }
            if (data.versionNote.isNotEmpty()) {
                height += estimateWrappedLines(data.versionNote, m.versionSp) * m.versionSp * safeFontScale * 1.32f
            }
            if (data.title.isNotEmpty() && data.versionNote.isNotEmpty()) {
                height += titleVersionGapDp * m.fitScale
            }
        }
        if (data.artist.isNotEmpty()) {
            sectionCount++
            height += estimateWrappedLines(data.artist, m.artistSp) * m.artistSp * safeFontScale * 1.28f
        }
        if (data.tieInNote.isNotEmpty()) {
            sectionCount++
            height += estimateWrappedLines(data.tieInNote, m.tieInSp) * m.tieInSp * safeFontScale * 1.32f
        }
        if (joinedCreditRows.isNotEmpty()) {
            sectionCount++
            joinedCreditRows.forEachIndexed { idx, rowText ->
                height += estimateWrappedLines(rowText, m.creditSp) * m.creditSp * safeFontScale * 1.36f
                if (idx > 0) height += m.creditGapDp
            }
        }
        if (sectionCount > 1) {
            height += (sectionCount - 1) * m.sectionGapDp
        }
        return height
    }

    val unscaled = buildMetrics(1.0f)
    if (availableHeightDp <= 0f) return unscaled
    val maxAllowedHeightDp = availableHeightDp * 0.94f
    if (estimateTotalHeightDp(unscaled) <= maxAllowedHeightDp) return unscaled

    val minScale = 0.50f
    if (estimateTotalHeightDp(buildMetrics(minScale)) > maxAllowedHeightDp) {
        return buildMetrics(minScale)
    }

    var lo = minScale
    var hi = 1.0f
    repeat(12) {
        val mid = (lo + hi) * 0.5f
        if (estimateTotalHeightDp(buildMetrics(mid)) <= maxAllowedHeightDp) {
            lo = mid
        } else {
            hi = mid
        }
    }
    return buildMetrics(lo)
}

@Composable
private fun KaraokeIntroCard(
    data: KaraokeIntroCardData,
    accentColor: Color,
    borderColor: Color,
    borderWidthDp: Float,
    heroFontSp: Float,
    fontWeight: FontWeight,
    isCompactStage: Boolean,
    isPortraitStage: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val appFontFamily = LocalLyricFontFamily.current ?: FontFamily.Default
    val scrollState = rememberScrollState()

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .testTag("mv_karaoke_intro_card"),
    ) {
        val maxCardWidthDp = if (isPortraitStage) 960f else 760f
        val cardWidthDp = minOf(maxWidth.value, maxCardWidthDp)
        val cardHeightDp = if (constraints.hasBoundedHeight) maxHeight.value else 0f
        val metrics = remember(
            data,
            heroFontSp,
            isCompactStage,
            cardWidthDp,
            cardHeightDp,
            density.fontScale,
        ) {
            computeKaraokeIntroCardLayoutMetrics(
                data = data,
                heroFontSp = heroFontSp,
                isCompactStage = isCompactStage,
                availableWidthDp = cardWidthDp,
                availableHeightDp = cardHeightDp,
                fontScale = density.fontScale,
            )
        }
        val strokeWidthPx = remember(borderWidthDp, density, metrics.fitScale) {
            with(density) { (borderWidthDp * 1.15f * metrics.fitScale.coerceIn(0.65f, 1f)).dp.toPx() }
                .coerceIn(0f, 14f)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp),
            modifier = Modifier
                .widthIn(max = maxCardWidthDp.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(vertical = 2.dp),
        ) {
            if (data.title.isNotEmpty() || data.versionNote.isNotEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((if (isCompactStage) 2f else 4f * metrics.fitScale).dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (data.title.isNotEmpty()) {
                        val textMeasurer = rememberTextMeasurer()
                        val titleBaseStyle = remember(metrics.titleSp, fontWeight, appFontFamily) {
                            TextStyle(
                                fontFamily = appFontFamily,
                                fontSize = metrics.titleSp.sp,
                                fontWeight = fontWeight,
                                textAlign = TextAlign.Center,
                                lineHeight = (metrics.titleSp * 1.18f).sp,
                            )
                        }
                        val titleMaxWidthPx = remember(cardWidthDp, strokeWidthPx, density) {
                            (with(density) { cardWidthDp.dp.toPx() } - strokeWidthPx * 2f).coerceAtLeast(1f)
                        }
                        val displayTitle = remember(data.title, titleBaseStyle, titleMaxWidthPx, textMeasurer) {
                            val hasSpace = data.title.any { it == ' ' || it == '\u3000' || it.isWhitespace() }
                            if (!hasSpace) {
                                data.title
                            } else {
                                wrapTextPreferringSpaces(
                                    text = data.title,
                                    maxWidth = titleMaxWidthPx,
                                    measureWidth = { chunk ->
                                        textMeasurer.measure(
                                            text = chunk,
                                            style = titleBaseStyle,
                                            maxLines = 1,
                                            softWrap = false,
                                        ).size.width.toFloat()
                                    },
                                ).joinToString(separator = "\n")
                            }
                        }
                        Box(contentAlignment = Alignment.Center) {
                            if (strokeWidthPx > 0.25f) {
                                Text(
                                    text = displayTitle,
                                    style = titleBaseStyle.copy(
                                        drawStyle = Stroke(
                                            width = strokeWidthPx,
                                            join = StrokeJoin.Round,
                                            cap = StrokeCap.Round,
                                        ),
                                    ),
                                    color = borderColor.copy(alpha = 0.94f),
                                )
                            }
                            Text(
                                text = displayTitle,
                                style = titleBaseStyle.copy(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.45f),
                                        offset = Offset(0f, 3f),
                                        blurRadius = 10f,
                                    ),
                                ),
                                color = Color.White,
                            )
                        }
                    }
                    if (data.versionNote.isNotEmpty()) {
                        Text(
                            text = data.versionNote,
                            style = TextStyle(
                                fontFamily = appFontFamily,
                                fontSize = metrics.versionSp.sp,
                                lineHeight = (metrics.versionSp * 1.28f).sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.4.sp,
                                textAlign = TextAlign.Center,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.68f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f,
                                ),
                            ),
                            color = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.testTag("mv_karaoke_intro_version_note"),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(if (isCompactStage) 52.dp else 72.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )

            if (data.artist.isNotEmpty()) {
                Text(
                    text = data.artist,
                    style = TextStyle(
                        fontFamily = appFontFamily,
                        fontSize = metrics.artistSp.sp,
                        lineHeight = (metrics.artistSp * 1.26f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.65f),
                            offset = Offset(0f, 2f),
                            blurRadius = 8f,
                        ),
                    ),
                    color = Color.White.copy(alpha = 0.94f),
                )
            }

            if (data.tieInNote.isNotEmpty()) {
                Text(
                    text = data.tieInNote,
                    style = TextStyle(
                        fontFamily = appFontFamily,
                        fontSize = metrics.tieInSp.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        lineHeight = (metrics.tieInSp * 1.28f).sp,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.72f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 6f,
                        ),
                    ),
                    color = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.testTag("mv_karaoke_intro_tiein"),
                )
            }

            if (metrics.creditRows.isNotEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(metrics.creditGapDp.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    metrics.creditRows.forEach { rowItems ->
                        Text(
                            text = rowItems.joinToString(separator = "  ·  "),
                            style = TextStyle(
                                fontFamily = appFontFamily,
                                fontSize = metrics.creditSp.sp,
                                lineHeight = (metrics.creditSp * 1.32f).sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f,
                                ),
                            ),
                            color = Color.White.copy(alpha = 0.84f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sequential fade-out -> swap -> fade-in container with offscreen compositing during transitions,
 * ensuring stroked KTV lyrics never overlap, ghost, or snap when switching lines.
 */
@Composable
private fun KaraokeFadeSlot(
    targetLineIndex: Int,
    contentAlignment: Alignment,
    modifier: Modifier = Modifier,
    resetKey: Any = Unit,
    forceHideInstant: Boolean = false,
    content: @Composable (Int) -> Unit,
) {
    var displayedIndex by remember(resetKey) { mutableIntStateOf(-1) }
    val alphaAnim = remember(resetKey) { Animatable(0f) }

    LaunchedEffect(targetLineIndex, resetKey, forceHideInstant) {
        if (forceHideInstant) {
            alphaAnim.snapTo(0f)
            displayedIndex = -1
            return@LaunchedEffect
        }
        if (targetLineIndex == displayedIndex) {
            if (targetLineIndex >= 0 && alphaAnim.value < 0.999f) {
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = KTV_FADE_IN_MS, easing = LinearOutSlowInEasing),
                )
            }
            return@LaunchedEffect
        }
        if (displayedIndex >= 0 && alphaAnim.value > 0.005f) {
            alphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = KTV_FADE_OUT_MS, easing = FastOutLinearInEasing),
            )
        } else {
            alphaAnim.snapTo(0f)
        }
        displayedIndex = targetLineIndex
        if (targetLineIndex >= 0) {
            alphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = KTV_FADE_IN_MS, easing = LinearOutSlowInEasing),
            )
        }
    }

    KaraokeFloatingHeightSlot(
        modifier = modifier,
        alignment = Alignment.Bottom,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val a = alphaAnim.value.coerceIn(0f, 1f)
                    alpha = a
                    compositingStrategy = if (a < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                },
            contentAlignment = contentAlignment,
        ) {
            content(displayedIndex)
        }
    }
}

/**
 * Unclipped spring-driven height container so karaoke lines smoothly float up or down whenever
 * content height changes (e.g. single vs wrapped lines, ruby, translation, countdown stars, or clearing).
 */
@Composable
private fun KaraokeFloatingHeightSlot(
    modifier: Modifier = Modifier,
    alignment: Alignment.Vertical = Alignment.Bottom,
    content: @Composable () -> Unit,
) {
    var measuredHeightPx by remember { mutableIntStateOf(-1) }
    var hasSnappedInitial by remember { mutableStateOf(false) }
    val animatedHeightPx = remember { Animatable(0f) }

    LaunchedEffect(measuredHeightPx) {
        if (measuredHeightPx < 0) return@LaunchedEffect
        if (!hasSnappedInitial) {
            hasSnappedInitial = true
            animatedHeightPx.snapTo(measuredHeightPx.toFloat())
        } else {
            animatedHeightPx.animateTo(
                targetValue = measuredHeightPx.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = 210f,
                    visibilityThreshold = 0.5f,
                ),
            )
        }
    }

    Layout(
        content = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (size.height != measuredHeightPx) {
                            measuredHeightPx = size.height
                        }
                    },
            ) {
                content()
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val targetH = placeables.maxOfOrNull { it.height } ?: 0
        val displayH = if (!hasSnappedInitial) {
            targetH
        } else {
            animatedHeightPx.value.roundToInt().coerceAtLeast(0)
        }
        layout(width, displayH) {
            placeables.forEach { placeable ->
                val y = alignment.align(placeable.height, displayH)
                placeable.placeRelative(0, y)
            }
        }
    }
}

internal fun expandWrapUnitsForKaraoke(
    segments: List<LyricSegment>,
    showRuby: Boolean,
    lineHasWordTiming: Boolean,
): List<LyricSegment> {
    val wsSplit = splitWhitespaceForWrap(segments)
    val shouldSplitText = !lineHasWordTiming || wsSplit.any { seg ->
        !seg.isWhitespace && !isBreakSpaceText(seg.text) && !(showRuby && !seg.ruby.isNullOrBlank()) && seg.text.length >= 8
    }
    if (!shouldSplitText) return wsSplit
    val out = ArrayList<LyricSegment>(wsSplit.size * 2)
    for (seg in wsSplit) {
        val hasVisibleRuby = showRuby && !seg.ruby.isNullOrBlank()
        if (seg.isWhitespace || isBreakSpaceText(seg.text) || hasVisibleRuby || seg.text.length <= 1) {
            out.add(seg)
            continue
        }
        if (lineHasWordTiming && seg.text.length < 8) {
            out.add(seg)
            continue
        }
        val units = splitIntoFloatUnits(seg.text)
        if (units.size <= 1) {
            out.add(seg)
            continue
        }
        val durMs = (seg.endMs - seg.startMs).coerceAtLeast(1L)
        for (u in units) {
            val uStart = seg.startMs + (durMs * u.startFrac).toLong()
            val uEnd = (seg.startMs + (durMs * u.endFrac).toLong()).coerceAtLeast(uStart)
            out.add(
                LyricSegment(
                    text = u.text,
                    startMs = uStart,
                    endMs = uEnd,
                    ruby = null,
                    isWhitespace = u.isWhitespace,
                ),
            )
        }
    }
    return out
}

@Composable
private fun KaraokeClassicLineBlock(
    line: LyricLine,
    lineIndex: Int,
    allLines: List<LyricLine>,
    adjustedPosMs: Long,
    isActiveSlot: Boolean,
    isLineTimedCentered: Boolean,
    horizontalAlignment: Alignment.Horizontal,
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    rubyPosition: RubyPosition,
    heroFontSp: Float,
    translationFontSp: Float,
    rubyFontSp: Float,
    borderWidthDp: Float,
    sungBorderColor: Color,
    unsungBorderColor: Color,
    rubySpacingDp: Float,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    fillColor: Color,
    showCountdownStars: Boolean,
    countdownRemainingMs: Long,
    previewAlpha: Float = 1f,
    overflowMode: KaraokeOverflowMode = KaraokeOverflowMode.WRAP,
    availableLineWidthDp: Dp = 640.dp,
    countdownStyle: KaraokeCountdownStyle = KaraokeCountdownStyle.STAR,
    countdownScale: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_SCALE,
    countdownBorderWidthDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    countdownFillColor: Color = fillColor,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    smoothPosMsProvider: () -> Double = { adjustedPosMs.toDouble() },
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val appFontFamily = LocalLyricFontFamily.current ?: FontFamily.Default
    val textMeasurer = rememberTextMeasurer()
    val lineHasRuby = showRuby && line.segments.any { it.hasRuby }
    val renderSegments = remember(line.segments) { splitWhitespaceForWrap(line.segments) }
    val wrapSegments = remember(renderSegments, showRuby, line.hasWordTiming, overflowMode) {
        if (overflowMode == KaraokeOverflowMode.WRAP || !line.hasWordTiming) {
            expandWrapUnitsForKaraoke(
                segments = renderSegments,
                showRuby = showRuby,
                lineHasWordTiming = line.hasWordTiming,
            )
        } else {
            renderSegments
        }
    }
    val baseStrokeWidthPx = remember(density, borderWidthDp) {
        if (borderWidthDp <= 0.05f) 0f else with(density) { borderWidthDp.dp.toPx() }.coerceIn(0.5f, 40f)
    }
    val availableWidthPx = remember(density, availableLineWidthDp) {
        with(density) { availableLineWidthDp.toPx() }
    }
    val widthFitScale = remember(
        textMeasurer,
        renderSegments,
        line.plainText,
        showRuby,
        lineHasRuby,
        isLineTimedCentered,
        heroFontSp,
        rubyFontSp,
        baseWeight,
        rubyWeight,
        baseStrokeWidthPx,
        availableWidthPx,
        overflowMode,
        density,
        appFontFamily,
    ) {
        if (overflowMode != KaraokeOverflowMode.SHRINK || availableWidthPx <= 0f) {
            1.0f
        } else {
            val fullBaseSp = (heroFontSp * 0.90f).coerceIn(18f, 160f)
            val fullRubySp = rubyFontSp.coerceIn(4f, 96f)
            val platformStyle = PlatformTextStyle(includeFontPadding = true)
            val lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None,
            )
            val fullRubyStyle = TextStyle(
                fontFamily = appFontFamily,
                fontSize = fullRubySp.sp,
                lineHeight = (fullRubySp * 1.32f).sp,
                fontWeight = rubyWeight,
                letterSpacing = 0.sp,
                platformStyle = platformStyle,
                lineHeightStyle = lineHeightStyle,
            )
            var scalableTextWidthPx = 0f
            var fixedPaddingPx = if (baseStrokeWidthPx > 0.1f) baseStrokeWidthPx else 0f

            if (isLineTimedCentered && !lineHasRuby) {
                val style = TextStyle(
                    fontFamily = appFontFamily,
                    fontSize = fullBaseSp.sp,
                    lineHeight = (fullBaseSp * 1.24f).sp,
                    fontWeight = baseWeight,
                    letterSpacing = 0.2.sp,
                    platformStyle = platformStyle,
                    lineHeightStyle = lineHeightStyle,
                )
                scalableTextWidthPx = textMeasurer.measure(
                    text = line.plainText,
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                ).size.width.toFloat()
            } else {
                val basePlainStyle = TextStyle(
                    fontFamily = appFontFamily,
                    fontSize = fullBaseSp.sp,
                    lineHeight = (fullBaseSp * 1.18f).sp,
                    fontWeight = baseWeight,
                    letterSpacing = 0.2.sp,
                    platformStyle = platformStyle,
                    lineHeightStyle = lineHeightStyle,
                )
                val baseRubyStyle = basePlainStyle.copy(letterSpacing = 0.sp)
                val atomBasePadPx = with(density) { 2.dp.toPx() }
                val atomRubyPadPx = with(density) { 4.dp.toPx() }
                val rubyOuterPadPx = with(density) { 4.dp.toPx() }

                renderSegments.forEach { segment ->
                    if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                        scalableTextWidthPx += textMeasurer.measure(
                            text = segment.text,
                            style = basePlainStyle,
                            maxLines = 1,
                            softWrap = false,
                        ).size.width.toFloat()
                    } else {
                        val hasSegRuby = showRuby && !segment.ruby.isNullOrBlank()
                        val bRawW = textMeasurer.measure(
                            text = segment.text,
                            style = if (hasSegRuby) baseRubyStyle else basePlainStyle,
                            maxLines = 1,
                            softWrap = false,
                        ).size.width.toFloat()
                        if (hasSegRuby) {
                            val rRawW = textMeasurer.measure(
                                text = segment.ruby.orEmpty(),
                                style = fullRubyStyle,
                                maxLines = 1,
                                softWrap = false,
                            ).size.width.toFloat()
                            if (bRawW + atomBasePadPx >= rRawW + atomRubyPadPx) {
                                scalableTextWidthPx += bRawW
                                fixedPaddingPx += atomBasePadPx + rubyOuterPadPx
                            } else {
                                scalableTextWidthPx += rRawW
                                fixedPaddingPx += atomRubyPadPx + rubyOuterPadPx
                            }
                        } else {
                            scalableTextWidthPx += bRawW
                            fixedPaddingPx += atomBasePadPx
                        }
                    }
                }
            }
            computeKaraokeWidthFitScale(
                measuredTextWidthPx = scalableTextWidthPx,
                fixedPaddingPx = fixedPaddingPx,
                availableWidthPx = availableWidthPx,
            )
        }
    }
    val (effectiveBaseSp, effectiveRubySp, effectiveTransSp) = remember(
        heroFontSp,
        rubyFontSp,
        translationFontSp,
        line.plainText,
        overflowMode,
        widthFitScale,
    ) {
        computeKaraokeScaledFontSizes(
            heroFontSp = heroFontSp,
            rubyFontSp = rubyFontSp,
            translationFontSp = translationFontSp,
            plainText = line.plainText,
            overflowMode = overflowMode,
            widthFitScale = widthFitScale,
        )
    }
    val baseFontSize = effectiveBaseSp.sp
    val rubyFontSize = effectiveRubySp.sp
    // Ruby border strictly follows the main lyric border width without scaling
    val rubyStrokeWidthPx = baseStrokeWidthPx
    val scaledRubySpacing = remember(rubySpacingDp, effectiveBaseSp) {
        LyricVisualStyle.computeScaledRubySpacingDp(
            rubySpacingDp = rubySpacingDp,
            effectiveFontSizeSp = effectiveBaseSp,
        ).dp
    }

    val lineProgress = remember(line.startMs, line.endMs, adjustedPosMs) {
        val dur = (line.endMs - line.startMs).coerceAtLeast(1L)
        ((adjustedPosMs - line.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }

    val agentLabel = line.agentLabel?.takeIf {
        showAgentLabel && shouldShowAgentLabelAt(allLines, lineIndex)
    }
    val translation = line.distinctTranslation?.takeIf { showTranslation && it.isNotBlank() }

    Column(
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (showCountdownStars && countdownRemainingMs > 0L) {
            KaraokeCountdownStars(
                remainingMs = countdownRemainingMs,
                starColor = countdownFillColor,
                hasBorder = countdownBorderWidthDp > 0.05f,
                borderWidthDp = countdownBorderWidthDp,
                style = countdownStyle,
                scale = countdownScale,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }

        if (agentLabel != null) {
            Text(
                text = agentLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = LocalLyricFontFamily.current ?: MaterialTheme.typography.labelSmall.fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (effectiveBaseSp * 0.30f).coerceIn(11f, 22f).sp,
                ),
                color = Color.White.copy(alpha = 0.92f * previewAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x990A0E18))
                    .border(0.75.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        if (isLineTimedCentered) {
            KaraokeCenteredLineContent(
                line = line,
                showRuby = showRuby,
                lineHasRuby = lineHasRuby,
                rubyPosition = rubyPosition,
                rubySpacingDp = scaledRubySpacing,
                baseFontSize = baseFontSize,
                rubyFontSize = rubyFontSize,
                baseWeight = baseWeight,
                rubyWeight = rubyWeight,
                baseStrokeWidthPx = baseStrokeWidthPx,
                rubyStrokeWidthPx = rubyStrokeWidthPx,
                sungBorderColor = sungBorderColor,
                unsungBorderColor = unsungBorderColor,
                fillColor = fillColor,
                wipeProgress = if (isActiveSlot && previewAlpha >= 0.99f) lineProgress else 0f,
                previewAlpha = previewAlpha,
                overflowMode = overflowMode,
                sweepBlurDp = sweepBlurDp,
                sweepFeatherDp = sweepFeatherDp,
            )
        } else {
            SpacePreferredWrapLayout(
                horizontalAlignment = horizontalAlignment,
                rowSpacing = 4.dp,
                alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
                modifier = Modifier.fillMaxWidth(),
            ) {
                wrapSegments.forEach { segment ->
                    if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                        Text(
                            text = segment.text,
                            fontSize = baseFontSize,
                            color = Color.Transparent,
                            modifier = Modifier.breakSpace(true),
                        )
                    } else {
                        val segStartMs = segment.startMs.toDouble()
                        val segDurMs = (segment.endMs - segment.startMs).coerceAtLeast(1L).toDouble()
                        val segProgressProvider = remember(segStartMs, segDurMs, smoothPosMsProvider) {
                            {
                                val nowMs = smoothPosMsProvider()
                                ((nowMs - segStartMs) / segDurMs).toFloat().coerceIn(0f, 1f)
                            }
                        }
                        KaraokeWordAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            rubyPosition = rubyPosition,
                            rubySpacing = scaledRubySpacing,
                            showRubySlot = lineHasRuby,
                            showRubyText = showRuby,
                            progressProvider = segProgressProvider,
                            baseFontSize = baseFontSize,
                            rubyFontSize = rubyFontSize,
                            baseWeight = baseWeight,
                            rubyWeight = rubyWeight,
                            baseStrokeWidthPx = baseStrokeWidthPx,
                            rubyStrokeWidthPx = rubyStrokeWidthPx,
                            sungBorderColor = sungBorderColor,
                            unsungBorderColor = unsungBorderColor,
                            fillColor = fillColor,
                            sweepBlurDp = sweepBlurDp,
                            sweepFeatherDp = sweepFeatherDp,
                            previewAlpha = previewAlpha,
                        )
                    }
                }
            }
        }

        if (translation != null) {
            val transSp = effectiveTransSp
            val transStrokePx = remember(baseStrokeWidthPx) {
                if (baseStrokeWidthPx <= 0f) 0f else (baseStrokeWidthPx * 0.62f).coerceIn(0.5f, 16f)
            }
            KaraokeTranslationText(
                text = translation,
                fontSize = transSp.sp,
                strokeWidthPx = transStrokePx,
                textAlign = when (horizontalAlignment) {
                    Alignment.Start -> TextAlign.Start
                    Alignment.End -> TextAlign.End
                    else -> TextAlign.Center
                },
                alpha = previewAlpha,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun KaraokeCenteredLineContent(
    line: LyricLine,
    showRuby: Boolean,
    lineHasRuby: Boolean,
    rubyPosition: RubyPosition,
    rubySpacingDp: Dp,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    baseStrokeWidthPx: Float,
    rubyStrokeWidthPx: Float,
    sungBorderColor: Color,
    unsungBorderColor: Color,
    fillColor: Color,
    wipeProgress: Float,
    previewAlpha: Float,
    overflowMode: KaraokeOverflowMode = KaraokeOverflowMode.WRAP,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
) {
    val activeFillProgress = wipeProgress.coerceIn(0f, 1f)
    if (lineHasRuby) {
        val renderSegments = remember(line.segments, showRuby, line.hasWordTiming, overflowMode) {
            val ws = splitWhitespaceForWrap(line.segments)
            if (overflowMode == KaraokeOverflowMode.WRAP || !line.hasWordTiming) {
                expandWrapUnitsForKaraoke(
                    segments = ws,
                    showRuby = showRuby,
                    lineHasWordTiming = line.hasWordTiming,
                )
            } else {
                ws
            }
        }
        SpacePreferredWrapLayout(
            horizontalAlignment = Alignment.CenterHorizontally,
            rowSpacing = 4.dp,
            alignTop = rubyPosition == RubyPosition.UNDER,
            modifier = Modifier.fillMaxWidth(),
        ) {
            renderSegments.forEach { segment ->
                if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                    Text(
                        text = segment.text,
                        fontSize = baseFontSize,
                        color = Color.Transparent,
                        modifier = Modifier.breakSpace(true),
                    )
                } else {
                    KaraokeWordAtom(
                        text = segment.text,
                        ruby = segment.ruby,
                        rubyPosition = rubyPosition,
                        rubySpacing = rubySpacingDp,
                        showRubySlot = true,
                        showRubyText = showRuby,
                        progressProvider = { if (activeFillProgress > 0.001f) 1f else 0f },
                        baseFontSize = baseFontSize,
                        rubyFontSize = rubyFontSize,
                        baseWeight = baseWeight,
                        rubyWeight = rubyWeight,
                        baseStrokeWidthPx = baseStrokeWidthPx,
                        rubyStrokeWidthPx = rubyStrokeWidthPx,
                        sungBorderColor = sungBorderColor,
                        unsungBorderColor = unsungBorderColor,
                        fillColor = fillColor,
                        sweepBlurDp = sweepBlurDp,
                        sweepFeatherDp = sweepFeatherDp,
                        previewAlpha = previewAlpha,
                    )
                }
            }
        }
    } else {
        KaraokeStrokedWipeText(
            text = line.plainText,
            progress = if (activeFillProgress > 0.001f) 1f else 0f,
            fontSize = baseFontSize,
            lineHeight = (baseFontSize.value * 1.24f).sp,
            fontWeight = baseWeight,
            strokeWidthPx = baseStrokeWidthPx,
            sungBorderColor = sungBorderColor,
            unsungBorderColor = unsungBorderColor,
            fillColor = fillColor,
            sweepBlurDp = sweepBlurDp,
            sweepFeatherDp = sweepFeatherDp,
            textAlign = TextAlign.Center,
            maxLines = if (overflowMode == KaraokeOverflowMode.WRAP) 4 else 2,
            softWrap = true,
            letterSpacing = 0.2.sp,
            alpha = previewAlpha,
        )
    }
}

private enum class KaraokeAtomLayer {
    BORDER_ONLY,
    UNSUNG_FILL,
    SUNG_FILL,
    UNSUNG_COMPOSITE,
    SUNG_COMPOSITE,
}

/**
 * VSync-locked sub-millisecond playback clock anchored to [rawPosMs] with gentle PLL phase correction.
 * Reads ONLY inside the Draw phase so 60/90/120Hz karaoke sweeps trigger zero Compose recompositions.
 */
@Composable
private fun rememberSmoothPlaybackPositionMs(
    rawPosMs: Long,
    isPlaying: Boolean,
): androidx.compose.runtime.DoubleState {
    val smoothPosState = remember { mutableDoubleStateOf(rawPosMs.toDouble()) }
    val anchorPosMsRef = remember { doubleArrayOf(rawPosMs.toDouble()) }
    val anchorNanosRef = remember { longArrayOf(System.nanoTime()) }
    val lastRawPosMsRef = remember { longArrayOf(rawPosMs) }
    val clockAdvancingRef = remember { booleanArrayOf(false) }

    LaunchedEffect(rawPosMs, isPlaying) {
        val nowNanos = System.nanoTime()
        val prevRawMs = lastRawPosMsRef[0]
        lastRawPosMsRef[0] = rawPosMs
        if (!isPlaying) {
            clockAdvancingRef[0] = false
            anchorPosMsRef[0] = rawPosMs.toDouble()
            anchorNanosRef[0] = nowNanos
            smoothPosState.doubleValue = rawPosMs.toDouble()
            return@LaunchedEffect
        }
        val movedForward = rawPosMs > prevRawMs && (rawPosMs - prevRawMs) <= 500L
        val jumpedBackward = rawPosMs < prevRawMs - 40L
        if (movedForward) {
            clockAdvancingRef[0] = true
        } else if (jumpedBackward || rawPosMs == 0L) {
            clockAdvancingRef[0] = false
        }
        val predictedMs = if (clockAdvancingRef[0]) {
            anchorPosMsRef[0] + (nowNanos - anchorNanosRef[0]) / 1_000_000.0
        } else {
            rawPosMs.toDouble()
        }
        val driftMs = rawPosMs.toDouble() - predictedMs
        when {
            !clockAdvancingRef[0] || jumpedBackward || abs(driftMs) > 180.0 -> {
                anchorPosMsRef[0] = rawPosMs.toDouble()
                anchorNanosRef[0] = nowNanos
                smoothPosState.doubleValue = rawPosMs.toDouble()
            }
            driftMs < -45.0 -> {
                // Pull back gently if extrapolation drifted well ahead of the audio clock
                val corrected = predictedMs + driftMs * 0.45
                anchorPosMsRef[0] = corrected
                anchorNanosRef[0] = nowNanos
                smoothPosState.doubleValue = corrected
            }
            else -> {
                // Smoothly PLL-absorb normal polling jitter between 32 ms ticks without stepping backward
                anchorPosMsRef[0] = predictedMs + driftMs * 0.22
                anchorNanosRef[0] = nowNanos
            }
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                val lastRaw = lastRawPosMsRef[0].toDouble()
                if (!clockAdvancingRef[0]) {
                    smoothPosState.doubleValue = lastRaw.coerceAtLeast(0.0)
                } else {
                    val elapsedMs = (System.nanoTime() - anchorNanosRef[0]) / 1_000_000.0
                    val extrapolated = anchorPosMsRef[0] + elapsedMs
                    // Allow generous headroom past 32 ms polling jitter so frame drops never freeze the sweep edge
                    val maxAllowed = lastRaw + 150.0
                    val candidate = extrapolated.coerceAtMost(maxAllowed).coerceAtLeast(0.0)
                    val prev = smoothPosState.doubleValue
                    // Suppress tiny backward micro-jitter during continuous playback while still honoring real seeks
                    smoothPosState.doubleValue = if (candidate < prev && prev - candidate < 12.0) {
                        prev
                    } else {
                        candidate
                    }
                }
            }
        }
    }

    return smoothPosState
}

internal fun isPureClipSweep(sweepBlurDp: Float, sweepFeatherDp: Float): Boolean {
    return sweepBlurDp <= 0.05f && sweepFeatherDp <= 0.05f
}

internal fun computeKaraokeFeatherRange(
    progress: Float,
    widthPx: Float,
    bleedPx: Float,
    featherPx: Float,
): Pair<Float, Float> {
    val clamped = progress.coerceIn(0f, 1f)
    val safeFeather = featherPx.coerceAtLeast(1f)
    val startX = (-bleedPx - safeFeather) + (widthPx + bleedPx * 2f + safeFeather) * clamped
    return startX to (startX + safeFeather)
}

/**
 * Caps the mask feather width proportionally to the atom's visible width so large user feather
 * or glow-blur values never consume most of a narrow single-character CJK syllable's duration.
 */
internal fun computeEffectiveAtomFeatherPx(
    requestedFeatherPx: Float,
    visibleWidthPx: Float,
): Float {
    val maxForSpan = (visibleWidthPx * 0.38f).coerceAtLeast(1f)
    return requestedFeatherPx.coerceIn(1f, maxForSpan)
}

internal val FEATHER_SUNG_POSITIONS = floatArrayOf(0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f)
internal val FEATHER_UNSUNG_POSITIONS = floatArrayOf(0f, 0.05f, 0.1f, 0.15f, 0.2f, 0.275f, 0.35f, 1f)

internal fun computeFeatherSungAlpha(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    val smoothstep = u * u * (3f - 2f * u)
    return (1f - smoothstep).coerceIn(0f, 1f)
}

internal fun computeFeatherUnsungAlpha(t: Float): Float {
    val u = (t / 0.35f).coerceIn(0f, 1f)
    return (u * u * (3f - 2f * u)).coerceIn(0f, 1f)
}

private fun argbWhiteWithAlpha(alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (a shl 24) or 0x00FFFFFF
}

/**
 * Reusable zero-allocation-per-frame feathered sweep mask cache.
 * Uses immutable smoothstep [android.graphics.LinearGradient] shaders translated via
 * `canvas.translate(...)` inside constant-size offscreen layer bounds so HWUI reuses
 * its pooled FBO texture across every frame instead of reallocating as the edge moves.
 */
internal class FeatheredSweepCache {
    private val maskPaint = android.graphics.Paint().apply {
        isAntiAlias = false
        isDither = true
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    private val inverseMaskPaint = android.graphics.Paint().apply {
        isAntiAlias = false
        isDither = true
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    private val layerPaint = android.graphics.Paint()
    private var cachedFeatherPx = -1f
    private var cachedShader: android.graphics.LinearGradient? = null
    private var cachedInverseFeatherPx = -1f
    private var cachedInverseShader: android.graphics.LinearGradient? = null

    fun ensureSungShader(featherPx: Float): android.graphics.LinearGradient {
        val safeFeather = featherPx.coerceAtLeast(1f)
        var shader = cachedShader
        if (shader == null || abs(safeFeather - cachedFeatherPx) > 0.5f) {
            val colors = IntArray(FEATHER_SUNG_POSITIONS.size) { i ->
                argbWhiteWithAlpha(computeFeatherSungAlpha(FEATHER_SUNG_POSITIONS[i]))
            }
            shader = android.graphics.LinearGradient(
                0f,
                0f,
                safeFeather,
                0f,
                colors,
                FEATHER_SUNG_POSITIONS,
                android.graphics.Shader.TileMode.CLAMP,
            )
            cachedShader = shader
            cachedFeatherPx = safeFeather
            maskPaint.shader = shader
        }
        return shader
    }

    fun ensureUnsungShader(featherPx: Float): android.graphics.LinearGradient {
        val safeFeather = featherPx.coerceAtLeast(1f)
        var shader = cachedInverseShader
        if (shader == null || abs(safeFeather - cachedInverseFeatherPx) > 0.5f) {
            val colors = IntArray(FEATHER_UNSUNG_POSITIONS.size) { i ->
                argbWhiteWithAlpha(computeFeatherUnsungAlpha(FEATHER_UNSUNG_POSITIONS[i]))
            }
            shader = android.graphics.LinearGradient(
                0f,
                0f,
                safeFeather,
                0f,
                colors,
                FEATHER_UNSUNG_POSITIONS,
                android.graphics.Shader.TileMode.CLAMP,
            )
            cachedInverseShader = shader
            cachedInverseFeatherPx = safeFeather
            inverseMaskPaint.shader = shader
        }
        return shader
    }

    fun getMaskPaint(): android.graphics.Paint = maskPaint
    fun getInverseMaskPaint(): android.graphics.Paint = inverseMaskPaint
    fun getLayerPaint(): android.graphics.Paint = layerPaint
}

/**
 * Pure GPU hardware scissor-clip horizontal sweep with zero offscreen saveLayer overhead.
 * Used as the fast path whenever both blur and feather are 0.
 */
internal fun ContentDrawScope.drawClippedSweep(
    progress: Float,
    strokeBleedPx: Float,
    extraPadPx: Float = 0f,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) return
    if (clamped >= 0.999f) {
        drawContent()
        return
    }
    val clipRight = if (strokeBleedPx <= 0f) {
        size.width * clamped
    } else {
        -strokeBleedPx + (size.width + strokeBleedPx * 2f) * clamped
    }
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.clipRect(
            left = -strokeBleedPx - extraPadPx,
            top = -strokeBleedPx - extraPadPx - 2f,
            right = clipRight,
            bottom = size.height + strokeBleedPx + extraPadPx + 2f,
        )
        this@drawClippedSweep.drawContent()
        canvas.restore()
    }
}

/**
 * Complementary GPU scissor-clip for the unsung layer so it never sits underneath
 * anti-aliased edges of the sung colored glyph (eliminating white outline halos).
 */
internal fun ContentDrawScope.drawUnsungClippedSweep(
    progress: Float,
    strokeBleedPx: Float,
    extraPadPx: Float = 0f,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) {
        drawContent()
        return
    }
    if (clamped >= 0.999f) return
    val clipRight = if (strokeBleedPx <= 0f) {
        size.width * clamped
    } else {
        -strokeBleedPx + (size.width + strokeBleedPx * 2f) * clamped
    }
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.clipRect(
            left = clipRight,
            top = -strokeBleedPx - extraPadPx - 2f,
            right = size.width + strokeBleedPx + extraPadPx,
            bottom = size.height + strokeBleedPx + extraPadPx + 2f,
        )
        this@drawUnsungClippedSweep.drawContent()
        canvas.restore()
    }
}

/**
 * Feathered horizontal sweep using a canvas-translated immutable smoothstep DST_IN mask.
 * Expands the integer-aligned offscreen bounds by [extraPadPx] (at least 2px) and draws the
 * mask slightly beyond the layer bounds so rounded offscreen edges never leave a 1px seam.
 */
internal fun ContentDrawScope.drawFeatheredSweep(
    progress: Float,
    strokeBleedPx: Float,
    featherPx: Float,
    extraPadPx: Float,
    cache: FeatheredSweepCache,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) return
    if (clamped >= 0.999f) {
        drawContent()
        return
    }
    if (featherPx <= 0.5f) {
        drawClippedSweep(progress = clamped, strokeBleedPx = strokeBleedPx, extraPadPx = extraPadPx)
        return
    }
    val visibleWidthPx = size.width + strokeBleedPx * 2f
    val drawFeatherPx = computeEffectiveAtomFeatherPx(
        requestedFeatherPx = featherPx,
        visibleWidthPx = visibleWidthPx,
    )
    // Keep extraPadPx strictly on saveLayer bounds for glow halos — NEVER in the sweep travel
    // range, otherwise blurred syllables waste most of their duration sweeping empty air.
    val (fadeStartX, _) = computeKaraokeFeatherRange(
        progress = clamped,
        widthPx = size.width,
        bleedPx = strokeBleedPx,
        featherPx = drawFeatherPx,
    )
    val layerBleed = strokeBleedPx + extraPadPx
    // Keep offscreen saveLayer bounds CONSTANT across all frames of this atom so HWUI
    // pools and reuses the exact same FBO texture instead of reallocating every frame.
    val left = kotlin.math.floor(-layerBleed - 2f)
    val top = kotlin.math.floor(-layerBleed - 2f)
    val right = kotlin.math.ceil(size.width + layerBleed + 2f)
    val bottom = kotlin.math.ceil(size.height + layerBleed + 2f)
    if (right <= left) return

    cache.ensureSungShader(featherPx = drawFeatherPx)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val saveId = native.saveLayer(left, top, right, bottom, cache.getLayerPaint())
        try {
            this@drawFeatheredSweep.drawContent()
            native.save()
            native.translate(fadeStartX, 0f)
            native.drawRect(
                left - fadeStartX - 2f,
                top - 2f,
                right - fadeStartX + 2f,
                bottom + 2f,
                cache.getMaskPaint(),
            )
            native.restore()
        } finally {
            native.restoreToCount(saveId)
        }
    }
}

/**
 * Complementary feathered mask for the unsung layer so the already-swept region has
 * zero unsung glyph pixels underneath the sung glyph while maintaining ~100% combined opacity
 * across the feather transition.
 */
internal fun ContentDrawScope.drawUnsungFeatheredSweep(
    progress: Float,
    strokeBleedPx: Float,
    featherPx: Float,
    extraPadPx: Float,
    cache: FeatheredSweepCache,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) {
        drawContent()
        return
    }
    if (clamped >= 0.999f) return
    if (featherPx <= 0.5f) {
        drawUnsungClippedSweep(progress = clamped, strokeBleedPx = strokeBleedPx, extraPadPx = extraPadPx)
        return
    }
    val visibleWidthPx = size.width + strokeBleedPx * 2f
    val drawFeatherPx = computeEffectiveAtomFeatherPx(
        requestedFeatherPx = featherPx,
        visibleWidthPx = visibleWidthPx,
    )
    val (fadeStartX, _) = computeKaraokeFeatherRange(
        progress = clamped,
        widthPx = size.width,
        bleedPx = strokeBleedPx,
        featherPx = drawFeatherPx,
    )
    val layerBleed = strokeBleedPx + extraPadPx
    // Keep offscreen saveLayer bounds CONSTANT across all frames so HWUI reuses the FBO.
    val left = kotlin.math.floor(-layerBleed - 2f)
    val top = kotlin.math.floor(-layerBleed - 2f)
    val right = kotlin.math.ceil(size.width + layerBleed + 2f)
    val bottom = kotlin.math.ceil(size.height + layerBleed + 2f)
    if (right <= left) return

    cache.ensureUnsungShader(featherPx = drawFeatherPx)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val saveId = native.saveLayer(left, top, right, bottom, cache.getLayerPaint())
        try {
            this@drawUnsungFeatheredSweep.drawContent()
            native.save()
            native.translate(fadeStartX, 0f)
            native.drawRect(
                left - fadeStartX - 2f,
                top - 2f,
                right - fadeStartX + 2f,
                bottom + 2f,
                cache.getInverseMaskPaint(),
            )
            native.restore()
        } finally {
            native.restoreToCount(saveId)
        }
    }
}

@Composable
private fun KaraokeAtomText(
    text: String,
    style: TextStyle,
    fillColor: Color,
    borderColor: Color,
    strokeStyle: Stroke,
    hasBorder: Boolean,
    layer: KaraokeAtomLayer,
    maxLines: Int,
    softWrap: Boolean,
    modifier: Modifier = Modifier,
) {
    when (layer) {
        KaraokeAtomLayer.BORDER_ONLY -> {
            if (hasBorder) {
                Text(
                    text = text,
                    style = style.copy(color = borderColor, drawStyle = strokeStyle),
                    textAlign = TextAlign.Center,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                    modifier = modifier,
                )
            }
        }
        KaraokeAtomLayer.UNSUNG_FILL,
        KaraokeAtomLayer.SUNG_FILL -> {
            Text(
                text = text,
                style = style.copy(color = fillColor),
                textAlign = TextAlign.Center,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = TextOverflow.Visible,
                modifier = modifier,
            )
        }
        KaraokeAtomLayer.UNSUNG_COMPOSITE,
        KaraokeAtomLayer.SUNG_COMPOSITE -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                if (hasBorder) {
                    Text(
                        text = text,
                        style = style.copy(color = borderColor, drawStyle = strokeStyle),
                        textAlign = TextAlign.Center,
                        maxLines = maxLines,
                        softWrap = softWrap,
                        overflow = TextOverflow.Visible,
                    )
                }
                Text(
                    text = text,
                    style = style.copy(color = fillColor),
                    textAlign = TextAlign.Center,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
            }
        }
    }
}

@Composable
private fun KaraokeWordAtom(
    text: String,
    ruby: String?,
    rubyPosition: RubyPosition,
    rubySpacing: Dp,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    progressProvider: () -> Float,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    baseStrokeWidthPx: Float,
    rubyStrokeWidthPx: Float,
    sungBorderColor: Color,
    unsungBorderColor: Color,
    fillColor: Color,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    previewAlpha: Float,
) {
    val density = LocalDensity.current
    val appFontFamily = LocalLyricFontFamily.current ?: FontFamily.Default
    val safeRuby = ruby
    val hasVisibleRuby = showRubyText && !safeRuby.isNullOrBlank()
    val baseLineHeight = (baseFontSize.value * 1.18f).sp
    val rubyLineHeight = (rubyFontSize.value * 1.42f).sp
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val lineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    }
    val baseLetterSpacing = if (hasVisibleRuby) 0.sp else 0.2.sp
    val baseStyle = remember(appFontFamily, baseFontSize, baseLineHeight, baseWeight, baseLetterSpacing, platformStyle, lineHeightStyle) {
        TextStyle(
            fontFamily = appFontFamily,
            fontSize = baseFontSize,
            lineHeight = baseLineHeight,
            fontWeight = baseWeight,
            letterSpacing = baseLetterSpacing,
            platformStyle = platformStyle,
            lineHeightStyle = lineHeightStyle,
        )
    }
    val rubyStyle = remember(appFontFamily, rubyFontSize, rubyLineHeight, rubyWeight, platformStyle, lineHeightStyle) {
        TextStyle(
            fontFamily = appFontFamily,
            fontSize = rubyFontSize,
            lineHeight = rubyLineHeight,
            fontWeight = rubyWeight,
            letterSpacing = 0.sp,
            platformStyle = platformStyle,
            lineHeightStyle = lineHeightStyle,
        )
    }
    val hasBaseBorder = baseStrokeWidthPx > 0.1f
    val hasRubyBorder = rubyStrokeWidthPx > 0.1f
    val hasAnyBorder = hasBaseBorder || hasRubyBorder
    val hasSplitBorderColors = hasAnyBorder && sungBorderColor != unsungBorderColor
    val baseStrokeStyle = remember(baseStrokeWidthPx) {
        Stroke(width = baseStrokeWidthPx, join = StrokeJoin.Round, cap = StrokeCap.Round)
    }
    val rubyStrokeStyle = remember(rubyStrokeWidthPx) {
        Stroke(width = rubyStrokeWidthPx, join = StrokeJoin.Round, cap = StrokeCap.Round)
    }
    val unsungOuterColor = remember(unsungBorderColor) { unsungBorderColor.copy(alpha = 0.96f) }
    val sungOuterColor = remember(sungBorderColor) { sungBorderColor.copy(alpha = 0.96f) }
    val strokeBleedPx = remember(hasSplitBorderColors, baseStrokeWidthPx, rubyStrokeWidthPx) {
        if (hasSplitBorderColors) {
            maxOf(baseStrokeWidthPx, rubyStrokeWidthPx) * 0.5f + 1f
        } else {
            0f
        }
    }

    val clampedBlurDp = sweepBlurDp.coerceIn(
        StylePreferencesRepository.MIN_MV_SWEEP_BLUR_DP,
        StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP,
    )
    val clampedFeatherDp = sweepFeatherDp.coerceIn(
        StylePreferencesRepository.MIN_MV_SWEEP_FEATHER_DP,
        StylePreferencesRepository.MAX_MV_SWEEP_FEATHER_DP,
    )
    val useFastClip = isPureClipSweep(clampedBlurDp, clampedFeatherDp)
    val blurPx = remember(density, clampedBlurDp) {
        if (clampedBlurDp <= 0.05f) 0f else with(density) { clampedBlurDp.dp.toPx() }
    }
    val featherPx = remember(density, clampedFeatherDp) {
        if (clampedFeatherDp <= 0.05f) 0f else with(density) { clampedFeatherDp.dp.toPx() }
    }
    val effectiveFeatherPx = remember(featherPx, blurPx) {
        maxOf(featherPx, blurPx * 0.85f)
    }
    val featherCache = remember(useFastClip) {
        if (useFastClip) null else FeatheredSweepCache()
    }
    val sungBlurShadow = remember(blurPx, clampedBlurDp, fillColor) {
        if (blurPx <= 0.5f) {
            null
        } else {
            val alpha = (0.58f + 0.36f * (clampedBlurDp / StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP))
                .coerceIn(0f, 0.95f)
            Shadow(
                color = fillColor.copy(alpha = alpha),
                offset = Offset.Zero,
                blurRadius = blurPx * 2.4f,
            )
        }
    }

    @Composable
    fun AtomColumn(layer: KaraokeAtomLayer) {
        val activeFill = when (layer) {
            KaraokeAtomLayer.SUNG_FILL,
            KaraokeAtomLayer.SUNG_COMPOSITE -> fillColor
            else -> Color.White
        }
        val activeBorder = when (layer) {
            KaraokeAtomLayer.SUNG_COMPOSITE -> sungOuterColor
            else -> unsungOuterColor
        }
        val isSungLayer = layer == KaraokeAtomLayer.SUNG_FILL || layer == KaraokeAtomLayer.SUNG_COMPOSITE
        val effectiveBaseStyle = if (isSungLayer && sungBlurShadow != null) {
            baseStyle.copy(shadow = sungBlurShadow)
        } else {
            baseStyle
        }
        val effectiveRubyStyle = if (isSungLayer && sungBlurShadow != null) {
            rubyStyle.copy(shadow = sungBlurShadow.copy(blurRadius = sungBlurShadow.blurRadius * 0.7f))
        } else {
            rubyStyle
        }
        val baseNode: @Composable () -> Unit = {
            KaraokeAtomText(
                text = text,
                style = effectiveBaseStyle,
                fillColor = activeFill,
                borderColor = activeBorder,
                strokeStyle = baseStrokeStyle,
                hasBorder = hasBaseBorder,
                layer = layer,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 1.dp),
            )
        }
        val rubyNode: @Composable () -> Unit = {
            if (showRubySlot) {
                if (!hasVisibleRuby || safeRuby == null) {
                    Text(
                        text = " ",
                        style = rubyStyle.copy(color = Color.Transparent),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                } else {
                    val keepSingle = safeRuby.length <= 10
                    KaraokeAtomText(
                        text = safeRuby,
                        style = effectiveRubyStyle,
                        fillColor = activeFill,
                        borderColor = activeBorder,
                        strokeStyle = rubyStrokeStyle,
                        hasBorder = hasRubyBorder,
                        layer = layer,
                        maxLines = if (keepSingle) 1 else 2,
                        softWrap = !keepSingle,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (showRubySlot) Arrangement.spacedBy(rubySpacing) else Arrangement.Top,
            modifier = Modifier.padding(horizontal = if (hasVisibleRuby) 2.dp else 0.dp),
        ) {
            if (rubyPosition == RubyPosition.UNDER) {
                baseNode()
                rubyNode()
            } else {
                rubyNode()
                baseNode()
            }
        }
    }

    // Treat ruby and base text as a single unified wipe unit.
    // Fast path (0f blur & 0f feather): pure GPU hardware clipRect with zero saveLayer overhead.
    val minGlyphPadPx = remember(density, rubyFontSize) {
        with(density) { maxOf(rubyFontSize.value * 0.30f, 6f).dp.toPx() }
    }
    val sweepModifier = Modifier.drawWithContent {
        val p = progressProvider()
        if (useFastClip || featherCache == null) {
            drawClippedSweep(
                progress = p,
                strokeBleedPx = strokeBleedPx,
                extraPadPx = minGlyphPadPx,
            )
        } else {
            drawFeatheredSweep(
                progress = p,
                strokeBleedPx = strokeBleedPx,
                featherPx = effectiveFeatherPx,
                extraPadPx = maxOf(blurPx * 2.6f, minGlyphPadPx),
                cache = featherCache,
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer {
            val a = previewAlpha.coerceIn(0f, 1f)
            alpha = a
            compositingStrategy = if (a < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        },
    ) {
        if (hasSplitBorderColors) {
            AtomColumn(layer = KaraokeAtomLayer.UNSUNG_COMPOSITE)
            Box(modifier = sweepModifier) {
                AtomColumn(layer = KaraokeAtomLayer.SUNG_COMPOSITE)
            }
        } else {
            if (hasAnyBorder) {
                AtomColumn(layer = KaraokeAtomLayer.BORDER_ONLY)
            }
            AtomColumn(layer = KaraokeAtomLayer.UNSUNG_FILL)
            Box(modifier = sweepModifier) {
                AtomColumn(layer = KaraokeAtomLayer.SUNG_FILL)
            }
        }
    }
}

@Composable
private fun KaraokeStrokedWipeText(
    text: String,
    progress: Float,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    strokeWidthPx: Float,
    sungBorderColor: Color,
    unsungBorderColor: Color,
    fillColor: Color,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    textAlign: TextAlign,
    maxLines: Int,
    softWrap: Boolean,
    letterSpacing: TextUnit,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val lineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    }
    val hasBorder = strokeWidthPx > 0.1f
    val hasSplitBorderColors = hasBorder && sungBorderColor != unsungBorderColor
    val unsungOuterColor = remember(unsungBorderColor) { unsungBorderColor.copy(alpha = 0.96f) }
    val sungOuterColor = remember(sungBorderColor) { sungBorderColor.copy(alpha = 0.96f) }
    val outerStrokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    val appFontFamily = LocalLyricFontFamily.current ?: FontFamily.Default
    val baseStyle = remember(appFontFamily, fontSize, lineHeight, fontWeight, letterSpacing, platformStyle, lineHeightStyle) {
        TextStyle(
            fontFamily = appFontFamily,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            platformStyle = platformStyle,
            lineHeightStyle = lineHeightStyle,
        )
    }
    val strokeBleedPx = remember(hasSplitBorderColors, strokeWidthPx) {
        if (hasSplitBorderColors) strokeWidthPx * 0.5f + 1f else 0f
    }
    val clampedBlurDp = sweepBlurDp.coerceIn(
        StylePreferencesRepository.MIN_MV_SWEEP_BLUR_DP,
        StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP,
    )
    val clampedFeatherDp = sweepFeatherDp.coerceIn(
        StylePreferencesRepository.MIN_MV_SWEEP_FEATHER_DP,
        StylePreferencesRepository.MAX_MV_SWEEP_FEATHER_DP,
    )
    val useFastClip = isPureClipSweep(clampedBlurDp, clampedFeatherDp)
    val blurPx = remember(density, clampedBlurDp) {
        if (clampedBlurDp <= 0.05f) 0f else with(density) { clampedBlurDp.dp.toPx() }
    }
    val featherPx = remember(density, clampedFeatherDp) {
        if (clampedFeatherDp <= 0.05f) 0f else with(density) { clampedFeatherDp.dp.toPx() }
    }
    val effectiveFeatherPx = remember(featherPx, blurPx) { maxOf(featherPx, blurPx * 0.85f) }
    val featherCache = remember(useFastClip) { if (useFastClip) null else FeatheredSweepCache() }
    val sungFillStyle = remember(baseStyle, blurPx, clampedBlurDp, fillColor) {
        if (blurPx <= 0.5f) {
            baseStyle.copy(color = fillColor)
        } else {
            val glowAlpha = (0.58f + 0.36f * (clampedBlurDp / StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP))
                .coerceIn(0f, 0.95f)
            baseStyle.copy(
                color = fillColor,
                shadow = Shadow(
                    color = fillColor.copy(alpha = glowAlpha),
                    offset = Offset.Zero,
                    blurRadius = blurPx * 2.4f,
                ),
            )
        }
    }
    val sweepModifier = Modifier.drawWithContent {
        if (useFastClip || featherCache == null) {
            drawClippedSweep(
                progress = progress,
                strokeBleedPx = strokeBleedPx,
            )
        } else {
            drawFeatheredSweep(
                progress = progress,
                strokeBleedPx = strokeBleedPx,
                featherPx = effectiveFeatherPx,
                extraPadPx = blurPx * 2.6f,
                cache = featherCache,
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.graphicsLayer {
            val a = alpha.coerceIn(0f, 1f)
            this.alpha = a
            compositingStrategy = if (a < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        },
    ) {
        if (hasSplitBorderColors) {
            if (hasBorder) {
                Text(
                    text = text,
                    style = baseStyle.copy(color = unsungOuterColor, drawStyle = outerStrokeStyle),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
            }
            Text(
                text = text,
                style = baseStyle.copy(color = Color.White),
                textAlign = textAlign,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = TextOverflow.Visible,
            )
            Box(modifier = sweepModifier) {
                Text(
                    text = text,
                    style = baseStyle.copy(color = sungOuterColor, drawStyle = outerStrokeStyle),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
                Text(
                    text = text,
                    style = sungFillStyle,
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
            }
        } else {
            if (hasBorder) {
                Text(
                    text = text,
                    style = baseStyle.copy(color = unsungOuterColor, drawStyle = outerStrokeStyle),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
            }
            Text(
                text = text,
                style = baseStyle.copy(color = Color.White),
                textAlign = textAlign,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = TextOverflow.Visible,
            )
            Text(
                text = text,
                style = sungFillStyle,
                textAlign = textAlign,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = TextOverflow.Visible,
                modifier = sweepModifier,
            )
        }
    }
}

@Composable
private fun KaraokeTranslationText(
    text: String,
    fontSize: TextUnit,
    strokeWidthPx: Float,
    textAlign: TextAlign,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val hasBorder = strokeWidthPx > 0.1f
    val strokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    val density = LocalDensity.current
    val strokePadHDp = remember(strokeWidthPx, density.density) {
        val extraPx = if (hasBorder) strokeWidthPx * 0.75f + 4f else 0f
        with(density) { extraPx.toDp() }.coerceAtLeast(6.dp)
    }
    val strokePadVDp = remember(strokeWidthPx, density.density) {
        val extraPx = if (hasBorder) strokeWidthPx * 0.65f + 2f else 0f
        with(density) { extraPx.toDp() }.coerceAtLeast(3.dp)
    }
    val appFontFamily = LocalLyricFontFamily.current ?: FontFamily.Default
    Box(
        modifier = modifier.padding(horizontal = strokePadHDp, vertical = strokePadVDp),
    ) {
        if (hasBorder) {
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = appFontFamily,
                    color = Color(0xFF0A0F1B).copy(alpha = 0.90f * alpha),
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 1.28f).sp,
                    fontWeight = FontWeight.SemiBold,
                    drawStyle = strokeStyle,
                    platformStyle = platformStyle,
                ),
                textAlign = textAlign,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = text,
            style = TextStyle(
                fontFamily = appFontFamily,
                color = Color(0xFFF3F6FF).copy(alpha = 0.96f * alpha),
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.28f).sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = platformStyle,
            ),
            textAlign = textAlign,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun computeKaraokeCountdownStrokePx(
    borderWidthDp: Float,
    density: Float,
): Pair<Float, Float> {
    val clamped = borderWidthDp.coerceIn(
        StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
        StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    )
    if (clamped <= 0.05f) return 0f to 0f
    val borderPx = clamped * density.coerceAtLeast(0.5f)
    return (borderPx * 2.0f) to (borderPx * 1.0f)
}

@Composable
internal fun KaraokeCountdownEmblem(
    style: KaraokeCountdownStyle,
    fillColor: Color,
    hasBorder: Boolean,
    size: Dp,
    strokeScale: Float = 1f,
    borderWidthDp: Float? = null,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val showBorder = if (borderWidthDp != null) borderWidthDp > 0.05f else hasBorder
    if (style == KaraokeCountdownStyle.APP_ICON) {
        val outerRingWidth = if (borderWidthDp != null) {
            (borderWidthDp * 0.58f).coerceAtLeast(0f).dp
        } else {
            (1.5f * strokeScale).coerceIn(1f, 3.5f).dp
        }
        val innerRingWidth = if (borderWidthDp != null) {
            (borderWidthDp * 0.42f).coerceAtLeast(0f).dp
        } else {
            (1.0f * strokeScale).coerceIn(0.8f, 2.2f).dp
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .then(
                    if (showBorder && outerRingWidth > 0.dp) {
                        Modifier
                            .border(outerRingWidth, Color(0xFF071022).copy(alpha = 0.94f), CircleShape)
                            .padding(outerRingWidth)
                            .then(
                                if (innerRingWidth > 0.dp) {
                                    Modifier
                                        .border(innerRingWidth, Color.White.copy(alpha = 0.96f), CircleShape)
                                        .padding(innerRingWidth * 0.5f)
                                } else {
                                    Modifier
                                }
                            )
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .background(Color(0xFFDCE0F2)),
        ) {
            Image(
                painter = painterResource(id = R.drawable.app_icon_foreground),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val glyphPath = remember { Path() }
    val (outerWidthPx, innerWidthPx) = remember(borderWidthDp, strokeScale, density) {
        if (borderWidthDp != null) {
            computeKaraokeCountdownStrokePx(borderWidthDp, density.density)
        } else {
            (5.0f * strokeScale).coerceIn(2.5f, 12f) to (2.6f * strokeScale).coerceIn(1.3f, 6.2f)
        }
    }
    val outerStroke = remember(outerWidthPx) {
        Stroke(
            width = outerWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    val innerStroke = remember(innerWidthPx) {
        Stroke(
            width = innerWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = this.size.minDimension * 0.44f
        glyphPath.reset()

        when (style) {
            KaraokeCountdownStyle.STAR -> {
                val innerR = r * 0.44f
                for (p in 0 until 10) {
                    val angle = -PI / 2.0 + p * (PI / 5.0)
                    val rad = if (p % 2 == 0) r else innerR
                    val x = cx + (cos(angle) * rad).toFloat()
                    val y = cy + (sin(angle) * rad).toFloat()
                    if (p == 0) glyphPath.moveTo(x, y) else glyphPath.lineTo(x, y)
                }
                glyphPath.close()
            }
            KaraokeCountdownStyle.HEART -> {
                val topY = cy - r * 0.28f
                val bottomY = cy + r * 0.96f
                glyphPath.moveTo(cx, bottomY)
                glyphPath.cubicTo(
                    cx - r * 1.18f, cy + r * 0.22f,
                    cx - r * 1.05f, cy - r * 0.98f,
                    cx, topY,
                )
                glyphPath.cubicTo(
                    cx + r * 1.05f, cy - r * 0.98f,
                    cx + r * 1.18f, cy + r * 0.22f,
                    cx, bottomY,
                )
                glyphPath.close()
            }
            KaraokeCountdownStyle.DIAMOND -> {
                glyphPath.moveTo(cx, cy - r * 0.98f)
                glyphPath.lineTo(cx + r * 0.78f, cy)
                glyphPath.lineTo(cx, cy + r * 0.98f)
                glyphPath.lineTo(cx - r * 0.78f, cy)
                glyphPath.close()
            }
            KaraokeCountdownStyle.SPADE -> {
                val tipY = cy - r * 0.96f
                val lobeY = cy + r * 0.56f
                glyphPath.moveTo(cx, tipY)
                glyphPath.cubicTo(
                    cx + r * 0.28f, cy - r * 0.44f,
                    cx + r * 1.04f, cy - r * 0.04f,
                    cx + r * 0.88f, cy + r * 0.36f,
                )
                glyphPath.cubicTo(
                    cx + r * 0.76f, lobeY + r * 0.16f,
                    cx + r * 0.26f, lobeY + r * 0.10f,
                    cx + r * 0.14f, cy + r * 0.44f,
                )
                glyphPath.lineTo(cx + r * 0.30f, cy + r * 0.96f)
                glyphPath.lineTo(cx - r * 0.30f, cy + r * 0.96f)
                glyphPath.lineTo(cx - r * 0.14f, cy + r * 0.44f)
                glyphPath.cubicTo(
                    cx - r * 0.26f, lobeY + r * 0.10f,
                    cx - r * 0.76f, lobeY + r * 0.16f,
                    cx - r * 0.88f, cy + r * 0.36f,
                )
                glyphPath.cubicTo(
                    cx - r * 1.04f, cy - r * 0.04f,
                    cx - r * 0.28f, cy - r * 0.44f,
                    cx, tipY,
                )
                glyphPath.close()
            }
            KaraokeCountdownStyle.CLUB -> {
                val lobeR = r * 0.42f
                glyphPath.addOval(Rect(Offset(cx - lobeR, cy - r * 0.92f), Size(lobeR * 2f, lobeR * 2f)))
                glyphPath.addOval(Rect(Offset(cx - r * 0.86f, cy - lobeR * 0.40f), Size(lobeR * 2f, lobeR * 2f)))
                glyphPath.addOval(Rect(Offset(cx + r * 0.86f - lobeR * 2f, cy - lobeR * 0.40f), Size(lobeR * 2f, lobeR * 2f)))
                glyphPath.moveTo(cx - r * 0.16f, cy + r * 0.04f)
                glyphPath.lineTo(cx + r * 0.16f, cy + r * 0.04f)
                glyphPath.lineTo(cx + r * 0.28f, cy + r * 0.94f)
                glyphPath.lineTo(cx - r * 0.28f, cy + r * 0.94f)
                glyphPath.close()
            }
            KaraokeCountdownStyle.NOTE -> {
                // Classic tilted eighth-note silhouette
                val headCenterX = cx - r * 0.20f
                val headCenterY = cy + r * 0.48f
                val headRx = r * 0.44f
                val headRy = r * 0.32f
                val stemX = headCenterX + headRx - r * 0.08f
                val stemW = r * 0.18f
                val topY = cy - r * 0.92f
                glyphPath.addOval(
                    Rect(
                        left = headCenterX - headRx,
                        top = headCenterY - headRy,
                        right = headCenterX + headRx,
                        bottom = headCenterY + headRy,
                    )
                )
                glyphPath.moveTo(stemX, headCenterY)
                glyphPath.lineTo(stemX, topY)
                glyphPath.lineTo(stemX + stemW, topY)
                glyphPath.cubicTo(
                    stemX + stemW + r * 0.62f, topY + r * 0.18f,
                    stemX + stemW + r * 0.68f, topY + r * 0.72f,
                    stemX + stemW + r * 0.28f, topY + r * 0.98f,
                )
                glyphPath.cubicTo(
                    stemX + stemW + r * 0.40f, topY + r * 0.62f,
                    stemX + stemW + r * 0.32f, topY + r * 0.36f,
                    stemX + stemW, topY + r * 0.28f,
                )
                glyphPath.lineTo(stemX + stemW, headCenterY)
                glyphPath.close()
            }
            KaraokeCountdownStyle.APP_ICON -> Unit
        }

        if (showBorder && outerWidthPx > 0.1f) {
            drawPath(
                path = glyphPath,
                color = Color(0xFF071022).copy(alpha = 0.94f),
                style = outerStroke,
            )
            if (innerWidthPx > 0.1f) {
                drawPath(
                    path = glyphPath,
                    color = Color.White.copy(alpha = 0.96f),
                    style = innerStroke,
                )
            }
        }
        drawPath(
            path = glyphPath,
            color = fillColor,
            style = Fill,
        )
    }
}

@Composable
private fun KaraokeCountdownStars(
    remainingMs: Long,
    starColor: Color,
    hasBorder: Boolean,
    borderWidthDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    style: KaraokeCountdownStyle = KaraokeCountdownStyle.STAR,
    scale: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_SCALE,
    modifier: Modifier = Modifier,
) {
    val alphas = remember(remainingMs) { computeKaraokeStarAlphas(remainingMs) }
    val itemSizeDp = remember(scale) { computeKaraokeCountdownSizeDp(scale).dp }
    val spacingDp = remember(scale) { computeKaraokeCountdownSpacingDp(scale).dp }
    val strokeScale = remember(scale) { scale.coerceIn(1f, 5f).let { (it * 0.55f + 0.45f).coerceAtMost(2.2f) } }

    Row(
        horizontalArrangement = Arrangement.spacedBy(spacingDp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.testTag("mv_karaoke_countdown_stars"),
    ) {
        for (i in 0 until KTV_COUNTDOWN_STAR_COUNT) {
            val itemAlpha = alphas[i]
            KaraokeCountdownEmblem(
                style = style,
                fillColor = starColor,
                hasBorder = hasBorder,
                size = itemSizeDp,
                strokeScale = strokeScale,
                borderWidthDp = borderWidthDp,
                modifier = Modifier.graphicsLayer { alpha = itemAlpha },
            )
        }
    }
}
