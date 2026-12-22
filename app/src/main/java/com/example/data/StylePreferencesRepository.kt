package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.styleDataStore: DataStore<Preferences> by preferencesDataStore(name = "yunmu_style_prefs")

class StylePreferencesRepository(private val context: Context) {

    private object Keys {
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val RUBY_SIZE_RATIO = floatPreferencesKey("ruby_size_ratio")
        val LINE_SPACING_DP = floatPreferencesKey("line_spacing_dp")
        val SHOW_RUBY = booleanPreferencesKey("show_ruby")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")
        val SHOW_ROMANIZATION = booleanPreferencesKey("show_romanization")
        val KARAOKE_SWEEP = booleanPreferencesKey("karaoke_sweep")
        val BLUR_INACTIVE = booleanPreferencesKey("blur_inactive")
        val GLOW_INTENSITY = floatPreferencesKey("glow_intensity")
        val ALIGNMENT = stringPreferencesKey("alignment")
        val PRESET = stringPreferencesKey("preset")
        val LYRICON_ENABLED = booleanPreferencesKey("lyricon_enabled")
        val LYRICON_PUSH_RUBY = booleanPreferencesKey("lyricon_push_ruby")
        val LYRICON_PUSH_TRANSLATION = booleanPreferencesKey("lyricon_push_translation")
        val LYRICON_WORD_BY_WORD = booleanPreferencesKey("lyricon_word_by_word")
        val LYRIC_OFFSET_MS = longPreferencesKey("lyric_offset_ms")
        val AUTHORIZED_FOLDER_URIS = stringSetPreferencesKey("authorized_folder_uris")
    }

    val styleConfigFlow: Flow<LyricStyleConfig> = context.styleDataStore.data.map { prefs ->
        LyricStyleConfig(
            fontSizeSp = prefs[Keys.FONT_SIZE_SP] ?: 26f,
            rubySizeRatio = prefs[Keys.RUBY_SIZE_RATIO] ?: 0.44f,
            lineSpacingDp = prefs[Keys.LINE_SPACING_DP] ?: 26f,
            showRuby = prefs[Keys.SHOW_RUBY] ?: true,
            showTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true,
            showRomanization = prefs[Keys.SHOW_ROMANIZATION] ?: false,
            karaokeSweepEnabled = prefs[Keys.KARAOKE_SWEEP] ?: true,
            blurInactiveLines = prefs[Keys.BLUR_INACTIVE] ?: true,
            glowIntensity = prefs[Keys.GLOW_INTENSITY] ?: 0.72f,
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
            prefs[Keys.FONT_SIZE_SP] = config.fontSizeSp
            prefs[Keys.RUBY_SIZE_RATIO] = config.rubySizeRatio
            prefs[Keys.LINE_SPACING_DP] = config.lineSpacingDp
            prefs[Keys.SHOW_RUBY] = config.showRuby
            prefs[Keys.SHOW_TRANSLATION] = config.showTranslation
            prefs[Keys.SHOW_ROMANIZATION] = config.showRomanization
            prefs[Keys.KARAOKE_SWEEP] = config.karaokeSweepEnabled
            prefs[Keys.BLUR_INACTIVE] = config.blurInactiveLines
            prefs[Keys.GLOW_INTENSITY] = config.glowIntensity
            prefs[Keys.ALIGNMENT] = config.alignment.name
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.LYRICON_ENABLED] = config.lyriconEnabled
            prefs[Keys.LYRICON_PUSH_RUBY] = config.lyriconPushRuby
            prefs[Keys.LYRICON_PUSH_TRANSLATION] = config.lyriconPushTranslation
            prefs[Keys.LYRICON_WORD_BY_WORD] = config.lyriconWordByWord
            prefs[Keys.LYRIC_OFFSET_MS] = config.lyricOffsetMs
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
