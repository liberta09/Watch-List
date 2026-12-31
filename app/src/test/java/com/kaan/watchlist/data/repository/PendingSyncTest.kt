package com.kaan.watchlist.data.repository

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.kaan.watchlist.domain.model.Airing
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaListRules
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.UndoRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingSyncTest {

    private fun media(id: Int, type: MediaType = MediaType.TV, title: String = "$type $id") = MediaItem(
        id = id, title = title, posterPath = "/p$id", backdropPath = null, year = "2024", overview = "", type = type,
        isInList = true, addedAt = id.toLong()
    )

    /** Sunucu: transaction gibi, her yazmada güncel değer okunur ve değişiklikler ona uygulanır. */
    private class Cloud {
        val nodes = mutableMapOf<SyncNode, JsonElement?>()
        fun commit(node: SyncNode, changes: List<PendingChange>) {
            // Firebase'e gidip gelen değer: boş liste saklanmaz, sayılar Long / Double olur.
            nodes[node] = PendingSync.apply(node, nodes[node], changes)?.let { Gson().toJsonTree(PendingSync.toPlain(it)) }
        }
        fun items(node: SyncNode = SyncNode.MY_LIST) = PendingSync.toItems(nodes[node])
        fun ids(node: SyncNode = SyncNode.MY_LIST) = items(node).map { it.id }
    }

    /** Bir cihazdaki hesap: MediaRepository'nin kaydetme, gönderme ve alma adımları. */
    private class Device(val cloud: Cloud) {
        var data = OwnerData()
        var queue = PendingQueue()
        private var recorded = data

        fun change(edit: (OwnerData) -> OwnerData) {
            data = edit(data)
            queue = PendingSync.enqueue(queue, PendingSync.diff(recorded, data))
            recorded = data
        }

        fun changeList(edit: (List<MediaItem>) -> List<MediaItem>) = change { it.copy(myList = edit(it.myList)) }

        fun setAlarm(alarm: MediaAlarm) = change { it.copy(alarms = it.alarms + (alarm.key to alarm)) }
        fun removeAlarm(key: String) = change { it.copy(alarms = it.alarms - key) }

        /** İlk açılıştaki kendiliğinden kurulum. */
        fun seed(vararg alarms: MediaAlarm) {
            val missing = alarms.associateBy { it.key }.filterKeys { it !in data.alarms }
            data = data.copy(alarms = data.alarms + missing)
            queue = PendingSync.enqueue(queue, PendingSync.seedAlarms(missing, 5))
            recorded = data
        }

        fun changeItem(id: Int, edit: (MediaItem) -> MediaItem) =
            changeList { MediaListRules.update(it, id, MediaType.TV, edit) }

        fun receive() {
            data = OwnerData(
                PendingSync.toItems(shown(SyncNode.MY_LIST)),
                PendingSync.toItems(shown(SyncNode.FAVORITES)),
                PendingSync.toNotes(shown(SyncNode.NOTES)),
                AlarmRecords.fromJson(shown(SyncNode.ALARMS))
            )
            recorded = data
        }

        private fun shown(node: SyncNode) = PendingSync.apply(node, cloud.nodes[node], queue.of(node))

        fun send() = SyncNode.entries.forEach { node ->
            val changes = queue.of(node)
            if (changes.isNotEmpty()) {
                cloud.commit(node, changes)
                queue = PendingSync.confirm(queue, node, changes.maxOf { it.seq })
            }
        }

        fun sync() { send(); receive() }

        /** Uygulama kapanıp açıldı: kuyruk ve liste cihazdaki kayıttan okunur. */
        fun restart() {
            queue = Gson().fromJson(Gson().toJson(queue), PendingQueue::class.java)
        }
    }

    private fun MediaItem.watch(vararg episodes: Pair<String, Long>) =
        copy(watchedEpisodes = watchedEpisodes + episodes)

    private fun MediaItem.episodeKeys(): Set<String> = watchedEpisodes.keys

    private fun twoDevices(vararg items: MediaItem): Triple<Cloud, Device, Device> {
        val cloud = Cloud()
        val a = Device(cloud)
        val b = Device(cloud)
        a.changeList { it + items }
        a.sync()
        b.receive()
        return Triple(cloud, a, b)
    }

    // --- İki cihaz ---

    @Test
    fun `iki cihaz ayri film ekler, ikisi de kalir`() {
        val (cloud, a, b) = twoDevices(media(1))
        a.changeList { it + media(2, MediaType.MOVIE) }
        b.changeList { it + media(3, MediaType.MOVIE) }
        a.sync(); b.sync(); a.receive()
        assertEquals(listOf(1, 2, 3), cloud.ids())
        assertEquals(setOf(1, 2, 3), a.data.myList.map { it.id }.toSet())
        assertEquals(setOf(1, 2, 3), b.data.myList.map { it.id }.toSet())
    }

    @Test
    fun `biri siler biri gunceller, silinen geri gelmez`() {
        for (deleteFirst in listOf(true, false)) {
            val (cloud, a, b) = twoDevices(media(1), media(2))
            a.changeList { MediaListRules.remove(it, media(1)) }
            b.changeItem(1) { it.copy(userRating = 9) }
            if (deleteFirst) { a.sync(); b.sync() } else { b.sync(); a.sync() }
            a.receive(); b.receive()
            assertEquals(listOf(2), cloud.ids())
            assertEquals(listOf(2), a.data.myList.map { it.id })
            assertEquals(listOf(2), b.data.myList.map { it.id })
        }
    }

    @Test
    fun `internetsiz ekleme uygulama kapansa da baglaninca gider`() {
        val (cloud, a, b) = twoDevices(media(1))
        a.changeList { it + media(5) }
        a.change { it.copy(notes = mapOf(5 to "sonra bak")) }
        a.restart()
        b.changeList { it + media(6) }
        b.sync()
        assertEquals(listOf(1, 6), cloud.ids())
        a.sync()
        assertEquals(listOf(1, 6, 5), cloud.ids())
        assertEquals("sonra bak", PendingSync.toNotes(cloud.nodes[SyncNode.NOTES])[5])
        assertTrue(a.queue.changes.isEmpty())
    }

    @Test
    fun `bulut listesi inmeden eklenen, inen listeyi ezmez ve kaybolmaz`() {
        val (cloud, _, _) = twoDevices(media(1), media(2))
        val fresh = Device(cloud)
        fresh.changeList { it + media(3) }
        fresh.receive()
        assertEquals(listOf(1, 2, 3), fresh.data.myList.map { it.id })
        fresh.send()
        assertEquals(listOf(1, 2, 3), cloud.ids())
    }

    @Test
    fun `ayni dizide ayri bolumler birlesir`() {
        val (cloud, a, b) = twoDevices(media(1).watch("S1_E1" to 10L))
        a.changeItem(1) { it.watch("S1_E2" to 20L).copy(lastWatchedSeason = 1, lastWatchedEpisode = 2) }
        b.changeItem(1) { it.watch("S1_E3" to 30L) }
        a.sync(); b.sync()
        assertEquals(setOf("S1_E1", "S1_E2", "S1_E3"), cloud.items().single().episodeKeys())
    }

    @Test
    fun `izlenmedi yapilan bolum kalkar, digerinin isaretledigi kalir`() {
        val (cloud, a, b) = twoDevices(media(1).watch("S1_E1" to 10L, "S1_E2" to 11L))
        a.changeItem(1) { it.copy(watchedEpisodes = it.watchedEpisodes - "S1_E1") }
        b.changeItem(1) { it.watch("S1_E3" to 30L) }
        b.sync(); a.sync()
        assertEquals(setOf("S1_E2", "S1_E3"), cloud.items().single().episodeKeys())
    }

    @Test
    fun `son bolum de izlenmedi yapilinca alan bosalir`() {
        val (cloud, a, _) = twoDevices(media(1).watch("S1_E1" to 10L).copy(isWatched = true, watchedAt = 5L))
        a.changeItem(1) { it.copy(watchedEpisodes = emptyMap(), isWatched = false, watchedAt = null) }
        a.sync()
        val record = cloud.items().single()
        assertTrue(record.episodeKeys().isEmpty())
        assertFalse(record.isWatched)
        assertNull(record.watchedAt)
    }

    @Test
    fun `ikisi de ayni yapimi eklerse tek kayit kalir ve bilgi kaybolmaz`() {
        val cloud = Cloud()
        val a = Device(cloud)
        val b = Device(cloud)
        a.changeList { it + media(1).watch("S1_E1" to 1L).copy(userRating = 8) }
        b.changeList { it + media(1).watch("S1_E2" to 2L) }
        a.sync(); b.sync()
        val record = cloud.items().single()
        assertEquals(setOf("S1_E1", "S1_E2"), record.episodeKeys())
        assertEquals(8, record.userRating)
    }

    @Test
    fun `ayni idli film ve dizi karismaz`() {
        val (cloud, a, b) = twoDevices(media(7, MediaType.TV), media(7, MediaType.MOVIE))
        a.changeList { MediaListRules.remove(it, media(7, MediaType.MOVIE)) }
        b.changeItem(7) { it.copy(userRating = 6) }
        a.sync(); b.sync()
        assertEquals(MediaType.TV to 6, cloud.items().single().let { it.type to it.userRating })
    }

    // --- Silme ve geri alma ---

    @Test
    fun `gonderilmeden geri alinan silme iz birakmaz`() {
        val (cloud, a, b) = twoDevices(media(1).copy(userRating = 9), media(2))
        val record = UndoRules.capture(a.data.myList, a.data.notes, 1, MediaType.TV)!!
        a.changeList { MediaListRules.remove(it, media(1)) }
        b.changeItem(1) { it.watch("S1_E4" to 4L) }
        b.sync()
        a.change { it.copy(myList = UndoRules.restore(it.myList, it.favorites, it.notes, record).myList) }
        assertTrue(a.queue.changes.isEmpty())
        a.sync()
        assertEquals(setOf("S1_E4"), cloud.items().first { it.id == 1 }.episodeKeys())
        assertEquals(9, cloud.items().first { it.id == 1 }.userRating)
    }

    @Test
    fun `gonderildikten sonra geri alinan kayit eski yerine tam doner`() {
        val (cloud, a, _) = twoDevices(media(1).copy(userRating = 9).watch("S1_E1" to 1L), media(2))
        val record = UndoRules.capture(a.data.myList, a.data.notes, 1, MediaType.TV)!!
        a.changeList { MediaListRules.remove(it, media(1)) }
        a.sync()
        assertEquals(listOf(2), cloud.ids())
        a.change { it.copy(myList = UndoRules.restore(it.myList, it.favorites, it.notes, record).myList) }
        a.sync()
        assertEquals(listOf(1, 2), cloud.ids())
        assertEquals(9, cloud.items().first().userRating)
    }

    @Test
    fun `silinip yeniden eklenen yapim eski puan ve bolumleriyle donmez`() {
        val (cloud, a, _) = twoDevices(media(1).copy(userRating = 3).watch("S1_E1" to 1L))
        a.changeList { MediaListRules.remove(it, media(1)) }
        a.changeList { it + media(1).copy(addedAt = 99L) }
        a.sync()
        val record = cloud.items().single()
        assertNull(record.userRating)
        assertTrue(record.episodeKeys().isEmpty())
    }

    @Test
    fun `silinen son kayit digerinde yeniden yuklenmez`() {
        val (cloud, a, b) = twoDevices(media(1))
        a.changeList { emptyList() }
        a.sync(); b.sync()
        assertNull(cloud.nodes[SyncNode.MY_LIST])
        assertTrue(b.data.myList.isEmpty())
    }

    // --- Yazma sürerken ---

    @Test
    fun `yazma surerken yapilan degisiklik onayla dusmez`() {
        val (cloud, a, _) = twoDevices(media(1))
        a.changeItem(1) { it.copy(userRating = 5) }
        val sending = a.queue.of(SyncNode.MY_LIST)
        val sealed = sending.maxOf { it.seq }
        val edited = a.data.copy(myList = a.data.myList.map { it.copy(userRating = 10) })
        var queue = PendingSync.enqueue(a.queue, PendingSync.diff(a.data, edited)) { sealed }
        cloud.commit(SyncNode.MY_LIST, sending)
        queue = PendingSync.confirm(queue, SyncNode.MY_LIST, sealed)
        assertEquals(1, queue.changes.size)
        cloud.commit(SyncNode.MY_LIST, queue.changes)
        assertEquals(10, cloud.items().single().userRating)
    }

    @Test
    fun `yaniti kaybolan yazma tekrarlaninca sonuc degismez`() {
        val (cloud, a, _) = twoDevices(media(1), media(2))
        a.changeItem(1) { it.watch("S2_E1" to 7L).copy(userRating = 4) }
        a.changeList { MediaListRules.remove(it, media(2)) + media(3) }
        val changes = a.queue.of(SyncNode.MY_LIST)
        cloud.commit(SyncNode.MY_LIST, changes)
        val once = cloud.nodes[SyncNode.MY_LIST]
        cloud.commit(SyncNode.MY_LIST, changes)
        assertEquals(once, cloud.nodes[SyncNode.MY_LIST])
    }

    @Test
    fun `transaction once bos sonra gercek listeyle cagrilinca liste ezilmez`() {
        val (cloud, a, _) = twoDevices(media(1), media(2))
        a.changeList { it + media(3) }
        val changes = a.queue.of(SyncNode.MY_LIST)
        PendingSync.apply(SyncNode.MY_LIST, null, changes) // sunucu bu denemeyi reddeder
        val result = PendingSync.apply(SyncNode.MY_LIST, cloud.nodes[SyncNode.MY_LIST], changes)
        assertEquals(listOf(1, 2, 3), PendingSync.toItems(result).map { it.id })
    }

    // --- Hesaplar ve boş bulut ---

    @Test
    fun `hesap degisince bekleyenler digerine gecmez`() {
        val cloudA = Cloud()
        val cloudB = Cloud()
        val onA = Device(cloudA)
        val onB = Device(cloudB)
        onA.changeList { it + media(1) }
        onB.changeList { it + media(2) }
        onB.sync()
        assertEquals(listOf(2), cloudB.ids())
        assertTrue(cloudA.ids().isEmpty())
        assertEquals(1, onA.queue.changes.size)
        onA.sync()
        assertEquals(listOf(1), cloudA.ids())
        assertEquals(listOf(2), cloudB.ids())
    }

    @Test
    fun `bos buluta ilk yukleme butun yerel kayitlari ekler`() {
        val local = OwnerData(listOf(media(1), media(2)), listOf(media(2)), mapOf(2 to "not"))
        var queue = PendingQueue()
        val cloud = Cloud()
        for (node in SyncNode.entries) {
            queue = PendingSync.enqueue(queue, PendingSync.localOnly(node, local, null, queue))
            cloud.commit(node, queue.of(node))
        }
        assertEquals(listOf(1, 2), cloud.ids())
        assertEquals(listOf(2), cloud.ids(SyncNode.FAVORITES))
        assertEquals(mapOf(2 to "not"), PendingSync.toNotes(cloud.nodes[SyncNode.NOTES]))
    }

    @Test
    fun `bos bulutta guncelleme kayit uydurmaz`() {
        val change = PendingSync.diff(OwnerData(listOf(media(1))), OwnerData(listOf(media(1).copy(userRating = 2))))
        assertNull(PendingSync.apply(SyncNode.MY_LIST, null, change))
    }

    @Test
    fun `ilk inişte yalnizca cihazda duranlar eklenir`() {
        val (cloud, _, _) = twoDevices(media(1))
        val local = OwnerData(listOf(media(1).copy(userRating = 1), media(9)))
        val changes = PendingSync.localOnly(SyncNode.MY_LIST, local, cloud.nodes[SyncNode.MY_LIST], PendingQueue())
        assertEquals(listOf("TV_9"), changes.map { it.key })
    }

    // --- Biçim ---

    @Test
    fun `dokunulmayan kayit ve taninmayan alanlar aynen kalir`() {
        val cloud = JsonParser.parseString(
            """[{"id":1,"type":"TV","title":"Eski","isInList":true,"gelecekAlan":"x","voteAverage":8.5},null,{"id":2,"type":"MOVIE","title":"Film","yeni":{"a":1}}]"""
        )
        val before = PendingSync.toItems(cloud)
        val after = MediaListRules.update(before, 1, MediaType.TV) { it.copy(userRating = 7) }
        val result = PendingSync.apply(SyncNode.MY_LIST, cloud, PendingSync.diff(OwnerData(before), OwnerData(after)))!!.asJsonArray
        assertEquals(2, result.size())
        assertEquals("x", result[0].asJsonObject.get("gelecekAlan").asString)
        assertEquals(7, result[0].asJsonObject.get("userRating").asInt)
        assertEquals(cloud.asJsonArray[2], result[1])
    }

    @Test
    fun `sayi anahtarli nesne olarak gelen liste okunur`() {
        val cloud = JsonParser.parseString("""{"10":{"id":10,"type":"TV","title":"B"},"2":{"id":2,"type":"TV","title":"A"}}""")
        assertEquals(listOf(2, 10), PendingSync.toItems(cloud).map { it.id })
    }

    @Test
    fun `kayit bicimi eski surumun yazdigiyla ayni`() {
        val record = PendingSync.toRecord(media(1).copy(isFavorite = true, genres = listOf("Dram")))
        assertEquals("TV", record.get("type").asString)
        assertTrue(record.get("isFavorite").asBoolean)
        assertTrue(record.get("isInList").asBoolean)
        assertFalse(record.get("isWatched").asBoolean)
        assertFalse(record.has("cast"))
        assertFalse(record.has("userRating"))
        assertFalse(record.has("isTracked"))
        assertEquals(listOf("Dram"), PendingSync.toPlain(record).let { (it as Map<*, *>)["genres"] })
    }

    @Test
    fun `eski alan adlari yeni degeri golgelemez`() {
        val cloud = JsonParser.parseString("""[{"id":1,"type":"MOVIE","title":"Film","favorite":true,"watched":false}]""")
        val before = PendingSync.toItems(cloud)
        val changes = PendingSync.diff(OwnerData(before), OwnerData(before.map { it.copy(isWatched = true) }))
        val record = PendingSync.apply(SyncNode.MY_LIST, cloud, changes)!!.asJsonArray[0].asJsonObject
        assertFalse(record.has("watched"))
        val item = PendingSync.toItems(PendingSync.apply(SyncNode.MY_LIST, cloud, changes)).single()
        assertTrue(item.isWatched && item.isFavorite)
    }

    @Test
    fun `eski kalmis yerel listeye bekleyenler acilista uygulanir`() {
        val stale = OwnerData(listOf(media(1), media(2)))
        val now = OwnerData(listOf(media(2).copy(userRating = 8), media(3)), notes = mapOf(3 to "n"))
        val queue = PendingSync.enqueue(PendingQueue(), PendingSync.diff(stale, now))
        assertEquals(now, PendingSync.applyTo(stale, queue))
        assertEquals(now, PendingSync.applyTo(now, queue))
    }

    @Test
    fun `degisiklik yoksa kuyruga bir sey girmez`() {
        val data = OwnerData(listOf(media(1)), listOf(media(1)), mapOf(1 to "a"))
        assertTrue(PendingSync.diff(data, data.copy(myList = data.myList.map { it.copy() })).isEmpty())
    }

    // --- Alarmlar ---

    private fun alarm(id: Int, type: MediaType = MediaType.TV) = MediaAlarm(
        type = type, id = id, title = "Yapım $id", posterPath = "/p$id.jpg", episodes = true, seasons = true, daysBefore = 1,
        createdAt = 1_798_000_000_000, known = AlarmInfo(next = Airing(2, 5, "2027-01-04"), status = "Returning Series")
    )

    @Test
    fun `alarm bulutta anahtarli durur ve oldugu gibi geri okunur`() {
        val cloud = Cloud()
        val a = Device(cloud)
        a.setAlarm(alarm(1396))
        a.sync()
        assertEquals(setOf("TV_1396"), cloud.nodes[SyncNode.ALARMS]!!.asJsonObject.keySet())
        assertEquals(mapOf("TV_1396" to alarm(1396)), a.data.alarms)
        assertNull(cloud.nodes[SyncNode.MY_LIST])
    }

    @Test
    fun `iki cihaz alarm kurar ve kaldirir, internetsiz degisiklik sonra gider`() {
        val cloud = Cloud()
        val a = Device(cloud)
        val b = Device(cloud)
        a.setAlarm(alarm(1)); a.sync(); b.receive()
        b.setAlarm(alarm(2, MediaType.MOVIE))
        b.restart()
        a.setAlarm(alarm(3)); a.removeAlarm("TV_1"); a.sync()
        b.sync(); a.receive()
        assertEquals(setOf("MOVIE_2", "TV_3"), a.data.alarms.keys)
        assertEquals(a.data.alarms, b.data.alarms)
    }

    @Test
    fun `alarm kaldirilip geri alininca buluta bir sey yazilmaz`() {
        val a = Device(Cloud())
        a.setAlarm(alarm(1)); a.sync()
        a.removeAlarm("TV_1")
        a.setAlarm(alarm(1))
        assertTrue(a.queue.changes.isEmpty())
    }

    @Test
    fun `ilk kurulum ikinci cihazda kapatilan alarmi geri acmaz`() {
        val cloud = Cloud()
        val a = Device(cloud)
        val b = Device(cloud)
        a.seed(alarm(1), alarm(2)); a.sync()
        a.removeAlarm("TV_1"); a.sync()
        assertTrue(PendingSync.isSeeded(cloud.nodes[SyncNode.ALARMS]))
        // b bulutu görmeden aynı kurulumu denese bile sunucu kabul etmez.
        b.seed(alarm(1), alarm(2)); b.restart(); b.sync()
        assertEquals(setOf("TV_2"), b.data.alarms.keys)
        // Bütün alarmlar kapansa da iş yapılmış sayılır.
        a.receive(); a.removeAlarm("TV_2"); a.sync()
        assertTrue(PendingSync.isSeeded(cloud.nodes[SyncNode.ALARMS]))
        assertTrue(a.data.alarms.isEmpty())
    }

    @Test
    fun `ilk kurulum gonderilmeden kapatilan alarm kapali kalir`() {
        val cloud = Cloud()
        val a = Device(cloud)
        a.seed(alarm(1), alarm(2))
        a.removeAlarm("TV_1")
        a.sync()
        assertEquals(setOf("TV_2"), a.data.alarms.keys)
    }

    @Test
    fun `ilk kurulum kullanicinin kendi kurdugu alarmin ustune yazmaz`() {
        val cloud = Cloud()
        val a = Device(cloud)
        val b = Device(cloud)
        a.setAlarm(alarm(1).copy(daysBefore = 7)); a.sync()
        b.seed(alarm(1)); b.sync()
        assertEquals(7, b.data.alarms["TV_1"]?.daysBefore)
    }

    @Test
    fun `bozuk alarm kaydi atlanir`() {
        val json = com.google.gson.JsonParser.parseString(
            """{"_seeded":{"at":1},"TV_1":"x","TV_2":{"type":"TV","id":3,"episodes":true},"KITAP_4":{"type":"KITAP","id":4},
            "TV_5":{"type":"TV","id":5,"title":"A","episodes":true,"daysBefore":99,"known":{"next":{"season":1}}},"TV_6":{"type":"TV","id":6}}"""
        )
        val alarm = AlarmRecords.fromJson(json).values.single()
        assertEquals(5 to 0, alarm.id to alarm.daysBefore)
        assertNull(alarm.known.next)
    }

    @Test
    fun `cihazda duran alarm ilk inen buluta eklenir`() {
        val local = OwnerData(alarms = mapOf("TV_1" to alarm(1), "TV_2" to alarm(2)))
        val cloud = AlarmRecords.toJson(mapOf("TV_1" to alarm(1).copy(daysBefore = 7)))
        assertEquals(listOf("TV_2"), PendingSync.localOnly(SyncNode.ALARMS, local, cloud, PendingQueue()).map { it.key })
    }
}
