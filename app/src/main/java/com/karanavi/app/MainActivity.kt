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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.MainScreen
import com.karanavi.app.ui.components.LocalShowSongCovers
import com.karanavi.app.ui.screen.category.CategoryViewModel
import com.karanavi.app.ui.screen.history.HistoryViewModel
import com.karanavi.app.ui.screen.home.HomeViewModel
import com.karanavi.app.ui.screen.playlist.PlaylistViewModel
import com.karanavi.app.ui.screen.settings.SettingsViewModel
import com.karanavi.app.ui.theme.KaraNaviTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as KaraNaviApp).container

        // 冷启动时在后台协程静默体检 B 站登录态并刷新头像昵称，避免在根组合树订阅账号流
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                container.preferencesRepository.verifyBiliLoginSilently(force = false)
            }
        }

        setContent {
            val themeMode by container.preferencesRepository.themeMode.collectAsStateWithLifecycle()
            val showSongCovers by container.preferencesRepository.showSongCovers.collectAsStateWithLifecycle()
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

            val factory = container.viewModelFactory
            val homeViewModel: HomeViewModel = viewModel(factory = factory)
            val categoryViewModel: CategoryViewModel = viewModel(factory = factory)
            val playlistViewModel: PlaylistViewModel = viewModel(factory = factory)
            val historyViewModel: HistoryViewModel = viewModel(factory = factory)
            val settingsViewModel: SettingsViewModel = viewModel(factory = factory)

            KaraNaviTheme(themeMode = themeMode) {
                CompositionLocalProvider(LocalShowSongCovers provides showSongCovers) {
                    MainScreen(
                        homeViewModel = homeViewModel,
                        categoryViewModel = categoryViewModel,
                        playlistViewModel = playlistViewModel,
                        historyViewModel = historyViewModel,
                        settingsViewModel = settingsViewModel
                    )
                }
            }
        }
    }
}
