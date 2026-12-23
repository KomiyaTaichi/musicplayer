package com.example.data

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import com.example.R
import java.util.Locale

enum class AppLanguage(
    @StringRes val labelRes: Int,
    private val languageTag: String?,
) {
    SYSTEM(R.string.lang_system, null),
    ZH_TW(R.string.lang_zh_tw, "zh-TW"),
    ZH_CN(R.string.lang_zh_cn, "zh-CN"),
    EN(R.string.lang_en, "en"),
    ;

    fun toLocale(): Locale? = languageTag?.let { Locale.forLanguageTag(it) }

    companion object {
        fun fromName(name: String?): AppLanguage {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SYSTEM
        }
    }
}

/**
 * Crash-safe synchronous app language manager compatible with ComponentActivity (API 24–37+).
 * Uses a dedicated SharedPreferences file so attachBaseContext() never blocks on DataStore coroutines.
 */
object AppLanguageManager {
    private const val PREFS_NAME = "app_language_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun getSavedLanguage(context: Context): AppLanguage {
        return runCatching {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name)
            AppLanguage.fromName(raw)
        }.getOrDefault(AppLanguage.SYSTEM)
    }

    fun saveLanguage(context: Context, language: AppLanguage): Boolean {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language.name)
                .commit()
        }.getOrDefault(false)
    }

    fun wrapContext(base: Context): Context {
        return runCatching {
            val targetLocale = getSavedLanguage(base).toLocale() ?: return base
            val config = Configuration(base.resources.configuration)
            config.setLocale(targetLocale)
            config.setLocales(LocaleList(targetLocale))
            config.setLayoutDirection(targetLocale)
            base.createConfigurationContext(config)
        }.getOrElse { base }
    }
}
