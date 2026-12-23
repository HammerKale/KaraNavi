package com.karanavi.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.karanavi.app.cast.DlnaCastManager
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.AppUpdateChecker
import com.karanavi.app.data.api.BiliFavoriteRemoteGateway
import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.BiliSearchClient
import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.OpenAiCompatibleClient
import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.BiliDiscoveryRepository
import com.karanavi.app.data.repository.CategoryRepository
import com.karanavi.app.data.repository.CustomCatalogRepository
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibraryAiCleanManager
import com.karanavi.app.data.repository.LibraryBackupManager
import com.karanavi.app.data.repository.LibrarySyncOrchestrator
import com.karanavi.app.data.repository.PlayHistoryRepository
import com.karanavi.app.data.repository.PlaylistRepository
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.data.repository.SyncStateHolder
import com.karanavi.app.domain.model.AppUpdateGateway
import com.karanavi.app.domain.sync.AiSongCleanerGateway
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import com.karanavi.app.service.AndroidSyncScheduler
import com.karanavi.app.ui.common.SyncScheduler
import com.karanavi.app.ui.screen.category.CategoryViewModel
import com.karanavi.app.ui.screen.history.HistoryViewModel
import com.karanavi.app.ui.screen.home.HomeViewModel
import com.karanavi.app.ui.screen.playlist.PlaylistViewModel
import com.karanavi.app.ui.screen.settings.SettingsViewModel
import com.karanavi.app.ui.util.SongPlaybackLauncher

/**
 * 轻量依赖容器与 ViewModel 工厂，确保配置变更时不重建 ViewModel 实例
 */
class AppContainer(
    context: Context,
    private val enableHttpLogging: Boolean = false
) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    val biliSessionStore: BiliSessionStore by lazy {
        BiliSessionStore()
    }

    val bilibiliApi: BilibiliApi by lazy {
        ApiClient.createBilibiliApi(
            sessionStore = biliSessionStore,
            enableHttpLogging = enableHttpLogging
        )
    }

    val biliPassportClient: BiliPassportClient by lazy {
        BiliPassportClient(
            baseOkHttpClient = ApiClient.baseOkHttpClient,
            json = ApiClient.sharedJson
        )
    }

    val biliPlayUrlResolver: BiliPlayUrlResolver by lazy {
        BiliPlayUrlResolver(sessionStore = biliSessionStore)
    }

    val biliSearchClient: BiliSearchClient by lazy {
        BiliSearchClient(playUrlResolver = biliPlayUrlResolver)
    }

    val openAiClient: OpenAiCompatibleClient by lazy {
        OpenAiCompatibleClient(
            baseOkHttpClient = ApiClient.baseOkHttpClient,
            json = ApiClient.sharedJson
        )
    }

    val aiBatchCleaner: AiBatchCleaner by lazy {
        AiBatchCleaner(openAiClient = openAiClient)
    }

    val favoriteRemoteGateway: FavoriteRemoteGateway by lazy {
        BiliFavoriteRemoteGateway(api = bilibiliApi)
    }

    val aiSongCleanerGateway: AiSongCleanerGateway
        get() = aiBatchCleaner

    val appUpdateGateway: AppUpdateGateway by lazy {
        AppUpdateChecker(
            baseOkHttpClient = ApiClient.baseOkHttpClient,
            json = ApiClient.sharedJson
        )
    }

    val customCatalogRepository: CustomCatalogRepository by lazy {
        CustomCatalogRepository(appContext)
    }

    val syncStateHolder: SyncStateHolder by lazy {
        SyncStateHolder()
    }

    val syncScheduler: SyncScheduler by lazy {
        AndroidSyncScheduler(appContext)
    }

    val preferencesStore: AppPreferencesStore by lazy {
        AppPreferencesStore(appContext)
    }

    val authRepository: BiliAuthRepository by lazy {
        BiliAuthRepository(
            preferencesStore = preferencesStore,
            sessionStore = biliSessionStore,
            passportClient = biliPassportClient,
            playUrlResolver = biliPlayUrlResolver,
            bilibiliApiProvider = { bilibiliApi }
        )
    }

    val folderRepository: FolderRepository by lazy {
        FolderRepository(
            db = database,
            api = bilibiliApi,
            favoriteGateway = favoriteRemoteGateway,
            sessionStore = biliSessionStore,
            onCookieExpired = { authRepository.markCookieExpired(true) }
        )
    }

    val songRepository: SongRepository by lazy {
        SongRepository(
            db = database,
            preferencesStore = preferencesStore,
            favoriteGateway = favoriteRemoteGateway
        )
    }

    val categoryRepository: CategoryRepository by lazy {
        CategoryRepository(db = database)
    }

    val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(db = database)
    }

    val playHistoryRepository: PlayHistoryRepository by lazy {
        PlayHistoryRepository(db = database)
    }

    val syncOrchestrator: LibrarySyncOrchestrator by lazy {
        LibrarySyncOrchestrator(
            db = database,
            favoriteGateway = favoriteRemoteGateway,
            aiCleaner = aiSongCleanerGateway,
            sessionStore = biliSessionStore,
            syncStateHolder = syncStateHolder,
            folderRepository = folderRepository,
            songRepository = songRepository,
            categoryRepository = categoryRepository,
            preferencesStore = preferencesStore,
            catalogProvider = { customCatalogRepository.getMergedCatalog() },
            onPossibleAuthError = { authRepository.verifyBiliLoginSilently(force = true) }
        )
    }

    val discoveryRepository: BiliDiscoveryRepository by lazy {
        BiliDiscoveryRepository(
            db = database,
            api = bilibiliApi,
            sessionStore = biliSessionStore,
            searchClient = biliSearchClient,
            syncOrchestrator = syncOrchestrator,
            catalogProvider = { customCatalogRepository.getMergedCatalog() },
            onCookieExpired = { authRepository.markCookieExpired(true) }
        )
    }

    val aiCleanManager: LibraryAiCleanManager by lazy {
        LibraryAiCleanManager(
            db = database,
            syncStateHolder = syncStateHolder,
            songRepository = songRepository,
            categoryRepository = categoryRepository,
            openAiClient = openAiClient,
            aiBatchCleaner = aiBatchCleaner,
            catalogProvider = { customCatalogRepository.getMergedCatalog() }
        )
    }

    val backupManager: LibraryBackupManager by lazy {
        LibraryBackupManager(
            db = database,
            categoryRepository = categoryRepository,
            syncOrchestrator = syncOrchestrator,
            aiCleanManager = aiCleanManager
        )
    }

    val dlnaCastManager: DlnaCastManager by lazy {
        DlnaCastManager(
            context = appContext,
            preferencesStore = preferencesStore,
            bilibiliApi = bilibiliApi,
            playUrlResolver = biliPlayUrlResolver,
            isLoggedInProvider = { biliSessionStore.isLoggedIn },
            onPossibleAuthDowngrade = { authRepository.verifyBiliLoginSilently(force = true) }
        )
    }

    val songPlaybackLauncher: SongPlaybackLauncher by lazy {
        SongPlaybackLauncher(dlnaCastManager)
    }

    val viewModelFactory: ViewModelProvider.Factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) ->
                        HomeViewModel(
                            folderRepository = folderRepository,
                            songRepository = songRepository,
                            categoryRepository = categoryRepository,
                            playlistRepository = playlistRepository,
                            playHistoryRepository = playHistoryRepository,
                            discoveryRepository = discoveryRepository,
                            syncOrchestrator = syncOrchestrator,
                            preferencesStore = preferencesStore,
                            authRepository = authRepository,
                            syncScheduler = syncScheduler
                        ) as T
                    modelClass.isAssignableFrom(CategoryViewModel::class.java) ->
                        CategoryViewModel(
                            folderRepository = folderRepository,
                            songRepository = songRepository,
                            categoryRepository = categoryRepository,
                            playlistRepository = playlistRepository,
                            playHistoryRepository = playHistoryRepository,
                            preferencesStore = preferencesStore,
                            authRepository = authRepository,
                            syncScheduler = syncScheduler
                        ) as T
                    modelClass.isAssignableFrom(PlaylistViewModel::class.java) ->
                        PlaylistViewModel(
                            playlistRepository = playlistRepository,
                            songRepository = songRepository,
                            categoryRepository = categoryRepository,
                            playHistoryRepository = playHistoryRepository
                        ) as T
                    modelClass.isAssignableFrom(HistoryViewModel::class.java) ->
                        HistoryViewModel(
                            playHistoryRepository = playHistoryRepository,
                            playlistRepository = playlistRepository,
                            songRepository = songRepository,
                            categoryRepository = categoryRepository
                        ) as T
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                        SettingsViewModel(
                            folderRepository = folderRepository,
                            songRepository = songRepository,
                            aiCleanManager = aiCleanManager,
                            backupManager = backupManager,
                            customCatalogRepository = customCatalogRepository,
                            appUpdateGateway = appUpdateGateway,
                            preferencesStore = preferencesStore,
                            authRepository = authRepository,
                            syncScheduler = syncScheduler
                        ) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}
