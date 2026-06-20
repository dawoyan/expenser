package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "place_aliases",
    indices = [
        Index("placeId"),
        Index(value = ["normalizedAliasKey"], unique = true)
    ]
)
data class PlaceAliasEntity(
    @PrimaryKey val id: String,
    val placeId: String,
    val aliasText: String,
    val normalizedAliasKey: String,
    val source: String,           // MANUAL | IMPORT | MERGE | SYSTEM | USER_CORRECTION
    val useCount: Int = 0,
    val lastUsedAt: Long,
    val createdAt: Long,
    val updatedAt: Long
)
