package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    @Test
    fun `en yeni basta, ayni arama bir kez`() {
        assertEquals(listOf("Dark", "lost"), RecentSearches.add(listOf("lost", "dark"), "  Dark "))
        assertEquals(listOf("lost"), RecentSearches.add(listOf("lost"), "   "))
    }

    @Test
    fun `en fazla sekiz arama durur`() {
        val full = (1..12).fold(emptyList<String>()) { list, n -> RecentSearches.add(list, "arama $n") }
        assertEquals((12 downTo 5).map { "arama $it" }, full)
    }
}
