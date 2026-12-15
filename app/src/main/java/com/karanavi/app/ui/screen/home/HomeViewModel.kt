package com.karanavi.app.ui.screen.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.cast.PlayTargetMode
import com.karanavi.app.data.api.BiliSearchVideoItem
import com.karanavi.app.data.api.model.FavFolderInfo
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.dao.PendingRemovalVideoItem
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.BiliVideoPreviewData
import com.karanavi.app.data.repository.FavoriteRepository
import com.karanavi.app.data.repository.RemoteFavDealResult
import com.karanavi.app.data.repository.SyncState
import com.karanavi.app.data.repository.UserPreferencesRepository
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.screen.category.CategoryDisplayEntry
import com.karanavi.app.ui.screen.category.buildCategoryOverview
import com.karanavi.app.ui.screen.category.normalizeArtistBucketKey
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class QuickFilter(val title: String) {
    ALL("全部"),
    STARRED("收藏"),
    VOCAL_SPLIT("原伴奏")
}

enum class SongSortOption(val title: String, val defaultAscending: Boolean) {
    FAVORITE_ORDER("收藏顺序", defaultAscending = false),
    SONG_NAME("歌曲名", defaultAscending = true),
    CATEGORY("分类名", defaultAscending = true),
    DURATION("时长", defaultAscending = true)
}

@Immutable
data class SongSortState(
    val option: SongSortOption = SongSortOption.FAVORITE_ORDER,
    val ascending: Boolean = SongSortOption.FAVORITE_ORDER.defaultAscending
)

data class SyncRequestParams(
    val mediaId: Long,
    val aiConfig: AiConfig
)

@Immutable
data class BiliSearchUiState(
    val activeQuery: String = "",
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<BiliSearchVideoItem> = emptyList(),
    val error: String? = null
)

@Immutable
data class BiliPreviewUiState(
    val item: BiliSearchVideoItem? = null,
    val isLoading: Boolean = false,
    val detail: BiliVideoPreviewData? = null,
    val error: String? = null,
    val isCollecting: Boolean = false,
    val collectedFolderIds: Set<Long> = emptySet()
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: FavoriteRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val folderDelegate = FolderActionDelegate(repository, preferencesRepository, viewModelScope)
    val folders: StateFlow<List<FolderWithStats>> = folderDelegate.folders
    val activeFolderId: StateFlow<Long> = folderDelegate.activeFolderId
    val isAllFoldersMode: StateFlow<Boolean> = folderDelegate.isAllFoldersMode
    val folderPreviewState: StateFlow<FolderPreviewUiState> = folderDelegate.previewState
    val accountFoldersState: StateFlow<AccountFoldersUiState> = folderDelegate.accountFoldersState
    val isBiliLoggedIn: StateFlow<Boolean> = folderDelegate.isBiliLoggedIn
    val biliUserAvatar: StateFlow<String> = preferencesRepository.biliUserAvatar
    val biliUserName: StateFlow<String> = preferencesRepository.biliUserName
    val isCookieExpired: StateFlow<Boolean> = preferencesRepository.isCookieExpired
    val isExpiryBannerDismissed: StateFlow<Boolean> = preferencesRepository.isExpiryBannerDismissed

    val canModifyActiveRemoteFolder: StateFlow<Boolean> = combine(
        activeFolderId,
        folders,
        preferencesRepository.biliCookie,
        preferencesRepository.biliUserMid,
        preferencesRepository.isCookieExpired
    ) { folderId, folderList, cookie, currentMid, expired ->
        if (folderId <= 0L) return@combine false
        val activeFolder = folderList.firstOrNull { it.mediaId == folderId } ?: return@combine false
        UserPreferencesRepository.canModifyRemoteFolder(
            folderCreatorMid = activeFolder.creatorMid,
            cookie = cookie,
            currentUserMid = currentMid,
            isCookieExpired = expired
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val ownedFolders: StateFlow<List<FolderWithStats>> = combine(
        folders,
        preferencesRepository.biliCookie,
        preferencesRepository.biliUserMid,
        preferencesRepository.isCookieExpired
    ) { folderList, cookie, currentMid, expired ->
        folderList.filter { folder ->
            UserPreferencesRepository.canModifyRemoteFolder(
                folderCreatorMid = folder.creatorMid,
                cookie = cookie,
                currentUserMid = currentMid,
                isCookieExpired = expired
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playTargetMode: StateFlow<PlayTargetMode> = preferencesRepository.playTargetMode

    // ===== 站内直搜 B 站伴奏与预览状态 =====
    private val _biliSearchState = MutableStateFlow(BiliSearchUiState())
    val biliSearchState = _biliSearchState.asStateFlow()
    private var biliSearchJob: Job? = null

    private val _biliPreviewState = MutableStateFlow(BiliPreviewUiState())
    val biliPreviewState = _biliPreviewState.asStateFlow()
    private var biliPreviewJob: Job? = null

    fun dismissExpiryBanner() = preferencesRepository.dismissExpiryBanner()

    suspend fun hasOtherActivePartsInSameVideo(song: SongItem): Boolean {
        if (song.mediaId <= 0L || song.bvid.isBlank()) return false
        return repository.countRemainingActiveSongsForBvid(song.mediaId, song.bvid, listOf(song.id)) > 0
    }

    val aiConfig: StateFlow<AiConfig> = preferencesRepository.aiConfig
    val syncState: StateFlow<SyncState> = repository.syncState

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(QuickFilter.ALL)
    val selectedFilter = _selectedFilter.asStateFlow()

    private val _selectedLanguage = MutableStateFlow<SongLanguage?>(null)
    val selectedLanguage = _selectedLanguage.asStateFlow()

    private val _sortState = MutableStateFlow(SongSortState())
    val sortState = _sortState.asStateFlow()

    val allCategories: StateFlow<List<CategoryWithCount>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { repository.getCategoriesWithCountForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPlaylists: StateFlow<List<PlaylistWithCount>> =
        repository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val duplicateSongs: StateFlow<List<SongItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { repository.getDuplicateSongsForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingRemovalVideos: StateFlow<List<PendingRemovalVideoItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { repository.getPendingRemovalVideosForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashSongs: StateFlow<List<SongItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { repository.getTrashSongsForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val filterParamsFlow = combine(
        _searchQuery.debounce(180),
        _selectedFilter,
        _selectedLanguage,
        _sortState
    ) { query, filter, language, sort ->
        FilterAndSortParams(query, filter, language, sort)
    }

    val songs: StateFlow<List<SongItem>> = combine(
        folderDelegate.effectiveFolderIdFlow.flatMapLatest { repository.getSongsForFolder(it) },
        allCategories,
        filterParamsFlow
    ) { allSongs, categories, params ->
        val filtered = filterSongs(allSongs, params.query, params.filter, params.language)
        sortSongs(
            filteredSongs = filtered,
            allFolderSongs = allSongs,
            categories = categories,
            sortState = params.sort
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bvidCounts: StateFlow<Map<String, Int>> = songs
        .map { list -> list.groupingBy { it.bvid }.eachCount() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val pendingConfirmCount: StateFlow<Int> = combine(
        duplicateSongs,
        pendingRemovalVideos
    ) { dups, removals ->
        val validGroupCount = dups
            .filter {
                !DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.cleanSongName) &&
                    !DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.partTitle) &&
                    !DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.videoTitle)
            }
            .mapNotNull { it.duplicateGroupId }
            .groupingBy { it }
            .eachCount()
            .count { it.value >= 2 }
        val invalidBvidSet = removals.mapTo(HashSet()) { it.bvid }
        val extraInvalidInDup = dups
            .filter {
                (DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.cleanSongName) ||
                    DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.partTitle) ||
                    DuplicateGroupAssigner.isInvalidPlaceholderTitle(it.videoTitle)) &&
                    it.bvid !in invalidBvidSet
            }
            .map { it.bvid }
            .distinct()
            .size
        validGroupCount + removals.size + extraInvalidInDup
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ===== 多选与批量操作 =====
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode = _isSelectionMode.asStateFlow()

    private val _selectedSongIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedSongIds = _selectedSongIds.asStateFlow()

    init {
        folderDelegate.startFolderReconciliation()
        viewModelScope.launch {
            folderDelegate.effectiveFolderIdFlow.collect {
                exitSelectionMode()
            }
        }
    }

    fun selectFolder(folderId: Long) = folderDelegate.selectFolder(folderId)
    fun fetchFolderPreview(input: String) = folderDelegate.fetchPreview(input)
    fun resetFolderPreview() = folderDelegate.resetPreview()
    fun loadAccountFolders(forceRefresh: Boolean = false) = folderDelegate.loadAccountFolders(forceRefresh)
    fun deleteFolder(mediaId: Long, deletePlaylistsAndHistory: Boolean = false) =
        folderDelegate.deleteFolder(mediaId, deletePlaylistsAndHistory)

    fun confirmAddFolder(info: FavFolderInfo, onAdded: (SyncRequestParams) -> Unit) {
        folderDelegate.confirmAddFolder(info) { addedId ->
            onAdded(SyncRequestParams(mediaId = addedId, aiConfig = aiConfig.value))
        }
    }

    fun confirmAddFolders(infos: List<FavFolderInfo>, onAdded: (List<Long>, AiConfig) -> Unit) {
        folderDelegate.confirmAddFolders(infos) { addedIds ->
            onAdded(addedIds, aiConfig.value)
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        val trimmed = newQuery.trim()
        val currentSearch = _biliSearchState.value
        if (trimmed.isEmpty() || (currentSearch.activeQuery.isNotEmpty() && currentSearch.activeQuery != trimmed)) {
            clearBiliSearch()
        }
    }

    fun triggerBiliSearch() {
        val query = _searchQuery.value.trim()
        if (query.isEmpty()) return
        biliSearchJob?.cancel()
        biliSearchJob = viewModelScope.launch {
            _biliSearchState.value = BiliSearchUiState(
                activeQuery = query,
                isSearching = true,
                hasSearched = true
            )
            repository.searchBiliKaraokeVideos(query).fold(
                onSuccess = { items ->
                    _biliSearchState.value = BiliSearchUiState(
                        activeQuery = query,
                        isSearching = false,
                        hasSearched = true,
                        results = items
                    )
                },
                onFailure = { err ->
                    _biliSearchState.value = BiliSearchUiState(
                        activeQuery = query,
                        isSearching = false,
                        hasSearched = true,
                        error = err.message ?: "搜索失败，请稍后重试"
                    )
                }
            )
        }
    }

    fun clearBiliSearch() {
        biliSearchJob?.cancel()
        biliSearchJob = null
        if (_biliSearchState.value != BiliSearchUiState()) {
            _biliSearchState.value = BiliSearchUiState()
        }
    }

    fun openBiliPreview(item: BiliSearchVideoItem) {
        biliPreviewJob?.cancel()
        _biliPreviewState.value = BiliPreviewUiState(
            item = item,
            isLoading = true
        )
        biliPreviewJob = viewModelScope.launch {
            repository.fetchVideoPreviewDetail(item).fold(
                onSuccess = { detail ->
                    _biliPreviewState.update { current ->
                        if (current.item?.bvid != item.bvid) current
                        else current.copy(isLoading = false, detail = detail, error = null)
                    }
                },
                onFailure = { err ->
                    _biliPreviewState.update { current ->
                        if (current.item?.bvid != item.bvid) current
                        else current.copy(isLoading = false, error = err.message ?: "加载视频详情失败")
                    }
                }
            )
        }
    }

    fun dismissBiliPreview() {
        biliPreviewJob?.cancel()
        biliPreviewJob = null
        _biliPreviewState.value = BiliPreviewUiState()
    }

    fun collectPreviewToFolder(mediaId: Long, onDone: (Boolean, String) -> Unit) {
        val current = _biliPreviewState.value
        val detail = current.detail ?: return
        if (current.isCollecting) return
        val folderName = folders.value.firstOrNull { it.mediaId == mediaId }?.title?.ifBlank { "ml$mediaId" }
            ?: "ml$mediaId"
        viewModelScope.launch {
            _biliPreviewState.update { it.copy(isCollecting = true) }
            repository.collectAndImportVideoToFolder(mediaId, detail).fold(
                onSuccess = { songCount ->
                    _biliPreviewState.update {
                        it.copy(
                            isCollecting = false,
                            collectedFolderIds = it.collectedFolderIds + mediaId
                        )
                    }
                    onDone(true, "已收藏至「$folderName」并加入本地曲库（$songCount 首）")
                },
                onFailure = { err ->
                    _biliPreviewState.update { it.copy(isCollecting = false) }
                    onDone(false, "收藏失败：${err.message ?: "请稍后重试"}")
                }
            )
        }
    }

    fun onFilterSelected(filter: QuickFilter) {
        _selectedFilter.value = filter
    }

    fun onLanguageSelected(language: SongLanguage?) {
        _selectedLanguage.value = language
    }

    fun onSortOptionSelected(option: SongSortOption) {
        _sortState.update { current ->
            if (current.option == option) {
                current.copy(ascending = !current.ascending)
            } else {
                SongSortState(option = option, ascending = option.defaultAscending)
            }
        }
    }

    fun buildSyncParams(): SyncRequestParams? {
        if (isAllFoldersMode.value) return null
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return null
        return SyncRequestParams(
            mediaId = currentId,
            aiConfig = aiConfig.value
        )
    }

    fun dismissSyncFeedback() {
        repository.clearSyncFeedback()
    }

    fun recordPlay(songId: Long) {
        viewModelScope.launch {
            repository.recordPlayHistory(songId)
        }
    }

    fun toggleStarred(song: SongItem) {
        viewModelScope.launch {
            repository.toggleStarred(song.id, song.isStarred)
        }
    }

    fun deleteSong(
        song: SongItem,
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val shouldCheckRemote = removeFromRemote &&
                canModifyActiveRemoteFolder.value &&
                song.mediaId > 0L
            val (safeBvids, skippedMultiPart) = if (shouldCheckRemote) {
                repository.partitionRemovableBvids(song.mediaId, listOf(song))
            } else {
                emptyList<String>() to 0
            }

            repository.deleteSong(song.id)
            _selectedSongIds.update { it - song.id }

            val remoteResult = if (shouldCheckRemote) {
                repository.removeVideosFromRemoteFavorite(song.mediaId, safeBvids, skippedMultiPart)
            } else null

            onDone("已删除「${song.cleanSongName}」${formatRemoteDealSuffix(remoteResult)}")
        }
    }

    fun updateSong(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) {
        viewModelScope.launch {
            repository.updateSongDetails(songId, songName, artist, language, categoryIds)
        }
    }

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        repository.getCategoryIdsForSong(songId)

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>, onDone: () -> Unit = {}) {
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            repository.addSongsToPlaylist(playlistId, songIds)
            onDone()
        }
    }

    fun createPlaylistAndAddSongs(name: String, songIds: List<Long>, onDone: () -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || songIds.isEmpty()) return
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(trimmed)
            repository.addSongsToPlaylist(playlistId, songIds)
            onDone()
        }
    }

    fun toggleSelectionMode() {
        val next = !_isSelectionMode.value
        _isSelectionMode.value = next
        if (!next) {
            _selectedSongIds.value = emptySet()
        }
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedSongIds.value = emptySet()
    }

    fun toggleSongSelection(songId: Long) {
        _selectedSongIds.update { current ->
            if (current.contains(songId)) current - songId else current + songId
        }
    }

    fun selectAllDisplayed(songIds: List<Long>) {
        _selectedSongIds.value = songIds.toSet()
    }

    fun clearSelection() {
        _selectedSongIds.value = emptySet()
    }

    fun batchUpdateCategoriesAndLanguage(
        categoryIds: List<Long>,
        replaceCategories: Boolean,
        language: String?,
        onDone: () -> Unit
    ) {
        val ids = _selectedSongIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.batchUpdateCategoriesAndLanguage(ids, categoryIds, replaceCategories, language)
            exitSelectionMode()
            onDone()
        }
    }

    fun batchDeleteSelectedSongs(
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit
    ) {
        val ids = _selectedSongIds.value.toList()
        if (ids.isEmpty()) return
        val folderId = activeFolderId.value
        val targetSongs = songs.value.filter { it.id in _selectedSongIds.value }
        viewModelScope.launch {
            val shouldCheckRemote = removeFromRemote && canModifyActiveRemoteFolder.value && folderId > 0L
            val (safeBvids, skippedMultiPart) = if (shouldCheckRemote) {
                repository.partitionRemovableBvids(folderId, targetSongs)
            } else {
                emptyList<String>() to 0
            }

            repository.deleteSongs(ids)
            exitSelectionMode()

            val remoteResult = if (shouldCheckRemote) {
                repository.removeVideosFromRemoteFavorite(folderId, safeBvids, skippedMultiPart)
            } else null

            onDone("已删除 ${ids.size} 首曲目${formatRemoteDealSuffix(remoteResult)}")
        }
    }

    fun createCategory(name: String, onCreated: (Long) -> Unit) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            val id = repository.createIpCategory(currentId, name)
            onCreated(id)
        }
    }

    fun selectAllPartsForBvid(bvid: String, displayedSongs: List<SongItem>): Int {
        val partIds = displayedSongs.filter { it.bvid == bvid }.map { it.id }
        _selectedSongIds.update { it + partIds }
        return partIds.size
    }

    fun selectAllPartsForSelected(displayedSongs: List<SongItem>): Int {
        val selectedBvids = displayedSongs
            .filter { _selectedSongIds.value.contains(it.id) }
            .map { it.bvid }
            .toSet()
        if (selectedBvids.isEmpty()) return 0
        val allPartIds = displayedSongs.filter { selectedBvids.contains(it.bvid) }.map { it.id }
        _selectedSongIds.update { it + allPartIds }
        return allPartIds.size
    }

    fun resolveDuplicateGroup(
        keepIds: List<Long>,
        discardIds: List<Long>,
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit
    ) {
        val folderId = activeFolderId.value
        val discardIdSet = discardIds.toSet()
        val targetSongs = duplicateSongs.value.filter { it.id in discardIdSet }
        viewModelScope.launch {
            val shouldCheckRemote = removeFromRemote &&
                discardIds.isNotEmpty() &&
                canModifyActiveRemoteFolder.value &&
                folderId > 0L
            val (safeBvids, skippedMultiPart) = if (shouldCheckRemote) {
                repository.partitionRemovableBvids(folderId, targetSongs)
            } else {
                emptyList<String>() to 0
            }

            repository.resolveDuplicateGroup(keepIds, discardIds)

            val remoteResult = if (shouldCheckRemote) {
                repository.removeVideosFromRemoteFavorite(folderId, safeBvids, skippedMultiPart)
            } else null

            val baseMsg = when {
                discardIds.isEmpty() && keepIds.size == 1 -> "已确认保留该条目"
                discardIds.isEmpty() -> "已保留该组全部版本"
                keepIds.isEmpty() && discardIds.size == 1 -> "已移入回收站并屏蔽同步"
                keepIds.isEmpty() -> "已删除该组全部 ${discardIds.size} 首曲目（可在回收站恢复）"
                else -> "已保留 ${keepIds.size} 首，移入回收站 ${discardIds.size} 首"
            }
            onDone("$baseMsg${formatRemoteDealSuffix(remoteResult)}")
        }
    }

    fun ignoreAllDuplicates(onDone: () -> Unit) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.ignoreAllDuplicates(currentId)
            onDone()
        }
    }

    fun keepPendingRemovalVideo(bvid: String, onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.keepPendingRemovalVideo(currentId, bvid)
            onDone()
        }
    }

    fun keepAllPendingRemovalVideos(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.keepAllPendingRemovalVideos(currentId)
            onDone()
        }
    }

    fun removePendingRemovalVideo(
        bvid: String,
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit = {}
    ) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            val shouldRemoveRemote = removeFromRemote && canModifyActiveRemoteFolder.value
            repository.removePendingRemovalVideo(currentId, bvid)
            val remoteResult = if (shouldRemoveRemote) {
                repository.removeVideosFromRemoteFavorite(currentId, listOf(bvid))
            } else null
            onDone("已移除并屏蔽该视频${formatRemoteDealSuffix(remoteResult)}")
        }
    }

    private fun formatRemoteDealSuffix(result: RemoteFavDealResult?): String {
        if (result == null) return ""
        return when {
            result.authExpired -> "；移出Bilibili失败：登录已过期，请重新扫码"
            result.failedCount > 0 && result.succeededCount > 0 ->
                "；已移出Bilibili ${result.succeededCount} 个，失败 ${result.failedCount} 个"
            result.failedCount > 0 ->
                "；移出Bilibili失败：${result.errorMessage ?: "请稍后重试"}"
            result.succeededCount > 0 && result.skippedMultiPartCount > 0 ->
                "，已移出Bilibili ${result.succeededCount} 个视频（跳过 ${result.skippedMultiPartCount} 个多P视频）"
            result.succeededCount > 1 ->
                "，已同步移出Bilibili收藏夹 (${result.succeededCount} 个视频)"
            result.succeededCount == 1 ->
                "，已同步移出Bilibili收藏夹"
            result.skippedMultiPartCount > 0 ->
                "（该视频含其他分P，未移出Bilibili原收藏夹）"
            else -> ""
        }
    }

    fun confirmKeepAllPendingItems(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.keepAllPendingRemovalVideos(currentId)
            repository.ignoreAllDuplicates(currentId)
            onDone()
        }
    }

    fun restoreTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.restoreTrashSong(songId)
            onDone()
        }
    }

    fun restoreAllTrashSongs(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.restoreAllTrashSongs(currentId)
            onDone()
        }
    }

    fun allowResyncTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.allowResyncTrashSong(songId)
            onDone()
        }
    }

    fun allowResyncAllTrashSongs(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repository.allowResyncAllTrashSongs(currentId)
            onDone()
        }
    }

    private data class FilterAndSortParams(
        val query: String,
        val filter: QuickFilter,
        val language: SongLanguage?,
        val sort: SongSortState
    )

    companion object {
        internal fun filterSongs(
            allSongs: List<SongItem>,
            query: String,
            filter: QuickFilter,
            language: SongLanguage?
        ): List<SongItem> {
            val q = query.trim()
            val hasQuery = q.isNotEmpty()
            val langLabel = language?.label
            if (filter == QuickFilter.ALL && langLabel == null && !hasQuery) return allSongs

            return allSongs.filter { song ->
                val matchesQuick = when (filter) {
                    QuickFilter.ALL -> true
                    QuickFilter.STARRED -> song.isStarred
                    QuickFilter.VOCAL_SPLIT -> song.hasVocalVariants
                }
                matchesQuick &&
                    (langLabel == null || song.language == langLabel) &&
                    (!hasQuery ||
                        song.cleanSongName.contains(q, ignoreCase = true) ||
                        song.cleanArtist?.contains(q, ignoreCase = true) == true ||
                        song.partTitle.contains(q, ignoreCase = true) ||
                        song.videoTitle.contains(q, ignoreCase = true) ||
                        song.upperName.contains(q, ignoreCase = true) ||
                        song.minCategoryName?.contains(q, ignoreCase = true) == true)
            }
        }

        internal fun sortSongs(
            filteredSongs: List<SongItem>,
            allFolderSongs: List<SongItem>,
            categories: List<CategoryWithCount>,
            sortState: SongSortState
        ): List<SongItem> {
            if (filteredSongs.size <= 1) return filteredSongs
            return when (sortState.option) {
                SongSortOption.FAVORITE_ORDER -> {
                    if (!sortState.ascending) {
                        filteredSongs
                    } else {
                        filteredSongs.sortedWith(
                            compareBy<SongItem> { it.favTime }.thenBy { it.pageNum }
                        )
                    }
                }
                SongSortOption.SONG_NAME -> {
                    val collator = Collator.getInstance(Locale.CHINA)
                    val baseComparator = Comparator<SongItem> { a, b ->
                        val cmp = collator.compare(a.cleanSongName.trim(), b.cleanSongName.trim())
                        if (cmp != 0) cmp else a.pageNum.compareTo(b.pageNum)
                    }
                    if (sortState.ascending) {
                        filteredSongs.sortedWith(baseComparator)
                    } else {
                        filteredSongs.sortedWith { a, b ->
                            val cmp = collator.compare(b.cleanSongName.trim(), a.cleanSongName.trim())
                            if (cmp != 0) cmp else a.pageNum.compareTo(b.pageNum)
                        }
                    }
                }
                SongSortOption.CATEGORY -> {
                    sortByCategoryRules(
                        filteredSongs = filteredSongs,
                        allFolderSongs = allFolderSongs,
                        categories = categories,
                        ascending = sortState.ascending
                    )
                }
                SongSortOption.DURATION -> {
                    if (sortState.ascending) {
                        filteredSongs.sortedWith(
                            compareBy<SongItem> { if (it.duration > 0) it.duration else Int.MAX_VALUE }
                                .thenByDescending { it.favTime }
                                .thenBy { it.pageNum }
                        )
                    } else {
                        filteredSongs.sortedWith(
                            compareByDescending<SongItem> { it.duration }
                                .thenByDescending { it.favTime }
                                .thenBy { it.pageNum }
                        )
                    }
                }
            }
        }

        private fun sortByCategoryRules(
            filteredSongs: List<SongItem>,
            allFolderSongs: List<SongItem>,
            categories: List<CategoryWithCount>,
            ascending: Boolean
        ): List<SongItem> {
            val uncategorizedInFolder = allFolderSongs.filter { it.minCategoryName.isNullOrBlank() }
            val overview = buildCategoryOverview(categories, uncategorizedInFolder)
            val ipRankByName = HashMap<String, Int>()
            val artistRankByKey = HashMap<String, Int>()
            var nextRank = 0

            if (categories.isNotEmpty()) {
                for (entry in overview.rootEntries) {
                    when (entry) {
                        is CategoryDisplayEntry.IpCategory -> {
                            ipRankByName.putIfAbsent(entry.category.name, nextRank++)
                            val subCats = overview.subCategoriesByParentId[entry.category.id].orEmpty()
                            for (sub in subCats) {
                                ipRankByName.putIfAbsent(sub.name, nextRank++)
                            }
                        }
                        is CategoryDisplayEntry.ArtistCategory -> {
                            artistRankByKey.putIfAbsent(entry.artistKey, nextRank++)
                        }
                    }
                }
            } else {
                // 全部收藏夹汇总视图下，采用与分类页一致的曲目数降序 + 名称升序混合排序规则
                data class MixedBucket(val isIp: Boolean, val key: String, val sortName: String, val count: Int)
                val ipCounts = HashMap<String, Int>()
                for (song in allFolderSongs) {
                    val name = song.minCategoryName?.trim()
                    if (!name.isNullOrEmpty()) {
                        ipCounts[name] = (ipCounts[name] ?: 0) + 1
                    }
                }
                val mixed = buildList {
                    ipCounts.forEach { (name, count) ->
                        add(MixedBucket(isIp = true, key = name, sortName = name, count = count))
                    }
                    overview.artistBuckets.values.forEach { artist ->
                        add(MixedBucket(isIp = false, key = artist.artistKey, sortName = artist.artistName, count = artist.songCount))
                    }
                }.sortedWith(
                    compareByDescending<MixedBucket> { it.count }
                        .thenBy { it.sortName.lowercase(Locale.ROOT) }
                )
                for (bucket in mixed) {
                    if (bucket.isIp) {
                        ipRankByName.putIfAbsent(bucket.key, nextRank++)
                    } else {
                        artistRankByKey.putIfAbsent(bucket.key, nextRank++)
                    }
                }
            }

            fun resolveRank(song: SongItem): Int? {
                val ipName = song.minCategoryName?.trim()
                if (!ipName.isNullOrEmpty()) {
                    return ipRankByName[ipName] ?: nextRank
                }
                val artistKey = normalizeArtistBucketKey(song.cleanArtist)
                return artistKey?.let { artistRankByKey[it] }
            }

            val indexed = filteredSongs.mapIndexed { idx, song -> Triple(song, resolveRank(song), idx) }
            val sorted = indexed.sortedWith { a, b ->
                val rankA = a.second
                val rankB = b.second
                when {
                    rankA == null && rankB == null -> a.third.compareTo(b.third)
                    rankA == null -> 1 // 未分类固定排在末尾
                    rankB == null -> -1
                    rankA != rankB -> if (ascending) rankA.compareTo(rankB) else rankB.compareTo(rankA)
                    else -> a.third.compareTo(b.third)
                }
            }
            return sorted.map { it.first }
        }
    }
}
