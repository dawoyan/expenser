package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "place_merge_history")
data class PlaceMergeHistoryEntity(
    @PrimaryKey val id: String,
    val fromPlaceId: String,
    val toPlaceId: String,
    val fromName: String,
    val toName: String,
    val reason: String,           // USER_MERGE | SMART_CLEANUP | IMPORT_MATCH
    val affectedExpenseCount: Int,
    val affectedAliasCount: Int,
    val createdAt: Long
)
