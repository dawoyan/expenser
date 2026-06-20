package com.davoyans.expenser.data.entity

import com.davoyans.expenser.util.PlaceNameNormalizer
import java.time.Instant
import java.util.Locale
import java.util.UUID

object PlaceFactory {
    private val whitespaceRegex = Regex("\\s+")

    fun cleanName(name: String): String {
        val cleanName = name.trim()
        require(cleanName.isNotBlank()) { "Place name is required" }
        return cleanName
    }

    fun normalizedKey(name: String, fallbackSeed: String = name): String {
        val cleanName = name.trim()
        val normalizedKey = PlaceNameNormalizer.normalize(cleanName).normalizedKey
            .ifBlank { cleanName.uppercase(Locale.ROOT).filter(Char::isLetterOrDigit) }
            .ifBlank { fallbackSeed.uppercase(Locale.ROOT).filter(Char::isLetterOrDigit) }
            .ifBlank { fallbackSeed.uppercase(Locale.ROOT).replace(whitespaceRegex, "") }
        require(normalizedKey.isNotBlank()) { "Place normalizedKey is required" }
        return normalizedKey
    }

    fun create(
        id: String = UUID.randomUUID().toString(),
        name: String,
        sortOrder: Int = 99,
        isActive: Boolean = true,
        latitude: Double? = null,
        longitude: Double? = null,
        radiusMeters: Int? = 150,
        aliases: String? = null,
        autoDetectEnabled: Boolean = true,
        createdAt: Instant = Instant.now(),
        updatedAt: Instant = createdAt,
        mergedIntoPlaceId: String? = null
    ): PlaceEntity {
        val cleanName = cleanName(name)
        return PlaceEntity(
            id = id,
            name = cleanName,
            sortOrder = sortOrder,
            isActive = isActive,
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters,
            aliases = aliases,
            autoDetectEnabled = autoDetectEnabled,
            createdAt = createdAt,
            updatedAt = updatedAt,
            normalizedKey = normalizedKey(cleanName, cleanName),
            mergedIntoPlaceId = mergedIntoPlaceId
        )
    }

    fun rename(existing: PlaceEntity, name: String, updatedAt: Instant = Instant.now()): PlaceEntity {
        val cleanName = cleanName(name)
        return existing.copy(
            name = cleanName,
            normalizedKey = normalizedKey(cleanName, cleanName),
            updatedAt = updatedAt
        )
    }

    fun repair(existing: PlaceEntity, updatedAt: Instant = Instant.now()): PlaceEntity {
        val trimmedName = existing.name.trim()
        val safeName = trimmedName.ifBlank { existing.name }
        return existing.copy(
            name = safeName,
            normalizedKey = normalizedKey(safeName, existing.id),
            updatedAt = updatedAt
        )
    }
}
