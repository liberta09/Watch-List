package com.kaan.watchlist.domain.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CalendarRulesTest {
    private val today = "2027-01-01"

    private fun item(id: Int, type: MediaType = MediaType.TV, title: String = "$id") = MediaItem(
        id = id, title = title, posterPath = "/p$id", backdropPath = "/b$id", year = "", overview = "", type = type, isInList = true
    )

    private fun watching(id: Int, next: Airing? = null, last: Airing? = null) = item(id).copy(
        watchedEpisodes = mapOf("S1_E1" to 1L), nextEpisodeSeason = next?.season, nextEpisodeNumber = next?.episode, nextEpisodeAirDate = next?.date,
        lastAiredSeason = last?.season, lastAiredEpisode = last?.episode, lastAiredDate = last?.date
    )

    private fun show(next: Airing? = null, last: Airing? = null, seasons: Int? = null, id: Int = 1) =
        CalendarTitle(MediaType.TV, id, "$id", null, null, AlarmInfo(next, last), seasons)

    private fun season(number: Int, first: String, count: Int, step: Long = 7) =
        (0 until count).map { Airing(number, it + 1, Days.format(Days.parse(first)!! + it * step)) }

    private fun episodes(title: CalendarTitle, from: String, to: String, vararg seasons: List<Airing>): Pair<List<Airing>, List<Int>> {
        val asked = mutableListOf<Int>()
        val found = runBlocking { CalendarRules.episodes(title, from, to) { number -> asked += number; seasons.find { it.first().season == number } } }
        return found to asked
    }

    @Test
    fun `gun numarasi tarihe geri doner, saat dilimi ve yaz saati kaydirmaz`() {
        val default = TimeZone.getDefault()
        try {
            for (zone in listOf("Europe/Istanbul", "America/New_York", "Pacific/Auckland")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(1999, Calendar.DECEMBER, 25) }
                val start = Days.parse("1999-12-25")!!
                for (i in 0 until 12_000L) {
                    val date = Days.format(start + i)
                    assertEquals(start + i, Days.parse(date))
                    assertEquals("%04d-%02d-%02d".format(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH)), date)
                    assertEquals((calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7, Days.weekday(start + i))
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        } finally {
            TimeZone.setDefault(default)
        }
    }

    @Test
    fun `ay izgarasi pazartesiden baslar`() {
        val january = CalendarMonth(2027, 1).grid()
        assertEquals("2026-12-28", january.first())
        assertEquals("2027-01-31", january.last())
        assertEquals(35, january.size)
        // 1 Şubat 2027 pazartesi: başta komşu gün yok.
        assertEquals("2027-02-01", CalendarMonth(2027, 2).grid().first())
        assertEquals(28, CalendarMonth(2027, 2).grid().size)
        assertEquals(42, CalendarMonth(2027, 8).grid().size)
    }

    @Test
    fun `artik yil ve yil siniri`() {
        assertEquals("2028-02-29", CalendarMonth(2028, 2).last)
        assertEquals("2027-02-28", CalendarMonth(2027, 2).last)
        assertEquals("2100-02-28", CalendarMonth(2100, 2).last)
        assertEquals(CalendarMonth(2026, 12), CalendarMonth(2027, 1).plus(-1))
        assertEquals(CalendarMonth(2028, 1), CalendarMonth(2027, 12).plus(1))
        val range = CalendarRules.months(today)
        assertEquals(CalendarMonth(2026, 10), range.start)
        assertEquals(CalendarMonth(2027, 7), range.endInclusive)
        assertTrue("2027-01-31" in CalendarMonth(2027, 1))
        assertFalse("2027-02-01" in CalendarMonth(2027, 1))
    }

    @Test
    fun `kaynaklar birlesir, ayni yapim bir kez girer`() {
        val list = listOf(
            watching(1, next = Airing(2, 5, today)),
            watching(2).copy(isWatched = true),
            item(3),
            item(4, MediaType.MOVIE).copy(releaseDate = "2027-01-14"),
            item(5, MediaType.MOVIE).copy(releaseDate = "2027-01-14", isWatched = true),
            item(6, MediaType.MOVIE)
        )
        val alarms = listOf(
            MediaAlarm(MediaType.TV, 1, "Eski ad", episodes = true),
            MediaAlarm(MediaType.MOVIE, 1, "Film", release = true, known = AlarmInfo(release = "2027-01-20"))
        ).associateBy { it.key }
        val titles = CalendarRules.titles(list, setOf(3 to MediaType.TV), alarms, mapOf("TV_1" to AlarmInfo(next = Airing(2, 6, "2027-01-08"))))
        assertEquals(listOf(1 to MediaType.TV, 1 to MediaType.MOVIE, 3 to MediaType.TV, 4 to MediaType.MOVIE), titles.map { it.key })
        assertEquals("1", titles[0].title)
        assertEquals(6, titles[0].info.next?.episode)
        assertEquals(listOf(true, true, false, false), titles.map { it.hasAlarm })
    }

    @Test
    fun `alarmin eskimis tarihi yerine listedeki yeni tarih kullanilir`() {
        val fresh = watching(1, next = Airing(2, 5, today), last = Airing(2, 4, "2026-12-25"))
        fun next(known: AlarmInfo) = MediaAlarm(MediaType.TV, 1, "1", episodes = true, known = known).let { CalendarRules.titles(listOf(fresh), emptySet(), mapOf(it.key to it), emptyMap()) }.single().info.next
        assertEquals(Airing(2, 5, today), next(AlarmInfo()))
        assertEquals(Airing(2, 5, today), next(AlarmInfo(next = Airing(2, 3, "2026-12-18"))))
        assertEquals(Airing(2, 6, "2027-01-08"), next(AlarmInfo(next = Airing(2, 6, "2027-01-08"))))
        val movie = item(4, MediaType.MOVIE).copy(releaseDate = "2026-12-20")
        val alarm = MediaAlarm(MediaType.MOVIE, 4, "4", release = true, known = AlarmInfo(release = "2027-01-14"))
        assertEquals("2027-01-14", CalendarRules.titles(listOf(movie), emptySet(), mapOf(alarm.key to alarm), emptyMap()).single().info.release)
    }

    @Test
    fun `bir aydaki butun bolumler ilgili sezondan gelir`() {
        val title = show(next = Airing(2, 5, "2027-01-01"), last = Airing(2, 4, "2026-12-25"), seasons = 2)
        val two = season(2, "2026-12-04", 10)
        val (found, asked) = episodes(title, "2027-01-01", "2027-01-31", two)
        assertEquals(listOf(5, 6, 7, 8, 9), found.map { it.episode })
        assertEquals(listOf("2027-01-01", "2027-01-08", "2027-01-15", "2027-01-22", "2027-01-29"), found.map { it.date })
        assertEquals(listOf(2), asked)
    }

    @Test
    fun `ay siniri - ilgisiz sezon istenmez, ayni aya dusen iki sezon da istenir`() {
        // Son bölümü aydan önce, sıradaki bölümü aydan sonra.
        val quiet = show(next = Airing(3, 1, "2027-03-05"), last = Airing(2, 8, "2026-11-20"), seasons = 3)
        assertEquals(emptyList<Int>(), episodes(quiet, "2027-01-01", "2027-01-31").second)
        // Geçen ay 1. sezon bitmiş, 2. sezon başlamış.
        val busy = show(last = Airing(2, 2, "2026-12-25"), seasons = 2)
        val (found, asked) = episodes(busy, "2026-12-01", "2026-12-31", season(1, "2026-11-20", 3), season(2, "2026-12-18", 2))
        assertEquals(listOf(2, 1), asked)
        assertEquals(listOf(1 to 3, 2 to 1, 2 to 2), found.map { it.season to it.episode })
        // Beklenen sezon bu ay bitiyor, sonraki sezon duyurulmuş.
        val ahead = show(next = Airing(1, 2, "2027-01-08"), seasons = 2)
        assertEquals(listOf(1, 2), episodes(ahead, "2027-01-01", "2027-01-31", season(1, "2027-01-01", 2), season(2, "2027-01-25", 3)).second)
    }

    @Test
    fun `sezon alinamazsa bilinen bolumlerle yetinilir`() {
        val title = show(next = Airing(2, 5, "2027-01-08"), last = Airing(2, 4, "2027-01-01"))
        assertEquals(listOf(4, 5), episodes(title, "2027-01-01", "2027-01-31").first.map { it.episode })
        assertEquals(emptyList<Airing>(), episodes(show(next = Airing(2, 5, null)), "2027-01-01", "2027-01-31").first)
    }

    @Test
    fun `ayni gun ayni dizinin bolumleri tek kayittadir`() {
        val first = show(id = 1)
        val movie = CalendarTitle(MediaType.MOVIE, 1, "Film", null, null, AlarmInfo(release = "2027-01-14"), hasAlarm = true)
        val eight = season(3, "2027-01-14", 8, step = 0)
        val days = CalendarRules.byDay(listOf(first, movie, first), mapOf(first.key to eight + eight.first() + Airing(3, 9, "2027-02-01")), "2027-01-01", "2027-01-31")
        assertEquals(listOf("2027-01-14"), days.keys.toList())
        assertEquals(listOf("Film", "1"), days.getValue("2027-01-14").map { it.title.title })
        assertEquals((1..8).toList(), days.getValue("2027-01-14")[1].episodes.map { it.episode })
    }

    @Test
    fun `liste bugunden baslar, gecmis gune basilinca oradan`() {
        val title = show()
        val days = CalendarRules.byDay(listOf(title), mapOf(title.key to season(1, "2027-01-04", 4)), "2027-01-01", "2027-01-31")
        val month = CalendarMonth(2027, 1)
        fun keys(today: String, selected: String?) = CalendarRules.listed(days, month, today, selected).keys.toList()
        assertEquals(listOf("2027-01-11", "2027-01-18", "2027-01-25"), keys("2027-01-10", null))
        assertEquals(listOf("2027-01-11", "2027-01-18", "2027-01-25"), keys("2027-01-10", "2027-01-18"))
        assertEquals(4, keys("2027-01-10", "2027-01-04").size)
        assertEquals(4, keys("2027-02-03", null).size)
    }

    @Test
    fun `kesfet karti bugunu, yoksa en yakin gunu soyler`() {
        val title = show()
        val movie = CalendarTitle(MediaType.MOVIE, 2, "Film", null, null, AlarmInfo(release = "2027-01-04"))
        val days = CalendarRules.byDay(listOf(title, movie), mapOf(title.key to season(1, "2027-01-04", 2)), "2027-01-01", "2027-07-31")
        assertEquals(CalendarNews("2027-01-04", 1, 1), CalendarRules.news(days, "2027-01-01"))
        assertEquals(CalendarNews("2027-01-11", 1, 0), CalendarRules.news(days, "2027-01-05"))
        assertNull(CalendarRules.news(days, "2027-01-12"))
    }

    @Test
    fun `eskimis kayit yenilenir, bitmis dizi yenilenmez`() {
        assertTrue(CalendarRules.isStale(show(), today))
        assertTrue(CalendarRules.isStale(show(next = Airing(1, 2, "2026-12-31")), today))
        assertFalse(CalendarRules.isStale(show(next = Airing(1, 2, today)), today))
        assertFalse(CalendarRules.isStale(show().copy(info = AlarmInfo(status = "Ended")), today))
    }
}
