package com.davoyans.expenser.util

import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.domain.model.PlaceAlias

object PlaceMatcher {

    enum class MatchAction { AUTO_USE, ASK_USER, CREATE_NEW }

    data class PlaceMatchResult(
        val candidatePlaceId: String,
        val candidateName: String,
        val score: Float,
        val reason: String,
        val action: MatchAction
    )

    data class DuplicateGroup(
        val suggestedCanonical: Place,
        val members: List<Place>,   // includes suggestedCanonical
        val highConfidence: Boolean
    )

    /**
     * Find the best matching canonical place for a raw merchant/place text.
     * Returns null if no candidate found at all.
     */
    fun findBestMatch(
        rawText: String,
        activePlaces: List<Place>,
        aliases: List<PlaceAlias>
    ): PlaceMatchResult? {
        if (rawText.isBlank() || activePlaces.isEmpty()) return null
        val norm = PlaceNameNormalizer.normalize(rawText)
        val key = norm.normalizedKey
        if (key.isBlank()) return null

        // 1. Exact alias normalized key match
        val exactAlias = aliases.firstOrNull { it.normalizedAliasKey == key }
        if (exactAlias != null) {
            val place = activePlaces.firstOrNull { it.id == exactAlias.placeId }
            if (place != null) return PlaceMatchResult(place.id, place.name, 1.0f, "exact_alias", MatchAction.AUTO_USE)
        }

        // 2. Exact active place normalized key match
        val exactPlace = activePlaces.firstOrNull { it.normalizedKey == key }
        if (exactPlace != null) {
            return PlaceMatchResult(exactPlace.id, exactPlace.name, 1.0f, "exact_place", MatchAction.AUTO_USE)
        }

        // 3. Fuzzy matching against all canonical places + their aliases
        val aliasesByPlace = aliases.groupBy { it.placeId }
        val best = activePlaces.mapNotNull { p ->
            val placeAliasKeys = aliasesByPlace[p.id]?.map { it.normalizedAliasKey } ?: emptyList()
            val score = bestScoreAgainst(key, norm.tokens, p.normalizedKey, placeAliasKeys)
            if (score > 0.6f) Pair(p, score) else null
        }.maxByOrNull { it.second }

        if (best != null) {
            val (place, score) = best
            val action = when {
                score >= 0.95f -> MatchAction.AUTO_USE
                score >= 0.75f -> MatchAction.ASK_USER
                else -> MatchAction.CREATE_NEW
            }
            return PlaceMatchResult(place.id, place.name, score, "fuzzy", action)
        }
        return null
    }

    private fun bestScoreAgainst(
        queryKey: String,
        queryTokens: List<String>,
        placeKey: String,
        aliasKeys: List<String>
    ): Float {
        val candidates = aliasKeys + placeKey
        return candidates.maxOf { ck -> scoreKeys(queryKey, queryTokens, ck) }
    }

    private fun scoreKeys(queryKey: String, queryTokens: List<String>, candidateKey: String): Float {
        if (queryKey == candidateKey) return 1.0f
        if (queryKey.isBlank() || candidateKey.isBlank()) return 0f

        val longer = maxOf(queryKey.length, candidateKey.length).toFloat()
        val shorter = minOf(queryKey.length, candidateKey.length).toFloat()

        // Containment: one key contains the other
        if (queryKey.contains(candidateKey)) return (shorter / longer) * 0.97f
        if (candidateKey.contains(queryKey)) return (shorter / longer) * 0.97f

        // Levenshtein distance
        val lev = levenshtein(queryKey, candidateKey)
        val levScore = 1f - lev.toFloat() / longer

        return levScore.coerceAtLeast(0f)
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val m = a.length; val n = b.length
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                curr[j] = if (a[i - 1] == b[j - 1]) prev[j - 1]
                          else 1 + minOf(prev[j], curr[j - 1], prev[j - 1])
            }
            prev.indices.forEach { k -> prev[k] = curr[k] }
        }
        return prev[n]
    }

    /**
     * Group existing places into potential duplicate sets for the cleanup screen.
     */
    fun suggestDuplicateGroups(
        places: List<Place>,
        aliases: List<PlaceAlias>,
        expenseCountByPlace: Map<String, Int>
    ): List<DuplicateGroup> {
        val aliasesByPlace = aliases.groupBy { it.placeId }
        val assigned = mutableSetOf<String>()
        val groups = mutableListOf<DuplicateGroup>()

        for (place in places) {
            if (place.id in assigned) continue
            val groupMembers = mutableListOf(place)
            assigned.add(place.id)

            for (other in places) {
                if (other.id in assigned) continue
                val score = bestScoreAgainst(
                    place.normalizedKey,
                    emptyList(),
                    other.normalizedKey,
                    aliasesByPlace[other.id]?.map { it.normalizedAliasKey } ?: emptyList()
                )
                if (score >= 0.78f) {
                    groupMembers.add(other)
                    assigned.add(other.id)
                }
            }

            if (groupMembers.size > 1) {
                // Canonical = place with most expenses, or longest name as tiebreak
                val canonical = groupMembers.maxWithOrNull(
                    compareByDescending<Place> { expenseCountByPlace[it.id] ?: 0 }
                        .thenByDescending { it.name.length }
                ) ?: groupMembers.first()

                val minScore = groupMembers.filter { it.id != canonical.id }.minOf { other ->
                    bestScoreAgainst(
                        canonical.normalizedKey, emptyList(), other.normalizedKey,
                        aliasesByPlace[other.id]?.map { it.normalizedAliasKey } ?: emptyList()
                    )
                }
                groups.add(DuplicateGroup(canonical, groupMembers, highConfidence = minScore >= 0.90f))
            }
        }
        return groups
    }

    /**
     * Search canonical places + aliases by a text query.
     * Returns pairs of (Place, matchedAliasText?) — alias is non-null if match came from alias.
     */
    fun searchWithAliases(
        query: String,
        places: List<Place>,
        aliases: List<PlaceAlias>
    ): List<Pair<Place, String?>> {
        if (query.isBlank()) return places.map { it to null }
        val q = query.uppercase()
        val result = mutableListOf<Pair<Place, String?>>()
        val addedIds = mutableSetOf<String>()

        // Direct name match
        for (p in places) {
            if (p.name.uppercase().contains(q)) {
                result.add(p to null)
                addedIds.add(p.id)
            }
        }
        // Alias match
        val placeById = places.associateBy { it.id }
        for (a in aliases) {
            if (a.normalizedAliasKey.contains(q) || a.aliasText.uppercase().contains(q)) {
                val p = placeById[a.placeId] ?: continue
                if (p.id !in addedIds) {
                    result.add(p to a.aliasText)
                    addedIds.add(p.id)
                }
            }
        }
        return result
    }
}
