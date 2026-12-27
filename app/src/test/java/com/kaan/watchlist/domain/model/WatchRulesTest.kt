package com.kaan.watchlist.domain.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchRulesTest {

    private fun item(id: Int, type: MediaType = MediaType.TV, watched: Boolean = false, episodes: Map<String, Long> = emptyMap()) = MediaItem(
        id = id, title = "$type $id", posterPath = null, backdropPath = null, year = "2024", overview = "", type = type,
        isWatched = watched, watchedEpisodes = episodes
    )

    // --- Listem sekmeleri ---

    @Test
    fun `her yapim tam olarak bir sekmede durur`() {
        val list = listOf(
            item(1),
            item(2, episodes = mapOf("S1_E1" to 1L)),
            item(3, watched = true, episodes = mapOf("S1_E1" to 1L)),
            item(4, MediaType.MOVIE),
            item(5, MediaType.MOVIE, watched = true),
            item(6, MediaType.MOVIE)
        )
        val groups = MyListTabs.split(list, setOf(6 to MediaType.MOVIE, 5 to MediaType.MOVIE))
        assertEquals(listOf(2, 6), groups[MyListTabKind.WATCHING]!!.map { it.id })
        assertEquals(listOf(1, 4), groups[MyListTabKind.TO_WATCH]!!.map { it.id })
        assertEquals(listOf(3, 5), groups[MyListTabKind.WATCHED]!!.map { it.id })
        assertEquals(list.size, groups.values.sumOf { it.size })
    }

    @Test
    fun `playde yarim kalan film ayni idli diziyi izliyoruma tasimaz`() {
        val groups = MyListTabs.split(listOf(item(7, MediaType.MOVIE), item(7, MediaType.TV)), setOf(7 to MediaType.MOVIE))
        assertEquals(listOf(MediaType.MOVIE), groups[MyListTabKind.WATCHING]!!.map { it.type })
        assertEquals(listOf(MediaType.TV), groups[MyListTabKind.TO_WATCH]!!.map { it.type })
    }

    @Test
    fun `bos listede uc sekme de bos gelir`() {
        assertEquals(MyListTabKind.entries.associateWith { emptyList<MediaItem>() }, MyListTabs.split(emptyList(), emptySet()))
    }

    // --- Sıradaki bölüm ---

    private val seasons = mapOf(
        1 to listOf(EpisodeInfo(1, "Bir", "2020-01-01"), EpisodeInfo(2, "İki", "2020-01-08"), EpisodeInfo(3, "Üç", "2020-01-15")),
        2 to listOf(EpisodeInfo(1, "Dört", "2024-06-01"), EpisodeInfo(2, "Beş", "2024-06-08"), EpisodeInfo(3, "Altı", null))
    )

    private fun find(vararg watched: Pair<String, Long>, today: String = "2024-06-01", total: Int? = 2, data: Map<Int, List<EpisodeInfo>> = seasons) =
        runBlocking { NextEpisodeRules.find(watched.toMap(), total, today) { data[it] } }

    @Test
    fun `son izlenenden sonraki bolum bulunur ve sezon bitince sonrakine gecer`() {
        assertEquals(NextEpisode(1, 2, "İki"), find("S1_E1" to 1L))
        assertEquals(NextEpisode(2, 1, "Dört"), find("S1_E1" to 1L, "S1_E2" to 2L, "S1_E3" to 3L))
        // Sezon tek seferde tamamlandıysa bütün saatler aynıdır.
        assertEquals(NextEpisode(2, 1, "Dört"), find("S1_E3" to 5L, "S1_E1" to 5L, "S1_E2" to 5L))
    }

    @Test
    fun `hic izlenmemisse ilk bolum gelir`() {
        assertEquals(NextEpisode(1, 1, "Bir"), find())
    }

    @Test
    fun `yayinlanmamis veya tarihi belirsiz bolum gosterilmez`() {
        assertNull(find("S2_E1" to 1L))
        assertEquals(NextEpisode(2, 2, "Beş"), find("S2_E1" to 1L, today = "2024-06-08"))
        assertNull(find("S2_E2" to 1L, today = "2030-01-01"))
        assertFalse(NextEpisodeRules.isAired("", "2024-01-01"))
        assertFalse(NextEpisodeRules.isAired("2023", "2024-01-01"))
        assertTrue(NextEpisodeRules.isAired("2024-01-01", "2024-01-01"))
    }

    @Test
    fun `sezon bilgisi alinamazsa veya dizi bittiyse bos doner`() {
        assertNull(find("S1_E3" to 1L, data = mapOf(1 to seasons.getValue(1))))
        assertNull(find("S1_E3" to 1L, total = 1))
    }

    @Test
    fun `son izlenen dizi izlenme saatine gore secilir`() {
        val old = item(1, episodes = mapOf("S1_E1" to 10L))
        val recent = item(2, episodes = mapOf("S1_E1" to 5L, "S1_E2" to 20L))
        val finished = item(3, watched = true, episodes = mapOf("S1_E1" to 99L))
        assertEquals(2, NextEpisodeRules.latestShow(listOf(old, recent, finished, item(4), item(5, MediaType.MOVIE)))?.id)
        assertNull(NextEpisodeRules.latestShow(listOf(finished, item(4))))
    }

    @Test
    fun `ozel bolumler ve bozuk anahtarlar sayilmaz`() {
        assertEquals(1 to 2, NextEpisodeRules.lastWatched(mapOf("S1_E2" to 1L, "S0_E4" to 9L, "bozuk" to 10L)))
        assertNull(NextEpisodeRules.lastWatched(emptyMap()))
    }

    // --- Geri al ---

    private val full = item(10, watched = true, episodes = mapOf("S1_E1" to 3L)).copy(
        userRating = 9, watchedAt = 4L, addedAt = 2L, isInList = true, isFavorite = true, lastWatchedSeason = 1, lastWatchedEpisode = 1
    )

    @Test
    fun `listeden cikarma geri alininca her sey ayni yere doner`() {
        val list = listOf(item(1), full, item(2))
        val notes = mapOf(10 to "not")
        val record = UndoRules.capture(list, notes, 10, MediaType.TV)!!
        val favorites = listOf(full.copy(isInList = false))
        val result = UndoRules.restore(listOf(list[0], list[2]), favorites, emptyMap(), record)
        assertEquals(list, result.myList)
        assertEquals(notes, result.notes)
        assertTrue(result.favorites.single().isInList)
    }

    @Test
    fun `geri alma kopya olusturmaz, yeni notu ezmez, diger ture dokunmaz`() {
        val movie = item(10, MediaType.MOVIE)
        val record = UndoRules.capture(listOf(full, movie), mapOf(10 to "eski"), 10, MediaType.TV)!!
        val result = UndoRules.restore(listOf(movie, item(10)), emptyList(), mapOf(10 to "yeni"), record)
        assertEquals(2, result.myList.size)
        assertEquals(movie, result.myList[0])
        assertEquals(9, result.myList[1].userRating)
        assertEquals("yeni", result.notes[10])
        assertNull(UndoRules.capture(listOf(movie), emptyMap(), 10, MediaType.TV))
    }

    @Test
    fun `izledim geri alininca yalnizca o bolum kalkar`() {
        val before = item(10, episodes = mapOf("S1_E1" to 3L)).copy(lastWatchedSeason = 1, lastWatchedEpisode = 1, userRating = 7)
        val after = before.copy(watchedEpisodes = before.watchedEpisodes + ("S1_E2" to 9L), lastWatchedSeason = 1, lastWatchedEpisode = 2)
        assertEquals(before, UndoRules.undoEpisode(after, before, 1, 2))
    }

    // --- "Yeni" rozeti ---

    private val now = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).parse("2026-12-27 15:00")!!.time

    private fun aired(date: String?, watched: Map<String, Long> = mapOf("S1_E1" to 1L)) =
        item(20, episodes = watched).copy(isInList = true, lastAiredSeason = 2, lastAiredEpisode = 5, lastAiredDate = date)

    @Test
    fun `yeni rozeti yalnizca son 14 gunde yayinlanan izlenmemis bolumde cikar`() {
        assertTrue(NewEpisodeRules.hasNew(aired("2026-12-27"), now))
        assertTrue(NewEpisodeRules.hasNew(aired("2026-12-13"), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-12"), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2013-09-29"), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-20", mapOf("S1_E1" to 1L, "S2_E5" to 2L)), now))
    }

    @Test
    fun `tarih bilinmiyorsa veya ilerideyse yeni rozeti cikmaz`() {
        assertFalse(NewEpisodeRules.hasNew(aired(null), now))
        assertFalse(NewEpisodeRules.hasNew(aired(""), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-28"), now))
    }

    @Test
    fun `listede olmayan, baslanmamis dizide ve filmde yeni rozeti cikmaz`() {
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-20").copy(isInList = false), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-20", emptyMap()), now))
        assertFalse(NewEpisodeRules.hasNew(aired("2026-12-20").copy(type = MediaType.MOVIE), now))
    }

    @Test
    fun `tarih alani olmayan eski kayit okunur`() {
        val old = com.google.gson.Gson().fromJson(
            """{"id":1,"title":"Eski","year":"2008","overview":"","type":"TV","isInList":true,"lastAiredSeason":5,"lastAiredEpisode":16,"watchedEpisodes":{"S1_E1":1}}""",
            MediaItem::class.java
        )
        assertNull(old.lastAiredDate)
        assertFalse(NewEpisodeRules.hasNew(old, now))
    }
}
