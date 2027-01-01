package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AudioDecoderMode
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputMode
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import com.example.model.LibrarySortField
import com.example.model.AlbumSortField
import com.example.model.AlbumSortOption
import com.example.model.ArtistSortField
import com.example.model.ArtistSortOption
import com.example.model.LibrarySortOption
import com.example.ui.theme.ImportedFontInfo
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import com.example.model.LyricVisualStyle
import com.example.model.MonetColorSource
import com.example.model.PlaybackMode
import com.example.model.RubyPosition
import com.example.model.ScreenOrientationMode
import com.example.model.SortDirection
import com.example.model.StartupScreenMode
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.styleDataStore: DataStore<Preferences> by preferencesDataStore(name = "yunmu_style_prefs")

class StylePreferencesRepository(private val context: Context) {

    private object Keys {
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("translation_font_size_sp")
        val FONT_WEIGHT = intPreferencesKey("font_weight")
        val RUBY_SIZE_RATIO = floatPreferencesKey("ruby_size_ratio")
        val RUBY_SPACING_DP = floatPreferencesKey("ruby_spacing_dp")
        val RUBY_POSITION = stringPreferencesKey("ruby_position")
        val LINE_SPACING_DP = floatPreferencesKey("line_spacing_dp")
        val SHOW_RUBY = booleanPreferencesKey("show_ruby")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")
        val SHOW_ROMANIZATION = booleanPreferencesKey("show_romanization")
        val SHOW_SONG_PART = booleanPreferencesKey("show_song_part")
        val SHOW_AGENT_LABEL = booleanPreferencesKey("show_agent_label")
        val KARAOKE_SWEEP = booleanPreferencesKey("karaoke_sweep")
        val ENHANCED_SWEEP_CONTRAST = booleanPreferencesKey("enhanced_sweep_contrast")
        val SWEEP_BLUR_DP = floatPreferencesKey("sweep_blur_dp")
        val SWEEP_FEATHER_DP = floatPreferencesKey("sweep_feather_dp")
        val BLUR_INACTIVE = booleanPreferencesKey("blur_inactive")
        val KEEP_SCREEN_ON_LYRICS = booleanPreferencesKey("keep_screen_on_lyrics")
        val PLAY_BUTTON_SOLID_COLOR = booleanPreferencesKey("play_button_solid_color")
        val LOAD_ORIGINAL_COVER = booleanPreferencesKey("load_original_cover")
        val GLOW_INTENSITY = floatPreferencesKey("glow_intensity")
        val ALIGNMENT = stringPreferencesKey("alignment")
        val PRESET = stringPreferencesKey("preset")
        val ACTIVE_LINE_POS = floatPreferencesKey("active_line_pos")
        val LYRICON_ENABLED = booleanPreferencesKey("lyricon_enabled")
        val LYRICON_PUSH_RUBY = booleanPreferencesKey("lyricon_push_ruby")
        val LYRICON_PUSH_TRANSLATION = booleanPreferencesKey("lyricon_push_translation")
        val LYRICON_WORD_BY_WORD = booleanPreferencesKey("lyricon_word_by_word")
        val LYRIC_OFFSET_MS = longPreferencesKey("lyric_offset_ms")

        val MINI_FOLLOW_FULL = booleanPreferencesKey("mini_follow_full")
        val MINI_FONT_SIZE_SP = floatPreferencesKey("mini_font_size_sp")
        val MINI_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("mini_translation_font_size_sp")
        val MINI_FONT_WEIGHT = intPreferencesKey("mini_font_weight")
        val MINI_RUBY_SIZE_RATIO = floatPreferencesKey("mini_ruby_size_ratio")
        val MINI_RUBY_SPACING_DP = floatPreferencesKey("mini_ruby_spacing_dp")
        val MINI_RUBY_POSITION = stringPreferencesKey("mini_ruby_position")
        val MINI_LINE_SPACING_DP = floatPreferencesKey("mini_line_spacing_dp")
        val MINI_SHOW_RUBY = booleanPreferencesKey("mini_show_ruby")
        val MINI_SHOW_TRANSLATION = booleanPreferencesKey("mini_show_translation")
        val MINI_SHOW_ROMANIZATION = booleanPreferencesKey("mini_show_romanization")
        val MINI_SHOW_SONG_PART = booleanPreferencesKey("mini_show_song_part")
        val MINI_SHOW_AGENT_LABEL = booleanPreferencesKey("mini_show_agent_label")
        val MINI_KARAOKE_SWEEP = booleanPreferencesKey("mini_karaoke_sweep")
        val MINI_ENHANCED_SWEEP_CONTRAST = booleanPreferencesKey("mini_enhanced_sweep_contrast")
        val MINI_SWEEP_BLUR_DP = floatPreferencesKey("mini_sweep_blur_dp")
        val MINI_SWEEP_FEATHER_DP = floatPreferencesKey("mini_sweep_feather_dp")
        val MINI_BLUR_INACTIVE = booleanPreferencesKey("mini_blur_inactive")
        val MINI_GLOW_INTENSITY = floatPreferencesKey("mini_glow_intensity")
        val MINI_ALIGNMENT = stringPreferencesKey("mini_alignment")
        val MINI_PRESET = stringPreferencesKey("mini_preset")
        val MINI_LYRIC_OFFSET_MS = longPreferencesKey("mini_lyric_offset_ms")
        val MINI_ACTIVE_LINE_POS = floatPreferencesKey("mini_active_line_pos")

        val AUTHORIZED_FOLDER_URIS = stringSetPreferencesKey("authorized_folder_uris")
        val SORT_FIELD = stringPreferencesKey("library_sort_field")
        val SORT_DIRECTION = stringPreferencesKey("library_sort_direction")
        val ARTIST_SORT_FIELD = stringPreferencesKey("library_artist_sort_field")
        val ARTIST_SORT_DIRECTION = stringPreferencesKey("library_artist_sort_direction")
        val ALBUM_SORT_FIELD = stringPreferencesKey("library_album_sort_field")
        val ALBUM_SORT_DIRECTION = stringPreferencesKey("library_album_sort_direction")
        val PLAYBACK_MODE = stringPreferencesKey("playback_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PURE_BLACK_BG = booleanPreferencesKey("pure_black_bg")
        val MONET_COLOR_ENABLED = booleanPreferencesKey("monet_color_enabled")
        val MONET_COLOR_SOURCE = stringPreferencesKey("monet_color_source")
        val SCREEN_ORIENTATION_MODE = stringPreferencesKey("screen_orientation_mode")
        val GLOBAL_DISPLAY_SCALE = floatPreferencesKey("global_display_scale")
        val GLOBAL_FONT_MODE = stringPreferencesKey("global_font_mode")
        val GLOBAL_FONT_WEIGHT = intPreferencesKey("global_font_weight")
        val CUSTOM_FONT_NAME = stringPreferencesKey("custom_font_name")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val CUSTOM_FONT_IS_VF = booleanPreferencesKey("custom_font_is_vf")
        val CUSTOM_FONT_WGHT_MIN = floatPreferencesKey("custom_font_wght_min")
        val CUSTOM_FONT_WGHT_DEFAULT = floatPreferencesKey("custom_font_wght_default")
        val CUSTOM_FONT_WGHT_MAX = floatPreferencesKey("custom_font_wght_max")
        val AUDIO_DECODER_MODE = stringPreferencesKey("audio_decoder_mode")
        val AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")
        val REPLAY_GAIN_ENABLED = booleanPreferencesKey("replay_gain_enabled")
        val DEVICE_LYRIC_OFFSETS_JSON = stringPreferencesKey("device_lyric_offsets_json")
        val HAS_UNSEEN_TRASH = booleanPreferencesKey("has_unseen_trash")
        val SHOW_EXTERNAL_LYRICO = booleanPreferencesKey("show_external_lyrico")
        val SHOW_EXTERNAL_MUSIC_TAG = booleanPreferencesKey("show_external_music_tag")
        val SHOW_EXTERNAL_SALT_ANALYZER = booleanPreferencesKey("show_external_salt_analyzer")
        val SHOW_EXTERNAL_HEARUSY_SPECTRUM = booleanPreferencesKey("show_external_hearusy_spectrum")
        val TOAST_FONT_SIZE_SP = floatPreferencesKey("toast_font_size_sp")
        val TOAST_DURATION_SEC = intPreferencesKey("toast_duration_sec")
        val CRASH_RECOVERY_ENABLED = booleanPreferencesKey("crash_recovery_enabled")
        val AUTO_REFRESH_LIBRARY_ON_START = booleanPreferencesKey("auto_refresh_library_on_start")
        val STARTUP_SCREEN_MODE = stringPreferencesKey("startup_screen_mode")
        val MV_SHOW_RUBY = booleanPreferencesKey("mv_show_ruby")
        val MV_SHOW_TRANSLATION = booleanPreferencesKey("mv_show_translation")
        val MV_SHOW_AGENT_LABEL = booleanPreferencesKey("mv_show_agent_label")
        val MV_CONTROLS_ALWAYS_VISIBLE = booleanPreferencesKey("mv_controls_always_visible")
        val MV_TRACK_INFO_ALWAYS_VISIBLE = booleanPreferencesKey("mv_track_info_always_visible")
        val MV_CONTROLS_TIMEOUT_SEC = intPreferencesKey("mv_controls_timeout_sec")
        val MV_SHOW_GESTURE_HINT = booleanPreferencesKey("mv_show_gesture_hint")
        val MV_GESTURE_HINT_OPACITY_PERCENT = intPreferencesKey("mv_gesture_hint_opacity_percent")
        val MV_GESTURE_HINT_SCALE = floatPreferencesKey("mv_gesture_hint_scale")
        val MV_DYNAMIC_BG = booleanPreferencesKey("mv_dynamic_bg")
        val MV_FONT_SIZE_SP = floatPreferencesKey("mv_font_size_sp")
        val MV_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("mv_translation_font_size_sp")
        val MV_FONT_WEIGHT = intPreferencesKey("mv_font_weight")
        val MV_RUBY_SPACING_DP = floatPreferencesKey("mv_ruby_spacing_dp")
        val MV_PREVIEW_FONT_SIZE_SP = floatPreferencesKey("mv_preview_font_size_sp")
        val MV_PREVIEW_RUBY_FONT_SIZE_SP = floatPreferencesKey("mv_preview_ruby_font_size_sp")
        val MV_PREVIEW_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("mv_preview_translation_font_size_sp")
        val MV_PREVIEW_GAP_PORTRAIT_DP = floatPreferencesKey("mv_preview_gap_portrait_dp")
        val MV_PREVIEW_GAP_LANDSCAPE_DP = floatPreferencesKey("mv_preview_gap_landscape_dp")
        val MV_BACKGROUND_STYLE = stringPreferencesKey("mv_background_style")
        val MV_USE_COVER_BG = booleanPreferencesKey("mv_use_cover_bg")
        val MV_BG_DIM_PERCENT = intPreferencesKey("mv_bg_dim_percent")
        val MV_COVER_MOTION_ENABLED = booleanPreferencesKey("mv_cover_motion_enabled")
        val MV_TRACK_INFO_SCALE = floatPreferencesKey("mv_track_info_scale")
        val MV_LYRIC_EFFECT_STYLE = stringPreferencesKey("mv_lyric_effect_style")
        val MV_FOLLOW_COVER_COLOR = booleanPreferencesKey("mv_follow_cover_color")
        val MV_ORIENTATION_MODE = stringPreferencesKey("mv_orientation_mode")
        val KARAOKE_FONT_SIZE_SP = floatPreferencesKey("karaoke_font_size_sp")
        val KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE = booleanPreferencesKey("karaoke_line_timed_follow_font_size")
        val KARAOKE_LINE_TIMED_FONT_SIZE_SP = floatPreferencesKey("karaoke_line_timed_font_size_sp")
        val KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP = floatPreferencesKey("karaoke_line_timed_preview_font_size_sp")
        val KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("karaoke_line_timed_preview_translation_font_size_sp")
        val KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP = floatPreferencesKey("karaoke_line_timed_preview_gap_portrait_dp")
        val KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP = floatPreferencesKey("karaoke_line_timed_preview_gap_landscape_dp")
        val KARAOKE_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("karaoke_translation_font_size_sp")
        val KARAOKE_RUBY_FONT_SIZE_SP = floatPreferencesKey("karaoke_ruby_font_size_sp")
        val KARAOKE_FONT_WEIGHT = intPreferencesKey("karaoke_font_weight")
        val KARAOKE_BORDER_WIDTH_DP = floatPreferencesKey("karaoke_border_width_dp")
        val KARAOKE_SUNG_BORDER_COLOR_ARGB = intPreferencesKey("karaoke_sung_border_color_argb")
        val KARAOKE_UNSUNG_BORDER_COLOR_ARGB = intPreferencesKey("karaoke_unsung_border_color_argb")
        val KARAOKE_RUBY_SPACING_DP = floatPreferencesKey("karaoke_ruby_spacing_dp")
        val KARAOKE_RUBY_POSITION = stringPreferencesKey("karaoke_ruby_position")
        val KARAOKE_COLOR_SOURCE = stringPreferencesKey("karaoke_color_source")
        val KARAOKE_ENHANCED_COLOR_CONTRAST = booleanPreferencesKey("karaoke_enhanced_color_contrast")
        val KARAOKE_CUSTOM_COLOR_ARGB = intPreferencesKey("karaoke_custom_color_argb")
        val KARAOKE_OVERFLOW_MODE = stringPreferencesKey("karaoke_overflow_mode")
        val KARAOKE_COUNTDOWN_STYLE = stringPreferencesKey("karaoke_countdown_style")
        val KARAOKE_COUNTDOWN_SCALE = floatPreferencesKey("karaoke_countdown_scale")
        val KARAOKE_COUNTDOWN_BORDER_WIDTH_DP = floatPreferencesKey("karaoke_countdown_border_width_dp")
        val KARAOKE_COUNTDOWN_COLOR_SOURCE = stringPreferencesKey("karaoke_countdown_color_source")
        val KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB = intPreferencesKey("karaoke_countdown_custom_color_argb")
        val MV_SWEEP_BLUR_DP = floatPreferencesKey("mv_sweep_blur_dp")
        val MV_SWEEP_FEATHER_DP = floatPreferencesKey("mv_sweep_feather_dp")

        val HARMONY_FOLLOW_MAIN = booleanPreferencesKey("harmony_follow_main")
        val HARMONY_SCALE = floatPreferencesKey("harmony_scale")
        val HARMONY_FONT_SIZE_SP = floatPreferencesKey("harmony_font_size_sp")
        val HARMONY_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("harmony_translation_font_size_sp")
        val HARMONY_FONT_WEIGHT = intPreferencesKey("harmony_font_weight")
        val HARMONY_RUBY_SIZE_RATIO = floatPreferencesKey("harmony_ruby_size_ratio")
        val HARMONY_RUBY_SPACING_DP = floatPreferencesKey("harmony_ruby_spacing_dp")

        val MINI_HARMONY_FOLLOW_MAIN = booleanPreferencesKey("mini_harmony_follow_main")
        val MINI_HARMONY_SCALE = floatPreferencesKey("mini_harmony_scale")
        val MINI_HARMONY_FONT_SIZE_SP = floatPreferencesKey("mini_harmony_font_size_sp")
        val MINI_HARMONY_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("mini_harmony_translation_font_size_sp")
        val MINI_HARMONY_FONT_WEIGHT = intPreferencesKey("mini_harmony_font_weight")
        val MINI_HARMONY_RUBY_SIZE_RATIO = floatPreferencesKey("mini_harmony_ruby_size_ratio")
        val MINI_HARMONY_RUBY_SPACING_DP = floatPreferencesKey("mini_harmony_ruby_spacing_dp")

        val MV_HARMONY_AS_MAIN_LINE = booleanPreferencesKey("mv_harmony_as_main_line")
        val MV_HARMONY_FOLLOW_MAIN = booleanPreferencesKey("mv_harmony_follow_main")
        val MV_HARMONY_SCALE = floatPreferencesKey("mv_harmony_scale")
        val MV_HARMONY_FONT_SIZE_SP = floatPreferencesKey("mv_harmony_font_size_sp")
        val MV_HARMONY_TRANSLATION_FONT_SIZE_SP = floatPreferencesKey("mv_harmony_translation_font_size_sp")
        val MV_HARMONY_FONT_WEIGHT = intPreferencesKey("mv_harmony_font_weight")
        val MV_HARMONY_RUBY_SIZE_RATIO = floatPreferencesKey("mv_harmony_ruby_size_ratio")
        val MV_HARMONY_RUBY_SPACING_DP = floatPreferencesKey("mv_harmony_ruby_spacing_dp")
    }

    val styleConfigFlow: Flow<LyricStyleConfig> = context.styleDataStore.data.map { prefs ->
        val defaultMini = LyricVisualStyle.defaultMini()
        LyricStyleConfig(
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 26f).coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            translationFontSizeSp = (prefs[Keys.TRANSLATION_FONT_SIZE_SP] ?: LyricVisualStyle.DEFAULT_TRANSLATION_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            fontWeight = (prefs[Keys.FONT_WEIGHT] ?: 600).coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            rubySizeRatio = (prefs[Keys.RUBY_SIZE_RATIO] ?: 0.44f).coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            rubySpacingDp = (prefs[Keys.RUBY_SPACING_DP] ?: 0f).coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            rubyPosition = runCatching {
                RubyPosition.valueOf(prefs[Keys.RUBY_POSITION] ?: RubyPosition.OVER.name)
            }.getOrDefault(RubyPosition.OVER),
            lineSpacingDp = (prefs[Keys.LINE_SPACING_DP] ?: 26f).coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            showRuby = prefs[Keys.SHOW_RUBY] ?: true,
            showTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true,
            showRomanization = prefs[Keys.SHOW_ROMANIZATION] ?: false,
            showSongPart = prefs[Keys.SHOW_SONG_PART] ?: true,
            showAgentLabel = prefs[Keys.SHOW_AGENT_LABEL] ?: true,
            karaokeSweepEnabled = prefs[Keys.KARAOKE_SWEEP] ?: true,
            enhancedSweepContrast = prefs[Keys.ENHANCED_SWEEP_CONTRAST] ?: false,
            sweepBlurDp = (prefs[Keys.SWEEP_BLUR_DP] ?: LyricVisualStyle.DEFAULT_SWEEP_BLUR_DP)
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
                ?: LyricVisualStyle.DEFAULT_SWEEP_BLUR_DP,
            sweepFeatherDp = (prefs[Keys.SWEEP_FEATHER_DP] ?: LyricVisualStyle.DEFAULT_SWEEP_FEATHER_DP)
                .coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP),
            blurInactiveLines = prefs[Keys.BLUR_INACTIVE] ?: true,
            keepScreenOnOnLyrics = prefs[Keys.KEEP_SCREEN_ON_LYRICS] ?: false,
            playButtonSolidColor = prefs[Keys.PLAY_BUTTON_SOLID_COLOR] ?: false,
            loadOriginalCover = prefs[Keys.LOAD_ORIGINAL_COVER] ?: false,
            glowIntensity = (prefs[Keys.GLOW_INTENSITY] ?: 0.72f)
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
                ?: 0.72f,
            alignment = runCatching {
                LyricAlignment.valueOf(prefs[Keys.ALIGNMENT] ?: LyricAlignment.START.name)
            }.getOrDefault(LyricAlignment.START),
            preset = runCatching {
                LyricPresetId.valueOf(prefs[Keys.PRESET] ?: LyricPresetId.COVER_DYNAMIC.name)
            }.getOrDefault(LyricPresetId.COVER_DYNAMIC),
            lyriconEnabled = prefs[Keys.LYRICON_ENABLED] ?: true,
            lyriconPushRuby = prefs[Keys.LYRICON_PUSH_RUBY] ?: false,
            lyriconPushTranslation = prefs[Keys.LYRICON_PUSH_TRANSLATION] ?: true,
            lyriconWordByWord = prefs[Keys.LYRICON_WORD_BY_WORD] ?: true,
            lyricOffsetMs = (prefs[Keys.LYRIC_OFFSET_MS] ?: 0L).coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS),
            activeLinePositionFraction = (prefs[Keys.ACTIVE_LINE_POS] ?: LyricVisualStyle.DEFAULT_ACTIVE_LINE_POS)
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
            harmonyFollowMainStyle = prefs[Keys.HARMONY_FOLLOW_MAIN] ?: true,
            harmonyScale = (prefs[Keys.HARMONY_SCALE] ?: LyricVisualStyle.DEFAULT_HARMONY_SCALE)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
            harmonyFontSizeSp = (prefs[Keys.HARMONY_FONT_SIZE_SP] ?: LyricVisualStyle.DEFAULT_HARMONY_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyTranslationFontSizeSp = (prefs[Keys.HARMONY_TRANSLATION_FONT_SIZE_SP] ?: LyricVisualStyle.DEFAULT_HARMONY_TRANSLATION_FONT_SIZE_SP)
                .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
            harmonyFontWeight = (prefs[Keys.HARMONY_FONT_WEIGHT] ?: LyricVisualStyle.DEFAULT_HARMONY_FONT_WEIGHT)
                .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
            harmonyRubySizeRatio = (prefs[Keys.HARMONY_RUBY_SIZE_RATIO] ?: LyricVisualStyle.DEFAULT_HARMONY_RUBY_RATIO)
                .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            harmonyRubySpacingDp = (prefs[Keys.HARMONY_RUBY_SPACING_DP] ?: LyricVisualStyle.DEFAULT_HARMONY_RUBY_SPACING_DP)
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            miniFollowFullStyle = prefs[Keys.MINI_FOLLOW_FULL] ?: true,
            miniStyle = LyricVisualStyle(
                fontSizeSp = (prefs[Keys.MINI_FONT_SIZE_SP] ?: defaultMini.fontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                translationFontSizeSp = (prefs[Keys.MINI_TRANSLATION_FONT_SIZE_SP] ?: defaultMini.translationFontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                fontWeight = (prefs[Keys.MINI_FONT_WEIGHT] ?: defaultMini.fontWeight)
                    .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
                rubySizeRatio = (prefs[Keys.MINI_RUBY_SIZE_RATIO] ?: defaultMini.rubySizeRatio)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
                rubySpacingDp = (prefs[Keys.MINI_RUBY_SPACING_DP] ?: defaultMini.rubySpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
                rubyPosition = runCatching {
                    RubyPosition.valueOf(prefs[Keys.MINI_RUBY_POSITION] ?: defaultMini.rubyPosition.name)
                }.getOrDefault(defaultMini.rubyPosition),
                lineSpacingDp = (prefs[Keys.MINI_LINE_SPACING_DP] ?: defaultMini.lineSpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
                showRuby = prefs[Keys.MINI_SHOW_RUBY] ?: defaultMini.showRuby,
                showTranslation = prefs[Keys.MINI_SHOW_TRANSLATION] ?: defaultMini.showTranslation,
                showRomanization = prefs[Keys.MINI_SHOW_ROMANIZATION] ?: defaultMini.showRomanization,
                showSongPart = prefs[Keys.MINI_SHOW_SONG_PART] ?: defaultMini.showSongPart,
                showAgentLabel = prefs[Keys.MINI_SHOW_AGENT_LABEL] ?: defaultMini.showAgentLabel,
                karaokeSweepEnabled = prefs[Keys.MINI_KARAOKE_SWEEP] ?: defaultMini.karaokeSweepEnabled,
                enhancedSweepContrast = prefs[Keys.MINI_ENHANCED_SWEEP_CONTRAST] ?: defaultMini.enhancedSweepContrast,
                sweepBlurDp = (prefs[Keys.MINI_SWEEP_BLUR_DP] ?: defaultMini.sweepBlurDp)
                    .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
                    ?: defaultMini.sweepBlurDp,
                sweepFeatherDp = (prefs[Keys.MINI_SWEEP_FEATHER_DP] ?: defaultMini.sweepFeatherDp)
                    .coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP),
                blurInactiveLines = prefs[Keys.MINI_BLUR_INACTIVE] ?: defaultMini.blurInactiveLines,
                glowIntensity = (prefs[Keys.MINI_GLOW_INTENSITY] ?: defaultMini.glowIntensity)
                    .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
                    ?: defaultMini.glowIntensity,
                alignment = runCatching {
                    LyricAlignment.valueOf(prefs[Keys.MINI_ALIGNMENT] ?: defaultMini.alignment.name)
                }.getOrDefault(defaultMini.alignment),
                preset = runCatching {
                    LyricPresetId.valueOf(prefs[Keys.MINI_PRESET] ?: defaultMini.preset.name)
                }.getOrDefault(defaultMini.preset),
                lyricOffsetMs = (prefs[Keys.MINI_LYRIC_OFFSET_MS] ?: defaultMini.lyricOffsetMs)
                    .coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS),
                activeLinePositionFraction = (prefs[Keys.MINI_ACTIVE_LINE_POS] ?: defaultMini.activeLinePositionFraction)
                    .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS),
                harmonyFollowMainStyle = prefs[Keys.MINI_HARMONY_FOLLOW_MAIN] ?: defaultMini.harmonyFollowMainStyle,
                harmonyScale = (prefs[Keys.MINI_HARMONY_SCALE] ?: defaultMini.harmonyScale)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE),
                harmonyFontSizeSp = (prefs[Keys.MINI_HARMONY_FONT_SIZE_SP] ?: defaultMini.harmonyFontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                harmonyTranslationFontSizeSp = (prefs[Keys.MINI_HARMONY_TRANSLATION_FONT_SIZE_SP] ?: defaultMini.harmonyTranslationFontSizeSp)
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                harmonyFontWeight = (prefs[Keys.MINI_HARMONY_FONT_WEIGHT] ?: defaultMini.harmonyFontWeight)
                    .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT),
                harmonyRubySizeRatio = (prefs[Keys.MINI_HARMONY_RUBY_SIZE_RATIO] ?: defaultMini.harmonyRubySizeRatio)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
                harmonyRubySpacingDp = (prefs[Keys.MINI_HARMONY_RUBY_SPACING_DP] ?: defaultMini.harmonyRubySpacingDp)
                    .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            ),
            showExternalLyrico = prefs[Keys.SHOW_EXTERNAL_LYRICO] ?: true,
            showExternalMusicTag = prefs[Keys.SHOW_EXTERNAL_MUSIC_TAG] ?: true,
            showExternalSaltAnalyzer = prefs[Keys.SHOW_EXTERNAL_SALT_ANALYZER] ?: true,
            showExternalHearusySpectrum = prefs[Keys.SHOW_EXTERNAL_HEARUSY_SPECTRUM] ?: true,
        )
    }

    suspend fun save(config: LyricStyleConfig) {
        val mini = config.miniStyle
        context.styleDataStore.edit { prefs ->
            prefs[Keys.FONT_SIZE_SP] = config.fontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.TRANSLATION_FONT_SIZE_SP] = config.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.FONT_WEIGHT] = config.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT)
            prefs[Keys.RUBY_SIZE_RATIO] = config.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
            prefs[Keys.RUBY_SPACING_DP] = config.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
            prefs[Keys.RUBY_POSITION] = config.rubyPosition.name
            prefs[Keys.LINE_SPACING_DP] = config.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP)
            prefs[Keys.SHOW_RUBY] = config.showRuby
            prefs[Keys.SHOW_TRANSLATION] = config.showTranslation
            prefs[Keys.SHOW_ROMANIZATION] = config.showRomanization
            prefs[Keys.SHOW_SONG_PART] = config.showSongPart
            prefs[Keys.SHOW_AGENT_LABEL] = config.showAgentLabel
            prefs[Keys.KARAOKE_SWEEP] = config.karaokeSweepEnabled
            prefs[Keys.ENHANCED_SWEEP_CONTRAST] = config.enhancedSweepContrast
            prefs[Keys.SWEEP_BLUR_DP] = config.sweepBlurDp
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
                ?: LyricVisualStyle.DEFAULT_SWEEP_BLUR_DP
            prefs[Keys.SWEEP_FEATHER_DP] = config.sweepFeatherDp
                .coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
            prefs[Keys.BLUR_INACTIVE] = config.blurInactiveLines
            prefs[Keys.KEEP_SCREEN_ON_LYRICS] = config.keepScreenOnOnLyrics
            prefs[Keys.PLAY_BUTTON_SOLID_COLOR] = config.playButtonSolidColor
            prefs[Keys.LOAD_ORIGINAL_COVER] = config.loadOriginalCover
            prefs[Keys.GLOW_INTENSITY] = config.glowIntensity
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
                ?: 0.72f
            prefs[Keys.ALIGNMENT] = config.alignment.name
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.LYRICON_ENABLED] = config.lyriconEnabled
            prefs[Keys.LYRICON_PUSH_RUBY] = config.lyriconPushRuby
            prefs[Keys.LYRICON_PUSH_TRANSLATION] = config.lyriconPushTranslation
            prefs[Keys.LYRICON_WORD_BY_WORD] = config.lyriconWordByWord
            prefs[Keys.LYRIC_OFFSET_MS] = config.lyricOffsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS)
            prefs[Keys.ACTIVE_LINE_POS] = config.activeLinePositionFraction
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS)
            prefs[Keys.HARMONY_FOLLOW_MAIN] = config.harmonyFollowMainStyle
            prefs[Keys.HARMONY_SCALE] = config.harmonyScale
                .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE)
            prefs[Keys.HARMONY_FONT_SIZE_SP] = config.harmonyFontSizeSp
                .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.HARMONY_TRANSLATION_FONT_SIZE_SP] = config.harmonyTranslationFontSizeSp
                .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.HARMONY_FONT_WEIGHT] = ((config.harmonyFontWeight / 100) * 100)
                .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT)
            prefs[Keys.HARMONY_RUBY_SIZE_RATIO] = config.harmonyRubySizeRatio
                .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
            prefs[Keys.HARMONY_RUBY_SPACING_DP] = config.harmonyRubySpacingDp
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)

            prefs[Keys.MINI_FOLLOW_FULL] = config.miniFollowFullStyle
            prefs[Keys.MINI_FONT_SIZE_SP] = mini.fontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.MINI_TRANSLATION_FONT_SIZE_SP] = mini.translationFontSizeSp.coerceIn(LyricVisualStyle.MIN_MINI_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.MINI_FONT_WEIGHT] = mini.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT)
            prefs[Keys.MINI_RUBY_SIZE_RATIO] = mini.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
            prefs[Keys.MINI_RUBY_SPACING_DP] = mini.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
            prefs[Keys.MINI_RUBY_POSITION] = mini.rubyPosition.name
            prefs[Keys.MINI_LINE_SPACING_DP] = mini.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP)
            prefs[Keys.MINI_SHOW_RUBY] = mini.showRuby
            prefs[Keys.MINI_SHOW_TRANSLATION] = mini.showTranslation
            prefs[Keys.MINI_SHOW_ROMANIZATION] = mini.showRomanization
            prefs[Keys.MINI_SHOW_SONG_PART] = mini.showSongPart
            prefs[Keys.MINI_SHOW_AGENT_LABEL] = mini.showAgentLabel
            prefs[Keys.MINI_KARAOKE_SWEEP] = mini.karaokeSweepEnabled
            prefs[Keys.MINI_ENHANCED_SWEEP_CONTRAST] = mini.enhancedSweepContrast
            prefs[Keys.MINI_SWEEP_BLUR_DP] = mini.sweepBlurDp
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
                ?: LyricVisualStyle.DEFAULT_SWEEP_BLUR_DP
            prefs[Keys.MINI_SWEEP_FEATHER_DP] = mini.sweepFeatherDp
                .coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
            prefs[Keys.MINI_BLUR_INACTIVE] = mini.blurInactiveLines
            prefs[Keys.MINI_GLOW_INTENSITY] = mini.glowIntensity
                .takeIf { it.isFinite() }?.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
                ?: 0.72f
            prefs[Keys.MINI_ALIGNMENT] = mini.alignment.name
            prefs[Keys.MINI_PRESET] = mini.preset.name
            prefs[Keys.MINI_LYRIC_OFFSET_MS] = mini.lyricOffsetMs.coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS)
            prefs[Keys.MINI_ACTIVE_LINE_POS] = mini.activeLinePositionFraction
                .coerceIn(LyricVisualStyle.MIN_ACTIVE_LINE_POS, LyricVisualStyle.MAX_ACTIVE_LINE_POS)
            prefs[Keys.MINI_HARMONY_FOLLOW_MAIN] = mini.harmonyFollowMainStyle
            prefs[Keys.MINI_HARMONY_SCALE] = mini.harmonyScale
                .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE)
            prefs[Keys.MINI_HARMONY_FONT_SIZE_SP] = mini.harmonyFontSizeSp
                .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.MINI_HARMONY_TRANSLATION_FONT_SIZE_SP] = mini.harmonyTranslationFontSizeSp
                .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
            prefs[Keys.MINI_HARMONY_FONT_WEIGHT] = ((mini.harmonyFontWeight / 100) * 100)
                .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT)
            prefs[Keys.MINI_HARMONY_RUBY_SIZE_RATIO] = mini.harmonyRubySizeRatio
                .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
            prefs[Keys.MINI_HARMONY_RUBY_SPACING_DP] = mini.harmonyRubySpacingDp
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
            prefs[Keys.SHOW_EXTERNAL_LYRICO] = config.showExternalLyrico
            prefs[Keys.SHOW_EXTERNAL_MUSIC_TAG] = config.showExternalMusicTag
            prefs[Keys.SHOW_EXTERNAL_SALT_ANALYZER] = config.showExternalSaltAnalyzer
            prefs[Keys.SHOW_EXTERNAL_HEARUSY_SPECTRUM] = config.showExternalHearusySpectrum
        }
    }

    val sortOptionFlow: Flow<LibrarySortOption> = context.styleDataStore.data.map { prefs ->
        val field = runCatching {
            LibrarySortField.valueOf(prefs[Keys.SORT_FIELD] ?: LibrarySortField.IMPORTED_TIME.name)
        }.getOrDefault(LibrarySortField.IMPORTED_TIME)
        val direction = runCatching {
            SortDirection.valueOf(prefs[Keys.SORT_DIRECTION] ?: SortDirection.DESC.name)
        }.getOrDefault(SortDirection.DESC)
        LibrarySortOption(field = field, direction = direction)
    }

    suspend fun saveSortOption(option: LibrarySortOption) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.SORT_FIELD] = option.field.name
            prefs[Keys.SORT_DIRECTION] = option.direction.name
        }
    }

    val artistSortOptionFlow: Flow<ArtistSortOption> = context.styleDataStore.data.map { prefs ->
        val field = runCatching {
            ArtistSortField.valueOf(prefs[Keys.ARTIST_SORT_FIELD] ?: ArtistSortField.NAME.name)
        }.getOrDefault(ArtistSortField.NAME)
        val direction = runCatching {
            SortDirection.valueOf(prefs[Keys.ARTIST_SORT_DIRECTION] ?: SortDirection.ASC.name)
        }.getOrDefault(SortDirection.ASC)
        ArtistSortOption(field = field, direction = direction)
    }

    suspend fun saveArtistSortOption(option: ArtistSortOption) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.ARTIST_SORT_FIELD] = option.field.name
            prefs[Keys.ARTIST_SORT_DIRECTION] = option.direction.name
        }
    }

    val albumSortOptionFlow: Flow<AlbumSortOption> = context.styleDataStore.data.map { prefs ->
        val field = runCatching {
            AlbumSortField.valueOf(prefs[Keys.ALBUM_SORT_FIELD] ?: AlbumSortField.NAME.name)
        }.getOrDefault(AlbumSortField.NAME)
        val direction = runCatching {
            SortDirection.valueOf(prefs[Keys.ALBUM_SORT_DIRECTION] ?: SortDirection.ASC.name)
        }.getOrDefault(SortDirection.ASC)
        AlbumSortOption(field = field, direction = direction)
    }

    suspend fun saveAlbumSortOption(option: AlbumSortOption) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.ALBUM_SORT_FIELD] = option.field.name
            prefs[Keys.ALBUM_SORT_DIRECTION] = option.direction.name
        }
    }

    val playbackModeFlow: Flow<PlaybackMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            PlaybackMode.valueOf(prefs[Keys.PLAYBACK_MODE] ?: PlaybackMode.LIST_LOOP.name)
        }.getOrDefault(PlaybackMode.LIST_LOOP)
    }

    suspend fun savePlaybackMode(mode: PlaybackMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.PLAYBACK_MODE] = mode.name
        }
    }

    val themeModeFlow: Flow<ThemeMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    val pureBlackBgFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.PURE_BLACK_BG] ?: false
    }

    suspend fun savePureBlackBg(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.PURE_BLACK_BG] = enabled
        }
    }

    val monetColorEnabledFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MONET_COLOR_ENABLED] ?: false
    }

    suspend fun saveMonetColorEnabled(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MONET_COLOR_ENABLED] = enabled
        }
    }

    val monetColorSourceFlow: Flow<MonetColorSource> = context.styleDataStore.data.map { prefs ->
        runCatching {
            MonetColorSource.valueOf(prefs[Keys.MONET_COLOR_SOURCE] ?: MonetColorSource.WALLPAPER.name)
        }.getOrDefault(MonetColorSource.WALLPAPER)
    }

    suspend fun saveMonetColorSource(source: MonetColorSource) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MONET_COLOR_SOURCE] = source.name
        }
    }

    val screenOrientationModeFlow: Flow<ScreenOrientationMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            ScreenOrientationMode.valueOf(prefs[Keys.SCREEN_ORIENTATION_MODE] ?: ScreenOrientationMode.SYSTEM.name)
        }.getOrDefault(ScreenOrientationMode.SYSTEM)
    }

    suspend fun saveScreenOrientationMode(mode: ScreenOrientationMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.SCREEN_ORIENTATION_MODE] = mode.name
        }
    }

    val globalDisplayScaleFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.GLOBAL_DISPLAY_SCALE] ?: DEFAULT_GLOBAL_DISPLAY_SCALE)
            .coerceIn(MIN_GLOBAL_DISPLAY_SCALE, MAX_GLOBAL_DISPLAY_SCALE)
    }

    suspend fun saveGlobalDisplayScale(scale: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_DISPLAY_SCALE] = scale
                .coerceIn(MIN_GLOBAL_DISPLAY_SCALE, MAX_GLOBAL_DISPLAY_SCALE)
        }
    }

    val globalFontConfigFlow: Flow<GlobalFontConfig> = context.styleDataStore.data.map { prefs ->
        val mode = runCatching {
            GlobalFontMode.valueOf(prefs[Keys.GLOBAL_FONT_MODE] ?: GlobalFontMode.DEFAULT.name)
        }.getOrDefault(GlobalFontMode.DEFAULT)
        val rawPath = prefs[Keys.CUSTOM_FONT_PATH]
        val hasPath = !rawPath.isNullOrBlank()
        val effectiveMode = if (mode == GlobalFontMode.CUSTOM && !hasPath) {
            GlobalFontMode.DEFAULT
        } else {
            mode
        }
        val minW = (prefs[Keys.CUSTOM_FONT_WGHT_MIN] ?: GlobalFontConfig.MIN_FONT_WEIGHT.toFloat())
            .takeIf { it.isFinite() }
            ?.coerceIn(GlobalFontConfig.MIN_FONT_WEIGHT.toFloat(), (GlobalFontConfig.MAX_FONT_WEIGHT - 1).toFloat())
            ?: GlobalFontConfig.MIN_FONT_WEIGHT.toFloat()
        val maxW = (prefs[Keys.CUSTOM_FONT_WGHT_MAX] ?: GlobalFontConfig.MAX_FONT_WEIGHT.toFloat())
            .takeIf { it.isFinite() }
            ?.coerceIn(minW + 1f, GlobalFontConfig.MAX_FONT_WEIGHT.toFloat())
            ?: GlobalFontConfig.MAX_FONT_WEIGHT.toFloat()
        val defW = (prefs[Keys.CUSTOM_FONT_WGHT_DEFAULT] ?: GlobalFontConfig.DEFAULT_FONT_WEIGHT.toFloat())
            .takeIf { it.isFinite() }
            ?.coerceIn(minW, maxW)
            ?: GlobalFontConfig.DEFAULT_FONT_WEIGHT.toFloat()
        val weight = (prefs[Keys.GLOBAL_FONT_WEIGHT] ?: GlobalFontConfig.DEFAULT_FONT_WEIGHT)
            .coerceIn(GlobalFontConfig.MIN_FONT_WEIGHT, GlobalFontConfig.MAX_FONT_WEIGHT)
        GlobalFontConfig(
            mode = effectiveMode,
            weight = weight,
            customFontName = prefs[Keys.CUSTOM_FONT_NAME],
            customFontPath = rawPath,
            customFontIsVariable = prefs[Keys.CUSTOM_FONT_IS_VF] ?: false,
            customFontWghtMin = minW,
            customFontWghtDefault = defW,
            customFontWghtMax = maxW,
        )
    }

    suspend fun saveGlobalFontMode(mode: GlobalFontMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_FONT_MODE] = mode.name
        }
    }

    suspend fun saveGlobalFontWeight(weight: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_FONT_WEIGHT] = weight.coerceIn(
                GlobalFontConfig.MIN_FONT_WEIGHT,
                GlobalFontConfig.MAX_FONT_WEIGHT,
            )
        }
    }

    suspend fun saveCustomFont(info: ImportedFontInfo, initialWeight: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_FONT_NAME] = info.displayName
            prefs[Keys.CUSTOM_FONT_PATH] = info.path
            prefs[Keys.CUSTOM_FONT_IS_VF] = info.isVariable
            prefs[Keys.CUSTOM_FONT_WGHT_MIN] = info.wghtAxis.min
            prefs[Keys.CUSTOM_FONT_WGHT_DEFAULT] = info.wghtAxis.defaultValue
            prefs[Keys.CUSTOM_FONT_WGHT_MAX] = info.wghtAxis.max
            prefs[Keys.GLOBAL_FONT_MODE] = GlobalFontMode.CUSTOM.name
            prefs[Keys.GLOBAL_FONT_WEIGHT] = initialWeight.coerceIn(
                GlobalFontConfig.MIN_FONT_WEIGHT,
                GlobalFontConfig.MAX_FONT_WEIGHT,
            )
        }
    }

    suspend fun clearCustomFont() {
        context.styleDataStore.edit { prefs ->
            prefs.remove(Keys.CUSTOM_FONT_NAME)
            prefs.remove(Keys.CUSTOM_FONT_PATH)
            prefs.remove(Keys.CUSTOM_FONT_IS_VF)
            prefs.remove(Keys.CUSTOM_FONT_WGHT_MIN)
            prefs.remove(Keys.CUSTOM_FONT_WGHT_DEFAULT)
            prefs.remove(Keys.CUSTOM_FONT_WGHT_MAX)
            if (prefs[Keys.GLOBAL_FONT_MODE] == GlobalFontMode.CUSTOM.name) {
                prefs[Keys.GLOBAL_FONT_MODE] = GlobalFontMode.DEFAULT.name
            }
        }
    }

    val audioDecoderModeFlow: Flow<AudioDecoderMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            AudioDecoderMode.valueOf(prefs[Keys.AUDIO_DECODER_MODE] ?: AudioDecoderMode.HARDWARE.name)
        }.getOrDefault(AudioDecoderMode.HARDWARE)
    }

    suspend fun saveAudioDecoderMode(mode: AudioDecoderMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.AUDIO_DECODER_MODE] = mode.name
        }
    }

    val audioOutputModeFlow: Flow<AudioOutputMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            AudioOutputMode.valueOf(prefs[Keys.AUDIO_OUTPUT_MODE] ?: AudioOutputMode.HIGH_PRECISION_FLOAT.name)
        }.getOrDefault(AudioOutputMode.HIGH_PRECISION_FLOAT)
    }

    suspend fun saveAudioOutputMode(mode: AudioOutputMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.AUDIO_OUTPUT_MODE] = mode.name
        }
    }

    val replayGainEnabledFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.REPLAY_GAIN_ENABLED] ?: false
    }

    suspend fun saveReplayGainEnabled(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.REPLAY_GAIN_ENABLED] = enabled
        }
    }

    val deviceLyricOffsetsFlow: Flow<List<AudioDeviceOffsetProfile>> = context.styleDataStore.data.map { prefs ->
        AudioDeviceOffsetRules.decodeProfiles(prefs[Keys.DEVICE_LYRIC_OFFSETS_JSON])
            .sortedByDescending { it.lastConnectedAtMs }
    }

    suspend fun upsertDeviceLyricOffset(profile: AudioDeviceOffsetProfile) {
        val clamped = profile.copy(
            offsetMs = AudioDeviceOffsetRules.clampOffsetMs(profile.offsetMs),
        )
        context.styleDataStore.edit { prefs ->
            val current = AudioDeviceOffsetRules.decodeProfiles(prefs[Keys.DEVICE_LYRIC_OFFSETS_JSON])
                .toMutableList()
            val idx = current.indexOfFirst { it.key == clamped.key }
            if (idx >= 0) {
                current[idx] = clamped
            } else {
                current.add(clamped)
            }
            prefs[Keys.DEVICE_LYRIC_OFFSETS_JSON] = AudioDeviceOffsetRules.encodeProfiles(
                current.sortedByDescending { it.lastConnectedAtMs }
            )
        }
    }

    suspend fun removeDeviceLyricOffset(deviceKey: String) {
        context.styleDataStore.edit { prefs ->
            val current = AudioDeviceOffsetRules.decodeProfiles(prefs[Keys.DEVICE_LYRIC_OFFSETS_JSON])
            val filtered = current.filterNot { it.key == deviceKey }
            prefs[Keys.DEVICE_LYRIC_OFFSETS_JSON] = AudioDeviceOffsetRules.encodeProfiles(filtered)
        }
    }

    val authorizedFolderUrisFlow: Flow<Set<String>> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.AUTHORIZED_FOLDER_URIS] ?: emptySet()
    }

    suspend fun addAuthorizedFolder(uriString: String) {
        context.styleDataStore.edit { prefs ->
            val current = prefs[Keys.AUTHORIZED_FOLDER_URIS] ?: emptySet()
            prefs[Keys.AUTHORIZED_FOLDER_URIS] = current + uriString
        }
    }

    suspend fun clearAuthorizedFolders() {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.AUTHORIZED_FOLDER_URIS] = emptySet()
        }
    }

    val hasUnseenTrashFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.HAS_UNSEEN_TRASH] ?: false
    }

    suspend fun setHasUnseenTrash(unseen: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.HAS_UNSEEN_TRASH] = unseen
        }
    }

    val toastFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.TOAST_FONT_SIZE_SP] ?: DEFAULT_TOAST_FONT_SIZE_SP)
            .coerceIn(MIN_TOAST_FONT_SIZE_SP, MAX_TOAST_FONT_SIZE_SP)
    }

    suspend fun saveToastFontSizeSp(sp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.TOAST_FONT_SIZE_SP] = sp.coerceIn(MIN_TOAST_FONT_SIZE_SP, MAX_TOAST_FONT_SIZE_SP)
        }
    }

    val toastDurationSecFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.TOAST_DURATION_SEC] ?: DEFAULT_TOAST_DURATION_SEC)
            .coerceIn(MIN_TOAST_DURATION_SEC, MAX_TOAST_DURATION_SEC)
    }

    suspend fun saveToastDurationSec(seconds: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.TOAST_DURATION_SEC] = seconds.coerceIn(MIN_TOAST_DURATION_SEC, MAX_TOAST_DURATION_SEC)
        }
    }

    val crashRecoveryEnabledFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.CRASH_RECOVERY_ENABLED] ?: true
    }

    suspend fun saveCrashRecoveryEnabled(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.CRASH_RECOVERY_ENABLED] = enabled
        }
    }

    val autoRefreshLibraryOnStartFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.AUTO_REFRESH_LIBRARY_ON_START] ?: true
    }

    suspend fun saveAutoRefreshLibraryOnStart(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.AUTO_REFRESH_LIBRARY_ON_START] = enabled
        }
    }

    val startupScreenModeFlow: Flow<StartupScreenMode> = context.styleDataStore.data.map { prefs ->
        runCatching {
            StartupScreenMode.valueOf(prefs[Keys.STARTUP_SCREEN_MODE] ?: StartupScreenMode.LYRICS.name)
        }.getOrDefault(StartupScreenMode.LYRICS)
    }

    suspend fun saveStartupScreenMode(mode: StartupScreenMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.STARTUP_SCREEN_MODE] = mode.name
        }
    }

    val mvShowRubyFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_SHOW_RUBY] ?: true
    }

    suspend fun saveMvShowRuby(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SHOW_RUBY] = enabled
        }
    }

    val mvShowTranslationFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_SHOW_TRANSLATION] ?: true
    }

    suspend fun saveMvShowTranslation(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SHOW_TRANSLATION] = enabled
        }
    }

    val mvShowAgentLabelFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_SHOW_AGENT_LABEL] ?: true
    }

    suspend fun saveMvShowAgentLabel(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SHOW_AGENT_LABEL] = enabled
        }
    }

    val mvOrientationModeFlow: Flow<ScreenOrientationMode> = context.styleDataStore.data.map { prefs ->
        val raw = prefs[Keys.MV_ORIENTATION_MODE]
        runCatching {
            if (raw != null) ScreenOrientationMode.valueOf(raw) else ScreenOrientationMode.LANDSCAPE
        }.getOrDefault(ScreenOrientationMode.LANDSCAPE)
    }

    suspend fun saveMvOrientationMode(mode: ScreenOrientationMode) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_ORIENTATION_MODE] = mode.name
        }
    }

    val mvControlsAlwaysVisibleFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_CONTROLS_ALWAYS_VISIBLE] ?: true
    }

    suspend fun saveMvControlsAlwaysVisible(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_CONTROLS_ALWAYS_VISIBLE] = enabled
        }
    }

    val mvTrackInfoAlwaysVisibleFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_TRACK_INFO_ALWAYS_VISIBLE] ?: true
    }

    suspend fun saveMvTrackInfoAlwaysVisible(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_TRACK_INFO_ALWAYS_VISIBLE] = enabled
        }
    }

    val mvControlsTimeoutSecFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_CONTROLS_TIMEOUT_SEC] ?: DEFAULT_MV_CONTROLS_TIMEOUT_SEC)
            .coerceIn(MIN_MV_CONTROLS_TIMEOUT_SEC, MAX_MV_CONTROLS_TIMEOUT_SEC)
    }

    suspend fun saveMvControlsTimeoutSec(seconds: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_CONTROLS_TIMEOUT_SEC] = seconds
                .coerceIn(MIN_MV_CONTROLS_TIMEOUT_SEC, MAX_MV_CONTROLS_TIMEOUT_SEC)
        }
    }

    val mvShowGestureHintFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_SHOW_GESTURE_HINT] ?: true
    }

    suspend fun saveMvShowGestureHint(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SHOW_GESTURE_HINT] = enabled
        }
    }

    val mvGestureHintOpacityPercentFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_GESTURE_HINT_OPACITY_PERCENT] ?: DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT)
            .coerceIn(MIN_MV_GESTURE_HINT_OPACITY_PERCENT, MAX_MV_GESTURE_HINT_OPACITY_PERCENT)
    }

    suspend fun saveMvGestureHintOpacityPercent(percent: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_GESTURE_HINT_OPACITY_PERCENT] = percent
                .coerceIn(MIN_MV_GESTURE_HINT_OPACITY_PERCENT, MAX_MV_GESTURE_HINT_OPACITY_PERCENT)
        }
    }

    val mvGestureHintScaleFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_GESTURE_HINT_SCALE] ?: DEFAULT_MV_GESTURE_HINT_SCALE)
            .coerceIn(MIN_MV_GESTURE_HINT_SCALE, MAX_MV_GESTURE_HINT_SCALE)
    }

    suspend fun saveMvGestureHintScale(scale: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_GESTURE_HINT_SCALE] = scale
                .coerceIn(MIN_MV_GESTURE_HINT_SCALE, MAX_MV_GESTURE_HINT_SCALE)
        }
    }

    val mvDynamicBackgroundFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_DYNAMIC_BG] ?: true
    }

    suspend fun saveMvDynamicBackground(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_DYNAMIC_BG] = enabled
        }
    }

    val mvFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_FONT_SIZE_SP] ?: DEFAULT_MV_FONT_SIZE_SP)
            .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveMvFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val mvTranslationFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_TRANSLATION_FONT_SIZE_SP] ?: DEFAULT_MV_TRANSLATION_FONT_SIZE_SP)
            .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveMvTranslationFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_TRANSLATION_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val mvFontWeightFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_FONT_WEIGHT] ?: DEFAULT_MV_FONT_WEIGHT)
            .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
    }

    suspend fun saveMvFontWeight(weight: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_FONT_WEIGHT] = ((weight / 100) * 100)
                .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
        }
    }

    val mvRubySpacingDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_RUBY_SPACING_DP] ?: DEFAULT_MV_RUBY_SPACING_DP)
            .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
    }

    suspend fun saveMvRubySpacingDp(spacingDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_RUBY_SPACING_DP] = spacingDp
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
        }
    }

    val mvBackgroundStyleFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_BACKGROUND_STYLE] ?: DEFAULT_MV_BACKGROUND_STYLE
    }

    suspend fun saveMvBackgroundStyle(styleId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_BACKGROUND_STYLE] = styleId
        }
    }

    val mvUseCoverAsBgFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_USE_COVER_BG] ?: true
    }

    suspend fun saveMvUseCoverAsBg(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_USE_COVER_BG] = enabled
        }
    }

    val mvBgDimPercentFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_BG_DIM_PERCENT] ?: DEFAULT_MV_BG_DIM_PERCENT)
            .coerceIn(MIN_MV_BG_DIM_PERCENT, MAX_MV_BG_DIM_PERCENT)
    }

    suspend fun saveMvBgDimPercent(percent: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_BG_DIM_PERCENT] = percent
                .coerceIn(MIN_MV_BG_DIM_PERCENT, MAX_MV_BG_DIM_PERCENT)
        }
    }

    val mvCoverMotionEnabledFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_COVER_MOTION_ENABLED] ?: true
    }

    suspend fun saveMvCoverMotionEnabled(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_COVER_MOTION_ENABLED] = enabled
        }
    }

    val mvTrackInfoScaleFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_TRACK_INFO_SCALE] ?: DEFAULT_MV_TRACK_INFO_SCALE)
            .coerceIn(MIN_MV_TRACK_INFO_SCALE, MAX_MV_TRACK_INFO_SCALE)
    }

    suspend fun saveMvTrackInfoScale(scale: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_TRACK_INFO_SCALE] = scale
                .coerceIn(MIN_MV_TRACK_INFO_SCALE, MAX_MV_TRACK_INFO_SCALE)
        }
    }

    val mvLyricEffectStyleFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_LYRIC_EFFECT_STYLE] ?: DEFAULT_MV_LYRIC_EFFECT_STYLE
    }

    suspend fun saveMvLyricEffectStyle(styleId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_LYRIC_EFFECT_STYLE] = styleId
        }
    }

    val mvFollowCoverColorFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_FOLLOW_COVER_COLOR] ?: true
    }

    suspend fun saveMvFollowCoverColor(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_FOLLOW_COVER_COLOR] = enabled
        }
    }

    val karaokeFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_FONT_SIZE_SP)
            .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val karaokeLineTimedFollowFontSizeFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE] ?: DEFAULT_KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE
    }

    suspend fun saveKaraokeLineTimedFollowFontSize(follow: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE] = follow
        }
    }

    val karaokeLineTimedFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_LINE_TIMED_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_LINE_TIMED_FONT_SIZE_SP)
            .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeLineTimedFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val mvPreviewFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_PREVIEW_FONT_SIZE_SP] ?: DEFAULT_MV_PREVIEW_FONT_SIZE_SP)
            .coerceIn(MIN_MV_PREVIEW_FONT_SIZE_SP, MAX_MV_PREVIEW_FONT_SIZE_SP)
    }

    suspend fun saveMvPreviewFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_PREVIEW_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_PREVIEW_FONT_SIZE_SP, MAX_MV_PREVIEW_FONT_SIZE_SP)
        }
    }

    val mvPreviewRubyFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_PREVIEW_RUBY_FONT_SIZE_SP] ?: DEFAULT_MV_PREVIEW_RUBY_FONT_SIZE_SP)
            .coerceIn(MIN_MV_PREVIEW_RUBY_FONT_SIZE_SP, MAX_MV_PREVIEW_RUBY_FONT_SIZE_SP)
    }

    suspend fun saveMvPreviewRubyFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_PREVIEW_RUBY_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_PREVIEW_RUBY_FONT_SIZE_SP, MAX_MV_PREVIEW_RUBY_FONT_SIZE_SP)
        }
    }

    val mvPreviewTranslationFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_PREVIEW_TRANSLATION_FONT_SIZE_SP] ?: DEFAULT_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP)
            .coerceIn(MIN_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP, MAX_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP)
    }

    suspend fun saveMvPreviewTranslationFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_PREVIEW_TRANSLATION_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP, MAX_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP)
        }
    }

    val mvPreviewGapPortraitDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_PREVIEW_GAP_PORTRAIT_DP] ?: DEFAULT_MV_PREVIEW_GAP_PORTRAIT_DP)
            .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
    }

    suspend fun saveMvPreviewGapPortraitDp(gapDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_PREVIEW_GAP_PORTRAIT_DP] = gapDp
                .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
        }
    }

    val mvPreviewGapLandscapeDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_PREVIEW_GAP_LANDSCAPE_DP] ?: DEFAULT_MV_PREVIEW_GAP_LANDSCAPE_DP)
            .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
    }

    suspend fun saveMvPreviewGapLandscapeDp(gapDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_PREVIEW_GAP_LANDSCAPE_DP] = gapDp
                .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
        }
    }

    val karaokeLineTimedPreviewFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP)
            .coerceIn(MIN_MV_PREVIEW_FONT_SIZE_SP, MAX_MV_PREVIEW_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeLineTimedPreviewFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_PREVIEW_FONT_SIZE_SP, MAX_MV_PREVIEW_FONT_SIZE_SP)
        }
    }

    val karaokeLineTimedPreviewTranslationFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP)
            .coerceIn(MIN_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP, MAX_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeLineTimedPreviewTranslationFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP, MAX_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP)
        }
    }

    val karaokeLineTimedPreviewGapPortraitDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP] ?: DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP)
            .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
    }

    suspend fun saveKaraokeLineTimedPreviewGapPortraitDp(gapDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP] = gapDp
                .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
        }
    }

    val karaokeLineTimedPreviewGapLandscapeDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP] ?: DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP)
            .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
    }

    suspend fun saveKaraokeLineTimedPreviewGapLandscapeDp(gapDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP] = gapDp
                .coerceIn(MIN_MV_PREVIEW_GAP_DP, MAX_MV_PREVIEW_GAP_DP)
        }
    }

    val karaokeTranslationFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_TRANSLATION_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_TRANSLATION_FONT_SIZE_SP)
            .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeTranslationFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_TRANSLATION_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val karaokeRubyFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_RUBY_FONT_SIZE_SP] ?: DEFAULT_KARAOKE_RUBY_FONT_SIZE_SP)
            .coerceIn(MIN_KARAOKE_RUBY_FONT_SIZE_SP, MAX_KARAOKE_RUBY_FONT_SIZE_SP)
    }

    suspend fun saveKaraokeRubyFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_RUBY_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_KARAOKE_RUBY_FONT_SIZE_SP, MAX_KARAOKE_RUBY_FONT_SIZE_SP)
        }
    }

    val karaokeFontWeightFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_FONT_WEIGHT] ?: DEFAULT_KARAOKE_FONT_WEIGHT)
            .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
    }

    suspend fun saveKaraokeFontWeight(weight: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_FONT_WEIGHT] = ((weight / 100) * 100)
                .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
        }
    }

    val karaokeBorderWidthDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_BORDER_WIDTH_DP] ?: DEFAULT_KARAOKE_BORDER_WIDTH_DP)
            .coerceIn(MIN_KARAOKE_BORDER_WIDTH_DP, MAX_KARAOKE_BORDER_WIDTH_DP)
    }

    suspend fun saveKaraokeBorderWidthDp(widthDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_BORDER_WIDTH_DP] = widthDp
                .coerceIn(MIN_KARAOKE_BORDER_WIDTH_DP, MAX_KARAOKE_BORDER_WIDTH_DP)
        }
    }

    val karaokeSungBorderColorArgbFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_SUNG_BORDER_COLOR_ARGB] ?: DEFAULT_KARAOKE_SUNG_BORDER_COLOR_ARGB) or 0xFF000000.toInt()
    }

    suspend fun saveKaraokeSungBorderColorArgb(argb: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_SUNG_BORDER_COLOR_ARGB] = argb or 0xFF000000.toInt()
        }
    }

    val karaokeUnsungBorderColorArgbFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_UNSUNG_BORDER_COLOR_ARGB] ?: DEFAULT_KARAOKE_UNSUNG_BORDER_COLOR_ARGB) or 0xFF000000.toInt()
    }

    suspend fun saveKaraokeUnsungBorderColorArgb(argb: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_UNSUNG_BORDER_COLOR_ARGB] = argb or 0xFF000000.toInt()
        }
    }

    val karaokeRubySpacingDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_RUBY_SPACING_DP] ?: DEFAULT_KARAOKE_RUBY_SPACING_DP)
            .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
    }

    suspend fun saveKaraokeRubySpacingDp(spacingDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_RUBY_SPACING_DP] = spacingDp
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
        }
    }

    val karaokeRubyPositionFlow: Flow<RubyPosition> = context.styleDataStore.data.map { prefs ->
        runCatching {
            RubyPosition.valueOf(prefs[Keys.KARAOKE_RUBY_POSITION] ?: RubyPosition.OVER.name)
        }.getOrDefault(RubyPosition.OVER)
    }

    suspend fun saveKaraokeRubyPosition(position: RubyPosition) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_RUBY_POSITION] = position.name
        }
    }

    val karaokeColorSourceFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_COLOR_SOURCE] ?: DEFAULT_KARAOKE_COLOR_SOURCE
    }

    suspend fun saveKaraokeColorSource(sourceId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COLOR_SOURCE] = sourceId
        }
    }

    val karaokeEnhancedColorContrastFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_ENHANCED_COLOR_CONTRAST] ?: DEFAULT_KARAOKE_ENHANCED_COLOR_CONTRAST
    }

    suspend fun saveKaraokeEnhancedColorContrast(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_ENHANCED_COLOR_CONTRAST] = enabled
        }
    }

    val karaokeCustomColorArgbFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_CUSTOM_COLOR_ARGB] ?: DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB) or 0xFF000000.toInt()
    }

    suspend fun saveKaraokeCustomColorArgb(argb: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_CUSTOM_COLOR_ARGB] = argb or 0xFF000000.toInt()
        }
    }

    val karaokeOverflowModeFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_OVERFLOW_MODE] ?: DEFAULT_KARAOKE_OVERFLOW_MODE
    }

    suspend fun saveKaraokeOverflowMode(modeId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_OVERFLOW_MODE] = modeId
        }
    }

    val karaokeCountdownStyleFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_COUNTDOWN_STYLE] ?: DEFAULT_KARAOKE_COUNTDOWN_STYLE
    }

    suspend fun saveKaraokeCountdownStyle(styleId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COUNTDOWN_STYLE] = styleId
        }
    }

    val karaokeCountdownScaleFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_COUNTDOWN_SCALE] ?: DEFAULT_KARAOKE_COUNTDOWN_SCALE)
            .coerceIn(MIN_KARAOKE_COUNTDOWN_SCALE, MAX_KARAOKE_COUNTDOWN_SCALE)
    }

    suspend fun saveKaraokeCountdownScale(scale: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COUNTDOWN_SCALE] = scale
                .coerceIn(MIN_KARAOKE_COUNTDOWN_SCALE, MAX_KARAOKE_COUNTDOWN_SCALE)
        }
    }

    val karaokeCountdownBorderWidthDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_COUNTDOWN_BORDER_WIDTH_DP] ?: DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP)
            .coerceIn(MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP, MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP)
    }

    suspend fun saveKaraokeCountdownBorderWidthDp(widthDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COUNTDOWN_BORDER_WIDTH_DP] = widthDp
                .coerceIn(MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP, MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP)
        }
    }

    val karaokeCountdownColorSourceFlow: Flow<String> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.KARAOKE_COUNTDOWN_COLOR_SOURCE] ?: DEFAULT_KARAOKE_COUNTDOWN_COLOR_SOURCE
    }

    suspend fun saveKaraokeCountdownColorSource(sourceId: String) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COUNTDOWN_COLOR_SOURCE] = sourceId
        }
    }

    val karaokeCountdownCustomColorArgbFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB] ?: DEFAULT_KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB) or
            0xFF000000.toInt()
    }

    suspend fun saveKaraokeCountdownCustomColorArgb(argb: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB] = argb or 0xFF000000.toInt()
        }
    }

    val mvSweepBlurDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_SWEEP_BLUR_DP] ?: DEFAULT_MV_SWEEP_BLUR_DP)
            .coerceIn(MIN_MV_SWEEP_BLUR_DP, MAX_MV_SWEEP_BLUR_DP)
    }

    suspend fun saveMvSweepBlurDp(blurDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SWEEP_BLUR_DP] = blurDp
                .coerceIn(MIN_MV_SWEEP_BLUR_DP, MAX_MV_SWEEP_BLUR_DP)
        }
    }

    val mvSweepFeatherDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_SWEEP_FEATHER_DP] ?: DEFAULT_MV_SWEEP_FEATHER_DP)
            .coerceIn(MIN_MV_SWEEP_FEATHER_DP, MAX_MV_SWEEP_FEATHER_DP)
    }

    suspend fun saveMvSweepFeatherDp(featherDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_SWEEP_FEATHER_DP] = featherDp
                .coerceIn(MIN_MV_SWEEP_FEATHER_DP, MAX_MV_SWEEP_FEATHER_DP)
        }
    }

    val mvHarmonyAsMainLineFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_HARMONY_AS_MAIN_LINE] ?: false
    }

    suspend fun saveMvHarmonyAsMainLine(enabled: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_AS_MAIN_LINE] = enabled
        }
    }

    val mvHarmonyFollowMainStyleFlow: Flow<Boolean> = context.styleDataStore.data.map { prefs ->
        prefs[Keys.MV_HARMONY_FOLLOW_MAIN] ?: true
    }

    suspend fun saveMvHarmonyFollowMainStyle(follow: Boolean) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_FOLLOW_MAIN] = follow
        }
    }

    val mvHarmonyScaleFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_SCALE] ?: LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE)
            .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE)
    }

    suspend fun saveMvHarmonyScale(scale: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_SCALE] = scale
                .coerceIn(LyricVisualStyle.MIN_HARMONY_SCALE, LyricVisualStyle.MAX_HARMONY_SCALE)
        }
    }

    val mvHarmonyFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_FONT_SIZE_SP] ?: DEFAULT_MV_HARMONY_FONT_SIZE_SP)
            .coerceIn(MIN_MV_HARMONY_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveMvHarmonyFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_HARMONY_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val mvHarmonyTranslationFontSizeSpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_TRANSLATION_FONT_SIZE_SP] ?: DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP)
            .coerceIn(MIN_MV_HARMONY_TRANSLATION_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
    }

    suspend fun saveMvHarmonyTranslationFontSizeSp(sizeSp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_TRANSLATION_FONT_SIZE_SP] = sizeSp
                .coerceIn(MIN_MV_HARMONY_TRANSLATION_FONT_SIZE_SP, MAX_MV_FONT_SIZE_SP)
        }
    }

    val mvHarmonyFontWeightFlow: Flow<Int> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_FONT_WEIGHT] ?: DEFAULT_MV_HARMONY_FONT_WEIGHT)
            .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
    }

    suspend fun saveMvHarmonyFontWeight(weight: Int) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_FONT_WEIGHT] = ((weight / 100) * 100)
                .coerceIn(MIN_MV_FONT_WEIGHT, MAX_MV_FONT_WEIGHT)
        }
    }

    val mvHarmonyRubySizeRatioFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_RUBY_SIZE_RATIO] ?: DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO)
            .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
    }

    suspend fun saveMvHarmonyRubySizeRatio(ratio: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_RUBY_SIZE_RATIO] = ratio
                .coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO)
        }
    }

    val mvHarmonyRubySpacingDpFlow: Flow<Float> = context.styleDataStore.data.map { prefs ->
        (prefs[Keys.MV_HARMONY_RUBY_SPACING_DP] ?: DEFAULT_MV_HARMONY_RUBY_SPACING_DP)
            .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
    }

    suspend fun saveMvHarmonyRubySpacingDp(spacingDp: Float) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.MV_HARMONY_RUBY_SPACING_DP] = spacingDp
                .coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP)
        }
    }

    suspend fun exportAllToJson(): JSONObject {
        val prefs = context.styleDataStore.data.first()
        val entries = JSONObject()
        prefs.asMap().forEach { (key, value) ->
            val entry = JSONObject()
            when (value) {
                is Boolean -> {
                    entry.put("type", "boolean")
                    entry.put("value", value)
                }
                is Int -> {
                    entry.put("type", "int")
                    entry.put("value", value)
                }
                is Long -> {
                    entry.put("type", "long")
                    entry.put("value", value)
                }
                is Float -> {
                    entry.put("type", "float")
                    entry.put("value", value.toDouble())
                }
                is String -> {
                    entry.put("type", "string")
                    entry.put("value", value)
                }
                is Set<*> -> {
                    entry.put("type", "string_set")
                    val arr = JSONArray()
                    value.forEach { item ->
                        if (item is String) arr.put(item)
                    }
                    entry.put("value", arr)
                }
                else -> return@forEach
            }
            entries.put(key.name, entry)
        }
        return entries
    }

    suspend fun importAllFromJson(json: JSONObject) {
        context.styleDataStore.edit { prefs ->
            val names = json.keys()
            while (names.hasNext()) {
                val keyName = names.next()
                val entry = json.optJSONObject(keyName) ?: continue
                when (entry.optString("type")) {
                    "boolean" -> prefs[booleanPreferencesKey(keyName)] = entry.optBoolean("value")
                    "int" -> prefs[intPreferencesKey(keyName)] = entry.optInt("value")
                    "long" -> prefs[longPreferencesKey(keyName)] = entry.optLong("value")
                    "float" -> prefs[floatPreferencesKey(keyName)] = entry.optDouble("value").toFloat()
                    "string" -> prefs[stringPreferencesKey(keyName)] = entry.optString("value")
                    "string_set" -> {
                        val arr = entry.optJSONArray("value") ?: JSONArray()
                        val set = buildSet {
                            for (i in 0 until arr.length()) {
                                val s = arr.optString(i)
                                if (s.isNotEmpty()) add(s)
                            }
                        }
                        prefs[stringSetPreferencesKey(keyName)] = set
                    }
                }
            }
        }
    }

    companion object {
        const val MIN_GLOBAL_DISPLAY_SCALE = 0.5f
        const val MAX_GLOBAL_DISPLAY_SCALE = 2.0f
        const val DEFAULT_GLOBAL_DISPLAY_SCALE = 1.0f
        const val MIN_TOAST_FONT_SIZE_SP = 10f
        const val MAX_TOAST_FONT_SIZE_SP = 16f
        const val DEFAULT_TOAST_FONT_SIZE_SP = 12f
        const val MIN_TOAST_DURATION_SEC = 1
        const val MAX_TOAST_DURATION_SEC = 5
        const val DEFAULT_TOAST_DURATION_SEC = 2
        const val MIN_MV_CONTROLS_TIMEOUT_SEC = 3
        const val MAX_MV_CONTROLS_TIMEOUT_SEC = 10
        const val DEFAULT_MV_CONTROLS_TIMEOUT_SEC = 4
        const val MIN_MV_GESTURE_HINT_OPACITY_PERCENT = 10
        const val MAX_MV_GESTURE_HINT_OPACITY_PERCENT = 100
        const val DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT = 75
        const val MIN_MV_GESTURE_HINT_SCALE = 0.7f
        const val MAX_MV_GESTURE_HINT_SCALE = 1.4f
        const val DEFAULT_MV_GESTURE_HINT_SCALE = 1.0f
        const val MIN_MV_FONT_SIZE_SP = 24f
        const val MAX_MV_FONT_SIZE_SP = 200f
        const val DEFAULT_MV_FONT_SIZE_SP = 42f
        const val DEFAULT_MV_TRANSLATION_FONT_SIZE_SP = 24f
        const val MIN_MV_FONT_WEIGHT = 100
        const val MAX_MV_FONT_WEIGHT = 900
        const val DEFAULT_MV_FONT_WEIGHT = 600
        const val DEFAULT_MV_RUBY_SPACING_DP = 0f
        const val MIN_MV_PREVIEW_FONT_SIZE_SP = 10f
        const val MAX_MV_PREVIEW_FONT_SIZE_SP = 80f
        const val DEFAULT_MV_PREVIEW_FONT_SIZE_SP = 26f
        const val MIN_MV_PREVIEW_RUBY_FONT_SIZE_SP = 6f
        const val MAX_MV_PREVIEW_RUBY_FONT_SIZE_SP = 40f
        const val DEFAULT_MV_PREVIEW_RUBY_FONT_SIZE_SP = 11f
        const val MIN_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP = 8f
        const val MAX_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP = 60f
        const val DEFAULT_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP = 15f
        const val MIN_MV_PREVIEW_GAP_DP = 0f
        const val MAX_MV_PREVIEW_GAP_DP = 200f
        const val DEFAULT_MV_PREVIEW_GAP_PORTRAIT_DP = 56f
        const val DEFAULT_MV_PREVIEW_GAP_LANDSCAPE_DP = 32f
        const val DEFAULT_MV_BACKGROUND_STYLE = "AURORA_RIBBONS"
        const val MIN_MV_BG_DIM_PERCENT = 0
        const val MAX_MV_BG_DIM_PERCENT = 100
        const val DEFAULT_MV_BG_DIM_PERCENT = 0
        const val MIN_MV_TRACK_INFO_SCALE = 1.0f
        const val MAX_MV_TRACK_INFO_SCALE = 3.0f
        const val DEFAULT_MV_TRACK_INFO_SCALE = 1.0f
        const val DEFAULT_MV_LYRIC_EFFECT_STYLE = "LUMINOUS_UNFOLD"
        const val DEFAULT_KARAOKE_FONT_SIZE_SP = 52f
        const val DEFAULT_KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE = true
        const val DEFAULT_KARAOKE_LINE_TIMED_FONT_SIZE_SP = DEFAULT_MV_FONT_SIZE_SP
        const val DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP = 26f
        const val DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP = 15f
        const val DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP = 56f
        const val DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP = 32f
        const val DEFAULT_KARAOKE_TRANSLATION_FONT_SIZE_SP = 28f
        const val MIN_KARAOKE_RUBY_FONT_SIZE_SP = 10f
        const val MAX_KARAOKE_RUBY_FONT_SIZE_SP = 80f
        const val DEFAULT_KARAOKE_RUBY_FONT_SIZE_SP = 18f
        const val DEFAULT_KARAOKE_FONT_WEIGHT = 800
        const val MIN_KARAOKE_BORDER_WIDTH_DP = 0f
        const val MAX_KARAOKE_BORDER_WIDTH_DP = 14f
        const val DEFAULT_KARAOKE_BORDER_WIDTH_DP = 6f
        const val DEFAULT_KARAOKE_SUNG_BORDER_COLOR_ARGB = 0xFF0A0F1B.toInt()
        const val DEFAULT_KARAOKE_UNSUNG_BORDER_COLOR_ARGB = 0xFF0A0F1B.toInt()
        const val DEFAULT_KARAOKE_RUBY_SPACING_DP = 0f
        const val DEFAULT_KARAOKE_COLOR_SOURCE = "FOLLOW_GLOBAL"
        const val DEFAULT_KARAOKE_ENHANCED_COLOR_CONTRAST = false
        const val DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB = 0xFF1E90FF.toInt()
        const val DEFAULT_KARAOKE_OVERFLOW_MODE = "WRAP"
        const val DEFAULT_KARAOKE_COUNTDOWN_STYLE = "STAR"
        const val MIN_KARAOKE_COUNTDOWN_SCALE = 1.0f
        const val MAX_KARAOKE_COUNTDOWN_SCALE = 5.0f
        const val DEFAULT_KARAOKE_COUNTDOWN_SCALE = 1.5f
        const val MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP = 0f
        const val MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP = 10f
        const val DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP = 1.5f
        const val DEFAULT_KARAOKE_COUNTDOWN_COLOR_SOURCE = "FOLLOW_KARAOKE"
        const val DEFAULT_KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB = 0xFF1E90FF.toInt()
        const val MIN_MV_SWEEP_BLUR_DP = 0f
        const val MAX_MV_SWEEP_BLUR_DP = 12f
        const val DEFAULT_MV_SWEEP_BLUR_DP = 0f
        const val MIN_MV_SWEEP_FEATHER_DP = 0f
        const val MAX_MV_SWEEP_FEATHER_DP = 24f
        const val DEFAULT_MV_SWEEP_FEATHER_DP = 0f
        const val MIN_MV_HARMONY_FONT_SIZE_SP = 12f
        const val DEFAULT_MV_HARMONY_FONT_SIZE_SP = 22f
        const val MIN_MV_HARMONY_TRANSLATION_FONT_SIZE_SP = 10f
        const val DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP = 19f
        const val DEFAULT_MV_HARMONY_FONT_WEIGHT = 500
        const val DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO = 0.44f
        const val DEFAULT_MV_HARMONY_RUBY_SPACING_DP = 0f
    }
}
