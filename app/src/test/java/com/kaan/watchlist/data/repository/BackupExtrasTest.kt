package com.kaan.watchlist.data.repository

import com.google.gson.JsonParser
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.PersonAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class BackupExtrasTest {
    private fun item(id: Int, at: Long = id.toLong()) = OwnListItem(id, MediaType.TV, "Yapım \"$id\" ığüş", "/p$id.jpg", at)
    private fun own(id: String, created: Long, vararg items: OwnListItem) = OwnList(id, "Liste $id", created, created, items.toList())
    private val media = MediaItem(id = 1, title = "Bir", posterPath = null, backdropPath = null, year = "2020", overview = "", type = MediaType.TV, isInList = true, addedAt = 1)

    private val data = OwnerData(
        myList = listOf(media), goals = mapOf(2026 to 10, 2027 to 24),
        people = listOf(PersonAlarm(7, "Derya Aksoy", "/d.jpg", 5), PersonAlarm(8, "Fotosuz", null, 4)),
        lists = listOf(own("a", 100, item(1), item(2)), own("b", 200))
    )

    private fun ok(text: String) = BackupRules.read(text) as BackupReadResult.Ok

    @Test
    fun `yaz ve oku - yeni bolumler ayni, surum 1 kalir`() {
        val file = BackupRules.write(data, Date(0))
        val result = ok(file)
        assertEquals(data, result.data)
        assertEquals(0, result.skipped)
        assertEquals(1, JsonParser.parseString(file).asJsonObject.get("version").asInt)
    }

    @Test
    fun `eski yedek aynen okunur, bos bolum yazilmaz`() {
        val old = BackupRules.write(OwnerData(listOf(media)), Date(0))
        val root = JsonParser.parseString(old).asJsonObject
        assertTrue(listOf("goals", "people", "lists").none(root::has))
        val read = ok(old)
        assertEquals(OwnerData(listOf(media)), read.data)
        assertEquals(data, BackupRules.merge(data, read.data))
        assertTrue(BackupRules.summary(data, read.data).changesNothing)
    }

    @Test
    fun `eski surumun okudugu bolumler yeni yedekte degismez`() {
        val new = JsonParser.parseString(BackupRules.write(data, Date(0))).asJsonObject
        val old = JsonParser.parseString(BackupRules.write(OwnerData(data.myList), Date(0))).asJsonObject
        old.entrySet().forEach { (name, value) -> assertEquals(value, new.get(name)) }
    }

    @Test
    fun `geri yukleme olani silmez ve degistirmez`() {
        val current = OwnerData(goals = mapOf(2027 to 50), people = listOf(PersonAlarm(7, "Ad", null, 99)), lists = listOf(own("a", 100, item(3), item(1)).copy(name = "Yeni ad"), own("c", 300, item(9))))
        val merged = BackupRules.merge(current, data)
        assertEquals(mapOf(2027 to 50, 2026 to 10), merged.goals)
        assertEquals(listOf("Ad", "Fotosuz"), merged.people.map { it.name })
        assertEquals(listOf("Yeni ad", "Liste c", "Liste b"), merged.lists.map { it.name })
        assertEquals(listOf(3, 1, 2), merged.lists[0].items.map { it.id })
        assertFalse(BackupRules.summary(current, data).changesNothing)
        assertTrue(BackupRules.summary(merged, data).changesNothing)
    }

    @Test
    fun `silinip yeni numarayla geri yuklenen liste ikinci kez eklenmez`() {
        val restored = OwnerData(listOf(media), goals = data.goals, people = data.people, lists = listOf(own("yeni", 100, item(1), item(2)), own("yeni2", 200)))
        assertTrue(BackupRules.summary(restored, data).changesNothing)
    }

    @Test
    fun `sinirlar`() {
        val people = List(29) { PersonAlarm(100 + it, "K$it", null, 1) }
        assertEquals(30, BackupRules.merge(OwnerData(people = people), data).people.size)
        val lists = List(50) { own("x$it", 1000L + it) }
        assertEquals(lists, BackupRules.merge(OwnerData(lists = lists), data).lists)
        val big = own("a", 100, *Array(299) { item(1000 + it) })
        assertEquals(300, BackupRules.merge(OwnerData(lists = listOf(big)), data).lists.first { it.id == "a" }.items.size)
    }

    @Test
    fun `bozuk kayitlar atlanir`() {
        val root = JsonParser.parseString(BackupRules.write(OwnerData(listOf(media)), Date(0))).asJsonObject
        root.add("goals", JsonParser.parseString("""{"x":5,"2027":"a","2028":12,"2029":-1}"""))
        root.add("people", JsonParser.parseString("""{"0":{"name":"a"},"5":{"photo":"/x"},"6":7,"9":{"name":"Ada","photo":"http://x"}}"""))
        root.add("lists", JsonParser.parseString("""{"a":{"items":{}},"b":{"name":"  ","items":{}},"c":{"name":"Tamam","createdAt":3,"items":{"TV_0":{"title":"z"},"TV_4":{"title":"Dört"},"kötü":1}},"d":[]}"""))
        val result = ok(root.toString())
        assertEquals(mapOf(2028 to 12), result.data.goals)
        assertEquals(listOf(PersonAlarm(9, "Ada", null, 0)), result.data.people)
        assertEquals(listOf("c" to listOf(4)), result.data.lists.map { list -> list.id to list.items.map { it.id } })
        assertEquals(3 + 3 + 3, result.skipped)
    }
}
