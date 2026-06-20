package com.davoyans.expenser.util

object PlaceNameNormalizer {

    data class NormalizedPlaceName(
        val displayCandidate: String,
        val normalizedKey: String,
        val tokens: List<String>
    )

    private val PREFIXES = listOf("Ք:", "Q:", "Ք :", "CARD:", "POS:", "PAYMENT:", "POS ")

    // " YEREVAN AM 12345" / " EREVAN AM 291663" type suffixes
    private val RE_CITY_AM_NUM = Regex("""\s+(?:YEREVAN|EREVAN)\s+AM\s+\d+\s*$""", RegexOption.IGNORE_CASE)
    // " AM 12345" at end
    private val RE_AM_NUM = Regex("""\s+AM\s+\d+\s*$""", RegexOption.IGNORE_CASE)
    // " YEREVAN AM" at end (no number)
    private val RE_CITY_AM = Regex("""\s+(?:YEREVAN|EREVAN)\s+AM\s*$""", RegexOption.IGNORE_CASE)
    // " YEREVAN" / " EREVAN" / " ARMENIA" at end
    private val RE_CITY = Regex("""\s+(?:YEREVAN|EREVAN|ARMENIA)\s*$""", RegexOption.IGNORE_CASE)
    // " AM" at very end
    private val RE_AM = Regex("""\s+AM\s*$""", RegexOption.IGNORE_CASE)
    // trailing standalone numbers ≥ 3 digits (terminal/reference codes)
    private val RE_TRAILING_NUM = Regex("""(?:\s+\d{3,})+\s*$""")
    // multiple spaces
    private val RE_SPACES = Regex("""\s+""")
    // non-alphanumeric for key generation
    private val RE_NON_ALNUM = Regex("""[^A-Z0-9]""")

    fun normalize(raw: String): NormalizedPlaceName {
        var s = raw.trim()

        // Strip Armenian/generic bank prefixes
        for (p in PREFIXES) {
            if (s.startsWith(p, ignoreCase = true)) {
                s = s.substring(p.length).trim()
                break
            }
        }

        val upper = s.uppercase()

        // Strip suffixes from most specific to least
        var cleaned = upper
        cleaned = RE_CITY_AM_NUM.replace(cleaned, "")
        cleaned = RE_AM_NUM.replace(cleaned, "")
        cleaned = RE_CITY_AM.replace(cleaned, "")
        cleaned = RE_CITY.replace(cleaned, "")
        cleaned = RE_AM.replace(cleaned, "")
        cleaned = RE_TRAILING_NUM.replace(cleaned, "")
        cleaned = cleaned.trim()

        // Deduplicate immediately repeated words (SPORTMASTER SPORTMASTER → SPORTMASTER)
        val rawWords = RE_SPACES.split(cleaned).filter { it.isNotBlank() }
        val deduped = rawWords.filterIndexed { i, w -> i == 0 || w != rawWords[i - 1] }

        val displayCandidate = deduped.joinToString(" ")
            .lowercase()
            .split(" ")
            .joinToString(" ") { it.replaceFirstChar { c -> c.uppercaseChar() } }
            .ifBlank { raw.trim() }

        val normalizedKey = deduped.joinToString("").replace(RE_NON_ALNUM, "").ifBlank {
            raw.uppercase().replace(RE_NON_ALNUM, "")
        }

        return NormalizedPlaceName(
            displayCandidate = displayCandidate,
            normalizedKey = normalizedKey,
            tokens = deduped.filter { it.length > 1 }
        )
    }
}
