package com.kaan.watchlist.data.repository

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class BackupRulesTest {
    private fun media(id: Int, type: MediaType = MediaType.TV) = MediaItem(
        id = id, title = "Yapım \"$id\" ığüşöç", posterPath = "/p$id.jpg", backdropPath = null, year = "2024", overview = "", type = type,
        isInList = true, addedAt = id.toLong()
    )

    private val data = OwnerData(
        myList = listOf(
            media(1).copy(watchedEpisodes = mapOf("S1_E1" to 10L, "S1_E2" to 20L), userRating = 8, isTracked = true, isFavorite = true, genres = listOf("Dram")),
            media(2, MediaType.MOVIE).copy(isWatched = true, watchedAt = 5L),
            media(2)
        ),
        favorites = listOf(media(1).copy(isFavorite = true, userRating = 8, watchedEpisodes = mapOf("S1_E1" to 10L, "S1_E2" to 20L), isTracked = true, genres = listOf("Dram")), media(3).copy(isInList = false, isFavorite = true)),
        notes = mapOf(1 to "satır 1\nsatır 2", 9 to "sahipsiz not")
    )

    private fun read(text: String) = BackupRules.read(text)
    private fun ok(text: String) = read(text) as BackupReadResult.Ok
    private fun error(text: String) = (read(text) as BackupReadResult.Failed).error
    private val file = BackupRules.write(data, Date(0))

    @Test
    fun `yaz, oku, bos listeye ekle - kayitlar ayni`() {
        val result = ok(file)
        assertEquals(data, result.data)
        assertEquals(0, result.skipped)
        assertEquals(data, BackupRules.merge(OwnerData(), result.data))
    }

    @Test
    fun `ayni yedek ikinci kez hicbir sey degistirmez`() {
        val once = BackupRules.merge(OwnerData(listOf(media(7))), data)
        assertEquals(once, BackupRules.merge(once, data))
        assertTrue(BackupRules.summary(once, data).changesNothing)
        assertTrue(PendingSync.diff(once, BackupRules.merge(once, data)).isEmpty())
    }

    @Test
    fun `simdiki puan, not ve izleme zamani korunur, bolumler birlesir, hicbir kayit silinmez`() {
        val current = OwnerData(
            myList = listOf(media(5), media(1).copy(title = "Yeni ad", userRating = 3, watchedEpisodes = mapOf("S1_E2" to 99L, "S2_E1" to 100L))),
            notes = mapOf(1 to "benim notum")
        )
        val merged = BackupRules.merge(current, data)
        assertEquals(listOf(5, 1, 2, 2), merged.myList.map { it.id })
        val item = merged.myList[1]
        assertEquals("Yeni ad" to 3, item.title to item.userRating)
        assertEquals(mapOf("S1_E1" to 10L, "S1_E2" to 99L, "S2_E1" to 100L), item.watchedEpisodes)
        assertEquals("benim notum", merged.notes[1])
        assertEquals("sahipsiz not", merged.notes[9])
        assertEquals(PendingKind.UPDATE, PendingSync.diff(current, merged).first { it.key == "TV_1" && it.node == SyncNode.MY_LIST }.kind)
        assertTrue(PendingSync.diff(current, merged).none { it.kind == PendingKind.REMOVE })
    }

    @Test
    fun `puan yalnizca favori kaydindaysa da yedekteki puan ezmez`() {
        val current = OwnerData(favorites = listOf(media(1).copy(isInList = false, isFavorite = true, userRating = 4)))
        val merged = BackupRules.merge(current, data)
        assertEquals(4, merged.myList.first { it.id == 1 }.userRating)
        assertEquals(4, merged.favorites.first { it.id == 1 }.userRating)
        assertTrue(merged.favorites.first { it.id == 1 }.isInList)
    }

    @Test
    fun `ozet`() {
        val summary = BackupRules.summary(OwnerData(listOf(media(1))), data)
        assertEquals(BackupSummary(titles = 3, favorites = 2, notes = 2, missing = 2, changesNothing = false), summary)
    }

    @Test
    fun `bos, bozuk, yabanci ve yeni bicimli dosyalar`() {
        assertEquals(BackupError.EMPTY, error("  \n"))
        assertEquals(BackupError.CORRUPT, error(file.dropLast(40)))
        assertEquals(BackupError.CORRUPT, error("{\"format\":\"watch-list-backup\",\"version\":1}"))
        assertEquals(BackupError.FOREIGN, error("{\"a\":1}"))
        assertEquals(BackupError.FOREIGN, error("[1,2]"))
        assertEquals(BackupError.FOREIGN, error("merhaba"))
        assertEquals(BackupError.NEWER, error(file.replace("\"version\":1", "\"version\":2")))
        assertEquals(BackupError.CORRUPT, error("[".repeat(200_000)))
    }

    @Test
    fun `bozuk kayitlar atlanir, uygunsuz alanlar ayiklanir`() {
        val text = """{"format":"watch-list-backup","version":1,"favorites":[],"notes":{"x":"a","4":5,"6":"iyi"},"myList":[
            {"id":1,"type":"TV","title":"A","userRating":99,"posterPath":"http://x/y","genres":["Dram",null],"watchedEpisodes":{"S1_E1":5,"a/b":6,"S1_E2":null}},
            {"id":0,"type":"TV","title":"B"},{"id":2,"type":"KITAP","title":"C"},{"id":3,"type":"MOVIE"},"yazı",{"id":"abc","type":"TV","title":"D"}]}"""
        val result = ok(text)
        assertEquals(7, result.skipped)
        val item = result.data.myList.single()
        assertEquals(null to null, item.userRating to item.posterPath)
        assertEquals(listOf("Dram"), item.genres)
        assertEquals(mapOf("S1_E1" to 5L), item.watchedEpisodes)
        assertEquals(mapOf(6 to "iyi"), result.data.notes)
    }

    @Test
    fun `dosyada yalnizca liste bilgisi var`() {
        val root = com.google.gson.JsonParser.parseString(file).asJsonObject
        assertEquals(setOf("format", "version", "createdAt", "myList", "favorites", "notes"), root.keySet())
        assertFalse(listOf("uid", "email", "token", "sharedCodes", "deviceId").any { "\"$it\"" in file })
        assertTrue(Regex("watch-list-yedek-\\d{4}-\\d{2}-\\d{2}\\.json").matches(BackupRules.fileName(Date())))
    }

    @Test
    fun `alarmlar istege bagli bolumdedir, surum artmaz`() {
        fun alarm(id: Int, days: Int = 0) = com.kaan.watchlist.domain.model.MediaAlarm(MediaType.TV, id, "Dizi $id", episodes = true, daysBefore = days)
        val withAlarms = data.copy(alarms = mapOf("TV_1" to alarm(1), "TV_99" to alarm(99)))
        val text = BackupRules.write(withAlarms, Date())
        val root = com.google.gson.JsonParser.parseString(text).asJsonObject
        assertEquals(1, root.get("version").asInt)
        assertEquals(withAlarms.alarms, ok(text).data.alarms)
        // 1.2.2 "alarms" bölümünü hiç görmemiş gibi okur; 1.2.2 dosyasında da bölüm yoktur.
        assertEquals(ok(file).data, ok(root.apply { remove("alarms") }.toString()).data)
        assertTrue(ok(file).data.alarms.isEmpty())

        val current = OwnerData(alarms = mapOf("TV_1" to alarm(1, 7)))
        val merged = BackupRules.merge(current, withAlarms)
        assertEquals(7, merged.alarms["TV_1"]?.daysBefore)
        assertEquals(setOf("TV_1", "TV_99"), merged.alarms.keys)
        assertEquals(2, BackupRules.summary(current, withAlarms).alarms)
        assertTrue(BackupRules.summary(merged, withAlarms).changesNothing)
        assertEquals(current.alarms, BackupRules.merge(current, data).alarms)
    }
}
