package com.kaan.watchlist.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import java.util.Locale

/** Ekranlarda ortak kullanılan kısa bilgi metinleri. */
object UiText {
    val locale: Locale
        get() = AppCompatDelegate.getApplicationLocales().let { if (it.isEmpty) null else it.get(0) } ?: Locale.getDefault()

    fun rating(value: Double): String = String.format(locale, "%.1f", value)

    fun backdropUrl(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w780$it" }

    @Composable
    fun episode(season: Int, episode: Int): String = stringResource(R.string.info_season_episode, season, episode)

    /** Dizide "1. sezon 3. bölüm", filmde "38 dk kaldı". */
    @Composable
    fun playProgress(item: PlayProgressItem, withType: Boolean): String {
        if (item.type == "tv" && item.season > 0 && item.episode > 0) return episode(item.season, item.episode)
        val minutes = ((item.durationMs - item.positionMs) / 60_000).toInt().coerceAtLeast(1)
        return if (withType && item.type == "movie") stringResource(R.string.play_movie_minutes_left, minutes)
        else stringResource(R.string.play_minutes_left, minutes)
    }

    /** "Dizi, 2024" */
    @Composable
    fun typeAndYear(media: MediaItem): String = listOfNotNull(
        stringResource(if (media.type == MediaType.TV) R.string.my_list_tv else R.string.my_list_movie), media.year.takeIf { it.isNotBlank() }
    ).joinToString(", ")

    /** "2024, 2 sezon, dram ve gizem" */
    @Composable
    fun detailMeta(media: MediaItem): String {
        LocalConfiguration.current
        val length = if (media.type == MediaType.TV) {
            media.totalSeasons?.takeIf { it > 0 }?.let { stringResource(if (it == 1) R.string.info_one_season else R.string.info_seasons, it) }
        } else {
            media.runtime?.takeIf { it > 0 }?.let { stringResource(R.string.info_minutes, it) }
        }
        val genres = media.genres.take(3).map { it.lowercase(locale) }
        val genreText = when (genres.size) {
            0 -> null
            1 -> genres[0]
            else -> stringResource(R.string.info_and, genres.dropLast(1).joinToString(", "), genres.last())
        }
        return listOfNotNull(media.year.takeIf { it.isNotBlank() }, length, genreText).joinToString(", ")
    }

    /** Küçük karelerde ve satırlarda yeten boydaki afiş. */
    fun thumb(posterPath: String?): String = if (posterPath.isNullOrBlank()) "" else "https://image.tmdb.org/t/p/w185$posterPath"

    /** Izgaradaki afiş; en büyük boydakinden hafiftir. */
    fun posterUrl(posterPath: String?): String = if (posterPath.isNullOrBlank()) "" else "https://image.tmdb.org/t/p/w342$posterPath"

    fun releaseDate(media: MediaItem): String? =
        if (media.type == MediaType.TV) media.nextEpisodeAirDate else media.releaseDate

    /** "Bugün", "Yarın", "5 gün sonra" veya "12 Oca". */
    fun dayLabel(context: Context, date: String?): String = when (val days = DateUtils.getDaysUntil(date)) {
        0 -> context.getString(R.string.widget_today)
        1 -> context.getString(R.string.widget_tomorrow)
        in 2..6 -> context.getString(R.string.widget_days_later, days)
        else -> DateUtils.formatShortDate(date)
    }
}
