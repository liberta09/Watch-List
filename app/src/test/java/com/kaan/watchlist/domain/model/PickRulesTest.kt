package com.kaan.watchlist.domain.model

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PickRulesTest {
    private val today = "2027-01-01"
    private val day = 86_400_000L

    private fun movie(id: Int, runtime: Int? = 100, release: String? = "2023-05-01") = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = "/b", year = "2023", overview = "", type = MediaType.MOVIE,
        isInList = true, runtime = runtime, releaseDate = release, genres = listOf("Macera")
    )

    private fun show(id: Int, minutes: Int? = 45) = movie(id, runtime = null).copy(type = MediaType.TV, episodeRuntime = minutes)

    private inner class Data(
        val providers: Map<Int, Set<Int>> = emptyMap(),
        val details: Map<Int, MediaItem> = emptyMap(),
        val episodeMinutes: Map<Int, Int> = emptyMap(),
        val finished: Set<Int> = emptySet(),
        val pages: List<List<MediaItem>> = emptyList(),
        val offline: Boolean = false
    ) : PickData {
        val asked = mutableListOf<MediaKey>()
        var running = 0
        var most = 0
        override suspend fun details(item: MediaItem) = if (offline) null else details[item.id] ?: item
        override suspend fun episodeMinutes(item: MediaItem) = if (offline) null else episodeMinutes[item.id] ?: 0
        override suspend fun hasNextEpisode(item: MediaItem) = if (offline) null else item.id !in finished
        override suspend fun providers(key: MediaKey): Set<Int>? {
            if (offline) return null
            asked += key
            most = maxOf(most, ++running)
            delay(5)
            running--
            return providers[key.first].orEmpty()
        }
        override suspend fun discover(type: MediaType, choices: PickChoices, page: Int) =
            if (offline) null else PickPage(pages.getOrNull(page - 1).orEmpty().filter { it.type == type }, pages.size)
    }

    private val any = PickChoices(time = PickTime.ANY)

    private fun pick(choices: PickChoices, list: List<MediaItem>, data: Data = Data(), seen: Set<MediaKey> = emptySet()) =
        runBlocking { Picker(choices, data, today, seen, Random(1)).next(list, list) }

    private fun ids(choices: PickChoices, list: List<MediaItem>, data: Data = Data()): List<Int> = runBlocking {
        val seen = mutableSetOf<MediaKey>()
        val picker = Picker(choices, data, today, seen, Random(2))
        generateSequence { runBlocking { picker.next(list, if (choices.source == PickSource.NEW) list else emptyList()) } as? PickResult.Found }
            .map { it.item.id.also { _ -> seen += it.item.mediaKey } }.toList()
    }

    @Test
    fun `sure elemesi - filmde film, dizide bolum suresi`() {
        val list = listOf(movie(1, 70), movie(2, 71), movie(3, 130), movie(4, 131), show(5, 70), show(6, 71))
        assertEquals(setOf(1, 5), ids(PickChoices(PickTime.ONE_HOUR), list).toSet())
        assertEquals(setOf(1, 2, 3, 5, 6), ids(PickChoices(PickTime.TWO_HOURS), list).toSet())
        assertEquals(6, ids(any, list).size)
    }

    @Test
    fun `suresi bilinmeyenin suresi once alinir, yine bilinmiyorsa onerilmez`() {
        val list = listOf(movie(1, null), movie(2, null), show(3, null), show(4, null))
        val data = Data(details = mapOf(1 to movie(1, 60)), episodeMinutes = mapOf(3 to 50))
        assertEquals(setOf(1, 3), ids(PickChoices(PickTime.ONE_HOUR), list, data).toSet())
        assertEquals(PickResult.Nothing(PickBlock.TIME), pick(PickChoices(PickTime.ONE_HOUR), listOf(movie(2, 0))))
        assertNull((pick(any, listOf(movie(2, null))) as PickResult.Found).minutes)
    }

    @Test
    fun `platform elemesi yalniz secilen platformlarla`() {
        val list = listOf(movie(1), movie(2), movie(3), movie(4))
        val data = Data(providers = mapOf(1 to setOf(8), 2 to setOf(119, 500), 3 to setOf(500)))
        assertEquals(setOf(1, 2), ids(any.copy(platforms = setOf(PickPlatform.NETFLIX, PickPlatform.PRIME)), list, data).toSet())
        assertEquals(setOf(2), ids(any.copy(platforms = setOf(PickPlatform.PRIME)), list, data).toSet())
        assertEquals(4, ids(any.copy(platforms = setOf(PickPlatform.PRIME, PickPlatform.PLAY)), list, data).size)
        assertEquals(PickResult.Nothing(PickBlock.PLATFORM), pick(any.copy(platforms = setOf(PickPlatform.HBO)), list, data))
    }

    @Test
    fun `butun listeye istek atilmaz, dorder dorder bakilir`() {
        val list = List(40) { movie(it) }
        val data = Data(providers = list.associate { it.id to setOf(8) })
        assertTrue(pick(any.copy(platforms = setOf(PickPlatform.NETFLIX)), list, data) is PickResult.Found)
        assertEquals(4, data.asked.size)
        assertTrue(data.most <= 4)
    }

    @Test
    fun `baska ayni yapimi tekrarlamaz, aday bitince hepsi gorulmustur`() {
        val list = List(11) { movie(it) }
        assertEquals((0..10).toList(), ids(any, list).sorted())
        assertEquals(PickResult.AllSeen, pick(any, list, seen = list.map { it.mediaKey }.toSet()))
        // Görülenler yeni seçimlere uymuyorsa sebep seçimdir.
        assertEquals(PickResult.Nothing(PickBlock.TIME), pick(PickChoices(PickTime.ONE_HOUR), list, seen = list.map { it.mediaKey }.toSet()))
    }

    @Test
    fun `cikmamis film ve izlenecek bolumu olmayan dizi secilmez`() {
        val list = listOf(movie(1, release = "2027-01-02"), movie(2, release = today), show(3), show(4), movie(5).copy(isWatched = true))
        assertEquals(setOf(2, 3), ids(any, list, Data(finished = setOf(4))).toSet())
        assertEquals(PickResult.Nothing(PickBlock.RELEASE), pick(any, listOf(list[0])))
    }

    @Test
    fun `bos aday hangi secimden kaynaklandigini soyler`() {
        assertEquals(PickResult.Nothing(PickBlock.LIST_EMPTY), pick(any, emptyList()))
        assertEquals(PickResult.Nothing(PickBlock.LIST_EMPTY), pick(any, listOf(movie(1).copy(isWatched = true))))
        assertEquals(PickResult.Nothing(PickBlock.KIND), pick(any.copy(kind = PickKind.TV), listOf(movie(1))))
        // Biri süreye takıldı, diğeri süreyi geçip platforma: daraltan platformdur.
        assertEquals(PickResult.Nothing(PickBlock.PLATFORM), pick(PickChoices(platforms = setOf(PickPlatform.HBO)), listOf(movie(1, 200), movie(2, 90))))
    }

    @Test
    fun `internet yokken eldeki bilgiyle secilir, yetmiyorsa soylenir`() {
        val data = Data(offline = true)
        assertTrue(pick(PickChoices(), listOf(movie(1)), data) is PickResult.Found)
        assertEquals(PickResult.Offline, pick(any.copy(platforms = setOf(PickPlatform.NETFLIX)), listOf(movie(1)), data))
        assertEquals(PickResult.Offline, pick(PickChoices(), listOf(movie(1, null)), data))
        assertEquals(PickResult.Offline, pick(any.copy(source = PickSource.NEW), emptyList(), data))
        val aired = show(2).copy(lastAiredSeason = 1, lastAiredEpisode = 2, lastAiredDate = "2026-12-01")
        assertTrue(pick(any, listOf(aired), data) is PickResult.Found)
        assertEquals(PickResult.Nothing(PickBlock.RELEASE), pick(any, listOf(aired.copy(watchedEpisodes = mapOf("S1_E2" to 1L))), data))
    }

    @Test
    fun `yeni bir sey - kayitli olanlar cikarilir, sure detaydan dogrulanir, sayfalar bitince biter`() {
        val pages = listOf(listOf(movie(1), movie(2), show(3)), listOf(movie(4, 300), show(5)), listOf(movie(1), movie(6)))
        val found = ids(PickChoices(source = PickSource.NEW), listOf(movie(2)), Data(pages = pages))
        assertEquals(listOf(1, 3, 5, 6), found.sorted())
        assertEquals(PickResult.Nothing(PickBlock.TIME), pick(PickChoices(source = PickSource.NEW), emptyList()))
        assertEquals(PickResult.AllSeen, pick(PickChoices(source = PickSource.NEW), emptyList(), Data(pages = listOf(listOf(movie(1)))), seen = setOf(1 to MediaType.MOVIE)))
    }

    @Test
    fun `platform secimi ve hatirlanan secimler`() {
        val chosen = PickChoices().toggle(PickPlatform.NETFLIX).toggle(PickPlatform.PLAY)
        assertEquals(setOf(PickPlatform.NETFLIX, PickPlatform.PLAY), chosen.platforms)
        assertEquals(emptySet<Int>(), chosen.providerIds)
        assertEquals(setOf(8), chosen.withPlay(installed = false).providerIds)
        assertEquals(emptySet<PickPlatform>(), chosen.toggle(null).platforms)
        assertEquals(setOf(PickPlatform.PLAY), chosen.toggle(PickPlatform.NETFLIX).platforms)
        val all = PickChoices(PickTime.ONE_HOUR, PickKind.TV, setOf(PickPlatform.HBO, PickPlatform.PRIME), PickSource.NEW)
        assertEquals(all, PickChoices.decode(all.encode()))
        assertEquals(PickChoices(), PickChoices.decode(PickChoices().encode()))
        assertEquals(PickChoices(), PickChoices.decode("bozuk"))
        assertEquals(PickChoices(), PickChoices.decode(null))
    }

    @Test
    fun `listede bekleme suresi`() {
        val now = 1_000 * day
        assertNull(PickWait.of(null, now))
        assertNull(PickWait.of(now - 6 * day, now))
        assertEquals(PickWait.Weeks(1), PickWait.of(now - 7 * day, now))
        assertEquals(PickWait.Months(3), PickWait.of(now - 95 * day, now))
        assertEquals(PickWait.Years(1), PickWait.of(now - 400 * day, now))
    }
}
