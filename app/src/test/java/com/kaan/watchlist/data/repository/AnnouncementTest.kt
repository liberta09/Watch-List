package com.kaan.watchlist.data.repository

import com.kaan.watchlist.data.api.AnnouncementDto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class AnnouncementTest {
    private val dto = AnnouncementDto(true, "announcement_015", "Başlık", "Metin", "Tamam", "Title", "Text", "OK")

    private fun load(dismissed: String? = null, english: Boolean = false, fetch: suspend () -> AnnouncementDto) =
        runBlocking { loadAnnouncement(dismissed, { english }, { "yedek" }, fetch) }

    @Test
    fun `alinamayan duyuru gosterilmez`() {
        assertNull(load { throw IOException("internet yok") })
        assertNull(load(dismissed = "announcement_015") { throw IOException("internet yok") })
        assertNull(load { throw IllegalStateException("bozuk yanıt") })
    }

    @Test
    fun `sunucudaki duyuru dile gore gosterilir`() {
        val turkish = load { dto }!!
        assertEquals(listOf("announcement_015", "Başlık", "Metin", "Tamam"), listOf(turkish.id, turkish.title, turkish.message, turkish.buttonText))
        assertEquals("Title", load(english = true) { dto }!!.title)
        assertEquals("Başlık", load(english = true) { dto.copy(titleEn = null) }!!.title)
    }

    @Test
    fun `kapatilan ve kapali duyuru gosterilmez, eksik alan yedek metinle dolar`() {
        assertNull(load(dismissed = "announcement_015") { dto })
        assertNull(load { dto.copy(enabled = false) })
        val blank = load { AnnouncementDto(null, null, null, null, null, null, null, null) }!!
        assertEquals("announcement_001", blank.id)
        assertEquals("yedek", blank.title)
    }
}
