package com.karanavi.app.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tags",
    foreignKeys = [
        ForeignKey(
            entity = VideoEntity::class,
            parentColumns = ["mediaId", "bvid"],
            childColumns = ["mediaId", "bvid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId", "bvid"]),
        Index("tagName")
    ]
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long = 0L,
    val bvid: String,
    val tagId: Long,
    val tagName: String
)
