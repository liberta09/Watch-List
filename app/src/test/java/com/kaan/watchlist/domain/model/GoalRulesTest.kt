package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class GoalRulesTest {
    private val istanbul = TimeZone.getTimeZone("Europe/Istanbul")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Calendar =
        Calendar.getInstance(istanbul).apply { clear(); set(year, month, day, hour, minute) }

    private fun movie(id: Int, watchedAt: Calendar?) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = null, year = "", overview = "", type = MediaType.MOVIE,
        isInList = true, isWatched = watchedAt != null, watchedAt = watchedAt?.timeInMillis
    )

    @Test
    fun `yil siniri cihazin saat dilimine goredir, sira izlenme sirasidir`() {
        val list = listOf(
            movie(1, at(2027, Calendar.DECEMBER, 31, 23, 59)),
            movie(2, at(2027, Calendar.JANUARY, 1, 0, 0)),
            movie(3, at(2026, Calendar.DECEMBER, 31, 23, 59)),
            movie(4, at(2028, Calendar.JANUARY, 1, 0, 0)),
            movie(5, at(2027, Calendar.MAY, 1)).copy(type = MediaType.TV),
            movie(6, null).copy(isWatched = true)
        )
        assertEquals(listOf(2, 1), GoalRules.watchedIn(list, 2027, istanbul).map { it.id })
    }

    @Test
    fun `izlendi isareti kalkinca sayidan duser`() {
        val item = movie(1, at(2027, Calendar.MAY, 1))
        val now = at(2027, Calendar.MAY, 2)
        assertEquals(1, GoalRules.progress(listOf(item), 50, now).count)
        val cleared = MediaListRules.setWatched(listOf(item), item, watched = false, watchedAt = null)
        assertEquals(0, GoalRules.progress(cleared, 50, now).count)
        assertEquals(0, GoalRules.progress(listOf(item.copy(isWatched = false)), 50, now).count)
    }

    @Test
    fun `plan yilin gecen kismina goredir`() {
        fun ahead(count: Int, goal: Int, now: Calendar) = GoalRules.progress(List(count) { movie(it, at(now.get(Calendar.YEAR), 0, 1)) }, goal, now).ahead
        assertEquals(0, ahead(0, 50, at(2027, Calendar.JANUARY, 1)))
        // 103. gün: 365'te 103 * 50 = 14 film.
        assertEquals(4, ahead(18, 50, at(2027, Calendar.APRIL, 13)))
        assertEquals(-4, ahead(10, 50, at(2027, Calendar.APRIL, 13)))
        assertEquals(0, ahead(14, 50, at(2027, Calendar.APRIL, 13)))
        // Yıl biterken beklenen sayı hedefin kendisidir; artık yılda da.
        assertEquals(0, ahead(50, 50, at(2027, Calendar.DECEMBER, 31)))
        assertEquals(-1, ahead(49, 50, at(2028, Calendar.DECEMBER, 31)))
    }

    @Test
    fun `hedef asilinca gercek sayi kalir`() {
        val progress = GoalRules.progress(List(14) { movie(it, at(2027, 0, 1)) }, 12, at(2027, Calendar.FEBRUARY, 1))
        assertEquals(14, progress.count)
        assertTrue(progress.isReached)
    }

    @Test
    fun `elle girilen hedef 1 ile 365 arasindadir`() {
        assertEquals(listOf(1, 365, 30), listOf("1", "365", " 30 ").map(GoalRules::parse))
        listOf("0", "366", "", "-5", "12a", "99999999999").forEach { assertNull(it, GoalRules.parse(it)) }
    }

    @Test
    fun `eski bulut yaniti gonderilmemis yeni hedefi ezmez`() {
        val local = GoalSync.set(mapOf(2027 to GoalRecord(50, 100)), 2027, 24, now = 200)
        assertEquals(GoalRecord(24, 200, pending = true), GoalSync.receive(local, mapOf(2027 to GoalRecord(50, 100)))[2027])
        assertEquals(local, GoalSync.receive(local, emptyMap()))
        // Gönderilince buluttaki geçerlidir; bulutta olmayan, başka cihazda silinmiştir.
        val sent = GoalSync.sent(local, 2027, local.getValue(2027))
        assertEquals(GoalRecord(24, 200), sent[2027])
        assertEquals(emptyMap<Int, GoalRecord>(), GoalSync.receive(sent, emptyMap()))
    }

    @Test
    fun `iki cihazda son degisiklik gecerlidir`() {
        val mine = GoalSync.set(emptyMap(), 2027, 24, now = 200)
        assertEquals(GoalRecord(100, 300), GoalSync.receive(mine, mapOf(2027 to GoalRecord(100, 300)))[2027])
        // Saati geri olan cihazdaki sonraki değişiklik de kazanır.
        val later = GoalSync.set(mapOf(2027 to GoalRecord(100, 300)), 2027, 12, now = 50)
        assertTrue(GoalSync.wins(later.getValue(2027), GoalRecord(100, 300)))
    }

    @Test
    fun `gonderilirken yeniden degisen hedef beklemeye devam eder, kaldirma da eslenir`() {
        val first = GoalSync.set(emptyMap(), 2027, 24, now = 200)
        val removed = GoalSync.set(first, 2027, null, now = 300)
        assertEquals(removed, GoalSync.sent(removed, 2027, first.getValue(2027)))
        assertNull(GoalSync.receive(removed, mapOf(2027 to GoalRecord(24, 200))).getValue(2027).count)
    }
}
