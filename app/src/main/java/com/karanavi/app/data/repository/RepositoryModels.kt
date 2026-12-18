package com.karanavi.app.data.repository

import com.karanavi.app.domain.classifier.ParsedSongResult
import com.karanavi.app.domain.model.BiliSearchVideoItem
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.domain.sync.RemoteUpperInfo

data class AiConfig(
    val apiKey: String = "",
    val baseUrl: String = AppPreferencesStore.DEFAULT_AI_BASE_URL,
    val model: String = AppPreferencesStore.DEFAULT_AI_MODEL
)

data class SyncState(
    val isSyncing: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val message: String = "",
    val error: String? = null
)

data class LocalRecleanResult(
    val folderCount: Int,
    val totalSongs: Int,
    val updatedCount: Int,
    val skippedManualCount: Int,
    val catalogDirectHitCount: Int,
    val aiCalledCount: Int,
    val aiSuccessCount: Int,
    val lastAiError: String? = null
)

data class AccountFavFolder(
    val id: Long,
    val title: String,
    val mediaCount: Int,
    val isPrivate: Boolean,
    val creatorName: String,
    val creatorMid: Long,
    val coverUrl: String = "",
    val isCollected: Boolean = false
) {
    fun toRemoteFolderInfo(): RemoteFolderInfo = RemoteFolderInfo(
        id = id,
        title = title,
        mediaCount = mediaCount,
        upper = RemoteUpperInfo(
            mid = creatorMid,
            name = creatorName
        ),
        cover = coverUrl
    )
}

data class AccountFavFoldersResult(
    val created: List<AccountFavFolder>,
    val collected: List<AccountFavFolder>
)

data class ImportResult(
    val totalVideos: Int,
    val totalSongs: Int,
    val insertedCount: Int,
    val updatedCount: Int,
    val skippedManualCount: Int
)

data class PromptBatch(
    val batchIndex: Int,
    val totalBatches: Int,
    val itemCount: Int,
    val promptText: String
)

data class ManualLlmPromptSummary(
    val totalSongs: Int,
    val skippedCount: Int,
    val candidateCount: Int,
    val batches: List<PromptBatch>,
    val fullExportText: String
)

data class ManualAiImportResult(
    val totalParsedCount: Int,
    val appliedCount: Int,
    val skippedManualCount: Int,
    val unmatchedCount: Int
)

data class RemoteFavDealResult(
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val skippedMultiPartCount: Int = 0,
    val authExpired: Boolean = false,
    val errorMessage: String? = null
)

data class BiliVideoPreviewData(
    val item: BiliSearchVideoItem,
    val aid: Long,
    val title: String,
    val upperName: String,
    val upperMid: Long,
    val coverUrl: String,
    val totalDuration: Int,
    val description: String,
    val pages: List<VideoPageInfo>,
    val tags: List<String>,
    val vocalSplit: ParsedSongResult?,
    val cleanSongName: String,
    val existingFolderIds: Set<Long>
)

data class BackupImportSummary(
    val totalFolders: Int = 0,
    val totalSongs: Int = 0,
    val totalPlaylists: Int = 0,
    val totalHistory: Int = 0,
    val appliedAiCount: Int = 0,
    val unrecognizedFiles: Int = 0,
    val firstMediaId: Long? = null
)
