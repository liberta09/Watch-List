package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.ProgressLine
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.ScreenHeader
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ProgressTrack
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.text.DateFormatSymbols
import java.util.Calendar

@Composable
fun StatsScreen(navController: NavController, viewModel: MediaViewModel) {
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)

    val watched = myList.filter { it.isWatched }
    val watchedMovies = watched.filter { it.type == MediaType.MOVIE }
    val watchedTvCount = watched.size - watchedMovies.size
    val totalEpisodes = myList.sumOf { it.watchedEpisodes.size }

    val missingRuntime = watchedMovies.count { (it.runtime ?: 0) <= 0 }
    val totalMinutes = watchedMovies.sumOf { (it.runtime ?: 0).coerceAtLeast(0) } +
        myList.filter { it.type == MediaType.TV }.sumOf { it.watchedEpisodes.size * (it.episodeRuntime ?: 45) } // bilinmiyorsa 45 dk
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    val durationText = when {
        hours >= 24 -> stringResource(R.string.stats_time_days, (hours / 24).toString(), (hours % 24).toString())
        hours > 0 -> stringResource(R.string.stats_time_hours, hours.toString(), mins.toString())
        else -> stringResource(R.string.stats_time_mins, mins.toString())
    }

    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    fun field(time: Long, field: Int) = Calendar.getInstance().apply { timeInMillis = time }.get(field)
    val thisYearCount = myList.count { item -> item.watchedAt?.let { field(it, Calendar.YEAR) == currentYear } ?: false }
    val monthCounts = IntArray(12)
    watched.forEach { item -> item.watchedAt?.let { monthCounts[field(it, Calendar.MONTH).coerceIn(0, 11)]++ } }

    val allGenres = watched.flatMap { it.genres }
    val genreCounts = allGenres.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5)
    val castCounts = watched.flatMap { it.cast }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5)

    val rated = myList.filter { it.userRating != null }
    val average = if (rated.isEmpty()) 0.0 else rated.map { it.userRating ?: 0 }.average()
    val topRated = rated.sortedByDescending { it.userRating }.take(3)

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        ScreenHeader(
            title = stringResource(R.string.stats_title),
            onBack = { navController.popBackStack() },
            backDescription = stringResource(R.string.general_back),
            focusRequester = backFocus
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = ScreenPadding)
                .padding(bottom = 32.dp)
                .widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // TV'de kaydırma için kartlar odak alır.
            StatCard(stringResource(R.string.stats_total_watch_time)) {
                Text(durationText, style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
                if (missingRuntime > 0) Small(stringResource(R.string.stats_missing_movie_runtime, missingRuntime))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Figure(watchedMovies.size, stringResource(R.string.my_list_movie), Modifier.weight(1f))
                    Figure(watchedTvCount, stringResource(R.string.my_list_tv), Modifier.weight(1f))
                    Figure(totalEpisodes, stringResource(R.string.stats_episodes), Modifier.weight(1f))
                }
            }

            StatCard(stringResource(R.string.stats_in_year, currentYear)) {
                Text(stringResource(R.string.stats_items_watched, thisYearCount), style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            }

            StatCard(stringResource(R.string.stats_monthly_chart)) {
                val max = monthCounts.max().coerceAtLeast(1)
                val months = DateFormatSymbols(UiText.locale).shortMonths
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    monthCounts.forEachIndexed { index, count ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.BottomCenter) {
                                Box(
                                    Modifier.fillMaxWidth().height(if (count == 0) 2.dp else (100f * count / max).dp)
                                        .clip(Shapes.small).background(if (count == 0) ProgressTrack else AccentLine)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(months[index].take(3), style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                        }
                    }
                }
            }

            if (genreCounts.isNotEmpty()) {
                StatCard(stringResource(R.string.stats_top_genres)) {
                    genreCounts.forEach { (genre, count) ->
                        ValueRow(genre, stringResource(R.string.stats_items_count, count))
                        ProgressLine(count.toFloat() / allGenres.size, Modifier.fillMaxWidth().clip(Shapes.small).background(ProgressTrack))
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            if (castCounts.isNotEmpty()) {
                StatCard(stringResource(R.string.stats_top_actors)) {
                    castCounts.forEach { (name, count) -> ValueRow(name, stringResource(R.string.stats_productions_count, count)) }
                }
            }

            StatCard(stringResource(R.string.stats_scores)) {
                ValueRow(
                    stringResource(R.string.stats_average_score),
                    if (average > 0) "${UiText.rating(average)} / 10" else stringResource(R.string.detail_no_rating_yet)
                )
                if (topRated.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Small(stringResource(R.string.stats_highest_rated))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        topRated.forEach { media ->
                            Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Artwork(media.posterUrl, media.title, Modifier.width(80.dp).height(120.dp), Shapes.poster)
                                Spacer(Modifier.height(6.dp))
                                Text(media.userRating.toString(), style = MaterialTheme.typography.titleMedium, color = WarmAccent)
                            }
                        }
                    }
                }
            }

            StatCard(stringResource(R.string.stats_collection)) {
                ValueRow(stringResource(R.string.stats_total_records), myList.size.toString())
                ValueRow(stringResource(R.string.stats_watched), watched.size.toString())
                ValueRow(stringResource(R.string.stats_to_watch), (myList.size - watched.size).toString())
                ValueRow(stringResource(R.string.stats_favorites), favorites.size.toString())
            }
        }
    }
}

@Composable
private fun StatCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().statCardFocus().clip(Shapes.button).background(SurfaceColor).padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = TextSecondary)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun Modifier.statCardFocus(): Modifier =
    if (rememberIsTv()) tvFocusable(shape = Shapes.button, scaleOnFocus = 1f, onClick = {}) else this

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted)

@Composable
private fun Figure(value: Int, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
        Small(label)
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
    }
}
