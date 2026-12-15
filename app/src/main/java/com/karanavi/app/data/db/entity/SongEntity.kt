package com.karanavi.app.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "songs",
    foreignKeys = [
        ForeignKey(
            entity = VideoEntity::class,
            parentColumns = ["mediaId", "bvid"],
            childColumns = ["mediaId", "bvid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId", "bvid", "pageNum"]),
        Index(value = ["mediaId", "isDeleted"]),
        Index(value = ["mediaId", "isDeleted", "language"]),
        Index(value = ["mediaId", "isDeleted", "duplicateGroupId"]),
        Index("isStarred")
    ]
)
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long = 0L,
    val bvid: String,
    val pageNum: Int = 1,                 // 默认播放分P（通常为伴奏）
    val cid: Long = 0L,
    val partTitle: String,                // 原始分P标题或视频标题
    val duration: Int = 0,
    // --- 文本清洗结果 ---
    val cleanSongName: String,            // 纯粹干净的歌曲名字
    val cleanArtist: String? = null,      // 纯粹的歌手名字
    val language: String? = null,
    val isManuallyEdited: Boolean = false,
    val duplicateGroupId: Int? = null,
    val isStarred: Boolean = false,
    
    // --- on vocal / off vocal 区分处理 ---
    // 若视频分P仅为原唱/伴奏变体，则合并在此条目内，提供专属分P号
    val hasVocalVariants: Boolean = false, // 是否同时具备伴奏与原唱分P
    val offVocalPageNum: Int? = null,      // 伴奏/off vocal 所在分P
    val onVocalPageNum: Int? = null,       // 原唱/on vocal 所在分P

    // --- 回收站软删除与同步排除 ---
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,

    // --- 反范式缓存的最小 IP 分类名，避免列表查询逐行相关子查询 ---
    val minCategoryName: String? = null
)
