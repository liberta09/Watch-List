package com.kaan.watchlist.data.repository

import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.ListItemRecord
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRecord
import com.kaan.watchlist.domain.model.OwnListRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Kullanıcının kendi listeleri: users/{uid}/lists/{id} = { name, createdAt, updatedAt, items/{TV_1396}: { title, poster, at } }.
 * Silinen listede yalnızca `updatedAt`, çıkarılan yapımda yalnızca `at` durur.
 */
class OwnListStore(private val prefs: SharedPreferences) :
    SyncedStore<String, OwnListRecord>(prefs, "lists", object : TypeToken<Map<String, OwnListRecord>>() {}.type, AccountKeys::lists) {
    private val _lists = MutableStateFlow<List<OwnList>>(emptyList())
    /** Son değişen önde. */
    val lists: StateFlow<List<OwnList>> = _lists.asStateFlow()

    /** Ortak listelerin sayısı; kişi başına sınıra onlar da girer. */
    var otherCount: () -> Int = { 0 }

    /** Yeni listenin numarası; ad geçersizse veya sınır dolduysa null. [createdAt]: yedekten gelen listenin kurulma anı. */
    fun create(name: String, createdAt: Long = 0): String? {
        // Firebase yalnızca sayıdan oluşan anahtarları diziye çevirir; harfle başlar.
        val id = "l" + UUID.randomUUID().toString().replace("-", "").take(19)
        change { OwnListRules.create(it, id, name, System.currentTimeMillis(), createdAt, otherCount()) }
        return id.takeIf { _lists.value.any { list -> list.id == it } }
    }

    fun rename(id: String, name: String) = change { OwnListRules.rename(it, id, name, System.currentTimeMillis()) }
    fun delete(id: String) = change { OwnListRules.delete(it, id, System.currentTimeMillis()) }
    fun addItems(id: String, items: List<OwnListItem>) = change { OwnListRules.add(it, id, items, System.currentTimeMillis()) }
    fun removeItem(id: String, key: String) = change { OwnListRules.remove(it, id, key, System.currentTimeMillis()) }

    fun isWaiting(uid: String, id: String): Boolean = read(uid)[id]?.isWaiting == true

    /** Buluttan okunan listenin kaydı. */
    fun recordOf(value: Any?): OwnListRecord? = parse(value)

    override fun keyOf(name: String): String = name
    override fun isPending(record: OwnListRecord) = record.isWaiting
    override fun receive(records: Map<String, OwnListRecord>, cloud: Map<String, OwnListRecord>): Map<String, OwnListRecord> {
        keepLeftovers(OwnListRules.leftovers(records, cloud))
        return OwnListRules.receive(records, cloud)
    }

    /** Liste başka cihazda ortak yapıldıysa bekleyen yapımlar kaybolmasın diye ayrılır; ortak listeye [GroupListRepository] taşır. */
    private fun keepLeftovers(found: Map<String, Map<String, ListItemRecord>>) {
        val uid = openedFor?.takeIf { found.isNotEmpty() } ?: return
        val kept = leftovers(prefs, uid)
        saveLeftovers(prefs, uid, kept + found.mapValues { (id, items) -> kept[id].orEmpty() + items })
    }

    override fun parse(value: Any?): OwnListRecord? {
        val fields = value as? Map<*, *> ?: return null
        val name = (fields["name"] as? String)?.ifBlank { null }
        val updatedAt = (fields["updatedAt"] as? Number)?.toLong() ?: return null
        val items = (fields["items"] as? Map<*, *>).orEmpty().entries.mapNotNull { (key, item) ->
            val at = ((item as? Map<*, *>)?.get("at") as? Number)?.toLong() ?: return@mapNotNull null
            (key as? String ?: return@mapNotNull null) to ListItemRecord((item["title"] as? String)?.ifBlank { null }, item["poster"] as? String, at)
        }.toMap()
        return OwnListRecord(name, (fields["createdAt"] as? Number)?.toLong() ?: updatedAt, updatedAt, items = if (name == null) emptyMap() else items)
    }

    /** Listenin bu sürümün bilmediği alanları olduğu gibi kalır. */
    override fun write(record: OwnListRecord, cloud: Any?): Any? {
        val merged = OwnListRules.merge(record, parse(cloud)) ?: return cloud
        if (merged.name == null) return if (merged.isWaiting) mapOf("updatedAt" to merged.updatedAt) else cloud
        val old = (cloud as? Map<*, *>).orEmpty()
        val items = (old["items"] as? Map<*, *>).orEmpty() + merged.items.filter { (_, item) -> item.pending || cloud == null }.mapValues { (_, item) ->
            listOfNotNull(item.title?.let { "title" to it }, item.poster?.let { "poster" to it }, "at" to item.at).toMap()
        }
        return old + mapOf("name" to merged.name, "createdAt" to merged.createdAt, "updatedAt" to merged.updatedAt, "items" to items)
    }

    override fun finish(records: Map<String, OwnListRecord>, key: String, sent: OwnListRecord, cloud: OwnListRecord?): Map<String, OwnListRecord> {
        val current = records[key] ?: return records
        return records + (key to (OwnListRules.merge(OwnListRules.settle(current, sent), cloud) ?: return records))
    }

    override fun show(records: Map<String, OwnListRecord>) {
        _lists.value = OwnListRules.shown(records)
    }

    companion object {
        private val leftoverType = object : TypeToken<Map<String, Map<String, ListItemRecord>>>() {}.type

        fun leftovers(prefs: SharedPreferences, uid: String): Map<String, Map<String, ListItemRecord>> = read(prefs, AccountKeys.listLeftovers(uid), leftoverType)

        fun saveLeftovers(prefs: SharedPreferences, uid: String, items: Map<String, Map<String, ListItemRecord>>) {
            prefs.edit().apply { if (items.isEmpty()) remove(AccountKeys.listLeftovers(uid)) else putString(AccountKeys.listLeftovers(uid), Gson().toJson(items)) }.apply()
        }
    }
}
