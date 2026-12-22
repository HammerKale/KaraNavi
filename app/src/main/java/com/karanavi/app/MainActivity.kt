package com.karanavi.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.karanavi.app.domain.model.ThemeMode
import com.karanavi.app.ui.MainScreen
import com.karanavi.app.ui.components.LocalDefaultVocalTrack
import com.karanavi.app.ui.components.LocalShowSongCovers
import com.karanavi.app.ui.theme.KaraNaviTheme
import com.karanavi.app.ui.util.LocalDlnaCastManager
import com.karanavi.app.ui.util.LocalSongPlaybackLauncher
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as KaraNaviApp).container

        // 按初始主题模式立即设置系统栏样式，避免深色模式冷启动首次绘制闪烁
        val systemDarkInitial = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (container.preferencesStore.themeMode.value) {
            ThemeMode.SYSTEM -> systemDarkInitial
            ThemeMode.LIGHT -> false
            ThemeMode.DARK, ThemeMode.AMOLED -> true
        }
        applyEdgeToEdgeStyle(initialDark)

        // 冷启动时在后台协程静默体检 B 站登录态并刷新头像昵称，避免在根组合树订阅账号流
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                container.authRepository.verifyBiliLoginSilently(force = false)
            }
            requestNotificationPermissionIfNeeded()
        }

        setContent {
            val themeMode by container.preferencesStore.themeMode.collectAsStateWithLifecycle()
            val showSongCovers by container.preferencesStore.showSongCovers.collectAsStateWithLifecycle()
            val defaultVocalTrack by container.preferencesStore.defaultVocalTrack.collectAsStateWithLifecycle()
            val isDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }

            LaunchedEffect(isDarkTheme) {
                applyEdgeToEdgeStyle(isDarkTheme)
            }

            KaraNaviTheme(themeMode = themeMode) {
                CompositionLocalProvider(
                    LocalShowSongCovers provides showSongCovers,
                    LocalDefaultVocalTrack provides defaultVocalTrack,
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

    private fun applyEdgeToEdgeStyle(isDarkTheme: Boolean) {
        val style = if (isDarkTheme) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
