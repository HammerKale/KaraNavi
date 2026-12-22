package com.karanavi.app.ui.common

import androidx.compose.runtime.Immutable
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.AccountFavFolder
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.FolderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    val preview: RemoteFolderInfo? = null,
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
    private val folderRepository: FolderRepository,
    private val preferencesStore: AppPreferencesStore,
    private val authRepository: BiliAuthRepository,
    private val scope: CoroutineScope
) {
    val folders: StateFlow<List<FolderWithStats>> =
        folderRepository.getAllFoldersWithStats()
            .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeFolderId: StateFlow<Long> = preferencesStore.activeFolderId

    /**
     * 基于仅观察 favorite_folders 表的轻量 folderIds 流并共享 replay=1，
     * 避免歌曲/视频写库触发多路重复的 3 子查询统计 SQL。
     */
    val effectiveFolderIdFlow: SharedFlow<Long> = combine(
        preferencesStore.activeFolderId,
        folderRepository.getAllFolderIdsFlow()
    ) { id, folderIds ->
        resolveEffectiveFolderIdFromIds(id, folderIds)
    }
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val isAllFoldersMode: StateFlow<Boolean> = combine(activeFolderId, folders) { id, list ->
        id == AppPreferencesStore.ALL_FOLDERS_ID && list.size >= 2
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), false)

    private val _previewState = MutableStateFlow(FolderPreviewUiState())
    val previewState: StateFlow<FolderPreviewUiState> = _previewState.asStateFlow()

    val isBiliLoggedIn: StateFlow<Boolean> = authRepository.biliCookie
        .map { it.isNotBlank() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), authRepository.biliCookie.value.isNotBlank())

    private val _accountFoldersState = MutableStateFlow(AccountFoldersUiState())
    val accountFoldersState: StateFlow<AccountFoldersUiState> = _accountFoldersState.asStateFlow()

    private var previewJob: Job? = null
    private var accountFoldersJob: Job? = null

    fun startFolderReconciliation() {
        scope.launch {
            val legacyId = preferencesStore.consumeLegacyMediaIdIfNeeded()
            if (legacyId != null) {
                folderRepository.ensureLegacyFolderIfNeeded(legacyId)
                if (preferencesStore.activeFolderId.value == AppPreferencesStore.NO_FOLDER_ID) {
                    preferencesStore.setActiveFolderId(legacyId)
                }
            }

            folderRepository.getAllFolderIdsFlow().collect { folderIds ->
                val currentId = preferencesStore.activeFolderId.value
                val nextId = resolveEffectiveFolderIdFromIds(currentId, folderIds)
                if (nextId != currentId) {
                    preferencesStore.setActiveFolderId(nextId)
                }
            }
        }
    }

    fun selectFolder(folderId: Long) {
        if (folderId == AppPreferencesStore.ALL_FOLDERS_ID && folders.value.size < 2) {
            return
        }
        preferencesStore.setActiveFolderId(folderId)
    }

    fun fetchPreview(input: String) {
        val trimmed = input.trim()
        previewJob?.cancel()
        if (trimmed.isEmpty()) {
            _previewState.value = FolderPreviewUiState(error = "请输入收藏夹链接或ml编号")
            return
        }
        previewJob = scope.launch {
            _previewState.value = FolderPreviewUiState(isLoading = true)
            val result = folderRepository.previewFavoriteFolder(trimmed)
            result.fold(
                onSuccess = { info ->
                    _previewState.value = FolderPreviewUiState(preview = info)
                },
                onFailure = { err ->
                    _previewState.value = FolderPreviewUiState(
                        error = UserErrorFormatter.format(err, "获取收藏夹信息失败，请检查网络或编号")
                    )
                }
            )
        }
    }

    fun resetPreview() {
        previewJob?.cancel()
        previewJob = null
        _previewState.value = FolderPreviewUiState()
    }

    fun loadAccountFolders(forceRefresh: Boolean = false) {
        if (!forceRefresh && (_accountFoldersState.value.isLoading || _accountFoldersState.value.hasLoaded)) {
            return
        }
        accountFoldersJob?.cancel()
        if (authRepository.biliCookie.value.isBlank()) {
            _accountFoldersState.value = AccountFoldersUiState(
                error = "请先在设置页登录Bilibili账号后再读取账号收藏夹"
            )
            return
        }
        accountFoldersJob = scope.launch {
            _accountFoldersState.value = _accountFoldersState.value.copy(isLoading = true, error = null)
            val result = folderRepository.fetchAccountFavoriteFolders(
                knownMid = authRepository.biliUserMid.value,
                knownUserName = authRepository.biliUserName.value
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
                        error = UserErrorFormatter.format(err, "获取Bilibili收藏夹列表失败，请稍后重试")
                    )
                }
            )
        }
    }

    fun resetAccountFoldersState() {
        accountFoldersJob?.cancel()
        accountFoldersJob = null
        _accountFoldersState.value = AccountFoldersUiState()
    }

    fun confirmAddFolder(info: RemoteFolderInfo, onAdded: (Long) -> Unit = {}) {
        scope.launch {
            folderRepository.upsertFolderFromInfo(info)
            preferencesStore.setActiveFolderId(info.id)
            _previewState.value = FolderPreviewUiState()
            onAdded(info.id)
        }
    }

    fun confirmAddFolders(infos: List<RemoteFolderInfo>, onAdded: (List<Long>) -> Unit = {}) {
        val valid = infos.filter { it.id > 0L }.distinctBy { it.id }
        if (valid.isEmpty()) return
        scope.launch {
            valid.forEach { folderRepository.upsertFolderFromInfo(it) }
            preferencesStore.setActiveFolderId(valid.first().id)
            _previewState.value = FolderPreviewUiState()
            onAdded(valid.map { it.id })
        }
    }

    fun deleteFolder(mediaId: Long, deletePlaylistsAndHistory: Boolean = false) {
        scope.launch {
            val allFolders = folderRepository.getAllFoldersOnce()
            val remaining = allFolders.filter { it.mediaId != mediaId }
            val currentId = preferencesStore.activeFolderId.value
            val nextId = when {
                remaining.isEmpty() -> AppPreferencesStore.NO_FOLDER_ID
                currentId == mediaId -> remaining.first().mediaId
                currentId == AppPreferencesStore.ALL_FOLDERS_ID && remaining.size < 2 -> remaining.first().mediaId
                else -> currentId
            }
            folderRepository.deleteFolder(mediaId, deletePlaylistsAndHistory = deletePlaylistsAndHistory)
            preferencesStore.setActiveFolderId(nextId)
            if (remaining.isEmpty()) {
                preferencesStore.setMediaInput("")
            }
        }
    }

    companion object {
        fun resolveEffectiveFolderId(activeId: Long, realFolders: List<FolderWithStats>): Long =
            resolveEffectiveFolderIdFromIds(activeId, realFolders.map { it.mediaId })

        fun resolveEffectiveFolderIdFromIds(activeId: Long, folderIds: List<Long>): Long = when {
            folderIds.isEmpty() -> AppPreferencesStore.NO_FOLDER_ID
            activeId == AppPreferencesStore.ALL_FOLDERS_ID ->
                if (folderIds.size >= 2) AppPreferencesStore.ALL_FOLDERS_ID else folderIds.first()
            activeId <= 0L || activeId !in folderIds -> folderIds.first()
            else -> activeId
        }
    }
}
