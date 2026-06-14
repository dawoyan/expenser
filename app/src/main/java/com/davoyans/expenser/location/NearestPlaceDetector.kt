package com.davoyans.expenser.location

import com.davoyans.expenser.data.entity.CategoryPlaceCrossRefEntity
import com.davoyans.expenser.data.entity.PlaceEntity
import kotlin.math.*

data class NearestPlaceResult(
    val placeId: String,
    val categoryId: String?,
    val distanceMeters: Double,
    val confidence: Confidence,
    val source: Source
) {
    enum class Confidence { HIGH, MEDIUM, LOW }
    enum class Source { SAVED_COORDINATES, MANUAL_LAST_USED }
}

interface NearestPlaceDetector {
    suspend fun detectNearestPlace(latitude: Double, longitude: Double): NearestPlaceResult?
    suspend fun detectNearbyPlaces(latitude: Double, longitude: Double): List<NearestPlaceResult>
}

class SavedCoordinatesNearestPlaceDetector(
    private val getPlaces: suspend () -> List<PlaceEntity>,
    private val getCrossRefs: suspend () -> List<CategoryPlaceCrossRefEntity> = { emptyList() }
) : NearestPlaceDetector {

    override suspend fun detectNearestPlace(latitude: Double, longitude: Double): NearestPlaceResult? =
        detectNearbyPlaces(latitude, longitude).firstOrNull()

    override suspend fun detectNearbyPlaces(latitude: Double, longitude: Double): List<NearestPlaceResult> {
        val places = getPlaces()
        val crossRefsByPlace = getCrossRefs().groupBy { it.placeId }
        return places
            .filter { it.isActive && it.autoDetectEnabled && it.latitude != null && it.longitude != null }
            .mapNotNull { place ->
                val dist = haversineMeters(latitude, longitude, place.latitude!!, place.longitude!!)
                val radius = (place.radiusMeters ?: 150).toDouble()
                if (dist <= radius) {
                    val firstCategoryId = crossRefsByPlace[place.id]?.firstOrNull()?.categoryId
                    val confidence = when {
                        dist <= radius * 0.3 -> NearestPlaceResult.Confidence.HIGH
                        dist <= radius * 0.7 -> NearestPlaceResult.Confidence.MEDIUM
                        else -> NearestPlaceResult.Confidence.LOW
                    }
                    NearestPlaceResult(
                        placeId = place.id,
                        categoryId = firstCategoryId,
                        distanceMeters = dist,
                        confidence = confidence,
                        source = NearestPlaceResult.Source.SAVED_COORDINATES
                    )
                } else null
            }
            .sortedBy { it.distanceMeters }
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val phi1 = Math.toRadians(lat1); val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val a = sin(dPhi / 2).pow(2) + cos(phi1) * cos(phi2) * sin(dLambda / 2).pow(2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}
