package com.kaan.watchlist.data.repository

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRules
import com.kaan.watchlist.domain.model.PersonAlarm
import com.kaan.watchlist.domain.model.PersonAlarmRules

/** Yedeğin 1.4.0 ile gelen bölümleri: "goals", "people" ve "lists". Buluttakiyle aynı biçimdedirler; boş bölüm yazılmaz. */
internal object BackupExtras {
    private val SECTIONS = listOf("goals", "people", "lists")

    fun write(root: JsonObject, data: OwnerData) {
        if (data.goals.isNotEmpty()) root.add("goals", JsonObject().apply { data.goals.forEach { (year, count) -> addProperty(year.toString(), count) } })
        if (data.people.isNotEmpty()) root.add("people", JsonObject().apply {
            data.people.forEach { person ->
                add(person.id.toString(), JsonObject().apply {
                    addProperty("name", person.name)
                    person.photo?.let { addProperty("photo", it) }
                    addProperty("at", person.at)
                })
            }
        })
        if (data.lists.isNotEmpty()) root.add("lists", JsonObject().apply {
            data.lists.forEach { list ->
                add(list.id, JsonObject().apply {
                    addProperty("name", list.name)
                    addProperty("createdAt", list.createdAt)
                    add("items", JsonObject().apply {
                        list.items.forEach { item ->
                            add(item.key, JsonObject().apply {
                                addProperty("title", item.title)
                                item.posterPath?.let { addProperty("poster", it) }
                                addProperty("at", item.at)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun section(root: JsonObject, name: String) = (root.get(name) as? JsonObject)?.entrySet().orEmpty()
    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.asString?.takeIf { it.isNotBlank() }
    private fun JsonObject.number(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isNumber }?.asLong

    fun size(root: JsonObject): Int = SECTIONS.sumOf { section(root, it).size }

    fun goals(root: JsonObject): Map<Int, Int> = section(root, "goals").mapNotNull { (key, value) ->
        val year = key.toIntOrNull()?.takeIf { it in 1900..9999 } ?: return@mapNotNull null
        (value as? JsonPrimitive)?.takeIf { it.isNumber }?.asInt?.takeIf { it in 1..GoalRules.MAX }?.let { year to it }
    }.toMap()

    fun people(root: JsonObject): List<PersonAlarm> = section(root, "people").mapNotNull { (key, value) ->
        val id = key.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val fields = value as? JsonObject ?: return@mapNotNull null
        PersonAlarm(id, fields.text("name") ?: return@mapNotNull null, fields.text("photo")?.takeIf { it.startsWith("/") }, fields.number("at") ?: 0)
    }

    fun lists(root: JsonObject): List<OwnList> = section(root, "lists").mapNotNull { (id, value) ->
        val fields = value as? JsonObject ?: return@mapNotNull null
        val name = fields.text("name")?.let { OwnListRules.cleanName(it.take(OwnListRules.NAME_MAX)) } ?: return@mapNotNull null
        val items = section(fields, "items").mapNotNull { (key, raw) ->
            val (type, number) = OwnListRules.parseKey(key)?.takeIf { it.second > 0 } ?: return@mapNotNull null
            val item = raw as? JsonObject ?: return@mapNotNull null
            OwnListItem(number, type, item.text("title") ?: return@mapNotNull null, item.text("poster")?.takeIf { it.startsWith("/") }, item.number("at") ?: 0)
        }
        val createdAt = fields.number("createdAt") ?: 0
        OwnList(id, name, createdAt, createdAt, items.sortedWith(compareBy({ it.at }, { it.key })).take(OwnListRules.MAX_ITEMS))
    }

    fun newPeople(current: List<PersonAlarm>, backup: List<PersonAlarm>): List<PersonAlarm> {
        val known = current.map { it.id }.toSet()
        return backup.filter { it.id !in known }.take((PersonAlarmRules.MAX - current.size).coerceAtLeast(0))
    }

    /** Silinmiş liste geri yüklenince yeni numara alır; kurulma anı aynı kaldığı için ikinci yüklemede yeniden eklenmez. */
    fun matching(current: List<OwnList>, saved: OwnList): OwnList? =
        current.find { it.id == saved.id } ?: current.find { saved.createdAt > 0 && it.createdAt == saved.createdAt }

    /** Aynı listelerde eksik yapımlar sona eklenir; ad değişmez. */
    fun mergeLists(current: List<OwnList>, backup: List<OwnList>): List<OwnList> {
        val merged = current.toMutableList()
        for (saved in backup) {
            val match = matching(merged, saved)
            if (match == null) {
                if (merged.size < OwnListRules.MAX_LISTS) merged += saved
                continue
            }
            val known = match.items.map { it.key }.toSet()
            val fresh = saved.items.filter { it.key !in known }.take((OwnListRules.MAX_ITEMS - match.items.size).coerceAtLeast(0))
            if (fresh.isNotEmpty()) merged[merged.indexOf(match)] = match.copy(items = match.items + fresh)
        }
        return merged
    }
}
