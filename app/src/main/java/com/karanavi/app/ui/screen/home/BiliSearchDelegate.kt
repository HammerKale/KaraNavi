package com.karanavi.app.ui.screen.home

import androidx.compose.runtime.Immutable
import com.karanavi.app.domain.model.BiliSearchVideoItem
import com.karanavi.app.data.db.dao.FolderWithStats
import com.karanavi.app.data.repository.BiliDiscoveryRepository
import com.karanavi.app.data.repository.BiliVideoPreviewData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

/**
 * 封装点歌页 B 站在线搜歌、详情预览与一键收藏入库的状态机，减轻 HomeViewModel 职责。
 */
class BiliSearchDelegate(
    private val discoveryRepository: BiliDiscoveryRepository,
    private val foldersProvider: () -> List<FolderWithStats>,
    private val scope: CoroutineScope
) {
    private val _searchState = MutableStateFlow(BiliSearchUiState())
    val searchState: StateFlow<BiliSearchUiState> = _searchState.asStateFlow()
    private var searchJob: Job? = null

    private val _previewState = MutableStateFlow(BiliPreviewUiState())
    val previewState: StateFlow<BiliPreviewUiState> = _previewState.asStateFlow()
    private var previewJob: Job? = null

    fun onQueryChanged(newQuery: String) {
        val trimmed = newQuery.trim()
        val current = _searchState.value
        if (trimmed.isEmpty() || (current.activeQuery.isNotEmpty() && current.activeQuery != trimmed)) {
            clearSearch()
        }
    }

    fun triggerSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            _searchState.value = BiliSearchUiState(
                activeQuery = query,
                isSearching = true,
                hasSearched = true
            )
            discoveryRepository.searchBiliKaraokeVideos(query).fold(
                onSuccess = { items ->
                    _searchState.value = BiliSearchUiState(
                        activeQuery = query,
                        isSearching = false,
                        hasSearched = true,
                        results = items
                    )
                },
                onFailure = { err ->
                    _searchState.value = BiliSearchUiState(
                        activeQuery = query,
                        isSearching = false,
                        hasSearched = true,
                        error = com.karanavi.app.domain.model.UserErrorFormatter.formatThrowable(
                            err,
                            "搜索失败，请稍后重试"
                        )
                    )
                }
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        if (_searchState.value != BiliSearchUiState()) {
            _searchState.value = BiliSearchUiState()
        }
    }

    fun openPreview(item: BiliSearchVideoItem) {
        previewJob?.cancel()
        _previewState.value = BiliPreviewUiState(
            item = item,
            isLoading = true
        )
        previewJob = scope.launch {
            discoveryRepository.fetchVideoPreviewDetail(item).fold(
                onSuccess = { detail ->
                    _previewState.update { current ->
                        if (current.item?.bvid != item.bvid) current
                        else current.copy(isLoading = false, detail = detail, error = null)
                    }
                },
                onFailure = { err ->
                    _previewState.update { current ->
                        if (current.item?.bvid != item.bvid) current
                        else current.copy(
                            isLoading = false,
                            error = com.karanavi.app.domain.model.UserErrorFormatter.formatThrowable(
                                err,
                                "加载视频详情失败"
                            )
                        )
                    }
                }
            )
        }
    }

    fun dismissPreview() {
        previewJob?.cancel()
        previewJob = null
        _previewState.value = BiliPreviewUiState()
    }

    fun collectPreviewToFolder(mediaId: Long, onDone: (Boolean, String) -> Unit) {
        val current = _previewState.value
        val detail = current.detail ?: return
        if (current.isCollecting) return
        val folderName = foldersProvider().firstOrNull { it.mediaId == mediaId }?.title?.ifBlank { "ml$mediaId" }
            ?: "ml$mediaId"
        scope.launch {
            _previewState.update { it.copy(isCollecting = true) }
            discoveryRepository.collectAndImportVideoToFolder(mediaId, detail).fold(
                onSuccess = { songCount ->
                    _previewState.update {
                        it.copy(
                            isCollecting = false,
                            collectedFolderIds = it.collectedFolderIds + mediaId
                        )
                    }
                    onDone(true, "已收藏至「$folderName」并加入本地曲库（$songCount 首）")
                },
                onFailure = { err ->
                    _previewState.update { it.copy(isCollecting = false) }
                    onDone(
                        false,
                        "收藏失败：${com.karanavi.app.domain.model.UserErrorFormatter.formatThrowable(err, "请稍后重试")}"
                    )
                }
            )
        }
    }
}
