package com.karanavi.app.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_folders")
data class FavoriteFolderEntity(
    @PrimaryKey val mediaId: Long,
    val title: String,
    val creatorName: String = "",
    val creatorMid: Long = 0L,
    val remoteMediaCount: Int = 0,
    val lastSyncTime: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
