package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "app_logs")
data class AppLogEntity(
    @PrimaryKey val id: String,
    val level: String,   // DEBUG, INFO, WARN, ERROR
    val tag: String,
    val message: String,
    val safeDetailsJson: String?,
    val createdAt: Instant
)
