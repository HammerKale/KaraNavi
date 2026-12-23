package com.karanavi.app.ui.screen.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.domain.model.BiliSearchVideoItem
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.dao.PendingRemovalVideoItem
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.BiliDiscoveryRepository
import com.karanavi.app.data.repository.BiliVideoPreviewData
import com.karanavi.app.data.repository.CategoryRepository
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibrarySyncOrchestrator
import com.karanavi.app.data.repository.PlayHistoryRepository
import com.karanavi.app.data.repository.PlaylistRepository
import com.karanavi.app.data.repository.RemoteFavDealResult
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.data.repository.SyncState
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.CategoryDisplayEntry
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.common.SongActionDelegate
import com.karanavi.app.ui.common.SyncRequestParams
import com.karanavi.app.ui.common.SyncScheduler
import com.karanavi.app.ui.common.buildCategoryOverview
import com.karanavi.app.ui.common.normalizeArtistBucketKey
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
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

enum class SongSortOption(
    val title: String,
    val chipTitle: String,
    val defaultAscending: Boolean
) {
    FAVORITE_ORDER("收藏顺序", "收藏", defaultAscending = false),
    SONG_NAME("歌曲名", "曲名", defaultAscending = true),
    CATEGORY("分类名", "分类", defaultAscending = true),
    DURATION("时长", "时长", defaultAscending = true)
}

@Immutable
data class SongSortState(
    val option: SongSortOption = SongSortOption.FAVORITE_ORDER,
    val ascending: Boolean = SongSortOption.FAVORITE_ORDER.defaultAscending
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val folderRepository: FolderRepository,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val playlistRepository: PlaylistRepository,
    private val playHistoryRepository: PlayHistoryRepository,
    private val discoveryRepository: BiliDiscoveryRepository,
    private val syncOrchestrator: LibrarySyncOrchestrator,
    private val preferencesStore: AppPreferencesStore,
    private val authRepository: BiliAuthRepository,
    private val syncScheduler: SyncScheduler
) : ViewModel() {

    val folderDelegate = FolderActionDelegate(folderRepository, preferencesStore, authRepository, viewModelScope)
    private val songActionDelegate = SongActionDelegate(
        songRepository = songRepository,
        categoryRepository = categoryRepository,
        playlistRepository = playlistRepository,
        playHistoryRepository = playHistoryRepository,
        scope = viewModelScope,
        folderRepository = folderRepository
    )
    private val biliSearchDelegate = BiliSearchDelegate(
        discoveryRepository = discoveryRepository,
        foldersProvider = { folderDelegate.folders.value },
        scope = viewModelScope
    )
    val folders: StateFlow<List<FolderWithStats>> = folderDelegate.folders
    val activeFolderId: StateFlow<Long> = folderDelegate.activeFolderId
    val isAllFoldersMode: StateFlow<Boolean> = folderDelegate.isAllFoldersMode
    val folderPreviewState: StateFlow<FolderPreviewUiState> = folderDelegate.previewState
    val accountFoldersState: StateFlow<AccountFoldersUiState> = folderDelegate.accountFoldersState
    val isBiliLoggedIn: StateFlow<Boolean> = folderDelegate.isBiliLoggedIn
    val biliUserAvatar: StateFlow<String> = authRepository.biliUserAvatar
    val biliUserName: StateFlow<String> = authRepository.biliUserName
    val isCookieExpired: StateFlow<Boolean> = authRepository.isCookieExpired
    val isExpiryBannerDismissed: StateFlow<Boolean> = authRepository.isExpiryBannerDismissed

    val canModifyActiveRemoteFolder: StateFlow<Boolean> = combine(
        activeFolderId,
        folders,
        authRepository.biliCookie,
        authRepository.biliUserMid,
        authRepository.isCookieExpired
    ) { folderId, folderList, cookie, currentMid, expired ->
        if (folderId <= 0L) return@combine false
        val activeFolder = folderList.firstOrNull { it.mediaId == folderId } ?: return@combine false
        BiliAuthRepository.canModifyRemoteFolder(
            folderCreatorMid = activeFolder.creatorMid,
            cookie = cookie,
            currentUserMid = currentMid,
            isCookieExpired = expired
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val ownedFolders: StateFlow<List<FolderWithStats>> = combine(
        folders,
        authRepository.biliCookie,
        authRepository.biliUserMid,
        authRepository.isCookieExpired
    ) { folderList, cookie, currentMid, expired ->
        folderList.filter { folder ->
            BiliAuthRepository.canModifyRemoteFolder(
                folderCreatorMid = folder.creatorMid,
                cookie = cookie,
                currentUserMid = currentMid,
                isCookieExpired = expired
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playTargetMode: StateFlow<PlayTargetMode> = preferencesStore.playTargetMode

    // ===== 站内直搜 B 站伴奏与预览状态 =====
    val biliSearchState: StateFlow<BiliSearchUiState> = biliSearchDelegate.searchState
    val biliPreviewState: StateFlow<BiliPreviewUiState> = biliSearchDelegate.previewState

    fun dismissExpiryBanner() = authRepository.dismissExpiryBanner()

    suspend fun hasOtherActivePartsInSameVideo(song: SongItem): Boolean =
        songActionDelegate.hasOtherActivePartsInSameVideo(song)

    val aiConfig: StateFlow<AiConfig> = preferencesStore.aiConfig
    val syncState: StateFlow<SyncState> = syncOrchestrator.syncState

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
            .flatMapLatest { categoryRepository.getCategoriesWithCountForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPlaylists: StateFlow<List<PlaylistWithCount>> =
        playlistRepository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val duplicateSongs: StateFlow<List<SongItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { songRepository.getDuplicateSongsForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingRemovalVideos: StateFlow<List<PendingRemovalVideoItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { songRepository.getPendingRemovalVideosForFolder(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashSongs: StateFlow<List<SongItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { songRepository.getTrashSongsForFolder(it) }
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
        folderDelegate.effectiveFolderIdFlow.flatMapLatest { songRepository.getSongsForFolder(it) },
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
    private val selectionDelegate = SongSelectionDelegate(
        songRepository = songRepository,
        folderRepository = folderRepository,
        activeFolderIdProvider = { activeFolderId.value },
        canModifyActiveRemoteProvider = { canModifyActiveRemoteFolder.value },
        displayedSongsProvider = { songs.value },
        scope = viewModelScope
    )
    val isSelectionMode: StateFlow<Boolean> = selectionDelegate.isSelectionMode
    val selectedSongIds: StateFlow<Set<Long>> = selectionDelegate.selectedSongIds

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

    fun confirmAddFolderAndSync(info: RemoteFolderInfo) {
        folderDelegate.confirmAddFolder(info) { addedId ->
            syncScheduler.startSync(mediaId = addedId, aiConfig = aiConfig.value)
        }
    }

    fun confirmAddFoldersAndSync(infos: List<RemoteFolderInfo>) {
        folderDelegate.confirmAddFolders(infos) { addedIds ->
            syncScheduler.startBatchSync(mediaIds = addedIds, aiConfig = aiConfig.value)
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        biliSearchDelegate.onQueryChanged(newQuery)
    }

    fun triggerBiliSearch() = biliSearchDelegate.triggerSearch(_searchQuery.value)

    fun clearBiliSearch() = biliSearchDelegate.clearSearch()

    fun openBiliPreview(item: BiliSearchVideoItem) = biliSearchDelegate.openPreview(item)

    fun dismissBiliPreview() = biliSearchDelegate.dismissPreview()

    fun collectPreviewToFolder(mediaId: Long, onDone: (Boolean, String) -> Unit) =
        biliSearchDelegate.collectPreviewToFolder(mediaId, onDone)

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

    fun resetFilters() {
        _searchQuery.value = ""
        _selectedFilter.value = QuickFilter.ALL
        _selectedLanguage.value = null
        biliSearchDelegate.clearSearch()
    }

    fun buildSyncParams(): SyncRequestParams? {
        if (isAllFoldersMode.value) return null
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return null
        return SyncRequestParams(
            mediaId = currentId,
            aiConfig = aiConfig.value
        )
    }

    fun startActiveFolderSync(): Boolean {
        if (isAllFoldersMode.value) {
            val ids = folders.value.map { it.mediaId }.filter { it > 0L }
            if (ids.isEmpty()) return false
            syncScheduler.startBatchSync(mediaIds = ids, aiConfig = aiConfig.value)
            return true
        }
        val params = buildSyncParams() ?: return false
        syncScheduler.startSync(params)
        return true
    }

    fun cancelSync() {
        syncScheduler.cancelSync()
    }

    fun dismissSyncFeedback() {
        syncOrchestrator.clearSyncFeedback()
    }

    fun recordPlay(songId: Long) = songActionDelegate.recordPlay(songId)

    fun toggleStarred(song: SongItem) = songActionDelegate.toggleStarred(song)

    fun deleteSong(
        song: SongItem,
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit = {}
    ) = songActionDelegate.deleteSongWithRemoteOption(
        song = song,
        removeFromRemote = removeFromRemote,
        canModifyRemote = canModifyActiveRemoteFolder.value,
        onAfterLocalDelete = { selectionDelegate.removeFromSelection(song.id) },
        onDone = onDone
    )

    fun updateSong(
        songId: Long,
        songName: String,
        artist: String?,
        language: String,
        categoryIds: List<Long>
    ) = songActionDelegate.updateSong(songId, songName, artist, language, categoryIds)

    suspend fun fetchVideoPages(bvid: String) = songActionDelegate.fetchVideoPages(bvid)

    fun updateVocalPageBinding(
        songId: Long,
        offVocalPageNum: Int,
        onVocalPageNum: Int,
        fetchedPageCount: Int = 0,
        onDone: () -> Unit = {}
    ) = songActionDelegate.updateVocalPageBinding(
        songId = songId,
        offVocalPageNum = offVocalPageNum,
        onVocalPageNum = onVocalPageNum,
        fetchedPageCount = fetchedPageCount,
        onDone = onDone
    )

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        songActionDelegate.getCategoryIdsForSong(songId)

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>, onDone: () -> Unit = {}) =
        songActionDelegate.addSongsToPlaylist(playlistId, songIds, onDone)

    fun createPlaylistAndAddSongs(name: String, songIds: List<Long>, onDone: () -> Unit = {}) =
        songActionDelegate.createPlaylistAndAddSongs(name, songIds, onDone)

    fun toggleSelectionMode() = selectionDelegate.toggleSelectionMode()

    fun exitSelectionMode() = selectionDelegate.exitSelectionMode()

    fun toggleSongSelection(songId: Long) = selectionDelegate.toggleSongSelection(songId)

    fun selectAllDisplayed(songIds: List<Long>) = selectionDelegate.selectAllDisplayed(songIds)

    fun clearSelection() = selectionDelegate.clearSelection()

    fun batchUpdateCategoriesAndLanguage(
        categoryIds: List<Long>,
        replaceCategories: Boolean,
        language: String?,
        onDone: () -> Unit
    ) = selectionDelegate.batchUpdateCategoriesAndLanguage(categoryIds, replaceCategories, language, onDone)

    fun batchDeleteSelectedSongs(
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit
    ) = selectionDelegate.batchDeleteSelectedSongs(removeFromRemote, onDone)

    fun createCategory(name: String, onCreated: (Long) -> Unit) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        songActionDelegate.createCategory(currentId, name, onCreated)
    }

    fun selectAllPartsForBvid(bvid: String, displayedSongs: List<SongItem>): Int =
        selectionDelegate.selectAllPartsForBvid(bvid, displayedSongs)

    fun selectAllPartsForSelected(displayedSongs: List<SongItem>): Int =
        selectionDelegate.selectAllPartsForSelected(displayedSongs)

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
                folderRepository.partitionRemovableBvids(folderId, targetSongs)
            } else {
                emptyList<String>() to 0
            }

            songRepository.resolveDuplicateGroup(keepIds, discardIds)

            val remoteResult = if (shouldCheckRemote) {
                folderRepository.removeVideosFromRemoteFavorite(folderId, safeBvids, skippedMultiPart)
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
            songRepository.ignoreAllDuplicates(currentId)
            onDone()
        }
    }

    fun keepPendingRemovalVideo(bvid: String, onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            songRepository.keepPendingRemovalVideo(currentId, bvid)
            onDone()
        }
    }

    fun keepAllPendingRemovalVideos(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            songRepository.keepAllPendingRemovalVideos(currentId)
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
            songRepository.removePendingRemovalVideo(currentId, bvid)
            val remoteResult = if (shouldRemoveRemote) {
                folderRepository.removeVideosFromRemoteFavorite(currentId, listOf(bvid))
            } else null
            onDone("已移除并屏蔽该视频${formatRemoteDealSuffix(remoteResult)}")
        }
    }

    private fun formatRemoteDealSuffix(result: RemoteFavDealResult?): String =
        SongActionDelegate.formatRemoteDealSuffix(result)

    fun confirmKeepAllPendingItems(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            songRepository.keepAllPendingRemovalVideos(currentId)
            songRepository.ignoreAllDuplicates(currentId)
            onDone()
        }
    }

    fun restoreTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            songRepository.restoreTrashSong(songId)
            onDone()
        }
    }

    fun restoreAllTrashSongs(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            songRepository.restoreAllTrashSongs(currentId)
            onDone()
        }
    }

    fun allowResyncTrashSong(songId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            songRepository.allowResyncTrashSong(songId)
            onDone()
        }
    }

    fun allowResyncAllTrashSongs(onDone: () -> Unit = {}) {
        val currentId = activeFolderId.value.takeIf { it > 0L } ?: return
        viewModelScope.launch {
            songRepository.allowResyncAllTrashSongs(currentId)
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
        private fun normalizeForSearch(raw: String): String {
            if (raw.isEmpty()) return ""
            val nfkc = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
            return buildString(nfkc.length) {
                for (ch in nfkc) {
                    val lowered = ch.lowercaseChar()
                    // 将片假名归一化为平假名，实现平/片假名互通搜索
                    if (lowered in '\u30A1'..'\u30F6') {
                        append((lowered.code - 0x60).toChar())
                    } else {
                        append(lowered)
                    }
                }
            }
        }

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

            val tokens = if (hasQuery) {
                normalizeForSearch(q)
                    .split(Regex("""\s+"""))
                    .filter { it.isNotEmpty() }
            } else {
                emptyList()
            }

            return allSongs.filter { song ->
                val matchesQuick = when (filter) {
                    QuickFilter.ALL -> true
                    QuickFilter.STARRED -> song.isStarred
                    QuickFilter.VOCAL_SPLIT -> song.hasVocalVariants
                }
                if (!matchesQuick) return@filter false
                if (langLabel != null && song.language != langLabel) return@filter false
                if (tokens.isEmpty()) return@filter true

                val searchable = normalizeForSearch(
                    buildString {
                        append(song.cleanSongName)
                        song.cleanArtist?.let { append(' ').append(it) }
                        append(' ').append(song.partTitle)
                        append(' ').append(song.videoTitle)
                        append(' ').append(song.upperName)
                        append(' ').append(song.bvid)
                        song.minCategoryName?.let { append(' ').append(it) }
                        song.language?.let { append(' ').append(it) }
                    }
                )
                tokens.all { token -> searchable.contains(token) }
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
