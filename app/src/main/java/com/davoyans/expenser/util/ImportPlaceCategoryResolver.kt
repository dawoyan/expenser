package com.davoyans.expenser.util

import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.data.repository.PlaceUsageRepository
import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.domain.model.PlaceAlias

/**
 * Shared merchant->place and place->category resolution used by every import path
 * (bank CSV import, photo import) so a place learned/categorized in one shows up in the other.
 */
object ImportPlaceCategoryResolver {

    suspend fun resolveOrCreatePlaceId(
        merchantRaw: String,
        suggestedPlaceId: String?,
        allActivePlaces: List<Place>,
        allAliases: List<PlaceAlias>,
        unknownCatId: String,
        placeRepo: PlaceRepository
    ): String {
        suggestedPlaceId?.let { return it }
        val matchResult = PlaceMatcher.findBestMatch(merchantRaw, allActivePlaces, allAliases)
        return when {
            matchResult != null && matchResult.action == PlaceMatcher.MatchAction.AUTO_USE -> {
                placeRepo.learnAlias(matchResult.candidatePlaceId, merchantRaw, "IMPORT")
                matchResult.candidatePlaceId
            }
            else -> {
                val norm = PlaceNameNormalizer.normalize(merchantRaw)
                val displayName = norm.displayCandidate.ifBlank { merchantRaw }
                val newPlace = placeRepo.add(name = displayName, categoryId = unknownCatId)
                placeRepo.learnAlias(newPlace.id, merchantRaw, "IMPORT")
                newPlace.id
            }
        }
    }

    /** Most-used category/subcategory previously chosen for this place, falling back to Unknown. */
    suspend fun resolveCategoryForPlace(
        placeId: String?,
        unknownCatId: String,
        placeUsageRepo: PlaceUsageRepository?
    ): Pair<String, String?> {
        if (placeId == null || placeUsageRepo == null) return unknownCatId to null
        return placeUsageRepo.getBest(placeId) ?: (unknownCatId to null)
    }
}
