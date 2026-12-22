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
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import com.example.model.PlaybackMode
import com.example.model.RubyPosition
import com.example.model.SortDirection
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.styleDataStore: DataStore<Preferences> by preferencesDataStore(name = "yunmu_style_prefs")

class StylePreferencesRepository(private val context: Context) {

    private object Keys {
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val FONT_WEIGHT = intPreferencesKey("font_weight")
        val RUBY_SIZE_RATIO = floatPreferencesKey("ruby_size_ratio")
        val RUBY_SPACING_DP = floatPreferencesKey("ruby_spacing_dp")
        val RUBY_POSITION = stringPreferencesKey("ruby_position")
        val LINE_SPACING_DP = floatPreferencesKey("line_spacing_dp")
        val SHOW_RUBY = booleanPreferencesKey("show_ruby")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")
        val SHOW_ROMANIZATION = booleanPreferencesKey("show_romanization")
        val SHOW_SONG_PART = booleanPreferencesKey("show_song_part")
        val KARAOKE_SWEEP = booleanPreferencesKey("karaoke_sweep")
        val BLUR_INACTIVE = booleanPreferencesKey("blur_inactive")
        val KEEP_SCREEN_ON_LYRICS = booleanPreferencesKey("keep_screen_on_lyrics")
        val GLOW_INTENSITY = floatPreferencesKey("glow_intensity")
        val ALIGNMENT = stringPreferencesKey("alignment")
        val PRESET = stringPreferencesKey("preset")
        val LYRICON_ENABLED = booleanPreferencesKey("lyricon_enabled")
        val LYRICON_PUSH_RUBY = booleanPreferencesKey("lyricon_push_ruby")
        val LYRICON_PUSH_TRANSLATION = booleanPreferencesKey("lyricon_push_translation")
        val LYRICON_WORD_BY_WORD = booleanPreferencesKey("lyricon_word_by_word")
        val LYRIC_OFFSET_MS = longPreferencesKey("lyric_offset_ms")
        val AUTHORIZED_FOLDER_URIS = stringSetPreferencesKey("authorized_folder_uris")
        val SORT_FIELD = stringPreferencesKey("library_sort_field")
        val SORT_DIRECTION = stringPreferencesKey("library_sort_direction")
        val PLAYBACK_MODE = stringPreferencesKey("playback_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val styleConfigFlow: Flow<LyricStyleConfig> = context.styleDataStore.data.map { prefs ->
        LyricStyleConfig(
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 26f).coerceIn(18f, 75f),
            fontWeight = (prefs[Keys.FONT_WEIGHT] ?: 600).coerceIn(100, 900),
            rubySizeRatio = (prefs[Keys.RUBY_SIZE_RATIO] ?: 0.44f).coerceIn(0.25f, 1.0f),
            rubySpacingDp = (prefs[Keys.RUBY_SPACING_DP] ?: 0f).coerceIn(0f, 35f),
            rubyPosition = runCatching {
                RubyPosition.valueOf(prefs[Keys.RUBY_POSITION] ?: RubyPosition.OVER.name)
            }.getOrDefault(RubyPosition.OVER),
            lineSpacingDp = (prefs[Keys.LINE_SPACING_DP] ?: 26f).coerceIn(0f, 75f),
            showRuby = prefs[Keys.SHOW_RUBY] ?: true,
            showTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true,
            showRomanization = prefs[Keys.SHOW_ROMANIZATION] ?: false,
            showSongPart = prefs[Keys.SHOW_SONG_PART] ?: true,
            karaokeSweepEnabled = prefs[Keys.KARAOKE_SWEEP] ?: true,
            blurInactiveLines = prefs[Keys.BLUR_INACTIVE] ?: true,
            keepScreenOnOnLyrics = prefs[Keys.KEEP_SCREEN_ON_LYRICS] ?: false,
            glowIntensity = (prefs[Keys.GLOW_INTENSITY] ?: 0.72f).coerceIn(0f, 2.0f),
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
            lyricOffsetMs = prefs[Keys.LYRIC_OFFSET_MS] ?: 0L,
        )
    }

    suspend fun save(config: LyricStyleConfig) {
        context.styleDataStore.edit { prefs ->
            prefs[Keys.FONT_SIZE_SP] = config.fontSizeSp.coerceIn(18f, 75f)
            prefs[Keys.FONT_WEIGHT] = config.fontWeight.coerceIn(100, 900)
            prefs[Keys.RUBY_SIZE_RATIO] = config.rubySizeRatio.coerceIn(0.25f, 1.0f)
            prefs[Keys.RUBY_SPACING_DP] = config.rubySpacingDp.coerceIn(0f, 35f)
            prefs[Keys.RUBY_POSITION] = config.rubyPosition.name
            prefs[Keys.LINE_SPACING_DP] = config.lineSpacingDp.coerceIn(0f, 75f)
            prefs[Keys.SHOW_RUBY] = config.showRuby
            prefs[Keys.SHOW_TRANSLATION] = config.showTranslation
            prefs[Keys.SHOW_ROMANIZATION] = config.showRomanization
            prefs[Keys.SHOW_SONG_PART] = config.showSongPart
            prefs[Keys.KARAOKE_SWEEP] = config.karaokeSweepEnabled
            prefs[Keys.BLUR_INACTIVE] = config.blurInactiveLines
            prefs[Keys.KEEP_SCREEN_ON_LYRICS] = config.keepScreenOnOnLyrics
            prefs[Keys.GLOW_INTENSITY] = config.glowIntensity.coerceIn(0f, 2.0f)
            prefs[Keys.ALIGNMENT] = config.alignment.name
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.LYRICON_ENABLED] = config.lyriconEnabled
            prefs[Keys.LYRICON_PUSH_RUBY] = config.lyriconPushRuby
            prefs[Keys.LYRICON_PUSH_TRANSLATION] = config.lyriconPushTranslation
            prefs[Keys.LYRICON_WORD_BY_WORD] = config.lyriconWordByWord
            prefs[Keys.LYRIC_OFFSET_MS] = config.lyricOffsetMs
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
}
