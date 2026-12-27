package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaListRulesTest {

    private fun item(type: MediaType, id: Int = 100) = MediaItem(
        id = id, title = "$type $id", posterPath = null, backdropPath = null, year = "2024", overview = "", type = type
    )

    private val movie = item(MediaType.MOVIE)
    private val show = item(MediaType.TV)

    @Test
    fun `ayni idli film ve dizi ayri ayri eklenir, izlenir ve silinir`() {
        var list = MediaListRules.toggleInList(emptyList(), movie, 1L)
        list = MediaListRules.toggleInList(list, show, 2L)
        assertEquals(listOf(MediaType.MOVIE, MediaType.TV), list.map { it.type })

        list = MediaListRules.setWatched(list, show, true, 5L)
        assertFalse(list.findMedia(100, MediaType.MOVIE)!!.isWatched)
        assertTrue(list.findMedia(100, MediaType.TV)!!.isWatched)

        list = MediaListRules.setWatched(list, movie, true, 6L)
        assertEquals(6L, list.findMedia(100, MediaType.MOVIE)!!.watchedAt)
        assertEquals(5L, list.findMedia(100, MediaType.TV)!!.watchedAt)

        list = MediaListRules.toggleInList(list, movie, 7L)
        assertNull(list.findMedia(100, MediaType.MOVIE))
        assertTrue(list.findMedia(100, MediaType.TV)!!.isWatched)
    }

    @Test
    fun `diger tur kaldikca not silinmez`() {
        assertTrue(MediaListRules.isNoteStillUsed(100, listOf(show), emptyList()))
        assertTrue(MediaListRules.isNoteStillUsed(100, emptyList(), listOf(show)))
        assertFalse(MediaListRules.isNoteStillUsed(100, listOf(item(MediaType.TV, 7)), emptyList()))
    }

    @Test
    fun `turu olmayan eski bildirimde tur kayittan bulunur`() {
        assertEquals(MediaType.TV, MediaListRules.findType(100, listOf(show), emptyList()))
        assertEquals(MediaType.MOVIE, MediaListRules.findType(100, emptyList(), listOf(movie)))
        assertNull(MediaListRules.findType(1, listOf(show), listOf(movie)))
    }
}
