package com.kaan.watchlist.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class AlarmTimeTest {
    private fun at(text: String, zone: TimeZone) =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = zone }.parse(text)!!.time

    @Test
    fun `sonraki calisma bugun veya yarin`() {
        val zone = TimeZone.getTimeZone("Europe/Istanbul")
        fun next(now: String, tomorrow: Boolean = false) = AlarmTime.nextRun(at(now, zone), 19 * 60, tomorrow, zone)
        assertEquals(at("2026-12-31 19:00", zone), next("2026-12-31 18:59"))
        assertEquals(at("2027-01-01 19:00", zone), next("2026-12-31 19:00"))
        assertEquals(at("2027-01-01 19:00", zone), next("2026-12-31 23:30"))
        assertEquals(at("2027-01-01 19:00", zone), next("2026-12-31 18:00", tomorrow = true))
        assertEquals(at("2027-01-01 19:00", zone), next("2026-12-31 21:00", tomorrow = true))
    }

    @Test
    fun `yaz saati gecisinde saat kaymaz`() {
        val zone = TimeZone.getTimeZone("Europe/Berlin")
        assertEquals(at("2027-03-28 19:00", zone), AlarmTime.nextRun(at("2027-03-27 19:00", zone), 19 * 60, zone = zone))
        assertEquals(at("2027-10-31 19:00", zone), AlarmTime.nextRun(at("2027-10-30 19:00", zone), 19 * 60, zone = zone))
    }

    @Test
    fun `turkce saat eki`() {
        val expected = mapOf(
            19 * 60 to "da", 18 * 60 to "de", 20 * 60 to "de", 21 * 60 to "de", 9 * 60 to "da", 10 * 60 to "da", 13 * 60 to "te", 0 to "da",
            21 * 60 + 15 to "te", 20 * 60 + 30 to "da", 9 * 60 + 40 to "ta", 9 * 60 + 50 to "de", 9 * 60 + 20 to "de", 8 * 60 + 5 to "te", 16 * 60 to "da"
        )
        expected.forEach { (minutes, suffix) -> assertEquals("$minutes", suffix, AlarmTime.turkishSuffix(minutes, is24Hour = true)) }
        assertEquals("de", AlarmTime.turkishSuffix(19 * 60, is24Hour = false))
        assertEquals("de", AlarmTime.turkishSuffix(0, is24Hour = false))
    }
}
