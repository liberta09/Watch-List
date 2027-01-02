package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupListRulesTest {
    private val id = "l" + "a".repeat(19)
    private val other = "l" + "b".repeat(19)

    private fun group(id: String = this.id, owner: String = "ali", members: List<String> = listOf("ali", "bora", "cem"), items: Map<String, String?> = mapOf("TV_1" to "ali", "MOVIE_2" to "bora", "TV_3" to "cem")) = GroupList(
        id, "Korku gecesi", owner, 50, 900, "00", members.withIndex().associate { (index, uid) -> uid to GroupMember(uid.uppercase(), index.toLong()) },
        items.entries.withIndex().associate { (index, entry) -> entry.key to GroupItem("Y${entry.key}", "/a.jpg", entry.value, 100L + index) }
    )

    private fun record(vararg items: Pair<String, ListItemRecord>) = OwnListRecord("Korku gecesi", 50, 60, items = items.toMap())

    /** Yazmayı ağaca uygular; Firebase'in yaptığı gibi null siler. */
    private fun apply(tree: Map<String, Any?>, updates: Map<String, Any?>): Map<String, Any?> {
        fun put(node: Map<*, *>, path: List<String>, value: Any?): Map<String, Any?> {
            val copy = node.entries.associate { it.key.toString() to it.value }.toMutableMap()
            val next = if (path.size == 1) value else put(copy[path[0]] as? Map<*, *> ?: emptyMap<Any, Any>(), path.drop(1), value)
            if (next == null || (next as? Map<*, *>)?.isEmpty() == true) copy.remove(path[0]) else copy[path[0]] = next
            return copy
        }
        return updates.entries.fold(tree) { node, (path, value) -> put(node, path.split("/"), value) }
    }

    private fun at(tree: Map<String, Any?>, path: String): Any? = path.split("/").fold(tree as Any?) { node, key -> (node as? Map<*, *>)?.get(key) }

    @Test
    fun `ortak yapilan listenin butun yapimlari tasinir, kendi kaydi silinmis gorunur`() {
        val cloud = record("TV_1" to ListItemRecord("Bir", "/a.jpg", 70), "MOVIE_2" to ListItemRecord("İki", null, 80), "TV_9" to ListItemRecord(null, null, 90))
        val before = mapOf("users" to mapOf("ali" to mapOf("lists" to mapOf(id to mapOf("name" to "Korku gecesi", "createdAt" to 50L, "updatedAt" to 60L, "items" to mapOf("TV_1" to mapOf("title" to "Bir", "at" to 70L), "MOVIE_2" to mapOf("title" to "İki", "at" to 80L), "TV_9" to mapOf("at" to 90L)))))))
        val after = apply(before, GroupListRules.share(id, cloud, "ali", "Ali", "ab", 1000, 1000L))
        val list = GroupListRules.parse(id, at(after, "sharedLists/$id"))!!
        assertEquals(setOf("TV_1", "MOVIE_2"), list.items.keys)
        assertTrue(list.items.values.all { it.by == "ali" })
        assertEquals(mapOf("ali" to GroupMember("Ali", 1000)), list.members)
        assertEquals(listOf(70L, 80L), list.asOwnList("ali").items.map { it.at })
        assertEquals(mapOf("updatedAt" to 1000L), at(after, "users/ali/lists/$id"))
        assertEquals(1000L, at(after, "users/ali/sharedLists/$id"))
    }

    @Test
    fun `okunduktan sonra baska cihazin ekledigi yapim kendi kaydinda kalir`() {
        val before = mapOf("users" to mapOf("ali" to mapOf("lists" to mapOf(id to mapOf("name" to "K", "updatedAt" to 60L, "items" to mapOf("TV_1" to mapOf("title" to "Bir", "at" to 70L), "TV_5" to mapOf("title" to "Geç", "at" to 75L)))))))
        val after = apply(before, GroupListRules.share(id, record("TV_1" to ListItemRecord("Bir", null, 70)), "ali", "Ali", "ab", 1000, 1000L))
        assertEquals(setOf("TV_5"), (at(after, "users/ali/lists/$id/items") as Map<*, *>).keys)
    }

    @Test
    fun `ileri saatli cihazin zamanlari sunucunun saatini asmaz`() {
        val cloud = OwnListRecord("K", 5000, 6000, items = mapOf("TV_1" to ListItemRecord("Bir", null, 7000)))
        val list = GroupListRules.parse(id, GroupListRules.share(id, cloud, "ali", "Ali", "ab", 1000, 1000L)["sharedLists/$id"])!!
        assertEquals(1000L, list.createdAt)
        assertEquals(1000L, list.items.getValue("TV_1").at)
    }

    @Test
    fun `paylasim bitince liste yapimlariyla geri doner, uid kalmaz`() {
        val list = group()
        val tree = mapOf("sharedLists" to mapOf(id to "x"), "listInvites" to mapOf("dila" to mapOf(id to "x")), "users" to mapOf("ali" to mapOf("sharedLists" to mapOf(id to 1), "friends" to mapOf("invited" to mapOf(id to mapOf("dila" to true))))))
        val updates = GroupListRules.end(list, "ali", setOf("dila"), 2000)
        assertTrue("listLocks/ali/$id/00" in updates && updates["listLocks/ali/$id/00"] == null)
        val after = apply(tree, updates)
        val own = at(after, "users/ali/lists/${GroupListRules.afterSharing(id)}") as Map<*, *>
        assertEquals(list.items.keys, (own["items"] as Map<*, *>).keys)
        assertEquals("Korku gecesi", own["name"])
        assertFalse(after.toString().contains("bora") || after.toString().contains("cem") || after.toString().contains(id))
    }

    @Test
    fun `donusen listenin numarasi hep ayni ve gecerli`() {
        val next = GroupListRules.afterSharing(id)
        assertEquals(next, GroupListRules.afterSharing(id))
        assertTrue(GroupListRules.isValidId(next) && next != id && next != GroupListRules.afterSharing(other))
        assertFalse(GroupListRules.isValidId("abc"))
    }

    @Test
    fun `donusumun hicbir aninda liste iki kez gorunmez`() {
        fun own(id: String, at: Long = 1) = OwnList(id, "K", 1, at, emptyList())
        assertEquals(listOf(id), GroupListRules.merge(listOf(own(id)), emptyList(), "ali").map { it.id })
        GroupListRules.merge(listOf(own(id)), listOf(group()), "ali").let { assertEquals(listOf(id), it.map { list -> list.id }); assertTrue(it[0].group != null) }
        GroupListRules.merge(listOf(own(GroupListRules.afterSharing(id))), listOf(group()), "ali").let { assertEquals(1, it.size); assertNull(it[0].group) }
        val both = GroupListRules.merge(listOf(own(other, 2000)), listOf(group()), "bora")
        assertEquals(listOf(other, id), both.map { it.id })
        assertEquals(listOf(true, false), both.map { it.isMine })
    }

    @Test
    fun `ayrilanin adi ve uid'si listede kalmaz, ekledikleri kalir`() {
        val list = group()
        val raw = mapOf("name" to "K", "owner" to "ali", "rev" to "00", "members" to list.members.mapValues { mapOf("name" to it.value.name, "at" to 1L) }, "items" to list.items.mapValues { mapOf("title" to it.value.title, "by" to it.value.by, "at" to 1L) })
        val after = GroupListRules.parse(id, at(apply(mapOf("sharedLists" to mapOf(id to raw)), GroupListRules.leave(list, "bora")), "sharedLists/$id"))!!
        assertEquals(setOf("ali", "cem"), after.members.keys)
        assertEquals(list.items.keys, after.items.keys)
        assertNull(after.items.getValue("MOVIE_2").by)
        assertFalse(after.toString().contains("bora", ignoreCase = true))
    }

    @Test
    fun `artik uye olmayanin kalan izi temizlenir`() {
        assertEquals(mapOf("sharedLists/$id/items/TV_9/by" to null), GroupListRules.sweep(group(items = mapOf("TV_1" to "ali", "TV_9" to "gitmis", "TV_8" to null))))
        assertTrue(GroupListRules.sweep(group()).isEmpty())
    }

    @Test
    fun `yapim ekleme - var olan atlanir, sinir asilmaz, rev degisir`() {
        val updates = GroupListRules.add(group(), listOf(OwnListItem(1, MediaType.TV, "Var", null), OwnListItem(7, MediaType.TV, "Yeni", "/b.jpg")), "bora", "ff", 500, 0L)
        assertEquals(setOf("sharedLists/$id/items/TV_7", "sharedLists/$id/rev", "sharedLists/$id/updatedAt"), updates.keys)
        assertEquals("bora", (updates["sharedLists/$id/items/TV_7"] as Map<*, *>)["by"])
        val full = group(items = (1..299).associate { "TV_$it" to "ali" })
        assertEquals(1, GroupListRules.add(full, List(5) { OwnListItem(900 + it, MediaType.TV, "x", null) }, "ali", "ff", 1, 0L).keys.count { "/items/" in it })
        assertTrue(GroupListRules.add(group(), listOf(OwnListItem(1, MediaType.TV, "Var", null)), "ali", "ff", 1, 0L).isEmpty())
    }

    @Test
    fun `yapimi ekleyen veya sahibi cikarir`() {
        val list = group()
        assertTrue(GroupListRules.canRemove(list, "MOVIE_2", "bora") && GroupListRules.canRemove(list, "MOVIE_2", "ali"))
        assertFalse(GroupListRules.canRemove(list, "MOVIE_2", "cem") || GroupListRules.canRemove(list, "TV_1", "bora") || GroupListRules.canRemove(list, "TV_1", null))
    }

    @Test
    fun `bozuk kayit okunmaz, sahibi onde siralanir`() {
        assertNull(GroupListRules.parse(id, mapOf("name" to "K")))
        assertNull(GroupListRules.parse(id, null))
        assertEquals(listOf("cem", "ali"), group(owner = "cem", members = listOf("ali", "bora", "cem")).others("bora").map { it.first })
        val invites = GroupListRules.invites(mapOf(id to mapOf("from" to "a", "fromName" to "A", "listName" to "L", "at" to 5L), other to mapOf("from" to "a")))
        assertEquals(listOf(ListInvite(id, "a", "A", "L", 5)), invites)
    }

    private val ties = TieRules.Ties(
        lists = listOf(group(), group(other, owner = "bora", items = mapOf("TV_1" to "ali")), group("l" + "c".repeat(19), owner = "cem")),
        incoming = listOf(ListInvite("l1", "bora", "B", "x", 1), ListInvite("l2", "cem", "C", "y", 1)),
        sent = mapOf(id to setOf("bora", "dila"))
    )

    @Test
    fun `engelleme yalniz ikisinin arasindakileri kaldirir`() {
        val third = "l" + "c".repeat(19)
        val updates = TieRules.between("ali", "bora", ties)
        assertTrue(updates.values.all { it == null })
        assertEquals(
            setOf(
                "together/ali/bora", "listInvites/ali/l1", "listInvites/bora/$id", "users/ali/friends/invited/$id/bora", "sharedLists/$id/members/bora", "sharedLists/$id/items/MOVIE_2/by",
                "sharedLists/$other/members/ali", "sharedLists/$other/items/TV_1/by", "users/ali/sharedLists/$other"
            ), updates.keys
        )
        assertTrue(updates.keys.none { third in it })
    }

    @Test
    fun `hesap silinince sahibi olunan liste silinir, uyelikler ve davetler kalkar`() {
        val updates = TieRules.all("ali", listOf("bora", "cem"), ties.copy(unreadable = setOf("l9")), keepLists = false, time = 5)
        assertTrue(updates.values.all { it == null })
        assertTrue(updates.keys.containsAll(listOf("together/ali/bora", "together/ali/cem", "sharedLists/$id", "sharedLists/$other/members/ali", "listInvites/ali/l1", "listInvites/ali/l2", "listInvites/dila/$id", "sharedLists/l9/members/ali")))
        assertFalse("sharedLists/$other" in updates)
    }

    @Test
    fun `ozellik kapaninca sahibi olunan liste kendi listesine doner`() {
        val updates = TieRules.all("ali", emptyList(), ties, keepLists = true, time = 5)
        assertEquals("Korku gecesi", (updates["users/ali/lists/${GroupListRules.afterSharing(id)}"] as Map<*, *>)["name"])
        assertTrue("listLocks/ali/$id/00" in updates && "sharedLists/$id" in updates)
        assertEquals(1, updates.keys.count { it.startsWith("users/ali/lists/") })
    }

    @Test
    fun `ust yolu da yazilan yol duser`() {
        val updates = mapOf("users/a/friends" to null, "users/a/friends/invited/x" to null, "users/a/friendsX" to 1, "sharedLists/x/members/a" to null, "sharedLists/x/members/ab" to null)
        assertEquals(updates.keys - "users/a/friends/invited/x", TieRules.withoutNested(updates).keys)
        val wipe = TieRules.withoutNested(TieRules.all("ali", listOf("bora"), ties, false, 5) + ("users/ali/friends" to null))
        for (path in wipe.keys) assertTrue(path, wipe.keys.none { it != path && path.startsWith("$it/") })
    }

    @Test
    fun `baska cihazda ortak yapilan listede bekleyen yapimlar ayrilir`() {
        val mine = mapOf(id to record("TV_1" to ListItemRecord("Bir", null, 1), "TV_2" to ListItemRecord("Bekleyen", null, 2, pending = true), "TV_3" to ListItemRecord(null, null, 3, pending = true)), other to record("TV_4" to ListItemRecord("B", null, 4, pending = true)))
        val cloud = mapOf(id to OwnListRecord(null, 9, 9), other to record())
        assertEquals(mapOf(id to setOf("TV_2")), OwnListRules.leftovers(mine, cloud).mapValues { it.value.keys })
        assertTrue(OwnListRules.leftovers(mine, emptyMap()).isEmpty())
    }

    @Test
    fun `liste siniri ortak listeleri de sayar`() {
        val records = (1..48).associate { "l$it" to record() }
        assertTrue(OwnListRules.canCreate(records, 1))
        assertFalse(OwnListRules.canCreate(records, 2))
        assertEquals(records, OwnListRules.create(records, "yeni", "Ad", 1, others = 2))
    }

    @Test
    fun `takim rozeti uc kisilik ortak listeyle, koleksiyoncu yalniz kendi listeleriyle`() {
        fun badge(kind: BadgeKind, vararg lists: OwnList) = BadgeRules.of(emptyList(), emptyList(), lists.toList()).first { it.kind == kind }
        assertEquals(Badge(BadgeKind.CREW, 0), badge(BadgeKind.CREW, OwnList(other, "K", 1, 1, emptyList())))
        assertFalse(badge(BadgeKind.CREW, group(members = listOf("ali", "bora")).asOwnList("ali")).isEarned)
        assertTrue(badge(BadgeKind.CREW, group().asOwnList("bora")).isEarned)
        assertEquals(1, badge(BadgeKind.COLLECTOR, group().asOwnList("ali")).value)
        assertEquals(0, badge(BadgeKind.COLLECTOR, group().asOwnList("bora")).value)
    }
}
