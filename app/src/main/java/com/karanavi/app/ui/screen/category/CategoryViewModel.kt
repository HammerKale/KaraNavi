package com.karanavi.app.ui.screen.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.db.dao.PlaylistWithCount
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.AllFoldersAggregator
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.CategoryRepository
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.MergedFolderCategoryData
import com.karanavi.app.data.repository.PlayHistoryRepository
import com.karanavi.app.data.repository.PlaylistRepository
import com.karanavi.app.data.repository.SongRepository
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.ui.common.AccountFoldersUiState
import com.karanavi.app.ui.common.CategorizedOverview
import com.karanavi.app.ui.common.CategoryDisplayEntry
import com.karanavi.app.ui.common.FolderActionDelegate
import com.karanavi.app.ui.common.FolderPreviewUiState
import com.karanavi.app.ui.common.SongActionDelegate
import com.karanavi.app.ui.common.SyncScheduler
import com.karanavi.app.ui.common.buildCategoryOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class AllFoldersCategoryBundle(
    val dedupedSongs: List<SongItem>,
    val allJoins: List<SongCategoryJoin>,
    val merged: MergedFolderCategoryData
)

@OptIn(ExperimentalCoroutinesApi::class)
class CategoryViewModel(
    private val folderRepository: FolderRepository,
    private val songRepository: SongRepository,
    private val categoryRepository: CategoryRepository,
    private val playlistRepository: PlaylistRepository,
    private val playHistoryRepository: PlayHistoryRepository,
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
    val folders: StateFlow<List<FolderWithStats>> = folderDelegate.folders
    val activeFolderId: StateFlow<Long> = folderDelegate.activeFolderId
    val isAllFoldersMode: StateFlow<Boolean> = folderDelegate.isAllFoldersMode
    val folderPreviewState: StateFlow<FolderPreviewUiState> = folderDelegate.previewState
    val accountFoldersState: StateFlow<AccountFoldersUiState> = folderDelegate.accountFoldersState
    val isBiliLoggedIn: StateFlow<Boolean> = folderDelegate.isBiliLoggedIn
    val aiConfig: StateFlow<AiConfig> = preferencesStore.aiConfig

    private val _selectedCategory = MutableStateFlow<CategoryWithCount?>(null)
    val selectedCategory = _selectedCategory.asStateFlow()

    private val _selectedArtistKey = MutableStateFlow<String?>(null)
    val selectedArtistKey = _selectedArtistKey.asStateFlow()

    private val _selectedArtistTitle = MutableStateFlow("")
    val selectedArtistTitle = _selectedArtistTitle.asStateFlow()

    private val _viewingUncategorized = MutableStateFlow(false)
    val viewingUncategorized = _viewingUncategorized.asStateFlow()

    private val _expandedCategoryIds = MutableStateFlow<Set<Long>>(emptySet())
    val expandedCategoryIds = _expandedCategoryIds.asStateFlow()

    private val allFoldersBundleFlow: SharedFlow<AllFoldersCategoryBundle> = combine(
        songRepository.getAllDedupedSongs(),
        categoryRepository.getAllCategoriesFlow(),
        categoryRepository.getAllSongCategoryJoinsFlow()
    ) { dedupedSongs, allCategories, allJoins ->
        AllFoldersCategoryBundle(
            dedupedSongs = dedupedSongs,
            allJoins = allJoins,
            merged = AllFoldersAggregator.buildMergedCategoryData(dedupedSongs, allCategories, allJoins)
        )
    }
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val categoriesWithCount: StateFlow<List<CategoryWithCount>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { folderId ->
                if (folderId == AppPreferencesStore.ALL_FOLDERS_ID) {
                    allFoldersBundleFlow.map { it.merged.categoriesWithCount }
                } else {
                    categoryRepository.getCategoriesWithCountForFolder(folderId)
                }
            }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uncategorizedSongs: StateFlow<List<SongItem>> =
        folderDelegate.effectiveFolderIdFlow
            .flatMapLatest { folderId ->
                if (folderId == AppPreferencesStore.ALL_FOLDERS_ID) {
                    allFoldersBundleFlow.map { it.merged.uncategorizedSongs }
                } else {
                    songRepository.getUncategorizedSongsForFolder(folderId)
                }
            }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categoryOverview: StateFlow<CategorizedOverview> = combine(
        categoriesWithCount,
        uncategorizedSongs
    ) { allCategories, uncategorized ->
        buildCategoryOverview(allCategories, uncategorized)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            CategorizedOverview(emptyList(), emptyMap(), emptyList())
        )

    val allPlaylists: StateFlow<List<PlaylistWithCount>> =
        playlistRepository.getAllPlaylistsWithCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedCategorySongs: StateFlow<List<SongItem>> = combine(
        folderDelegate.effectiveFolderIdFlow,
        _selectedCategory,
        categoriesWithCount
    ) { folderId, category, allCategories ->
        val descendantIds = if (category == null) emptyList() else collectDescendantIds(category.id, allCategories)
        folderId to descendantIds
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .flatMapLatest { (folderId, descendantIds) ->
            if (descendantIds.isEmpty()) {
                flowOf(emptyList())
            } else if (folderId == AppPreferencesStore.ALL_FOLDERS_ID) {
                allFoldersBundleFlow.map { bundle ->
                    AllFoldersAggregator.filterSongsForCanonicalCategoryIds(
                        canonicalCategoryIds = descendantIds,
                        dedupedSongs = bundle.dedupedSongs,
                        merged = bundle.merged
                    )
                }.flowOn(Dispatchers.Default)
            } else {
                songRepository.getSongsByCategoryIds(descendantIds)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var lastObservedFolderId: Long? = null
    private val reconciledFolderIds = mutableSetOf<Long>()

    /**
     * 延迟至分类页真正可见时再响应收藏夹切换并执行高达子系列收敛，避免应用冷启动在首页阶段预热分类查询与正则词典。
     */
    fun onCategoryScreenFolderVisible(folderId: Long) {
        if (lastObservedFolderId != null && lastObservedFolderId != folderId) {
            navigateBackFromDetail()
            _expandedCategoryIds.value = emptySet()
        }
        lastObservedFolderId = folderId

        if (folderId > 0L) {
            if (reconciledFolderIds.add(folderId)) {
                viewModelScope.launch {
                    categoryRepository.reconcileGundamHierarchy(folderId)
                }
            }
        } else if (folderId == AppPreferencesStore.ALL_FOLDERS_ID) {
            if (reconciledFolderIds.add(folderId)) {
                viewModelScope.launch {
                    folderRepository.getAllFoldersOnce().forEach { folder ->
                        if (reconciledFolderIds.add(folder.mediaId)) {
                            categoryRepository.reconcileGundamHierarchy(folder.mediaId)
                        }
                    }
                }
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

    fun openCategory(category: CategoryWithCount) {
        _viewingUncategorized.value = false
        _selectedArtistKey.value = null
        _selectedArtistTitle.value = ""
        _selectedCategory.value = category
    }

    fun openArtistCategory(artist: CategoryDisplayEntry.ArtistCategory) {
        _selectedCategory.value = null
        _viewingUncategorized.value = false
        _selectedArtistKey.value = artist.artistKey
        _selectedArtistTitle.value = artist.artistName
    }

    fun openUncategorized() {
        _selectedCategory.value = null
        _selectedArtistKey.value = null
        _selectedArtistTitle.value = ""
        _viewingUncategorized.value = true
    }

    fun navigateBackFromDetail() {
        _selectedCategory.value = null
        _selectedArtistKey.value = null
        _selectedArtistTitle.value = ""
        _viewingUncategorized.value = false
    }

    fun toggleCategoryExpanded(categoryId: Long) {
        val current = _expandedCategoryIds.value
        _expandedCategoryIds.value = if (current.contains(categoryId)) {
            current - categoryId
        } else {
            current + categoryId
        }
    }

    fun expandCategory(categoryId: Long) {
        _expandedCategoryIds.value = _expandedCategoryIds.value + categoryId
    }

    fun mergeCategories(
        sourceIds: List<Long>,
        targetId: Long,
        targetName: String,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            categoryRepository.mergeCategories(sourceIds, targetId, targetName)
            onDone()
        }
    }

    fun renameIpCategory(
        categoryId: Long,
        newName: String,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            categoryRepository.renameIpCategory(categoryId, newName)
            val selected = _selectedCategory.value
            if (selected != null && selected.id == categoryId) {
                _selectedCategory.value = selected.copy(name = newName.trim())
            }
            onDone()
        }
    }

    fun renameArtistCategory(
        songIds: List<Long>,
        newArtistName: String,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            songRepository.renameArtistCategory(songIds, newArtistName)
            onDone()
        }
    }

    fun toggleStarred(song: SongItem) = songActionDelegate.toggleStarred(song)

    fun canModifyRemoteFolderForSong(song: SongItem): Boolean {
        val folder = folders.value.firstOrNull { it.mediaId == song.mediaId } ?: return false
        return authRepository.canModifyRemoteFolder(folder.creatorMid)
    }

    suspend fun hasOtherActivePartsInSameVideo(song: SongItem): Boolean =
        songActionDelegate.hasOtherActivePartsInSameVideo(song)

    fun deleteSong(
        song: SongItem,
        removeFromRemote: Boolean = false,
        onDone: (String) -> Unit = {}
    ) = songActionDelegate.deleteSongWithRemoteOption(
        song = song,
        removeFromRemote = removeFromRemote,
        canModifyRemote = canModifyRemoteFolderForSong(song),
        onDone = onDone
    )

    fun createCategory(mediaId: Long, name: String, onCreated: (Long) -> Unit) {
        val targetId = mediaId.takeIf { it > 0L } ?: activeFolderId.value.takeIf { it > 0L } ?: return
        songActionDelegate.createCategory(targetId, name, onCreated)
    }

    fun recordPlay(songId: Long) = songActionDelegate.recordPlay(songId)

    suspend fun getCategoryIdsForSong(songId: Long): List<Long> =
        songActionDelegate.getCategoryIdsForSong(songId)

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

    fun addSongToPlaylist(playlistId: Long, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.addSongToPlaylist(playlistId, songId, onDone)

    fun createPlaylistAndAddSong(name: String, songId: Long, onDone: () -> Unit = {}) =
        songActionDelegate.createPlaylistAndAddSong(name, songId, onDone)

    companion object {
        fun collectDescendantIds(
            rootId: Long,
            allCategories: List<CategoryWithCount>
        ): List<Long> {
            val childrenByParent = allCategories.groupBy { it.parentId }
            val visited = LinkedHashSet<Long>().apply { add(rootId) }
            val queue = ArrayDeque<Long>().apply { add(rootId) }
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                for (child in childrenByParent[current].orEmpty()) {
                    if (visited.add(child.id)) {
                        queue.add(child.id)
                    }
                }
            }
            return visited.toList()
        }
    }
}
