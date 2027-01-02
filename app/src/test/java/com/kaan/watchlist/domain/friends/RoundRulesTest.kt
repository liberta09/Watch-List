package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PickChoices
import com.kaan.watchlist.domain.model.PickData
import com.kaan.watchlist.domain.model.PickKind
import com.kaan.watchlist.domain.model.PickPage
import com.kaan.watchlist.domain.model.PickPlatform
import com.kaan.watchlist.domain.model.PickTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RoundRulesTest {
    private fun movie(id: Int, runtime: Int? = 100) = MediaItem(
        id = id, title = "Film $id", posterPath = "/p$id.jpg", backdropPath = "/b", year = "2023", overview = "", type = MediaType.MOVIE,
        runtime = runtime, releaseDate = "2023-05-01", genres = listOf("Macera")
    )

    private class Data(val found: List<MediaItem>, val providers: Set<Int> = setOf(8), val offline: Boolean = false, val details: (MediaItem) -> MediaItem = { it }) : PickData {
        override suspend fun details(item: MediaItem) = if (offline) null else details.invoke(item)
        override suspend fun episodeMinutes(item: MediaItem) = 0
        override suspend fun hasNextEpisode(item: MediaItem) = true
        override suspend fun providers(key: MediaKey) = if (offline) null else providers
        override suspend fun discover(type: MediaType, choices: PickChoices, page: Int) =
            if (offline) null else PickPage(found.filter { it.type == type }.chunked(20).getOrNull(page - 1).orEmpty(), (found.size + 19) / 20)
    }

    private val any = PickChoices(time = PickTime.ANY)
    private val fresh = List(60) { movie(1000 + it) }

    private fun build(
        list: List<MediaItem>, data: PickData = Data(fresh), choices: PickChoices = any, hidden: Set<String> = emptySet(), done: Set<String> = emptySet(), favorites: List<MediaItem> = emptyList(), seed: Int = 1
    ) = runBlocking { DeckBuilder(choices, data, "2027-01-01", Random(seed)).build(list, favorites, hidden, done) }

    private fun cards(result: DeckResult) = (result as DeckResult.Ready).cards
    private fun ids(result: DeckResult) = cards(result).map { SocialKeys.parse(it.key)!!.first }

    @Test
    fun `deste 18 yapimdir, yarisi baslatanin listesinden`() {
        val found = ids(build(List(40) { movie(it + 1) }))
        assertEquals(18, found.size)
        assertEquals(18, found.toSet().size)
        assertEquals(9, found.count { it < 1000 })
    }

    @Test
    fun `liste kisaysa gerisi kesiften gelir`() {
        val found = ids(build(listOf(movie(1), movie(2))))
        assertEquals(18, found.size)
        assertEquals(setOf(1, 2), found.filter { it < 1000 }.toSet())
    }

    @Test
    fun `liste hicbir zaman destenin yarisini asmaz`() {
        for (count in 0..12) {
            val result = build(List(40) { movie(it + 1) }, Data(fresh.take(count)))
            if (count < 3) assertEquals(DeckResult.TooFew, result)
            else ids(result).let { found -> assertTrue("$count", found.count { it < 1000 } <= found.size / 2) }
        }
    }

    @Test
    fun `gizli yapim ne listeden ne kesiften girer`() {
        val hidden = (1..10).map { "MOVIE_$it" } + (1000..1030).map { "MOVIE_$it" }
        for (seed in 1..30) assertTrue(cards(build(List(20) { movie(it + 1) }, hidden = hidden.toSet(), seed = seed)).none { it.key in hidden })
    }

    @Test
    fun `baslatanin izledigi ve arkadasin bitirdigi girmez`() {
        val list = List(20) { movie(it + 1).copy(isWatched = it < 10) }
        val done = setOf("MOVIE_11", "MOVIE_12", "MOVIE_1001")
        for (seed in 1..30) ids(build(list, done = done, favorites = listOf(movie(1002)), seed = seed)).let { found ->
            assertTrue(found.none { it in 1..12 || it == 1001 || it == 1002 })
        }
    }

    @Test
    fun `baslanmis dizi girmez, tur secimi gecerli`() {
        val show = movie(5).copy(type = MediaType.TV, episodeRuntime = 40)
        val started = show.copy(id = 6, watchedEpisodes = mapOf("S1_E1" to 1L))
        val shows = fresh.map { it.copy(type = MediaType.TV, episodeRuntime = 40) }
        val found = cards(build(listOf(show, started, movie(7)), Data(shows + fresh), any.copy(kind = PickKind.TV)))
        assertTrue(found.all { it.key.startsWith("TV_") })
        assertTrue(found.any { it.key == "TV_5" } && found.none { it.key == "TV_6" })
    }

    @Test
    fun `sure ve platform secimi gecerli`() {
        val long = List(20) { movie(it + 1, runtime = 200) }
        assertTrue(ids(build(long, choices = PickChoices(PickTime.ONE_HOUR), data = Data(fresh.map { it.copy(runtime = 60) }))).none { it < 1000 })
        assertEquals(DeckResult.TooFew, build(long, Data(fresh, providers = setOf(119)), any.copy(platforms = setOf(PickPlatform.NETFLIX))))
    }

    @Test
    fun `alti yapim yeter, besi yetmez`() {
        assertEquals(6, cards(build(emptyList(), Data(fresh.take(6)))).size)
        assertEquals(DeckResult.TooFew, build(emptyList(), Data(fresh.take(5))))
    }

    @Test
    fun `internet yokken az yapim bulunduysa neden internettir`() {
        assertEquals(DeckResult.Offline, build(List(20) { movie(it + 1) }, Data(fresh, offline = true)))
    }

    @Test
    fun `kartta nereden geldigi yazmaz, eksik sure tamamlanir`() {
        val deck = cards(build(List(20) { movie(it + 1, runtime = null) }, Data(fresh.map { it.copy(runtime = null) }, details = { it.copy(runtime = 95) })))
        assertTrue(deck.all { it.minutes == 95 && it.year == 2023 })
        assertEquals((0..17).toList(), deck.map { it.order })
        val written = RoundRules.write("r1", null, "a", deck, 5L)["deck"] as Map<*, *>
        assertEquals(setOf("title", "poster", "year", "minutes", "order"), written.values.flatMap { (it as Map<*, *>).keys }.toSet())
        assertNotEquals(ids(build(List(9) { movie(it + 1) }, seed = 1)).map { it < 1000 }, ids(build(List(9) { movie(it + 1) }, seed = 2)).map { it < 1000 })
    }

    private fun info(by: String = "a", size: Int = 6) = RoundInfo("r1", by, 100, size)

    @Test
    fun `turun durumu`() {
        assertEquals(RoundStep.INVITED, RoundRules.step(info("b"), "a", 0, 0))
        assertEquals(RoundStep.CONTINUE, RoundRules.step(info("a"), "a", 0, 0))
        assertEquals(RoundStep.CONTINUE, RoundRules.step(info("b"), "a", 1, 6))
        assertEquals(RoundStep.WAITING, RoundRules.step(info("b"), "a", 6, 5))
        assertEquals(RoundStep.FINISHED, RoundRules.step(info("b"), "a", 6, 6))
    }

    @Test
    fun `iki taraf ayni dugumu bulur, eski arkadasliktan kalan tur sayilmaz`() {
        assertEquals("together/a/b", RoundRules.path("b", "a"))
        assertEquals(RoundRules.path("a", "b"), RoundRules.path("b", "a"))
        assertTrue(RoundRules.isCurrent(info(), 100))
        assertFalse(RoundRules.isCurrent(info(), 101))
        assertTrue(Regex("r[0-9a-f]{20}").matches(RoundRules.newId()))
    }

    @Test
    fun `yazilan tur okununca aynidir`() {
        val deck = listOf(DeckCard("TV_1", "Bir", null, null, null, 0), DeckCard("MOVIE_2", "İki", "/a.jpg", 2020, 90, 1))
        val raw = RoundRules.write("r2", "r1", "a", deck, 7L)
        assertEquals(deck, RoundRules.deck(raw["deck"]))
        assertEquals(RoundInfo("r2", "a", 7, 2), RoundRules.info(raw["round"]))
        assertEquals("r1", (raw["round"] as Map<*, *>)["prev"])
        assertFalse("prev" in (RoundRules.write("r2", null, "a", deck, 7L)["round"] as Map<*, *>))
        assertEquals(setOf("round", "deck"), raw.keys)
        assertTrue(RoundRules.deck(mapOf("X_1" to mapOf("title" to "a", "order" to 0L), "TV_3" to mapOf("order" to 0L), "TV_4" to 5)).isEmpty())
        assertNull(RoundRules.info(mapOf("id" to "r1")))
    }

    @Test
    fun `siradaki kart, bitis ve eslesmeler`() {
        val deck = List(3) { DeckCard("TV_$it", "$it", null, null, null, it) }
        val state = RoundState(info(size = 3), deck, mapOf("TV_0" to true, "TV_1" to false), 2, emptyMap())
        assertEquals("TV_2", state.next?.key)
        assertEquals(listOf("TV_0"), state.unmatched)
        assertFalse(state.isFriendDone)
        val done = state.copy(votes = state.votes + ("TV_2" to true), friendSeen = 3, matches = mapOf("TV_0" to 5L, "TV_2" to 9L))
        assertNull(done.next)
        assertTrue(done.isFriendDone && done.unmatched.isEmpty())
        assertEquals(listOf("TV_2", "TV_0"), done.matched.map { it.key })
    }

    @Test
    fun `gosterilen eslesme kaydi yalniz o arkadasin eski turundan temizlenir`() {
        val shown = setOf(RoundRules.shownKey("b", "r1", "TV_1"), RoundRules.shownKey("b", "r2", "TV_2"), RoundRules.shownKey("c", "r1", "TV_3"))
        assertEquals(setOf("b|r2|TV_2", "c|r1|TV_3"), RoundRules.pruneShown(shown, "b", "r2"))
    }
}
