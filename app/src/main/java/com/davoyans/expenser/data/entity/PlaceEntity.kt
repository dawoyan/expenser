package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "places")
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
    val updatedAt: Instant
)
