package com.kaan.watchlist.data.repository

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestVisibilityTest {

    private val movie = MediaItem(id = 5, title = "Film", posterPath = null, backdropPath = null, year = "2024", overview = "", type = MediaType.MOVIE)
    private val guest = OwnerData(listOf(movie), emptyList(), emptyMap())
    private val empty = OwnerData(emptyList(), emptyList(), emptyMap())

    @Test
    fun `ayarlar satiri yalnizca giris yapilmis, liste inmis ve eklenmemis misafir verisi varken gorunur`() {
        assertTrue(GuestMergeRules.isSettingsRowVisible(signedIn = true, cloudLoaded = true, pending = guest))
        assertFalse(GuestMergeRules.isSettingsRowVisible(signedIn = false, cloudLoaded = true, pending = guest))
        assertFalse(GuestMergeRules.isSettingsRowVisible(signedIn = true, cloudLoaded = false, pending = guest))
        assertFalse(GuestMergeRules.isSettingsRowVisible(signedIn = true, cloudLoaded = true, pending = empty))
    }

    @Test
    fun `eklenmis misafir verisi satiri ve notu gizler`() {
        val pending = GuestMergeRules.pending(guest, GuestMergeRules.keys(guest))
        assertFalse(GuestMergeRules.isSettingsRowVisible(true, true, pending))
        assertFalse(GuestMergeRules.isLoginNoteVisible(false, pending))
    }

    @Test
    fun `giris notu misafir verisi varken ve oturum yokken gorunur`() {
        assertTrue(GuestMergeRules.isLoginNoteVisible(signedIn = false, pending = guest))
        assertFalse(GuestMergeRules.isLoginNoteVisible(signedIn = true, pending = guest))
        assertFalse(GuestMergeRules.isLoginNoteVisible(signedIn = false, pending = empty))
    }
}
