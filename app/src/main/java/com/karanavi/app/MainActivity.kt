package com.karanavi.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.MainScreen
import com.karanavi.app.ui.components.LocalShowSongCovers
import com.karanavi.app.ui.theme.KaraNaviTheme
import com.karanavi.app.ui.util.LocalDlnaCastManager
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as KaraNaviApp).container

        // 冷启动时在后台协程静默体检 B 站登录态并刷新头像昵称，避免在根组合树订阅账号流
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                container.authRepository.verifyBiliLoginSilently(force = false)
            }
        }

        setContent {
            val themeMode by container.preferencesStore.themeMode.collectAsStateWithLifecycle()
            val showSongCovers by container.preferencesStore.showSongCovers.collectAsStateWithLifecycle()
            val isDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }

            LaunchedEffect(isDarkTheme) {
                val style = if (isDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            KaraNaviTheme(themeMode = themeMode) {
                CompositionLocalProvider(
                    LocalShowSongCovers provides showSongCovers,
                    LocalDlnaCastManager provides container.dlnaCastManager,
                    LocalSongPlaybackLauncher provides container.songPlaybackLauncher
                ) {
                    MainScreen(
                        viewModelFactory = container.viewModelFactory,
                        castManager = container.dlnaCastManager
                    )
                }
            }
        }
    }
}
