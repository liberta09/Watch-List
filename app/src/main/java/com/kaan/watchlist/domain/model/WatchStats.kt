package com.kaan.watchlist.domain.model

import java.util.Calendar

/** İzleme sayıları. Ayarlar ve İstatistikler aynı hesabı buradan alır; Android'siz, birim testli. */
data class WatchStats(
    val watchedMovies: Int = 0,
    val watchedShows: Int = 0,
    val episodes: Int = 0,
    val totalMinutes: Int = 0,
    /** Süresi bilinmediği için toplama girmeyen film sayısı. */
    val moviesWithoutRuntime: Int = 0,
    val year: Int = 0,
    val watchedThisYear: Int = 0,
    val currentMonth: Int = 0,
    /** Bu yıl izlenenler, Ocak'tan Aralık'a. */
    val monthly: List<Int> = List(12) { 0 },
    val topGenres: List<Pair<String, Int>> = emptyList(),
    val topCast: List<Pair<String, Int>> = emptyList(),
    /** Hiç puan verilmemişse null. */
    val averageRating: Double? = null,
    val topRated: List<MediaItem> = emptyList(),
    val totalRecords: Int = 0
) {
    val watched: Int get() = watchedMovies + watchedShows
    val toWatch: Int get() = totalRecords - watched
    val hours: Int get() = totalMinutes / 60

    companion object {
        internal const val UNKNOWN_EPISODE_MINUTES = 45

        fun of(myList: List<MediaItem>, now: Calendar = Calendar.getInstance()): WatchStats {
            val watched = myList.filter { it.isWatched }
            val movies = watched.filter { it.type == MediaType.MOVIE }
            val year = now.get(Calendar.YEAR)
            val monthly = IntArray(12)
            val date = now.clone() as Calendar
            watched.forEach { item ->
                date.timeInMillis = item.watchedAt ?: return@forEach
                if (date.get(Calendar.YEAR) == year) monthly[date.get(Calendar.MONTH).coerceIn(0, 11)]++
            }
            val rated = myList.filter { it.userRating != null }
            fun top(names: List<String>) =
                names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }

            return WatchStats(
                watchedMovies = movies.size,
                watchedShows = watched.size - movies.size,
                episodes = myList.sumOf { it.watchedEpisodes.size },
                totalMinutes = movies.sumOf { (it.runtime ?: 0).coerceAtLeast(0) } +
                    myList.filter { it.type == MediaType.TV }.sumOf { it.watchedEpisodes.size * (it.episodeRuntime ?: UNKNOWN_EPISODE_MINUTES) },
                moviesWithoutRuntime = movies.count { (it.runtime ?: 0) <= 0 },
                year = year,
                watchedThisYear = monthly.sum(),
                currentMonth = now.get(Calendar.MONTH).coerceIn(0, 11),
                monthly = monthly.toList(),
                topGenres = top(watched.flatMap { it.genres }),
                topCast = top(watched.flatMap { it.cast }),
                averageRating = rated.mapNotNull { it.userRating }.takeIf { it.isNotEmpty() }?.average(),
                topRated = rated.sortedByDescending { it.userRating }.take(3),
                totalRecords = myList.size
            )
        }

        /** Ayarlar ve İstatistikler'in üst görseli: en yüksek puanlı, yoksa en son eklenen; ikisi de görselliyse. */
        fun coverItem(myList: List<MediaItem>): MediaItem? {
            val withImage = myList.filter { !it.backdropPath.isNullOrBlank() }
            return withImage.filter { it.userRating != null }.maxByOrNull { it.userRating ?: 0 }
                ?: withImage.maxByOrNull { it.addedAt ?: 0L }
        }
    }
}
