package com.kaan.watchlist.domain.model

/** Son aramaların kuralları: en yeni başta, aynı arama bir kez, en fazla [LIMIT]. Android'siz. */
object RecentSearches {
    const val LIMIT = 8

    fun add(current: List<String>, query: String): List<String> {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return current
        return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(LIMIT)
    }
}
