package com.kaan.watchlist.util

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Bildirim saati (gece yarısından beri dakika) ve ona göre gün hesabı. */
object AlarmTime {
    const val DEFAULT = 19 * 60
    private const val KEY = "notification_time"

    fun get(prefs: SharedPreferences): Int = prefs.getInt(KEY, DEFAULT).takeIf { it in 0 until 24 * 60 } ?: DEFAULT

    fun set(prefs: SharedPreferences, minutes: Int) = prefs.edit().putInt(KEY, minutes).apply()

    fun today(now: Long = System.currentTimeMillis()): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    /** Bugünden [days] gün sonrası, "yyyy-MM-dd". */
    fun dayAfter(days: Int): String = today(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12); add(Calendar.DAY_OF_YEAR, days) }.timeInMillis)

    /** [now]'dan sonraki ilk [minutes] anı; [tomorrow] ise ertesi günün aynı saati. */
    fun nextRun(now: Long, minutes: Int, tomorrow: Boolean = false, zone: TimeZone = TimeZone.getDefault()): Long {
        val calendar = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (tomorrow || calendar.timeInMillis <= now) calendar.add(Calendar.DAY_OF_YEAR, 1)
        return calendar.timeInMillis
    }

    fun passedToday(minutes: Int): Boolean = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) >= minutes }

    /** "19.00", "19:00" veya cihaz 12 saatlikse "7:00 PM". */
    fun format(context: Context, minutes: Int): String {
        val locale = AlarmText.locale(context)
        val turkish = locale.language == "tr"
        val pattern = when {
            DateFormat.is24HourFormat(context) -> if (turkish) "HH.mm" else "HH:mm"
            turkish -> "a h.mm"
            else -> "h:mm a"
        }
        val time = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60) }
        return SimpleDateFormat(pattern, locale).format(time.time)
    }

    /** Türkçe bulunma eki, son okunan sayıya göre: 19.00'da, 18.00'de, 21.15'te, 9.40'ta. */
    fun turkishSuffix(minutes: Int, is24Hour: Boolean): String {
        val hour = if (is24Hour) minutes / 60 else (minutes / 60 + 11) % 12 + 1
        val spoken = if (minutes % 60 != 0) minutes % 60 else hour
        return when {
            spoken == 0 || spoken == 10 || spoken == 30 -> "da"
            spoken == 20 || spoken == 50 -> "de"
            spoken == 40 -> "ta"
            else -> when (spoken % 10) {
                1, 2, 7, 8 -> "de"
                3, 4, 5 -> "te"
                else -> "da"
            }
        }
    }
}
