package com.kaan.watchlist.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.findMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalOwnerRulesTest {

    private val gson = Gson()

    private fun item(id: Int, type: MediaType = MediaType.MOVIE, rating: Int? = null, watched: Boolean = false) = MediaItem(
        id = id, title = "$type $id", posterPath = null, backdropPath = null, year = "2024", overview = "",
        type = type, isInList = true, isWatched = watched, userRating = rating
    )

    /** SharedPreferences yerine geçen kayıt; sahip değişimi uygulamadaki gibi plan üzerinden yazılır. */
    private inner class Store(val values: MutableMap<String, String> = mutableMapOf()) {
        fun switchTo(uid: String?) = LocalOwnerRules.switchPlan({ values[it] }, LocalOwnerRules.ownerOf(uid))
            .also { values.putAll(it) }

        fun save(vararg items: MediaItem) {
            values["my_list"] = gson.toJson(items.toList())
        }

        fun ids(key: String = "my_list"): List<Int> {
            val type = object : TypeToken<List<MediaItem>>() {}.type
            return gson.fromJson<List<MediaItem>>(values[key] ?: "[]", type).map { it.id }
        }
    }

    @Test
    fun `A hesabindan cikip bos B hesabina girince B bos kalir`() {
        val store = Store()
        store.switchTo("A")
        store.save(item(1), item(2), item(3))
        store.values["favorites"] = gson.toJson(listOf(item(1)))
        store.values["notes"] = """{"1":"not"}"""

        store.switchTo(null)
        assertTrue(store.ids().isEmpty())
        store.switchTo("B")

        assertEquals("B", store.values["local_owner"])
        assertTrue(store.ids().isEmpty())
        assertTrue(store.ids("favorites").isEmpty())
        assertEquals("{}", store.values["notes"])
    }

    @Test
    fun `A hesabina geri donunce listesi, favorileri ve notlari gelir`() {
        val store = Store()
        store.switchTo("A")
        store.save(item(1), item(2), item(3))
        store.values["favorites"] = gson.toJson(listOf(item(1)))
        store.values["notes"] = """{"1":"not"}"""
        store.switchTo(null)
        store.switchTo("B")
        store.save(item(9))
        store.switchTo(null)
        store.switchTo("A")

        assertEquals(listOf(1, 2, 3), store.ids())
        assertEquals(listOf(1), store.ids("favorites"))
        assertEquals("""{"1":"not"}""", store.values["notes"])
        assertEquals(listOf(9), store.ids("my_list_B"))
    }

    @Test
    fun `local_owner olmayan eski kurulumda acik hesap sahip olur ve veri korunur`() {
        val store = Store()
        store.save(item(1), item(2))
        val plan = store.switchTo("A")

        assertEquals("A", store.values["local_owner"])
        assertEquals(listOf(1, 2), store.ids())
        assertFalse(plan.containsKey("my_list"))
        // Eski kurulumun yerel verisi buluttan inmişti; yazma davranışı önceki sürümle aynı kalır.
        assertEquals("true", store.values[LocalOwnerRules.cloudSyncedKey("A")])
    }

    @Test
    fun `local_owner olmayan eski kurulumda hesap yoksa veri misafirin olur ve kaybolmaz`() {
        val store = Store()
        store.save(item(1), item(2))
        store.switchTo(null)
        assertEquals("guest", store.values["local_owner"])
        assertEquals(listOf(1, 2), store.ids())

        store.switchTo("B")
        assertTrue(store.ids().isEmpty())
        assertEquals(listOf(1, 2), store.ids("my_list_guest"))
        store.switchTo(null)
        assertEquals(listOf(1, 2), store.ids())
    }

    @Test
    fun `sahip ayniysa hicbir sey yazilmaz ve yeni hesap bulutla esitlenmis sayilmaz`() {
        val store = Store()
        store.switchTo(null)
        store.switchTo("B")
        assertNull(store.values[LocalOwnerRules.cloudSyncedKey("B")])
        assertTrue(store.switchTo("B").isEmpty())
    }

    @Test
    fun `misafir birlestirmede hesaptaki puan ve not ezilmez, eksikler eklenir`() {
        val account = OwnerData(
            myList = listOf(item(1, rating = 9, watched = true)),
            favorites = listOf(item(2, rating = 8).copy(isInList = false, isFavorite = true)),
            notes = mapOf(1 to "hesap notu")
        )
        val guest = OwnerData(
            myList = listOf(item(1, rating = 3), item(2, rating = 1), item(1, MediaType.TV), item(5, rating = 7)),
            favorites = listOf(item(1, rating = 3)),
            notes = mapOf(1 to "misafir notu", 5 to "yeni not")
        )

        val merged = GuestMergeRules.merge(account, guest)

        assertEquals(4, merged.myList.size)
        val first = merged.myList.findMedia(1, MediaType.MOVIE)!!
        assertEquals(9, first.userRating)
        assertTrue(first.isWatched)
        assertTrue(first.isFavorite)
        assertEquals(8, merged.myList.findMedia(2, MediaType.MOVIE)!!.userRating)
        assertEquals(7, merged.myList.findMedia(5, MediaType.MOVIE)!!.userRating)
        assertTrue(merged.myList.any { it.id == 1 && it.type == MediaType.TV })
        assertEquals(9, merged.favorites.findMedia(1, MediaType.MOVIE)!!.userRating)
        assertTrue(merged.favorites.findMedia(2, MediaType.MOVIE)!!.isInList)
        assertEquals(mapOf(1 to "hesap notu", 5 to "yeni not"), merged.notes)
        assertEquals(merged, GuestMergeRules.merge(merged, guest))
    }

    @Test
    fun `eklenmis misafir verisi ikinci kez sorulmaz, yeni kayit sorulur`() {
        val guest = OwnerData(listOf(item(1)), listOf(item(1)), mapOf(1 to "not"))
        val merged = GuestMergeRules.keys(guest)
        assertTrue(GuestMergeRules.pending(guest, merged).isEmpty)

        val more = guest.copy(myList = guest.myList + item(1, MediaType.TV))
        assertEquals(listOf(item(1, MediaType.TV)), GuestMergeRules.pending(more, merged).myList)
    }

    @Test
    fun `Trakt yalnizca sahibi acikken kullanilir, baska hesap girince kesilir`() {
        assertTrue(LocalOwnerRules.canUseTrakt("A", "A"))
        assertFalse(LocalOwnerRules.canUseTrakt("A", null))
        assertFalse(LocalOwnerRules.canUseTrakt("A", "B"))
        assertFalse(LocalOwnerRules.canUseTrakt(null, null))
        assertFalse(LocalOwnerRules.canUseTrakt("guest", null))
        assertFalse(LocalOwnerRules.shouldDisconnectTrakt("A", null))
        assertFalse(LocalOwnerRules.shouldDisconnectTrakt("A", "A"))
        assertTrue(LocalOwnerRules.shouldDisconnectTrakt("A", "B"))
    }

    @Test
    fun `otomatik yazma yalnizca liste bu oturumda inmisse yapilir`() {
        assertTrue(LocalOwnerRules.canAutoWrite("A", "A", loadedThisSession = true))
        assertFalse(LocalOwnerRules.canAutoWrite("A", "A", loadedThisSession = false))
        // Oturum yoksa veya yerel veri başka hesabınsa hiç yazılmaz.
        assertFalse(LocalOwnerRules.canAutoWrite(null, null, loadedThisSession = true))
        assertFalse(LocalOwnerRules.canAutoWrite("A", "B", loadedThisSession = true))
        assertFalse(LocalOwnerRules.canAutoWrite("A", LocalOwnerRules.GUEST, loadedThisSession = true))
    }

    @Test
    fun `alarmlar hesapla birlikte degisir ve misafirden eklenir`() {
        val prefs = mapOf("local_owner" to "u1", "alarms" to "{1}", "alarms_u2" to "{2}")
        val plan = LocalOwnerRules.switchPlan(prefs::get, "u2")
        assertEquals("{1}" to "{2}", plan["alarms_u1"] to plan["alarms"])
        assertTrue("alarms_u1" in AccountKeys.of("u1") && "cloud_seen_alarms_u1" in AccountKeys.of("u1"))

        fun alarm(days: Int) = com.kaan.watchlist.domain.model.MediaAlarm(MediaType.TV, 1, "A", episodes = true, daysBefore = days)
        val merged = GuestMergeRules.merge(OwnerData(alarms = mapOf("TV_1" to alarm(1))), OwnerData(alarms = mapOf("TV_1" to alarm(7), "TV_2" to alarm(7))))
        assertEquals(1, merged.alarms["TV_1"]?.daysBefore)
        assertEquals(setOf("TV_1", "TV_2"), merged.alarms.keys)
    }
}
