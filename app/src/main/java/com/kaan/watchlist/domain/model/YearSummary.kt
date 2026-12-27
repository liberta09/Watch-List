package com.kaan.watchlist.domain.model

import java.util.Calendar

/**
 * Bir yılın izleme özeti. Yalnızca o yıla düşen kayıtlardan hesaplanır: filmde watchedAt, dizide bölümlerin izlenme
 * zamanı. Süre kuralları [WatchStats] ile aynıdır. Android'siz, birim testli.
 */
data class YearSummary(
    val year: Int,
    val movies: Int = 0,
    /** O yıl en az bir bölümü izlenen diziler. */
    val shows: Int = 0,
    val episodes: Int = 0,
    val totalMinutes: Int = 0,
    val topGenre: String? = null,
    /** En az iki yapımda görülen oyuncu; hepsi birer kez görüldüyse null. */
    val topActor: String? = null,
    /** 0: Ocak. Film ve bölümler birlikte sayılır. */
    val busiestMonth: Int? = null,
    val busiestMonthCount: Int = 0,
    val best: List<MediaItem> = emptyList(),
    /** false: puan verilmemiş, [best] en çok bölümü izlenen dizilerdir. */
    val bestIsRated: Boolean = false,
    val cover: MediaItem? = null
) {
    val titles: Int get() = movies + shows
    val hours: Int get() = totalMinutes / 60
    val isEmpty: Boolean get() = titles == 0

    companion object {
        private const val FIRST_YEAR = 1990
        private const val CARD_TITLES = 5
        private const val CARD_EPISODES = 20

        /** Ocak ayında biten yıl, diğer aylarda içinde bulunulan yıl. */
        fun defaultYear(now: Calendar = Calendar.getInstance()): Int =
            now.get(Calendar.YEAR) - if (now.get(Calendar.MONTH) == Calendar.JANUARY) 1 else 0

        /** Keşfet kartının yılı; yalnızca 15 Aralık ile 15 Ocak arasında (ikisi de dahil), diğer günlerde null. */
        fun cardYear(now: Calendar = Calendar.getInstance()): Int? {
            val year = now.get(Calendar.YEAR)
            val day = now.get(Calendar.DAY_OF_MONTH)
            return when (now.get(Calendar.MONTH)) {
                Calendar.DECEMBER -> year.takeIf { day >= 15 }
                Calendar.JANUARY -> (year - 1).takeIf { day <= 15 }
                else -> null
            }
        }

        fun YearSummary.isWorthCard(): Boolean = titles >= CARD_TITLES || episodes >= CARD_EPISODES

        /** Seçilebilecek yıllar, yeniden eskiye: kaydı olanlar ve varsayılan yıl. */
        fun years(myList: List<MediaItem>, now: Calendar = Calendar.getInstance()): List<Int> {
            val date = now.clone() as Calendar
            val found = myList.flatMap(::times).mapTo(mutableSetOf()) { date.timeInMillis = it; date.get(Calendar.YEAR) }
            return (found.filter { it in FIRST_YEAR..now.get(Calendar.YEAR) } + defaultYear(now)).distinct().sortedDescending()
        }

        private fun times(item: MediaItem): Collection<Long> =
            if (item.type == MediaType.TV) item.watchedEpisodes.values
            else listOfNotNull(item.watchedAt.takeIf { item.isWatched })

        private class Entry(val item: MediaItem, val months: List<Int>, val last: Long)

        /** [now] yalnızca saat dilimi için kullanılır. */
        fun of(myList: List<MediaItem>, year: Int, now: Calendar = Calendar.getInstance()): YearSummary {
            val date = now.clone() as Calendar
            val entries = myList.mapNotNull { item ->
                val inYear = times(item).filter { date.timeInMillis = it; date.get(Calendar.YEAR) == year }
                if (inYear.isEmpty()) null
                else Entry(item, inYear.map { date.timeInMillis = it; date.get(Calendar.MONTH).coerceIn(0, 11) }, inYear.max())
            }
            if (entries.isEmpty()) return YearSummary(year)

            val (shows, movies) = entries.partition { it.item.type == MediaType.TV }
            val monthly = IntArray(12)
            entries.forEach { entry -> entry.months.forEach { monthly[it]++ } }
            val busiest = monthly.indices.maxBy { monthly[it] }
            fun top(names: List<String>, atLeast: Int) =
                names.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= atLeast }?.key

            val rated = entries.filter { it.item.userRating != null }
                .sortedWith(compareByDescending<Entry> { it.item.userRating }.thenByDescending { it.last })
            val best = (rated.ifEmpty { shows.sortedWith(compareByDescending<Entry> { it.months.size }.thenByDescending { it.last }) })
                .take(3).map { it.item }
            val recent = entries.sortedByDescending { it.last }.map { it.item }

            return YearSummary(
                year = year,
                movies = movies.size,
                shows = shows.size,
                episodes = shows.sumOf { it.months.size },
                totalMinutes = movies.sumOf { (it.item.runtime ?: 0).coerceAtLeast(0) } +
                    shows.sumOf { it.months.size * (it.item.episodeRuntime ?: WatchStats.UNKNOWN_EPISODE_MINUTES) },
                topGenre = top(entries.flatMap { it.item.genres.distinct() }, atLeast = 1),
                topActor = top(entries.flatMap { it.item.cast.distinct() }, atLeast = 2),
                busiestMonth = busiest,
                busiestMonthCount = monthly[busiest],
                best = best,
                bestIsRated = rated.isNotEmpty(),
                cover = (best + recent).firstOrNull { !it.backdropPath.isNullOrBlank() }
            )
        }
    }
}
