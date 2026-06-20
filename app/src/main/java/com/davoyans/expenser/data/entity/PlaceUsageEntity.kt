package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "place_usage",
    indices = [
        Index("placeId"),
        Index("categoryId"),
        Index("subcategoryId")
    ]
)
data class PlaceUsageEntity(
    @PrimaryKey val id: String,
    val placeId: String,
    val categoryId: String,
    val subcategoryId: String?,
    val useCount: Int = 0,
    val lastUsedAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)
