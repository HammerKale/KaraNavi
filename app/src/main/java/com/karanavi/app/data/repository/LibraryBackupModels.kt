package com.karanavi.app.data.repository

import kotlinx.serialization.Serializable

/**
 * 本地曲库完整备份数据结构（v2）：
 * 以自然主键 (mediaId, bvid, pageNum) 关联曲目、分类路径、自建歌单与播放历史，
 * 支持单文件全量备份与按收藏夹分文件导出，并可跨设备无损合并恢复。
 */
@Serializable
data class KaraNaviBackupBundle(
    val backupVersion: Int = 2,
    val exportedAtIso: String = "",
    val folders: List<BackupFolderRecord> = emptyList(),
    val playlists: List<BackupPlaylistRecord> = emptyList(),
    val playHistory: List<BackupHistoryRecord> = emptyList()
)

@Serializable
data class BackupFolderRecord(
    val mediaId: Long,
    val title: String,
    val creatorName: String = "",
    val creatorMid: Long = 0L,
    val remoteMediaCount: Int = 0,
    val lastSyncTime: Long = 0L,
    val videos: List<BackupVideoRecord> = emptyList(),
    val songs: List<BackupSongRecord> = emptyList(),
    val tags: List<BackupTagRecord> = emptyList()
)

@Serializable
data class BackupVideoRecord(
    val bvid: String,
    val aid: Long,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val upperName: String = "",
    val upperMid: Long = 0L,
    val totalDuration: Int = 0,
    val pageCount: Int = 1,
    val tid: Int = 0,
    val tname: String = "",
    val favTime: Long = 0L,
    val isInvalid: Boolean = false,
    val lastSyncTime: Long = 0L,
    val pendingRemovalReview: Boolean = false
)

@Serializable
data class BackupSongRecord(
    val bvid: String,
    val pageNum: Int,
    val cid: Long = 0L,
    val partTitle: String = "",
    val duration: Int = 0,
    val cleanSongName: String,
    val cleanArtist: String? = null,
    val language: String? = null,
    val isManuallyEdited: Boolean = false,
    val duplicateGroupId: Int? = null,
    val isStarred: Boolean = false,
    val hasVocalVariants: Boolean = false,
    val offVocalPageNum: Int? = null,
    val onVocalPageNum: Int? = null,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val categoryPaths: List<List<String>> = emptyList()
)

@Serializable
data class BackupTagRecord(
    val bvid: String,
    val tagName: String
)

@Serializable
data class BackupPlaylistRecord(
    val name: String,
    val description: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val items: List<BackupPlaylistSongRef> = emptyList()
)

@Serializable
data class BackupPlaylistSongRef(
    val mediaId: Long,
    val bvid: String,
    val pageNum: Int,
    val sortOrder: Int = 0,
    val addedAt: Long = 0L
)

@Serializable
data class BackupHistoryRecord(
    val mediaId: Long,
    val bvid: String,
    val pageNum: Int,
    val playedAt: Long = 0L
)

data class BackupRestoreSummary(
    val folderCount: Int,
    val videoCount: Int,
    val songCount: Int,
    val playlistCount: Int,
    val historyCount: Int,
    val firstMediaId: Long? = null
)

data class NamedBackupFile(
    val fileName: String,
    val jsonContent: String,
    val folderCount: Int,
    val songCount: Int
)
