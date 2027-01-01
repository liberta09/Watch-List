package com.kaan.watchlist.data.repository

import android.content.SharedPreferences
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.PeopleSync
import com.kaan.watchlist.domain.model.PersonAlarm
import com.kaan.watchlist.domain.model.PersonAlarmRules
import com.kaan.watchlist.domain.model.PersonRecord
import com.kaan.watchlist.domain.model.StampSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Oyuncu alarmları: users/{uid}/people/{kişi numarası} = { name, photo, at }. Kaldırılan alarmda yalnızca `at` durur. */
class PeopleStore(prefs: SharedPreferences) : SyncedStore<Int, PersonRecord>(prefs, "people", TYPE, AccountKeys::people) {
    private val _people = MutableStateFlow<List<PersonAlarm>>(emptyList())
    /** Son kurulan önde. */
    val people: StateFlow<List<PersonAlarm>> = _people.asStateFlow()

    /** Sınır dolduysa null. */
    fun add(id: Int, name: String, photo: String?): PersonAlarm? {
        if (_people.value.none { it.id == id } && _people.value.size >= PersonAlarmRules.MAX) return null
        change { PeopleSync.set(it, id, name, photo, System.currentTimeMillis()) }
        return _people.value.find { it.id == id }
    }

    fun remove(id: Int) = change { PeopleSync.remove(it, id, System.currentTimeMillis()) }

    override fun keyOf(name: String): Int? = name.toIntOrNull()
    override fun isPending(record: PersonRecord) = record.pending
    override fun receive(records: Map<Int, PersonRecord>, cloud: Map<Int, PersonRecord>) = StampSync.receive(records, cloud)

    override fun parse(value: Any?): PersonRecord? {
        val fields = value as? Map<*, *> ?: return null
        val at = (fields["at"] as? Number)?.toLong() ?: return null
        return PersonRecord((fields["name"] as? String)?.ifBlank { null }, fields["photo"] as? String, at)
    }

    override fun write(record: PersonRecord, cloud: Any?): Any? =
        if (StampSync.wins(record, parse(cloud))) listOfNotNull(record.name?.let { "name" to it }, record.photo?.let { "photo" to it }, "at" to record.at).toMap() else cloud

    override fun finish(records: Map<Int, PersonRecord>, key: Int, sent: PersonRecord, cloud: PersonRecord?): Map<Int, PersonRecord> =
        if (records[key] == sent) records + (key to (cloud ?: sent.copy(pending = false))) else records

    override fun show(records: Map<Int, PersonRecord>) {
        _people.value = PeopleSync.shown(records)
    }

    companion object {
        private val TYPE = object : TypeToken<Map<Int, PersonRecord>>() {}.type

        /** Günlük kontrolün okuduğu kayıtlar. */
        fun saved(prefs: SharedPreferences, owner: String): List<PersonAlarm> = PeopleSync.shown(read(prefs, AccountKeys.people(owner), TYPE))
    }
}
