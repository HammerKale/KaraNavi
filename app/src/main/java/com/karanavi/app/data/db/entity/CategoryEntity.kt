package com.karanavi.app.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["mediaId", "parentId", "name"]),
        Index("parentId"),
        Index("type")
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long = 0L,
    val name: String,
    val type: String, // "language", "artist", "ip", "custom"
    val parentId: Long? = null,
    val iconEmoji: String? = null,
    val sortOrder: Int = 0
)
