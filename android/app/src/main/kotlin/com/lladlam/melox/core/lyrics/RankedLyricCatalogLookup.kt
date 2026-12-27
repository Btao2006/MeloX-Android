package com.lladlam.melox.core.lyrics

import kotlinx.coroutines.CancellationException

/** Ordered terms belong to the originating source, candidates come only from the supplied catalog.
 * A null score is a rejection, not a weak match. Preserve catalog order for equal scores. */
internal suspend fun <Term, Row> rankedLyricCatalogLookup(terms: List<Term>,
    search: suspend (Term) -> List<Row>, score: (Term, Row) -> Int?): Row? {
    for (term in terms) {
        val rows = try { search(term) } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { continue }
        var best: Row? = null
        var bestScore: Int? = null
        for (row in rows) {
            val n = score(term, row) ?: continue
            if (bestScore == null || n > bestScore) { bestScore = n; best = row }
        }
        if (best != null) return best
    }
    return null
}

/** Text-only identity normalization used by recording recognition, independent of any video source. */
internal fun lyricCatalogTextKey(value: String) = value.lowercase().replace(nonCatalogText, "")
private val nonCatalogText = Regex("[^\\p{L}\\p{N}]")
