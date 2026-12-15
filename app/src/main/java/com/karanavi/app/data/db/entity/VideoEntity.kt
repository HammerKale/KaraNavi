package com.karanavi.app.data.db.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "videos",
    primaryKeys = ["mediaId", "bvid"],
    indices = [
        Index(value = ["mediaId", "isInvalid", "favTime"]),
        Index(value = ["mediaId", "pendingRemovalReview"])
    ]
)
data class VideoEntity(
    val bvid: String,
    val aid: Long,
    val title: String,
    val description: String,
    val coverUrl: String,
    val upperName: String,
    val upperMid: Long,
    val totalDuration: Int,
    val pageCount: Int,
    val tid: Int,
    val tname: String,
    val favTime: Long,
    val isInvalid: Boolean = false,
    val lastSyncTime: Long = 0,
    val mediaId: Long = 0L,
    val pendingRemovalReview: Boolean = false
)
