package com.example

import android.content.Context
import android.content.res.Configuration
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.AppLanguageManager
import com.example.data.StylePreferencesRepository
import com.example.model.ScreenOrientationMode
import com.example.model.ThemeMode
import com.example.ui.DampedOrientationController
import com.example.ui.PlayerViewModel
import com.example.ui.YunmuApp
import com.example.ui.components.LocalOrientationTransitionController
import com.example.ui.components.OrientationTransitionController

class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()
    private lateinit var orientationController: DampedOrientationController
    private val orientationTransitionController = OrientationTransitionController()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashHandler()
        installCoilImageLoader()
        super.onCreate(savedInstanceState)
        orientationController = DampedOrientationController(
            activity = this,
            onRequestAnimatedRotation = { apply ->
                orientationTransitionController.performTransition(apply)
            },
        )
        orientationController.updateMode(playerViewModel.resolvedOrientationMode.value, forceApply = true)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        applyNoSpinRotationAnimation()
        setContent {
            val transitionScope = rememberCoroutineScope()
            DisposableEffect(transitionScope) {
                orientationTransitionController.attachScope(transitionScope)
                onDispose {
                    orientationTransitionController.detachScope(transitionScope)
                }
            }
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
                orientationController.updateMode(resolvedOrientationMode)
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

            CompositionLocalProvider(
                LocalDensity provides scaledDensity,
                LocalOrientationTransitionController provides orientationTransitionController,
            ) {
                YunmuApp(
                    viewModel = playerViewModel,
                    darkTheme = useDarkTheme,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyNoSpinRotationAnimation()
        orientationController.start()
        orientationController.updateMode(playerViewModel.resolvedOrientationMode.value, forceApply = false)
        playerViewModel.onAppResumed()
    }

    override fun onPause() {
        orientationController.stop()
        orientationTransitionController.resetImmediate(lifecycleScope)
        super.onPause()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (::orientationController.isInitialized) {
            orientationController.onMultiWindowModeChanged(isInMultiWindowMode)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::orientationController.isInitialized) {
            orientationController.onConfigurationOrDisplayChanged()
        }
        orientationTransitionController.notifyConfigurationChanged()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyNoSpinRotationAnimation()
            if (::orientationController.isInitialized) {
                val mode = playerViewModel.resolvedOrientationMode.value
                if (mode != ScreenOrientationMode.SYSTEM) {
                    orientationController.updateMode(mode)
                }
            }
        }
    }

    private fun applyNoSpinRotationAnimation() {
        val params = window.attributes
        if (params.rotationAnimation != WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT) {
            params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
            window.attributes = params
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
