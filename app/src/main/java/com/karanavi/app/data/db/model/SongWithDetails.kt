package com.karanavi.app.data.db.model

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.entity.SongEntity

data class SongItem(
    val id: Long,
    val mediaId: Long = 0L,
    val bvid: String,
    val pageNum: Int,
    val cid: Long,
    val partTitle: String,
    val duration: Int,
    val cleanSongName: String,
    val cleanArtist: String?,
    val language: String?,
    val isManuallyEdited: Boolean,
    val duplicateGroupId: Int?,
    val isStarred: Boolean,
    val hasVocalVariants: Boolean,
    val offVocalPageNum: Int?,
    val onVocalPageNum: Int?,
    // 来自 Video 表
    val videoTitle: String,
    val videoCoverUrl: String,
    val upperName: String,
    val pageCount: Int,
    val favTime: Long,
    val videoLastSyncTime: Long = 0L,
    // 最小分类名
    val minCategoryName: String? = null
)

data class SongWithCategories(
    @Embedded val song: SongEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = SongCategoryJoin::class,
            parentColumn = "songId",
            entityColumn = "categoryId"
        )
    )
    val categories: List<CategoryEntity>
)
