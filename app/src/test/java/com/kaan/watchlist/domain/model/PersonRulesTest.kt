package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonRulesTest {
    private val today = "2027-01-02"

    private fun credit(id: Int, type: MediaType = MediaType.MOVIE, role: String = "Rol", date: String? = "2020-05-01", votes: Int = 0, genres: List<Int> = emptyList(), adult: Boolean = false) =
        PersonCredit(id, type, "Yapım $id", role, date = date, votes = votes, genreIds = genres, adult = adult)

    private fun media(id: Int, type: MediaType = MediaType.MOVIE, watched: Boolean = false, episodes: Map<String, Long> = emptyMap()) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = null, year = "", overview = "", type = type, isWatched = watched, watchedEpisodes = episodes
    )

    @Test
    fun `oyuncu satiri en cok 12 kisi, sira degismez, ayni kisi bir kez`() {
        val people = List(15) { CastPerson(it + 1, "K$it", "", null) }
        assertEquals((1..12).toList(), PersonRules.cast(people).map { it.id })
        assertEquals(listOf(1, 2), PersonRules.cast(listOf(people[0], people[0].copy(role = "x"), people[1])).map { it.id })
        assertTrue(PersonRules.cast(listOf(CastPerson(1, " ", "", null))).isEmpty())
    }

    @Test
    fun `yetiskin, haber, sohbet ve kendisi olarak katildiklari elenir`() {
        val credits = listOf(
            credit(1), credit(2, adult = true), credit(3, MediaType.TV, genres = listOf(18, 10763)), credit(4, MediaType.TV, genres = listOf(10767)),
            credit(5, role = "Self"), credit(6, role = "Himself"), credit(7, role = "Herself (archive footage)"), credit(8, role = "Kendisi"),
            credit(9, role = "self - Host"), credit(10, role = ""), credit(11, role = "Selfridge"), credit(12, role = "Selma")
        )
        assertEquals(listOf(1, 10, 11, 12), PersonRules.titles(credits).map { it.id })
    }

    @Test
    fun `ayni yapimdaki roller tek kartta toplanir, ayni numarali film ve dizi ayridir`() {
        val titles = PersonRules.titles(listOf(credit(1, role = "A"), credit(1, role = "B"), credit(1, role = "A"), credit(1, role = "Self"), credit(1, MediaType.TV, "C")))
        assertEquals(listOf("A, B", "C"), titles.map { it.role })
        assertEquals(listOf(MediaType.MOVIE, MediaType.TV), titles.map { it.type })
    }

    @Test
    fun `siralama - en bilinen ve en yeni`() {
        val titles = listOf(credit(1, date = "2019-01-01", votes = 50), credit(2, date = null, votes = 1), credit(3, date = "2028-01-01", votes = 5), credit(4, date = "2024-01-01", votes = 900))
        assertEquals(listOf(4, 1, 3, 2), PersonRules.sorted(titles, PersonSort.KNOWN).map { it.id })
        assertEquals(listOf(2, 3, 4, 1), PersonRules.sorted(titles, PersonSort.NEWEST).map { it.id })
    }

    @Test
    fun `izlenen - film isaretli veya dizinin bir bolumu izlenmis`() {
        val titles = listOf(credit(1), credit(2), credit(3, MediaType.TV), credit(4, MediaType.TV), credit(5, MediaType.TV))
        val list = listOf(media(1, watched = true), media(2), media(3, MediaType.TV, episodes = mapOf("S1_E1" to 1L)), media(4, MediaType.TV), media(5, watched = true), media(99, watched = true))
        assertEquals(setOf(1 to MediaType.MOVIE, 3 to MediaType.TV), PersonRules.watched(titles, list, emptyList()))
        assertEquals(setOf(2 to MediaType.MOVIE), PersonRules.watched(titles, emptyList(), listOf(media(2, watched = true))))
    }

    @Test
    fun `yas dogum gununde artar, vefat edende yillar yazar`() {
        assertEquals(34, PersonRules.age("1992-01-03", null, today).let { it })
        assertEquals(35, PersonRules.age("1992-01-02", null, today))
        assertEquals(26, PersonRules.age("2000-02-29", null, today))
        assertNull(PersonRules.age(null, null, today))
        assertNull(PersonRules.age("", null, today))
        assertNull(PersonRules.age("1938-05-01", "2019-03-01", today))
        assertEquals("1938–2019", PersonRules.years("1938-05-01", "2019-03-01"))
        assertEquals("2019", PersonRules.years(null, "2019-03-01"))
        assertNull(PersonRules.years("1938-05-01", null))
    }

    @Test
    fun `alarm yeni kurulunca hicbir yapim haber olmaz`() {
        val decision = PersonAlarmRules.decide(listOf(credit(1, date = null), credit(2, date = "2027-05-01")), 100, null, today)
        assertTrue(decision.news.isEmpty())
        assertEquals(KnownTitles(100, setOf("MOVIE_1", "MOVIE_2")), decision.known)
    }

    @Test
    fun `kaldirilip yeniden kurulan alarmda eski gecmis kullanilmaz`() {
        assertTrue(PersonAlarmRules.decide(listOf(credit(1, date = null)), 200, KnownTitles(100, emptySet()), today).news.isEmpty())
    }

    @Test
    fun `tarihsiz, gelecek ve son 30 gundeki yeni yapim haber olur, eskisi sessizce yazilir`() {
        val titles = listOf(
            credit(1), credit(2, date = null), credit(3, date = "2027-09-01"), credit(4, date = "2026-12-03"), credit(5, date = "2026-12-02"), credit(6, MediaType.TV, date = "1999-01-01")
        )
        val decision = PersonAlarmRules.decide(titles, 100, KnownTitles(100, setOf("MOVIE_1", "MOVIE_77")), today)
        assertEquals(listOf(2, 3, 4), decision.news.map { it.id })
        assertEquals(setOf("MOVIE_1", "MOVIE_2", "MOVIE_3", "MOVIE_4", "MOVIE_5", "TV_6", "MOVIE_77"), decision.known.keys)
        assertTrue(PersonAlarmRules.decide(titles, 100, decision.known, today).news.isEmpty())
    }

    @Test
    fun `elenen yapimlar haber olmaz`() {
        val titles = PersonRules.titles(listOf(credit(1, MediaType.TV, "Self", null), credit(2, MediaType.TV, date = null, genres = listOf(10767)), credit(3, adult = true, date = null)))
        assertTrue(PersonAlarmRules.decide(titles, 1, KnownTitles(1, emptySet()), today).news.isEmpty())
    }

    @Test
    fun `kaldirilan oyuncu alarmi baska cihazdaki eski kayitla geri gelmez`() {
        val old = PeopleSync.set(emptyMap(), 7, "Derya", null, 10).mapValues { it.value.copy(pending = false) }
        val removed = PeopleSync.remove(old, 7, 5)
        assertTrue(removed.getValue(7).at > 10)
        assertTrue(PeopleSync.shown(StampSync.receive(old, removed)).isEmpty())
        assertTrue(PeopleSync.shown(StampSync.receive(removed, old)).isEmpty())
        assertFalse(StampSync.wins(old.getValue(7), removed.getValue(7)))
        assertEquals(listOf(7), PeopleSync.shown(PeopleSync.set(removed, 7, "Derya", null, 50)).map { it.id })
    }

    @Test
    fun `iki cihazda ayri ayri kurulan alarmlarin ikisi de kalir`() {
        val merged = StampSync.receive(PeopleSync.set(emptyMap(), 1, "A", null, 10), mapOf(2 to PersonRecord("B", null, 20)))
        assertEquals(listOf(2, 1), PeopleSync.shown(merged).map { it.id })
    }
}
