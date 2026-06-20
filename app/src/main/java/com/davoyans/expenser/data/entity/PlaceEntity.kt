package com.davoyans.expenser.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "places",
    indices = [Index("normalizedKey"), Index("mergedIntoPlaceId")]
)
data class PlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val isActive: Boolean,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int? = 150,
    val aliases: String? = null,
    val autoDetectEnabled: Boolean = true,
    val createdAt: Instant,
    val updatedAt: Instant,
    @ColumnInfo(name = "normalizedKey")
    val normalizedKey: String,
    val mergedIntoPlaceId: String? = null
)
