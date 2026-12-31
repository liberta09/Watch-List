package com.kaan.watchlist.util

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.AlarmEvent
import com.kaan.watchlist.domain.model.AlarmEventKind
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaType
import java.text.SimpleDateFormat
import java.util.Locale

/** Tek yapımın bildirimi. "Yarın hatırlat" için olduğu gibi saklanır; yazısı gösterileceği gün hazırlanır. */
data class AlarmNotice(
    val type: MediaType,
    val id: Int,
    val name: String,
    val posterPath: String?,
    val events: List<AlarmEvent>
) {
    /** Yayınlanmış ilk bölüm; Play bununla açılır. */
    fun playable(today: String): AlarmEvent? = events.firstOrNull {
        (it.kind == AlarmEventKind.EPISODE || it.kind == AlarmEventKind.SEASON_START || it.kind == AlarmEventKind.FULL_SEASON) &&
            (Days.until(it.date, today) ?: 1) <= 0
    }
}

/** Alarm ve bildirim yazıları. */
object AlarmText {
    private val ORDER = listOf(
        AlarmEventKind.FULL_SEASON, AlarmEventKind.SEASON_START, AlarmEventKind.EPISODE,
        AlarmEventKind.RELEASE, AlarmEventKind.SEASON_ANNOUNCED, AlarmEventKind.RELEASE_DATE
    )

    fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    /** Arka plandaki işte yazılar uygulamada seçili dilde olsun. */
    fun localized(context: Context): Context {
        val locales = AppCompatDelegate.getApplicationLocales()
        val locale = (if (locales.isEmpty) null else locales.get(0)) ?: return context
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
    }

    /** "4 Ocak Pazartesi"; uzak tarihte yıl da yazılır. */
    fun day(context: Context, date: String?, today: String = AlarmTime.today(), weekday: Boolean = true): String {
        val locale = locale(context)
        val far = (Days.until(date, today) ?: 0) > 300
        val pattern = if (locale.language == "tr") "d MMMM" + (if (far) " yyyy" else "") + if (weekday) " EEEE" else ""
        else (if (weekday) "EEEE, " else "") + "MMMM d" + if (far) ", yyyy" else ""
        return try {
            SimpleDateFormat(pattern, locale).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date.orEmpty())!!)
        } catch (e: Exception) {
            date.orEmpty()
        }
    }

    /** Alarmlarım'daki açıklama: "2. sezon 5. bölüm", "4. sezon başlıyor", "3. sezon duyurulunca haber gelir". */
    fun about(context: Context, alarm: MediaAlarm, info: AlarmInfo, today: String): String {
        val dated = AlarmRules.nextDate(alarm, info, today) != null
        if (alarm.type == MediaType.MOVIE) return context.getString(if (dated) R.string.alarm_about_movie else R.string.alarm_about_movie_waiting)
        val next = info.next
        if (dated && next != null) {
            return if (next.episode == 1) context.getString(R.string.alarm_about_season, next.season) else context.getString(R.string.info_season_episode, next.season, next.episode)
        }
        // TMDB sıradaki bölümü henüz ilerletmemişse sezon sürüyordur.
        if (!alarm.announcements || (alarm.episodes && next != null)) return context.getString(R.string.alarm_about_waiting)
        val known = maxOf(next?.season ?: 0, info.last?.season ?: 0)
        return if (known > 0) context.getString(R.string.alarm_about_announcement, known + 1) else context.getString(R.string.alarm_about_announcement_new)
    }

    private fun lead(events: List<AlarmEvent>): AlarmEvent = events.minBy { ORDER.indexOf(it.kind) }

    fun title(context: Context, notice: AlarmNotice, today: String): String {
        val lead = lead(notice.events)
        val days = (Days.until(lead.date, today) ?: 0).toInt()
        fun pick(past: Int, now: Int, tomorrow: Int, later: Int): String = when {
            days < 0 -> context.getString(past)
            days == 0 -> context.getString(now)
            days == 1 -> context.getString(tomorrow)
            else -> context.getString(later, days)
        }
        return when (lead.kind) {
            AlarmEventKind.EPISODE -> pick(R.string.notify_new_episode_started, R.string.notify_new_episode_today, R.string.notify_new_episode_tomorrow, R.string.notify_new_episode_days)
            AlarmEventKind.FULL_SEASON -> pick(R.string.notify_season_out, R.string.notify_season_out, R.string.notify_new_season_tomorrow, R.string.notify_new_season_days)
            AlarmEventKind.SEASON_START -> pick(R.string.notify_new_season_started, R.string.notify_new_season_today, R.string.notify_new_season_tomorrow, R.string.notify_new_season_days)
            AlarmEventKind.RELEASE -> pick(R.string.notify_movie_released, R.string.notify_movie_today, R.string.notify_movie_tomorrow, R.string.notify_movie_days)
            AlarmEventKind.SEASON_ANNOUNCED -> context.getString(R.string.notify_season_announced)
            AlarmEventKind.RELEASE_DATE -> context.getString(R.string.notify_movie_date)
        }
    }

    /** "Son Fener, 2. sezon 5. bölüm" */
    fun body(context: Context, notice: AlarmNotice, today: String): String {
        // Sezon aynı gün birkaç bölümle başlıyorsa "3. sezon, 2 yeni bölüm" yazılır.
        val merged = notice.events.map { event ->
            val withEpisodes = event.kind == AlarmEventKind.SEASON_START &&
                notice.events.any { it.kind == AlarmEventKind.EPISODE && it.season == event.season && it.date == event.date }
            if (withEpisodes) event.copy(kind = AlarmEventKind.EPISODE) else event
        }
        val parts = merged.sortedBy { ORDER.indexOf(it.kind) }.groupBy { it.kind to it.season }.map { (group, events) ->
            val (kind, season) = group
            val first = events.first()
            val future = (Days.until(first.date, today) ?: 0) > 0
            val date = day(context, first.date, today)
            when (kind) {
                AlarmEventKind.EPISODE -> listOfNotNull(
                    if (events.size == 1) context.getString(R.string.info_season_episode, season, first.episode)
                    else context.resources.getQuantityString(R.plurals.notify_episodes, events.size, season, events.size),
                    date.takeIf { future }
                ).joinToString(", ")
                AlarmEventKind.SEASON_START -> listOfNotNull(context.getString(R.string.detail_season_name, season), date.takeIf { future }).joinToString(", ")
                AlarmEventKind.FULL_SEASON ->
                    if (future) context.getString(R.string.notify_full_season_date, season, date) else context.getString(R.string.notify_full_season, season)
                AlarmEventKind.SEASON_ANNOUNCED ->
                    context.getString(R.string.detail_season_name, season) + ", " +
                        if (first.date == null) context.getString(R.string.notify_no_date) else day(context, first.date, today, weekday = false)
                AlarmEventKind.RELEASE -> date.takeIf { future }.orEmpty()
                AlarmEventKind.RELEASE_DATE -> date
            }
        }
        return (listOf(notice.name) + parts.filter { it.isNotEmpty() }).joinToString(", ")
    }
}
