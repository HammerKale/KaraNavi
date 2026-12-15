package com.karanavi.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.karanavi.app.cast.DlnaCastManager
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.repository.FavoriteRepository
import com.karanavi.app.data.repository.UserPreferencesRepository
import com.karanavi.app.domain.classifier.AndroidIdolmasterCatalog
import com.karanavi.app.ui.screen.category.CategoryViewModel
import com.karanavi.app.ui.screen.history.HistoryViewModel
import com.karanavi.app.ui.screen.home.HomeViewModel
import com.karanavi.app.ui.screen.playlist.PlaylistViewModel
import com.karanavi.app.ui.screen.settings.SettingsViewModel
import com.karanavi.app.ui.util.BiliPlayerLauncher

/**
 * 轻量依赖容器与 ViewModel 工厂，确保配置变更时不重建 ViewModel 实例
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    val favoriteRepository: FavoriteRepository by lazy {
        FavoriteRepository(
            db = database,
            catalogProvider = { AndroidIdolmasterCatalog.getOrLoad(appContext) },
            onPossibleAuthError = { preferencesRepository.verifyBiliLoginSilently(force = true) },
            onCookieExpired = { preferencesRepository.markCookieExpired(true) }
        )
    }

    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    val dlnaCastManager: DlnaCastManager by lazy {
        DlnaCastManager(appContext, preferencesRepository)
    }

    init {
        BiliPlayerLauncher.castManagerProvider = { dlnaCastManager }
    }

    val viewModelFactory: ViewModelProvider.Factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) ->
                        HomeViewModel(favoriteRepository, preferencesRepository) as T
                    modelClass.isAssignableFrom(CategoryViewModel::class.java) ->
                        CategoryViewModel(favoriteRepository, preferencesRepository) as T
                    modelClass.isAssignableFrom(PlaylistViewModel::class.java) ->
                        PlaylistViewModel(favoriteRepository) as T
                    modelClass.isAssignableFrom(HistoryViewModel::class.java) ->
                        HistoryViewModel(favoriteRepository) as T
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                        SettingsViewModel(favoriteRepository, preferencesRepository) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}
