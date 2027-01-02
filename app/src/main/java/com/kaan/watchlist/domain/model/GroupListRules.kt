package com.kaan.watchlist.domain.model

import com.kaan.watchlist.domain.friends.RoundRules
import com.kaan.watchlist.domain.friends.SocialCopyRules
import com.kaan.watchlist.domain.friends.SocialKeys
import java.security.MessageDigest

data class GroupMember(val name: String, val at: Long)

/** [by]: ekleyenin uid'si; ekleyen listeden ayrıldıysa null. */
data class GroupItem(val title: String, val poster: String?, val by: String?, val at: Long)

/** Ortak liste: sharedLists/{id}. Kimin izlediği burada hiç bulunmaz. */
data class GroupList(
    val id: String,
    val name: String,
    val owner: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Yapımların her değişikliğinde değişen iz; paylaşımı bitirirken listenin son halinin görüldüğünü kanıtlar. */
    val rev: String,
    val members: Map<String, GroupMember>,
    val items: Map<String, GroupItem>
) {
    /** Kullanıcı dışındakiler, katılma sırasıyla; sahibi önde. */
    fun others(me: String?): List<Pair<String, GroupMember>> = members.toList().filter { it.first != me }.sortedWith(compareBy({ it.first != owner }, { it.second.at }, { it.first }))

    fun asOwnList(me: String?): OwnList = OwnList(
        id, name, createdAt, updatedAt,
        items.mapNotNull { (key, item) -> SocialKeys.parse(key)?.let { (number, type) -> OwnListItem(number, type, item.title, item.poster, item.at) } }.sortedWith(compareBy({ it.at }, { it.key })),
        group = this, isMine = owner == me
    )
}

data class ListInvite(val id: String, val from: String, val fromName: String, val listName: String, val at: Long)

/** Kuralların sayamadığı sınırlar ve kökten tek yazmada gönderilecek değişiklikler. Android'siz, birim testli. */
object GroupListRules {
    const val MAX_MEMBERS = 10
    private val ID = Regex("l[0-9a-f]{19}")

    fun isValidId(id: String): Boolean = ID.matches(id)

    fun parse(id: String, raw: Any?): GroupList? {
        val map = raw as? Map<*, *> ?: return null
        val members = (map["members"] as? Map<*, *>).orEmpty().mapNotNull { (uid, value) ->
            val member = value as? Map<*, *> ?: return@mapNotNull null
            uid.toString() to GroupMember(member["name"] as? String ?: return@mapNotNull null, number(member["at"]) ?: 0)
        }.toMap()
        val items = (map["items"] as? Map<*, *>).orEmpty().mapNotNull { (key, value) ->
            val item = value as? Map<*, *> ?: return@mapNotNull null
            val name = key.toString().takeIf { SocialKeys.parse(it) != null } ?: return@mapNotNull null
            name to GroupItem(item["title"] as? String ?: return@mapNotNull null, SocialCopyRules.cleanImage(item["poster"] as? String), item["by"] as? String, number(item["at"]) ?: 0)
        }.toMap()
        return GroupList(
            id, map["name"] as? String ?: return null, map["owner"] as? String ?: return null, number(map["createdAt"]) ?: 0, number(map["updatedAt"]) ?: 0,
            map["rev"] as? String ?: return null, members, items
        )
    }

    fun invites(raw: Any?): List<ListInvite> = (raw as? Map<*, *>).orEmpty().mapNotNull { (id, value) ->
        val map = value as? Map<*, *> ?: return@mapNotNull null
        ListInvite(id.toString(), map["from"] as? String ?: return@mapNotNull null, map["fromName"] as? String ?: return@mapNotNull null, map["listName"] as? String ?: return@mapNotNull null, number(map["at"]) ?: 0)
    }.sortedByDescending { it.at }

    /**
     * Listelerim'de görünenler. Ortak olan listenin numarası değişmez, geri dönenin yeni numarası eskisinden üretilir ([afterSharing]);
     * bu yüzden iki kaydın bir an birlikte göründüğü hallerde de liste iki kez çıkmaz.
     */
    fun merge(own: List<OwnList>, shared: List<GroupList>, me: String?): List<OwnList> {
        val ownIds = own.mapTo(mutableSetOf()) { it.id }
        val groups = shared.filter { afterSharing(it.id) !in ownIds }
        val groupIds = groups.mapTo(mutableSetOf()) { it.id }
        return (own.filter { it.id !in groupIds } + groups.map { it.asOwnList(me) }).sortedWith(compareByDescending<OwnList> { it.changedAt }.thenBy { it.id })
    }

    /** Paylaşımı biten listenin kendi listelerindeki numarası. Hep aynıdır: yanıtı gelmeyen bitirme yeniden denenince ikinci kopya oluşmaz. */
    fun afterSharing(id: String): String =
        "l" + MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(19)

    // --- Yazmalar: yol -> değer, null siler. [now]: sunucu zamanı yer tutucusu. ---

    /**
     * Kendi listesini ortak yapar: kendi kaydından geriye silinmiş liste izi, yerine aynı numarayla ortak liste kalır. [cloud]: listenin
     * buluttaki son hali. Yapımlar tek tek silinir: o arada başka cihazın eklediği yapım orada kalır ve sonra ortak listeye taşınır.
     */
    fun share(id: String, cloud: OwnListRecord, me: String, myName: String, rev: String, time: Long, now: Any): Map<String, Any?> {
        val items = cloud.items.mapNotNull { (key, item) ->
            if (SocialKeys.parse(key) == null) return@mapNotNull null
            key to item(SocialCopyRules.cleanTitle(item.title ?: return@mapNotNull null), SocialCopyRules.cleanImage(item.poster), me, item.at.coerceIn(1, maxOf(time, 1)))
        }.toMap()
        return mapOf(
            "sharedLists/$id" to listOfNotNull(
                "name" to cloud.name.orEmpty(), "owner" to me, "createdAt" to cloud.createdAt.coerceIn(1, maxOf(time, 1)), "updatedAt" to now, "rev" to rev,
                "members" to mapOf(me to mapOf("name" to myName, "at" to now)), items.takeIf { it.isNotEmpty() }?.let { "items" to it }
            ).toMap(),
            "users/$me/lists/$id/name" to null,
            "users/$me/lists/$id/createdAt" to null,
            "users/$me/lists/$id/updatedAt" to StampSync.next(time, cloud.updatedAt),
            "users/$me/sharedLists/$id" to now
        ) + cloud.items.keys.associate { "users/$me/lists/$id/items/$it" to null }
    }

    /** Paylaşımı bitirir: liste, içindekilerle birlikte sahibinin kendi listesine döner. Liste o arada değiştiyse kilit yazmanın tamamını reddettirir. */
    fun end(list: GroupList, me: String, invited: Collection<String>, time: Long): Map<String, Any?> = mapOf(
        "users/$me/lists/${afterSharing(list.id)}" to listOfNotNull(
            "name" to list.name, "createdAt" to list.createdAt, "updatedAt" to time,
            list.items.takeIf { it.isNotEmpty() }?.let { items -> "items" to items.mapValues { (_, item) -> item(item.title, item.poster, null, item.at) } }
        ).toMap(),
        "listLocks/$me/${list.id}/${list.rev}" to null
    ) + delete(list, me, invited)

    /** Listeyi bütünüyle siler; hesap silinirken. */
    fun delete(list: GroupList, me: String, invited: Collection<String>): Map<String, Any?> =
        mapOf("sharedLists/${list.id}" to null, "users/$me/sharedLists/${list.id}" to null, "users/$me/friends/invited/${list.id}" to null) + invited.associate { "listInvites/$it/${list.id}" to null }

    /** Üyelik ve yapımlardaki izi aynı anda kalkar; eklediği yapımlar sahipsiz olarak listede kalır. */
    fun leave(list: GroupList, uid: String): Map<String, Any?> =
        mapOf("sharedLists/${list.id}/members/$uid" to null) + list.items.filter { it.value.by == uid }.keys.associate { "sharedLists/${list.id}/items/$it/by" to null }

    /** Listeden ayrılmış birinin uid'si yapımda kaldıysa (ayrılırken başka cihazı yapım eklediyse) siler. */
    fun sweep(list: GroupList): Map<String, Any?> =
        list.items.filter { (_, item) -> item.by != null && item.by !in list.members }.keys.associate { "sharedLists/${list.id}/items/$it/by" to null }

    /** Listede olmayanlar, sınıra kadar; birlikte eklenenler verilen sırada durur. */
    fun add(list: GroupList, items: List<OwnListItem>, me: String, rev: String, time: Long, now: Any): Map<String, Any?> {
        val fresh = items.distinctBy { it.key }.filter { it.key !in list.items && SocialKeys.parse(it.key) != null }.take((OwnListRules.MAX_ITEMS - list.items.size).coerceAtLeast(0))
        if (fresh.isEmpty()) return emptyMap()
        return fresh.withIndex().associate { (index, item) ->
            "sharedLists/${list.id}/items/${item.key}" to item(SocialCopyRules.cleanTitle(item.title), SocialCopyRules.cleanImage(item.posterPath), me, time + index)
        } + touch(list.id, rev, now)
    }

    fun remove(list: GroupList, key: String, rev: String, now: Any): Map<String, Any?> = mapOf<String, Any?>("sharedLists/${list.id}/items/$key" to null) + touch(list.id, rev, now)

    fun canRemove(list: GroupList, key: String, me: String?): Boolean = me != null && (list.owner == me || list.items[key]?.by == me)

    private fun touch(id: String, rev: String, now: Any) = mapOf("sharedLists/$id/rev" to rev, "sharedLists/$id/updatedAt" to now)

    private fun item(title: String, poster: String?, by: String?, at: Long): Map<String, Any> = listOfNotNull("title" to title, poster?.let { "poster" to it }, by?.let { "by" to it }, "at" to at).toMap()

    private fun number(value: Any?): Long? = (value as? Number)?.toLong()
}

/** Arkadaşlık, özellik veya hesap sona erince birlikte kalkanlar. Android'siz, birim testli. */
object TieRules {
    /**
     * [lists]: kullanıcının üyesi olduğu listeler; [incoming]: gelen davetler; [sent]: liste -> çağrılanlar; [unreadable]: kaydı duran
     * ama artık okunamayan listeler (silinmiş veya sahibiyle arkadaşlık bitmiş).
     */
    data class Ties(val lists: List<GroupList> = emptyList(), val incoming: List<ListInvite> = emptyList(), val sent: Map<String, Set<String>> = emptyMap(), val unreadable: Set<String> = emptySet())

    /** İki kişinin arasındaki tur, davetler ve birinin sahibi olduğu listede öbürünün üyeliği. Üçüncü kişinin listesine dokunulmaz. */
    fun between(me: String, other: String, ties: Ties): Map<String, Any?> = buildMap {
        put(RoundRules.path(me, other), null)
        for (invite in ties.incoming) if (invite.from == other) put("listInvites/$me/${invite.id}", null)
        for ((id, people) in ties.sent) if (other in people) {
            put("listInvites/$other/$id", null)
            put("users/$me/friends/invited/$id/$other", null)
        }
        for (list in ties.lists) when {
            list.owner == me && other in list.members -> putAll(GroupListRules.leave(list, other))
            list.owner == other -> {
                putAll(GroupListRules.leave(list, me))
                put("users/$me/sharedLists/${list.id}", null)
            }
        }
    }

    /** Özellik kapanırken ([keepLists]) sahibi olunan listeler kendi listesine döner, hesap silinirken bütünüyle silinir. */
    fun all(me: String, friends: Collection<String>, ties: Ties, keepLists: Boolean, time: Long): Map<String, Any?> = buildMap {
        for (friend in friends) put(RoundRules.path(me, friend), null)
        for (invite in ties.incoming) put("listInvites/$me/${invite.id}", null)
        for ((id, people) in ties.sent) for (to in people) put("listInvites/$to/$id", null)
        for (id in ties.unreadable) {
            put("sharedLists/$id/members/$me", null)
            put("users/$me/sharedLists/$id", null)
        }
        for (list in ties.lists) when {
            list.owner != me -> {
                putAll(GroupListRules.leave(list, me))
                put("users/$me/sharedLists/${list.id}", null)
            }
            keepLists -> putAll(GroupListRules.end(list, me, ties.sent[list.id].orEmpty(), time))
            else -> putAll(GroupListRules.delete(list, me, ties.sent[list.id].orEmpty()))
        }
    }

    /** Üst yolu da yazılan yollar düşer; Firebase ikisini aynı yazmada kabul etmez. */
    fun withoutNested(updates: Map<String, Any?>): Map<String, Any?> = updates.filterKeys { path ->
        generateSequence(path.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }.none { it in updates }
    }
}
