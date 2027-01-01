package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BadgeRulesTest {
    private val istanbul = TimeZone.getTimeZone("Europe/Istanbul")
    private val minute = 60_000L

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(istanbul).apply { clear(); set(2027, Calendar.MARCH, day, hour, minute) }.timeInMillis

    private fun movie(id: Int, rating: Int? = null, runtime: Int? = 100, watched: Boolean = true) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = null, year = "", overview = "", type = MediaType.MOVIE,
        isInList = true, isWatched = watched, userRating = rating, runtime = runtime
    )

    private fun show(times: List<Long>, id: Int = 1, minutes: Int? = 45) =
        movie(id, watched = false).copy(type = MediaType.TV, runtime = null, episodeRuntime = minutes, watchedEpisodes = times.mapIndexed { i, t -> "S1_E${i + 1}" to t }.toMap())

    private fun badge(kind: BadgeKind, list: List<MediaItem>, favorites: List<MediaItem> = emptyList()) =
        BadgeRules.of(list, favorites, zone = istanbul).first { it.kind == kind }

    @Test
    fun `ilk 10 film`() {
        assertEquals(9, badge(BadgeKind.FIRST_MOVIES, List(9) { movie(it) } + movie(20, watched = false)).value)
        assertTrue(badge(BadgeKind.FIRST_MOVIES, List(10) { movie(it) }).isEarned)
    }

    @Test
    fun `100 bolum`() {
        assertFalse(badge(BadgeKind.EPISODES, listOf(show(List(99) { 0L }))).isEarned)
        assertTrue(badge(BadgeKind.EPISODES, listOf(show(List(60) { 0L }), show(List(40) { 0L }, id = 2))).isEarned)
    }

    @Test
    fun `gece kusu 00 ile 05 arasini sayar`() {
        val times = listOf(at(1, 0), at(2, 4, 59), at(3, 5), at(4, 23, 59), at(5, 1), at(5, 2))
        assertEquals(4, badge(BadgeKind.NIGHT_OWL, listOf(show(times))).value)
        assertTrue(badge(BadgeKind.NIGHT_OWL, listOf(show(times), show(listOf(at(6, 3)), id = 2))).isEarned)
    }

    @Test
    fun `maraton tek gunun en cok bolumudur`() {
        val day = List(5) { at(1, 12 + it) }
        assertEquals(5, badge(BadgeKind.MARATHON, listOf(show(day + at(2, 0) + at(2, 1)))).value)
        assertTrue(badge(BadgeKind.MARATHON, listOf(show(day), show(listOf(at(1, 20)), id = 2))).isEarned)
    }

    @Test
    fun `sezonu topluca isaretlemek ve ice aktarmak gece kusu ve maraton kazandirmaz`() {
        val same = show(List(24) { at(1, 1) })
        assertEquals(1, badge(BadgeKind.NIGHT_OWL, listOf(same)).value)
        assertEquals(1, badge(BadgeKind.MARATHON, listOf(same)).value)
        // Bir dakika arayla elle işaretlenen 10 bölüm iki kayıt sayılır.
        assertEquals(2, badge(BadgeKind.MARATHON, listOf(show(List(10) { at(1, 1) + it * minute }))).value)
        // Tam 5 dakika ara yeterlidir.
        assertEquals(6, badge(BadgeKind.MARATHON, listOf(show(List(6) { at(1, 1) + it * 5 * minute }))).value)
    }

    @Test
    fun `elestirmen listede ve favorilerde olan yapimi bir kez sayar`() {
        val rated = List(38) { movie(it, rating = 8) }
        assertEquals(38, badge(BadgeKind.CRITIC, rated + movie(99), rated.take(5)).value)
        assertTrue(badge(BadgeKind.CRITIC, rated, List(12) { movie(100 + it, rating = 5) }).isEarned)
    }

    @Test
    fun `1000 saat istatistiklerle ayni hesaptir`() {
        val list = listOf(show(List(600) { it * 3_600_000L }, minutes = 60), movie(2, runtime = 399 * 60))
        assertEquals(999, badge(BadgeKind.HOURS, list).value)
        assertEquals(WatchStats.of(list).hours, badge(BadgeKind.HOURS, list).value)
        assertTrue(badge(BadgeKind.HOURS, list + movie(3, runtime = 60)).isEarned)
    }

    @Test
    fun `koleksiyoncu icinde yapim olan 5 liste ister`() {
        fun own(id: Int, items: Int) = OwnList("l$id", "Liste $id", 1, 1, List(items) { OwnListItem(it + 1, MediaType.MOVIE, "$it", null) })
        fun collector(lists: List<OwnList>) = BadgeRules.of(emptyList(), emptyList(), lists, istanbul).first { it.kind == BadgeKind.COLLECTOR }
        assertEquals(4, collector(List(4) { own(it, 1) } + own(9, 0)).value)
        assertFalse(collector(List(4) { own(it, 3) } + own(9, 0)).isEarned)
        assertTrue(collector(List(5) { own(it, 1) }).isEarned)
    }
}
