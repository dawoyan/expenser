package com.davoyans.expenser.data.entity

import androidx.room.Entity

@Entity(tableName = "category_place_cross_ref", primaryKeys = ["categoryId", "placeId"])
data class CategoryPlaceCrossRefEntity(
    val categoryId: String,
    val placeId: String,
    val createdAt: Long = System.currentTimeMillis()
)
