package com.example

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.AppLanguageManager
import com.example.data.StylePreferencesRepository
import com.example.model.ScreenOrientationMode
import com.example.model.ThemeMode
import com.example.ui.PlayerViewModel
import com.example.ui.YunmuApp

class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashHandler()
        installCoilImageLoader()
        super.onCreate(savedInstanceState)
        applyRequestedOrientation(playerViewModel.resolvedOrientationMode.value, force = true)
        window.attributes = window.attributes.apply {
            rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            val themeMode by playerViewModel.themeMode.collectAsStateWithLifecycle()
            val resolvedOrientationMode by playerViewModel.resolvedOrientationMode.collectAsStateWithLifecycle()
            val globalDisplayScale by playerViewModel.globalDisplayScale.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            LaunchedEffect(resolvedOrientationMode) {
                applyRequestedOrientation(resolvedOrientationMode)
            }

            LaunchedEffect(useDarkTheme) {
                val barStyle = if (useDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            LaunchedEffect(Unit) {
                playerViewModel.markStartupComplete()
            }

            val baseDensity = LocalDensity.current
            val clampedScale = globalDisplayScale.coerceIn(
                StylePreferencesRepository.MIN_GLOBAL_DISPLAY_SCALE,
                StylePreferencesRepository.MAX_GLOBAL_DISPLAY_SCALE,
            )
            val scaledDensity = remember(baseDensity, clampedScale) {
                Density(
                    density = baseDensity.density * clampedScale,
                    fontScale = baseDensity.fontScale,
                )
            }

            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                YunmuApp(
                    viewModel = playerViewModel,
                    darkTheme = useDarkTheme,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyRequestedOrientation(playerViewModel.resolvedOrientationMode.value, force = true)
        playerViewModel.onAppResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val mode = playerViewModel.resolvedOrientationMode.value
            if (mode != ScreenOrientationMode.SYSTEM) {
                applyRequestedOrientation(mode)
            }
        }
    }

    private fun applyRequestedOrientation(mode: ScreenOrientationMode, force: Boolean = false) {
        val target = when (mode) {
            ScreenOrientationMode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientationMode.FULL_SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        if (force || requestedOrientation != target) {
            requestedOrientation = target
        }
    }

    override fun onStop() {
        playerViewModel.onAppStopped()
        playerViewModel.saveCheckpointOnBackground()
        super.onStop()
    }

    private fun installCoilImageLoader() {
        if (coilInitialized) return
        coilInitialized = true
        val appContext = applicationContext
        Coil.setImageLoader(
            ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.15)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("coil_cover_cache"))
                        .maxSizeBytes(64L * 1024L * 1024L)
                        .build()
                }
                .allowRgb565(true)
                .respectCacheHeaders(false)
                .build()
        )
    }

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val appContext = applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                com.example.data.PlayerStateCheckpointStore(appContext).markCrashedSync(throwable)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        @Volatile
        private var crashHandlerInstalled = false

        @Volatile
        private var coilInitialized = false
    }
}
