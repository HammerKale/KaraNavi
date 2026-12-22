package com.karanavi.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import com.karanavi.app.cast.DlnaCastManager
import com.karanavi.app.ui.common.LocalTabChromeController
import com.karanavi.app.ui.common.TabChromeController
import com.karanavi.app.ui.components.CastControlSheet
import com.karanavi.app.ui.components.CastStatusBanner
import com.karanavi.app.ui.components.DlnaDevicePickerSheet
import com.karanavi.app.ui.components.LocalBottomBarInset
import com.karanavi.app.ui.screen.category.CategoryScreen
import com.karanavi.app.ui.screen.category.CategoryViewModel
import com.karanavi.app.ui.screen.history.HistoryScreen
import com.karanavi.app.ui.screen.history.HistoryViewModel
import com.karanavi.app.ui.screen.home.HomeScreen
import com.karanavi.app.ui.screen.home.HomeViewModel
import com.karanavi.app.ui.screen.playlist.PlaylistScreen
import com.karanavi.app.ui.screen.playlist.PlaylistViewModel
import com.karanavi.app.ui.screen.settings.SettingsScreen
import com.karanavi.app.ui.screen.settings.SettingsViewModel
import com.karanavi.app.ui.util.AppTransitions
import com.karanavi.app.ui.util.BiliPlayerLauncher
import kotlinx.coroutines.flow.distinctUntilChanged

enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("点歌", Icons.Rounded.LibraryMusic),
    CATEGORY("分类", Icons.Rounded.Category),
    PLAYLIST("歌单", Icons.AutoMirrored.Rounded.QueueMusic),
    HISTORY("历史", Icons.Rounded.History)
}

private sealed interface AppRoute {
    data object MainTabs : AppRoute
    data object Settings : AppRoute
}

@Composable
fun MainScreen(
    viewModelFactory: ViewModelProvider.Factory,
    castManager: DlnaCastManager? = null
) {
    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    val backStack = remember {
        mutableStateListOf<AppRoute>().apply {
            add(AppRoute.MainTabs)
            if (isSettingsOpen) add(AppRoute.Settings)
        }
    }

    fun pushRoute(route: AppRoute) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
            if (route is AppRoute.Settings) isSettingsOpen = true
        }
    }

    fun popRoute() {
        if (backStack.size > 1) {
            val removed = backStack.removeAt(backStack.lastIndex)
            if (removed is AppRoute.Settings) isSettingsOpen = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = backStack,
                onBack = { popRoute() },
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { AppTransitions.pushForward() },
                popTransitionSpec = { AppTransitions.popBackward() },
                predictivePopTransitionSpec = { _ -> AppTransitions.popBackward() },
                entryProvider = { route ->
                    when (route) {
                        is AppRoute.MainTabs -> NavEntry(route) {
                            MainTabsShell(
                                currentTab = currentTab,
                                onSelectTab = { currentTab = it },
                                viewModelFactory = viewModelFactory,
                                castManager = castManager,
                                onNavigateToSettings = { pushRoute(AppRoute.Settings) }
                            )
                        }
                        is AppRoute.Settings -> NavEntry(route) {
                            val settingsViewModel: SettingsViewModel = viewModel(factory = viewModelFactory)
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onBack = { popRoute() }
                            )
                        }
                    }
                }
            )
        }
    }

    if (castManager != null) {
        DlnaDevicePickerHost(castManager = castManager)
    }
}

@Composable
private fun DlnaDevicePickerHost(castManager: DlnaCastManager) {
    val castState by castManager.castState.collectAsStateWithLifecycle()
    if (!castState.showDevicePicker) return
    val playTargetMode by castManager.playTargetMode.collectAsStateWithLifecycle()
    val castQualityPreference by castManager.castQualityPreference.collectAsStateWithLifecycle()
    DlnaDevicePickerSheet(
        castState = castState,
        playTargetMode = playTargetMode,
        castQualityPreference = castQualityPreference,
        onSelectPlayTargetMode = { mode -> castManager.setPlayTargetMode(mode) },
        onSelectCastQuality = { pref -> castManager.setCastQualityPreference(pref) },
        onScanClick = { castManager.scanDevices() },
        onSelectDevice = { device -> castManager.selectDevice(device) },
        onAddManualDevice = { name, url, onResult -> castManager.addManualDevice(name, url, onResult) },
        onClearManualError = { castManager.clearManualEntryError() },
        onDismiss = { castManager.dismissDevicePicker() }
    )
}

@Composable
private fun CastStatusBannerHost(
    castManager: DlnaCastManager,
    hideFractionState: State<Float>,
    bannerSlideDistancePx: Float,
    onHeightChanged: (Int) -> Unit
) {
    val context = LocalContext.current
    val castState by castManager.castState.collectAsStateWithLifecycle()
    var showControlSheet by remember { mutableStateOf(false) }

    CastStatusBanner(
        castState = castState,
        onTogglePauseResume = { castManager.togglePauseResume() },
        onStop = { castManager.stopCast() },
        onSwitchVocalTrack = { castManager.switchVocalTrack() },
        onPlayNext = { castManager.playNextInQueue() },
        onRetryCast = { castManager.retryLastCast() },
        onOpenController = { showControlSheet = true },
        onOpenDevicePicker = { castManager.openDevicePicker(autoScan = true, carryFailedSong = true) },
        onFallbackBilibili = { song, pageNum ->
            castManager.stopCast()
            BiliPlayerLauncher.openInBilibiliClient(context, song, pageNum)
        },
        onDismissFeedback = { castManager.clearFeedback() },
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { size -> onHeightChanged(size.height) }
            .graphicsLayer {
                translationY = hideFractionState.value * bannerSlideDistancePx
            }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )

    if (showControlSheet) {
        CastControlSheet(
            castState = castState,
            onTogglePauseResume = { castManager.togglePauseResume() },
            onStop = { castManager.stopCast() },
            onSwitchVocalTrack = { castManager.switchVocalTrack() },
            onSeekTo = { castManager.seekTo(it) },
            onSetVolume = { castManager.setVolume(it) },
            onToggleMute = { castManager.toggleMute() },
            onPlayNext = { castManager.playNextInQueue() },
            onMoveQueueItemToTop = { castManager.moveQueueItemToTop(it) },
            onRemoveFromQueue = { castManager.removeFromQueue(it) },
            onClearQueue = { castManager.clearQueue() },
            onOpenDevicePicker = { castManager.openDevicePicker(autoScan = true, carryFailedSong = false) },
            onFallbackBilibili = { song, pageNum ->
                castManager.stopCast()
                BiliPlayerLauncher.openInBilibiliClient(context, song, pageNum)
            },
            onDismiss = { showControlSheet = false }
        )
    }
}

@Composable
private fun MainTabsShell(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    viewModelFactory: ViewModelProvider.Factory,
    castManager: DlnaCastManager?,
    onNavigateToSettings: () -> Unit
) {
    val chromeController = remember { TabChromeController() }
    val saveableStateHolder = rememberSaveableStateHolder()

    // 将各页滚动状态提升至此，确保跨 Tab 切换后保留位置，重复点击当前 Tab 时精准回顶
    val homeListState = rememberLazyListState()
    val categoryTreeListState = rememberLazyListState()
    val categoryMergeListState = rememberLazyListState()
    val categoryDetailListState = rememberLazyListState()
    val playlistListState = rememberLazyListState()
    val playlistDetailListState = rememberLazyListState()
    val historyListState = rememberLazyListState()

    var homeScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var categoryScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var playlistScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var historyScrollToTopTrigger by remember { mutableIntStateOf(0) }

    var isBottomBarVisible by remember { mutableStateOf(true) }
    val scrollDeltaHolder = remember { object { var value = 0f } }
    val scrollThresholdPx = with(LocalDensity.current) { 12.dp.toPx() }

    LaunchedEffect(currentTab, chromeController.showBottomBarSignal) {
        isBottomBarVisible = true
        scrollDeltaHolder.value = 0f
        if (currentTab != MainTab.HOME && currentTab != MainTab.CATEGORY) {
            chromeController.setBottomBarSuppressed(false)
        }
    }

    val activeListState = chromeController.activeListState ?: when (currentTab) {
        MainTab.HOME -> homeListState
        MainTab.CATEGORY -> categoryTreeListState
        MainTab.PLAYLIST -> playlistListState
        MainTab.HISTORY -> historyListState
    }

    // 仅观察当前活跃列表是否到顶，壳层无需直接耦合子 ViewModel 内部状态流
    LaunchedEffect(activeListState) {
        snapshotFlow { !activeListState.canScrollBackward }
            .distinctUntilChanged()
            .collect { atTop ->
                if (atTop) {
                    isBottomBarVisible = true
                }
            }
    }

    val bottomBarScrollConnection = remember(scrollThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if ((dy < 0f && scrollDeltaHolder.value > 0f) || (dy > 0f && scrollDeltaHolder.value < 0f)) {
                    scrollDeltaHolder.value = 0f
                }
                scrollDeltaHolder.value += dy
                if (scrollDeltaHolder.value < -scrollThresholdPx && isBottomBarVisible) {
                    isBottomBarVisible = false
                    scrollDeltaHolder.value = 0f
                } else if (scrollDeltaHolder.value > scrollThresholdPx && !isBottomBarVisible) {
                    isBottomBarVisible = true
                    scrollDeltaHolder.value = 0f
                }
                return Offset.Zero
            }
        }
    }

    val showBottomBar = isBottomBarVisible && !chromeController.isBottomBarSuppressed
    val density = LocalDensity.current
    val navBarInsetDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBarInsetPx = with(density) { navBarInsetDp.toPx() }
    var navBarHeightPx by remember { mutableFloatStateOf(with(density) { 80.dp.toPx() } + navBarInsetPx) }
    var castBannerHeightPx by remember { mutableIntStateOf(0) }
    val bottomBarHideFractionState = animateFloatAsState(
        targetValue = if (showBottomBar) 0f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "bottomBarHideFraction"
    )
    val castBannerInsetDp = with(density) { castBannerHeightPx.toDp() }
    val bottomOverlayInsetDp = 80.dp + navBarInsetDp + castBannerInsetDp

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(bottomBarScrollConnection)
        ) {
            CompositionLocalProvider(
                LocalBottomBarInset provides bottomOverlayInsetDp,
                LocalTabChromeController provides chromeController
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        AppTransitions.peerTab(targetState.ordinal, initialState.ordinal)
                    },
                    label = "mainTabTransition"
                ) { tab ->
                    saveableStateHolder.SaveableStateProvider(key = tab.name) {
                        when (tab) {
                            MainTab.HOME -> {
                                val homeViewModel: HomeViewModel = viewModel(factory = viewModelFactory)
                                HomeScreen(
                                    viewModel = homeViewModel,
                                    onNavigateToSettings = onNavigateToSettings,
                                    listState = homeListState,
                                    scrollToTopTrigger = homeScrollToTopTrigger
                                )
                            }
                            MainTab.CATEGORY -> {
                                val categoryViewModel: CategoryViewModel = viewModel(factory = viewModelFactory)
                                CategoryScreen(
                                    viewModel = categoryViewModel,
                                    treeListState = categoryTreeListState,
                                    mergeListState = categoryMergeListState,
                                    detailListState = categoryDetailListState,
                                    scrollToTopTrigger = categoryScrollToTopTrigger
                                )
                            }
                            MainTab.PLAYLIST -> {
                                val playlistViewModel: PlaylistViewModel = viewModel(factory = viewModelFactory)
                                PlaylistScreen(
                                    viewModel = playlistViewModel,
                                    listState = playlistListState,
                                    detailListState = playlistDetailListState,
                                    scrollToTopTrigger = playlistScrollToTopTrigger
                                )
                            }
                            MainTab.HISTORY -> {
                                val historyViewModel: HistoryViewModel = viewModel(factory = viewModelFactory)
                                HistoryScreen(
                                    viewModel = historyViewModel,
                                    listState = historyListState,
                                    scrollToTopTrigger = historyScrollToTopTrigger
                                )
                            }
                        }
                    }
                }
            }

            // 底部栏与投屏条叠加于内容层之上，仅在绘制阶段通过 graphicsLayer 位移，滚动隐藏/显示时零重测零布局抖动
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                if (castManager != null) {
                    CastStatusBannerHost(
                        castManager = castManager,
                        hideFractionState = bottomBarHideFractionState,
                        bannerSlideDistancePx = (navBarHeightPx - navBarInsetPx).coerceAtLeast(0f),
                        onHeightChanged = { h ->
                            if (h != castBannerHeightPx) castBannerHeightPx = h
                        }
                    )
                }
                NavigationBar(
                    modifier = Modifier
                        .onSizeChanged { size ->
                            if (size.height > 0) navBarHeightPx = size.height.toFloat()
                        }
                        .graphicsLayer {
                            val fraction = bottomBarHideFractionState.value
                            translationY = fraction * navBarHeightPx
                            alpha = (1f - fraction * 0.35f).coerceIn(0f, 1f)
                        }
                ) {
                    MainTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = {
                                isBottomBarVisible = true
                                scrollDeltaHolder.value = 0f
                                if (currentTab == tab) {
                                    when (tab) {
                                        MainTab.HOME -> homeScrollToTopTrigger++
                                        MainTab.CATEGORY -> categoryScrollToTopTrigger++
                                        MainTab.PLAYLIST -> playlistScrollToTopTrigger++
                                        MainTab.HISTORY -> historyScrollToTopTrigger++
                                    }
                                } else {
                                    onSelectTab(tab)
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    }
}
