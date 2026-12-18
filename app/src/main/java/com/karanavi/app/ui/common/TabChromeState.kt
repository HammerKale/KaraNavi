package com.karanavi.app.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 主壳层（MainTabsShell）与子 Tab 页面之间的轻量交互协议：
 * 子页主动上报“是否隐藏底栏”与“当前活跃列表状态”，壳层不再窥探各子 ViewModel 的私有内部状态流。
 */
@Stable
class TabChromeController {
    private var _isBottomBarSuppressed by mutableStateOf(false)
    val isBottomBarSuppressed: Boolean
        get() = _isBottomBarSuppressed

    var activeListState by mutableStateOf<LazyListState?>(null)
        private set

    var showBottomBarSignal by mutableIntStateOf(0)
        private set

    fun setBottomBarSuppressed(suppressed: Boolean) {
        if (_isBottomBarSuppressed != suppressed) {
            _isBottomBarSuppressed = suppressed
        }
    }

    fun reportActiveListState(listState: LazyListState, resetBottomBar: Boolean = false) {
        activeListState = listState
        if (resetBottomBar) {
            showBottomBarSignal++
        }
    }
}

val LocalTabChromeController = staticCompositionLocalOf<TabChromeController?> { null }
