package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "subcategories",
    indices = [Index("categoryId"), Index("placeId")]
)
data class SubcategoryEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val placeId: String?,
    val name: String,
    val sortOrder: Int,
    val isActive: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
    val icon: String? = null,
    val nameRu: String? = null,
    val nameEn: String? = null
)
