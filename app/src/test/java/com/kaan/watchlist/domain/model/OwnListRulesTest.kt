package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnListRulesTest {
    private fun item(id: Int, type: MediaType = MediaType.TV) = OwnListItem(id, type, "Yapım $id", "/p$id.jpg")
    private fun sent(records: Map<String, OwnListRecord>) = records.mapValues { OwnListRules.settle(it.value, it.value) }
    private fun keys(records: Map<String, OwnListRecord>, id: String = "a") = OwnListRules.shown(records).first { it.id == id }.items.map { it.key }

    /** Buluta gitmiş, iki cihazın da bildiği liste. */
    private val base = sent(OwnListRules.add(OwnListRules.create(emptyMap(), "a", "Yaz", 100), "a", listOf(item(1)), 110))

    /** [mine] buluta gönderilir; cihazlar aynı hale gelir. */
    private fun push(mine: Map<String, OwnListRecord>, cloud: Map<String, OwnListRecord>) = sent(OwnListRules.receive(mine, cloud))

    @Test
    fun `ad 1 ile 40 karakterdir`() {
        assertNull(OwnListRules.cleanName("   "))
        assertEquals("Korku gecesi", OwnListRules.cleanName("  Korku   gecesi "))
        assertEquals(40, OwnListRules.cleanName("a".repeat(40))?.length)
        assertNull(OwnListRules.cleanName("a".repeat(41)))
    }

    @Test
    fun `iki cihazda ayri ayri eklenen yapimlarin ikisi de kalir`() {
        val first = OwnListRules.add(base, "a", listOf(item(2)), 200)
        val second = OwnListRules.add(base, "a", listOf(item(3, MediaType.MOVIE)), 190)
        val cloud = push(second, push(first, base))
        assertEquals(listOf("TV_1", "MOVIE_3", "TV_2"), keys(cloud))
        assertEquals(keys(cloud), keys(OwnListRules.receive(first, cloud)))
    }

    @Test
    fun `cikarilan yapim eski kayitla geri gelmez, sonradan eklenirse gelir`() {
        val removed = OwnListRules.remove(base, "a", "TV_1", 50)
        val cloud = push(removed, base)
        assertTrue(keys(cloud).isEmpty())
        assertTrue(keys(OwnListRules.receive(base, cloud)).isEmpty())
        assertTrue(keys(push(OwnListRules.add(base, "a", listOf(item(2)), 300), cloud)) == listOf("TV_2"))
        assertEquals(listOf("TV_1"), keys(OwnListRules.add(cloud, "a", listOf(item(1)), 400)))
    }

    @Test
    fun `silinen liste baska cihazda yapim eklense de adi degisse de geri gelmez`() {
        val cloud = push(OwnListRules.delete(base, "a", 120), base)
        val late = OwnListRules.rename(OwnListRules.add(base, "a", listOf(item(9)), 900), "a", "Yeni ad", 950)
        assertTrue(OwnListRules.shown(OwnListRules.receive(late, cloud)).isEmpty())
        assertTrue(OwnListRules.shown(push(OwnListRules.delete(base, "a", 120), push(late, base))).isEmpty())
        assertTrue(cloud.getValue("a").items.isEmpty())
        assertSame(cloud, OwnListRules.rename(cloud, "a", "x", 999))
    }

    @Test
    fun `yapim eklemek baska cihazda verilen adi ezmez`() {
        val renamed = push(OwnListRules.rename(base, "a", "Kış", 150), base)
        val merged = push(OwnListRules.add(base, "a", listOf(item(2)), 500), renamed)
        assertEquals("Kış", merged.getValue("a").name)
        assertEquals(listOf("TV_1", "TV_2"), keys(merged))
    }

    @Test
    fun `internetsiz kurulan liste buluttaki listelerle birlikte kalir, buluttan kalkan gonderilmis liste kalkar`() {
        val offline = OwnListRules.create(base, "b", "Korku", 130)
        assertEquals(setOf("a", "b"), OwnListRules.receive(offline, base).keys)
        assertEquals(setOf("b"), OwnListRules.receive(offline, emptyMap()).keys)
    }

    @Test
    fun `gonderim sirasinda yapilan degisiklik beklemede kalir`() {
        val sending = OwnListRules.add(base, "a", listOf(item(2)), 200).getValue("a")
        val changed = OwnListRules.add(mapOf("a" to sending), "a", listOf(item(3)), 300).getValue("a")
        val after = OwnListRules.settle(changed, sending)
        assertTrue(after.isWaiting)
        assertFalse(after.items.getValue("TV_2").pending)
        assertTrue(after.items.getValue("TV_3").pending)
    }

    @Test
    fun `en cok 50 liste ve listede 300 yapim`() {
        var lists = emptyMap<String, OwnListRecord>()
        repeat(51) { lists = OwnListRules.create(lists, "l$it", "Liste $it", it + 1L) }
        assertEquals(50, lists.size)
        lists = OwnListRules.delete(lists, "l0", 900)
        assertEquals(50, OwnListRules.shown(OwnListRules.create(lists, "yeni", "Yeni", 901)).size)
        val full = OwnListRules.add(base, "a", List(400) { item(it + 1) }, 200)
        assertEquals(300, full.getValue("a").size)
        assertEquals(300, OwnListRules.add(OwnListRules.remove(full, "a", "TV_5", 900), "a", listOf(item(998), item(999)), 950).getValue("a").size)
    }

    @Test
    fun `birlikte eklenenler verilen sirada durur, olan yapim yeniden eklenmez`() {
        val list = OwnListRules.add(base, "a", listOf(item(5), item(1), item(4), item(5)), 200)
        assertEquals(listOf("TV_1", "TV_5", "TV_4"), keys(list))
    }

    @Test
    fun `anahtar okuma`() {
        assertEquals(MediaType.TV to 1396, OwnListRules.parseKey("TV_1396"))
        assertEquals(MediaType.MOVIE to 5, OwnListRules.parseKey("MOVIE_5"))
        assertNull(OwnListRules.parseKey("KISI_5"))
        assertNull(OwnListRules.parseKey("TV_x"))
    }
}
