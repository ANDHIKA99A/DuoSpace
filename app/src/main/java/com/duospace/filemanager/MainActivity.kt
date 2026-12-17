package com.duospace.filemanager

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duospace.filemanager.domain.model.ThemeMode
import com.duospace.filemanager.ui.home.HomeScreen
import com.duospace.filemanager.ui.settings.SettingsScreen
import com.duospace.filemanager.ui.share.LaptopShareScreen
import com.duospace.filemanager.ui.theme.DuoSpaceTheme
import com.duospace.filemanager.ui.theme.isDarkTheme
import com.duospace.filemanager.viewmodel.AppViewModelFactory
import com.duospace.filemanager.viewmodel.MainViewModel

private enum class Screen { HOME, SETTINGS, LAPTOP }

class MainActivity : ComponentActivity() {
    /** Set when the "Sambung ke laptop" notification is tapped. */
    private val openLaptopRequest = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_LAPTOP, false)) openLaptopRequest.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_OPEN_LAPTOP, false) == true) openLaptopRequest.value = true
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) holdSplashUntilAnimationEnds()
        setContent {
            val mainVm: MainViewModel = viewModel(factory = AppViewModelFactory)
            val settings by mainVm.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings?.themeMode ?: ThemeMode.DARK)

            // Status/navigation bar icons follow the app theme, not only the system theme.
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            DuoSpaceTheme(darkTheme = dark) {
                var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
                val laptopRequested by openLaptopRequest
                LaunchedEffect(laptopRequested) {
                    if (laptopRequested) {
                        screen = Screen.LAPTOP
                        openLaptopRequest.value = false
                    }
                }
                BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "screen",
                ) { current ->
                    when (current) {
                        Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.HOME })
                        Screen.LAPTOP -> LaptopShareScreen(onBack = { screen = Screen.HOME })
                        Screen.HOME -> HomeScreen(
                            onOpenSettings = { screen = Screen.SETTINGS },
                            onOpenLaptop = { screen = Screen.LAPTOP },
                            mainVm = mainVm,
                        )
                    }
                }
            }
        }
    }

    /**
     * The system drops the splash as soon as the first frame is ready, which on a fast start cuts
     * the launch animation off halfway. Hold the first frame until the animation has had its
     * [SPLASH_ANIMATION_MS], then fade the splash out instead of letting it vanish.
     * With animations turned off on the device nothing is held.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun holdSplashUntilAnimationEnds() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val now = SystemClock.uptimeMillis()
        // Cold start: the splash appeared with the process. Warm start: about when this activity did.
        val shownAt = Process.getStartUptimeMillis().takeIf { now - it < SPLASH_ANIMATION_MS * 3 } ?: now
        val readyAt = shownAt + SPLASH_ANIMATION_MS

        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (SystemClock.uptimeMillis() < readyAt) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { splash ->
            splash.iconView?.animate()
                ?.scaleX(0.92f)?.scaleY(0.92f)
                ?.setDuration(SPLASH_EXIT_MS)
                ?.setInterpolator(PathInterpolator(0.4f, 0f, 1f, 1f))
                ?.start()
            splash.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_MS)
                .setInterpolator(PathInterpolator(0.4f, 0f, 1f, 1f))
                .withEndAction { splash.remove() }
                .start()
        }
    }

    companion object {
        const val EXTRA_OPEN_LAPTOP = "com.duospace.filemanager.extra.OPEN_LAPTOP"

        // Matches windowSplashScreenAnimationDuration in values-v31/themes.xml.
        private const val SPLASH_ANIMATION_MS = 840L
        private const val SPLASH_EXIT_MS = 200L
    }
}
