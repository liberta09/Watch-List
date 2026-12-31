package com.kaan.watchlist.data.repository

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.kaan.watchlist.domain.model.Airing
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaType

/** Alarmın buluttaki, cihazdaki ve yedekteki ortak biçimi. Android'siz, birim testli. */
object AlarmRecords {
    /** Alarm haritasında yapım olmayan tek anahtar: kendiliğinden kurulumun bu hesapta yapıldığını gösterir. */
    const val SEEDED = "_seeded"
    private val gson = Gson()

    fun toRecord(alarm: MediaAlarm): JsonObject = gson.toJsonTree(alarm).asJsonObject

    fun toJson(alarms: Map<String, MediaAlarm>): JsonObject =
        JsonObject().apply { alarms.forEach { (key, alarm) -> add(key, toRecord(alarm)) } }

    /** Bozuk kayıt ve yapım olmayan anahtar atlanır. */
    fun fromJson(json: JsonElement?): Map<String, MediaAlarm> =
        (json as? JsonObject)?.entrySet().orEmpty().mapNotNull { (key, value) -> read(key, value)?.let { key to it } }.toMap()

    private fun read(key: String, value: JsonElement): MediaAlarm? {
        val record = value as? JsonObject ?: return null
        val type = MediaType.entries.find { it.name == record.text("type") } ?: return null
        val id = record.int("id")?.takeIf { it > 0 } ?: return null
        val info = record.get("known") as? JsonObject
        val alarm = MediaAlarm(
            type = type,
            id = id,
            title = record.text("title").orEmpty(),
            posterPath = record.text("posterPath")?.takeIf { it.startsWith("/") },
            episodes = record.flag("episodes"),
            seasons = record.flag("seasons"),
            announcements = record.flag("announcements"),
            release = record.flag("release"),
            daysBefore = record.int("daysBefore")?.takeIf { it in MediaAlarm.DAYS_BEFORE } ?: 0,
            createdAt = record.number("createdAt")?.toLong() ?: 0,
            known = AlarmInfo(airing(info?.get("next")), airing(info?.get("last")), info?.text("release"), info?.text("status"))
        )
        return alarm.takeIf { it.key == key && it.hasChoice }
    }

    private fun airing(value: JsonElement?): Airing? {
        val record = value as? JsonObject ?: return null
        return Airing(record.int("season") ?: return null, record.int("episode") ?: return null, record.text("date"))
    }

    private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.asString
    private fun JsonObject.number(name: String): Double? = (get(name) as? JsonPrimitive)?.takeIf { it.isNumber }?.asDouble
    private fun JsonObject.int(name: String): Int? = number(name)?.toInt()
    private fun JsonObject.flag(name: String): Boolean = (get(name) as? JsonPrimitive)?.takeIf { it.isBoolean }?.asBoolean == true
}
