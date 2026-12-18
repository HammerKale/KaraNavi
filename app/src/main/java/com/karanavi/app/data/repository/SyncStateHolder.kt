package com.karanavi.app.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 可注入的同步运行状态容器，替代 FavoriteRepository.companion 中的静态全局状态。
 */
class SyncStateHolder {
    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val syncRunning = AtomicBoolean(false)

    fun tryAcquireSyncLock(): Boolean = syncRunning.compareAndSet(false, true)

    fun releaseSyncLock() {
        syncRunning.set(false)
    }

    fun setState(state: SyncState) {
        _syncState.value = state
    }

    fun updateState(transform: (SyncState) -> SyncState) {
        _syncState.update(transform)
    }

    fun clearFeedback() {
        _syncState.update { state ->
            if (state.isSyncing) state else SyncState()
        }
    }
}
