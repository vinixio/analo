package app.analo.domain.search

import java.text.Normalizer

private val Marks = Regex("\\p{Mn}+")
private val Separators = Regex("[^\\p{L}\\p{N}]+")

/** Lower case, no accents, punctuation collapsed to single spaces: "¡Niño, Río!" becomes "nino rio". */
fun searchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Marks, "").lowercase().replace(Separators, " ").trim()

/**
 * Title search over items the caller has already authorized for the active profile; it never widens that list.
 * Keys are computed once, so typing stays responsive on large catalogs.
 */
class TitleSearch<T>(items: List<T>, title: (T) -> String) {
    private val entries = items.map { it to searchKey(title(it)) }

    /**
     * Items whose title contains every word of [query], at most [limit]. Titles starting with the query come first,
     * then titles where each word starts a word, then the rest; catalog order is kept within each group.
     */
    fun find(query: String, limit: Int = 60): List<T> {
        val q = searchKey(query)
        if (q.length < MIN_QUERY) return emptyList()
        val words = q.split(' ')
        return entries.asSequence()
            .filter { (_, key) -> words.all { it in key } }
            .sortedBy { (_, key) ->
                when {
                    key.startsWith(q) -> 0
                    words.all { key.startsWith(it) || " $it" in key } -> 1
                    else -> 2
                }
            }
            .take(limit)
            .map { it.first }
            .toList()
    }

    companion object {
        const val MIN_QUERY = 2
    }
}
