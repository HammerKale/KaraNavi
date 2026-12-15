package com.karanavi.app.ui.common

import androidx.compose.runtime.Immutable
import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.AccountFavFolder
import com.karanavi.app.data.repository.FavoriteRepository
import com.karanavi.app.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class FolderPreviewUiState(
    val isLoading: Boolean = false,
    val preview: FavFolderInfo? = null,
    val error: String? = null
)

@Immutable
data class AccountFoldersUiState(
    val isLoading: Boolean = false,
    val created: List<AccountFavFolder> = emptyList(),
    val collected: List<AccountFavFolder> = emptyList(),
    val error: String? = null,
    val hasLoaded: Boolean = false
)

/**
 * 复用多收藏夹状态观察、预览校验、切换、新增与删除协调逻辑，避免多个 ViewModel 重复实现
 */
class FolderActionDelegate(
    private val repository: FavoriteRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope
) {
    val folders: StateFlow<List<FolderWithStats>> =
        repository.getAllFoldersWithStats()
            .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeFolderId: StateFlow<Long> = preferencesRepository.activeFolderId

    /**
     * 基于仅观察 favorite_folders 表的轻量 folderIds 流并共享 replay=1，
     * 避免歌曲/视频写库触发多路重复的 3 子查询统计 SQL。
     */
    val effectiveFolderIdFlow: SharedFlow<Long> = combine(
        preferencesRepository.activeFolderId,
        repository.getAllFolderIdsFlow()
    ) { id, folderIds ->
        resolveEffectiveFolderIdFromIds(id, folderIds)
    }
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val isAllFoldersMode: StateFlow<Boolean> = combine(activeFolderId, folders) { id, list ->
        id == UserPreferencesRepository.ALL_FOLDERS_ID && list.size >= 2
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), false)

    private val _previewState = MutableStateFlow(FolderPreviewUiState())
    val previewState: StateFlow<FolderPreviewUiState> = _previewState.asStateFlow()

    val isBiliLoggedIn: StateFlow<Boolean> = preferencesRepository.biliCookie
        .map { it.isNotBlank() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), preferencesRepository.biliCookie.value.isNotBlank())

    private val _accountFoldersState = MutableStateFlow(AccountFoldersUiState())
    val accountFoldersState: StateFlow<AccountFoldersUiState> = _accountFoldersState.asStateFlow()

    fun startFolderReconciliation() {
        scope.launch {
            val legacyId = preferencesRepository.consumeLegacyMediaIdIfNeeded()
            if (legacyId != null) {
                repository.ensureLegacyFolderIfNeeded(legacyId)
                if (preferencesRepository.activeFolderId.value == UserPreferencesRepository.NO_FOLDER_ID) {
                    preferencesRepository.setActiveFolderId(legacyId)
                }
            }

            repository.getAllFolderIdsFlow().collect { folderIds ->
                val currentId = preferencesRepository.activeFolderId.value
                val nextId = resolveEffectiveFolderIdFromIds(currentId, folderIds)
                if (nextId != currentId) {
                    preferencesRepository.setActiveFolderId(nextId)
                }
            }
        }
    }

    fun selectFolder(folderId: Long) {
        if (folderId == UserPreferencesRepository.ALL_FOLDERS_ID && folders.value.size < 2) {
            return
        }
        preferencesRepository.setActiveFolderId(folderId)
    }

    fun fetchPreview(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            _previewState.value = FolderPreviewUiState(error = "请输入收藏夹链接或ml编号")
            return
        }
        scope.launch {
            _previewState.value = FolderPreviewUiState(isLoading = true)
            val result = repository.previewFavoriteFolder(trimmed)
            result.fold(
                onSuccess = { info ->
                    _previewState.value = FolderPreviewUiState(preview = info)
                },
                onFailure = { err ->
                    _previewState.value = FolderPreviewUiState(
                        error = err.message?.takeIf { it.isNotBlank() } ?: "获取收藏夹信息失败，请检查网络或编号"
                    )
                }
            )
        }
    }

    fun resetPreview() {
        _previewState.value = FolderPreviewUiState()
    }

    fun loadAccountFolders(forceRefresh: Boolean = false) {
        if (!forceRefresh && (_accountFoldersState.value.isLoading || _accountFoldersState.value.hasLoaded)) {
            return
        }
        if (preferencesRepository.biliCookie.value.isBlank()) {
            _accountFoldersState.value = AccountFoldersUiState(
                error = "请先在设置页登录Bilibili账号后再读取账号收藏夹"
            )
            return
        }
        scope.launch {
            _accountFoldersState.value = _accountFoldersState.value.copy(isLoading = true, error = null)
            val result = repository.fetchAccountFavoriteFolders(
                knownMid = preferencesRepository.biliUserMid.value,
                knownUserName = preferencesRepository.biliUserName.value
            )
            result.fold(
                onSuccess = { data ->
                    _accountFoldersState.value = AccountFoldersUiState(
                        isLoading = false,
                        created = data.created,
                        collected = data.collected,
                        error = null,
                        hasLoaded = true
                    )
                },
                onFailure = { err ->
                    _accountFoldersState.value = _accountFoldersState.value.copy(
                        isLoading = false,
                        error = err.message?.takeIf { it.isNotBlank() } ?: "获取Bilibili收藏夹列表失败，请稍后重试"
                    )
                }
            )
        }
    }

    fun resetAccountFoldersState() {
        _accountFoldersState.value = AccountFoldersUiState()
    }

    fun confirmAddFolder(info: FavFolderInfo, onAdded: (Long) -> Unit = {}) {
        scope.launch {
            repository.upsertFolderFromInfo(info)
            preferencesRepository.setActiveFolderId(info.id)
            _previewState.value = FolderPreviewUiState()
            onAdded(info.id)
        }
    }

    fun confirmAddFolders(infos: List<FavFolderInfo>, onAdded: (List<Long>) -> Unit = {}) {
        val valid = infos.filter { it.id > 0L }.distinctBy { it.id }
        if (valid.isEmpty()) return
        scope.launch {
            valid.forEach { repository.upsertFolderFromInfo(it) }
            preferencesRepository.setActiveFolderId(valid.first().id)
            _previewState.value = FolderPreviewUiState()
            onAdded(valid.map { it.id })
        }
    }

    fun deleteFolder(mediaId: Long, deletePlaylistsAndHistory: Boolean = false) {
        scope.launch {
            val remaining = folders.value.filter { it.mediaId != mediaId }
            val currentId = preferencesRepository.activeFolderId.value
            val nextId = when {
                remaining.isEmpty() -> UserPreferencesRepository.NO_FOLDER_ID
                currentId == mediaId -> remaining.first().mediaId
                currentId == UserPreferencesRepository.ALL_FOLDERS_ID && remaining.size < 2 -> remaining.first().mediaId
                else -> currentId
            }
            repository.deleteFolder(mediaId, deletePlaylistsAndHistory = deletePlaylistsAndHistory)
            preferencesRepository.setActiveFolderId(nextId)
            if (remaining.isEmpty()) {
                preferencesRepository.setMediaInput("")
            }
        }
    }

    companion object {
        fun resolveEffectiveFolderId(activeId: Long, realFolders: List<FolderWithStats>): Long =
            resolveEffectiveFolderIdFromIds(activeId, realFolders.map { it.mediaId })

        fun resolveEffectiveFolderIdFromIds(activeId: Long, folderIds: List<Long>): Long = when {
            folderIds.isEmpty() -> UserPreferencesRepository.NO_FOLDER_ID
            activeId == UserPreferencesRepository.ALL_FOLDERS_ID ->
                if (folderIds.size >= 2) UserPreferencesRepository.ALL_FOLDERS_ID else folderIds.first()
            activeId <= 0L || activeId !in folderIds -> folderIds.first()
            else -> activeId
        }
    }
}
