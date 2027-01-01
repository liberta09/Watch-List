package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.BadgeRules
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.WatchStats
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.Backdrop
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.BarColor
import com.kaan.watchlist.ui.theme.Hairline
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.text.DateFormatSymbols
import java.util.Calendar
import kotlinx.coroutines.flow.first

/** İstatistikler. Sayılar [WatchStats]'tan gelir; dar ekranda alt alta, geniş ekranda sütunlar halinde. */
@Composable
fun StatsScreen(navController: NavController, viewModel: MediaViewModel) {
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val stats = remember(myList) { WatchStats.of(myList) }
    val cover = remember(myList) { WatchStats.coverItem(myList)?.backdropUrl }
    val window = rememberWindowSize()
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)
    val scroll = rememberScrollState()
    val openMedia: (MediaItem) -> Unit = { navController.navigate(Screen.Detail.createRoute(it.type, it.id)) }
    val back: () -> Unit = { navController.popBackStack() }

    val openYear: () -> Unit = { navController.navigate(Screen.YearSummary.createRoute()) }
    val goals by viewModel.goals.collectAsState()
    val ownLists by viewModel.ownLists.collectAsState()
    val goalRow: @Composable () -> Unit = { GoalRow(myList, favorites, ownLists, goals) { navController.navigate(Screen.Goal.route) } }

    Box(Modifier.fillMaxSize().background(AppBackground).scrollWithDpad(scroll)) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Backdrop(cover, if (window.isWide && !window.isShort) 330.dp else 260.dp, scrim(0f to 0.5f, 0.3f to 0.68f, 0.65f to 0.82f, 1f to 1f))
            Column(
                Modifier.fillMaxWidth().statusBarsPadding().navigationBarsPadding()
                    .padding(start = window.side, end = window.side, top = if (window.isWide) 16.dp else 8.dp, bottom = 40.dp)
            ) {
                if (window.isWide) WideContent(stats, favorites.size, window, backFocus, back, openMedia, openYear, goalRow)
                else PhoneContent(stats, favorites.size, backFocus, back, openMedia, openYear, goalRow)
            }
        }
        StatusBarShade(scroll.value > 200)
    }
}

@Composable
private fun totalText(stats: WatchStats): String =
    if (stats.hours > 0) stringResource(R.string.stats_hours, stats.hours) else stringResource(R.string.stats_minutes, stats.totalMinutes)

@Composable
private fun ColumnScope.PhoneContent(
    stats: WatchStats, favorites: Int, backFocus: FocusRequester, onBack: () -> Unit, onOpen: (MediaItem) -> Unit, onOpenYear: () -> Unit, goalRow: @Composable () -> Unit
) {
    Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, focusRequester = backFocus)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.stats_until_now), style = MaterialTheme.typography.bodyMedium, color = TextSoft)
    BigText(totalText(stats), 60)
    Spacer(Modifier.height(4.dp))
    Text(
        if (stats.hours >= 24) stringResource(R.string.stats_that_is_days, stats.hours / 24, stats.hours % 24) else stringResource(R.string.stats_that_is),
        style = MaterialTheme.typography.bodyLarge, color = TextSoft
    )
    MissingRuntime(stats)
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FigureCard(stats.watchedMovies, R.string.stats_figure_movies, Modifier.weight(1f))
        FigureCard(stats.watchedShows, R.string.stats_figure_shows, Modifier.weight(1f))
        FigureCard(stats.episodes, R.string.settings_figure_episodes, Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    goalRow()
    Gap()
    YearChart(stats, barHeight = 84.dp, gap = 6.dp, longNames = false, onOpenYear)
    Gap()
    TopRated(stats, wide = false, onOpen)
    if (stats.topGenres.isNotEmpty()) { Gap(); Genres(stats) }
    if (stats.topCast.isNotEmpty()) { Gap(); Cast(stats) }
    Gap()
    Collection(stats, favorites)
}

@Composable
private fun WideContent(
    stats: WatchStats, favorites: Int, window: WindowSize, backFocus: FocusRequester, onBack: () -> Unit, onOpen: (MediaItem) -> Unit, onOpenYear: () -> Unit,
    goalRow: @Composable () -> Unit
) {
    val roomy = window.width >= 1100.dp
    RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, Modifier.offset(x = (-12).dp), focusRequester = backFocus)
    Spacer(Modifier.height(if (window.isShort) 4.dp else 18.dp))
    Text(stringResource(R.string.stats_until_now_wide), style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), color = TextPrimary)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            BigText(totalText(stats), if (roomy) 104 else 64)
            if (stats.hours >= 24) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.stats_equals_days, stats.hours / 24, stats.hours % 24), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp), color = TextSoft)
            }
            MissingRuntime(stats)
        }
        Spacer(Modifier.width(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(if (roomy) 48.dp else 26.dp)) {
            WideFigure(stats.watchedMovies.toString(), R.string.stats_figure_movies, roomy)
            WideFigure(stats.watchedShows.toString(), R.string.stats_figure_shows, roomy)
            WideFigure(stats.episodes.toString(), R.string.settings_figure_episodes, roomy)
            WideFigure(stats.averageRating?.let { UiText.rating(it) } ?: stringResource(R.string.stats_none), R.string.settings_figure_average, roomy, WarmAccent)
        }
    }
    Spacer(Modifier.height(32.dp))
    goalRow()
    Spacer(Modifier.height(36.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(if (roomy) 56.dp else 32.dp)) {
        Column(Modifier.weight(1.25f)) { YearChart(stats, barHeight = 132.dp, gap = if (roomy) 10.dp else 6.dp, longNames = true, onOpenYear) }
        Column(Modifier.weight(1f)) { TopRated(stats, wide = true, onOpen) }
    }
    Spacer(Modifier.height(40.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(if (roomy) 56.dp else 32.dp)) {
        if (stats.topGenres.isNotEmpty()) Column(Modifier.weight(1f)) { Genres(stats) }
        if (stats.topCast.isNotEmpty()) Column(Modifier.weight(1f)) { Cast(stats) }
        Column(Modifier.weight(1f)) { Collection(stats, favorites) }
    }
}

@Composable
private fun Gap() = Spacer(Modifier.height(28.dp))

@Composable
internal fun BigText(text: String, sizeSp: Int) {
    // Çok büyük sayı veya yazı boyutunda satıra sığana kadar küçülür.
    BasicText(
        text,
        style = MaterialTheme.typography.displayLarge.copy(color = TextPrimary, letterSpacing = (-0.04).em, lineHeight = 1.05.em),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = sizeSp.sp, stepSize = 2.sp),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Hedef ve rozetler sayfasının girişi. */
@Composable
private fun GoalRow(myList: List<MediaItem>, favorites: List<MediaItem>, ownLists: List<OwnList>, goals: Map<Int, Int>, onClick: () -> Unit) {
    val now = remember { Calendar.getInstance() }
    val goal = goals[now.get(Calendar.YEAR)]
    val count = remember(myList) { GoalRules.watchedIn(myList, now.get(Calendar.YEAR)).size }
    val badges = remember(myList, favorites, ownLists) { BadgeRules.of(myList, favorites, ownLists).count { it.isEarned } }
    val earned = pluralStringResource(R.plurals.badges_earned, badges, badges)
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(16.dp), scaleOnFocus = 1.01f, onClick = onClick).semantics { role = Role.Button }
            .clip(RoundedCornerShape(16.dp)).background(SurfaceColor).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(R.drawable.ic_wl_trophy, tint = WarmAccent, size = 28.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.goal_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                if (goal == null) stringResource(R.string.goal_row_empty, earned)
                else stringResource(R.string.goal_row, pluralStringResource(R.plurals.goal_count, goal, count, goal), earned),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSoft
            )
        }
        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextSecondary, size = 20.dp)
    }
}

@Composable
private fun MissingRuntime(stats: WatchStats) {
    if (stats.moviesWithoutRuntime == 0) return
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.stats_missing_movie_runtime, stats.moviesWithoutRuntime), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
}

@Composable
private fun FigureCard(value: Int, label: Int, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(SurfaceColor).padding(horizontal = 14.dp, vertical = 13.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium.copy(lineHeight = 29.sp), color = TextPrimary, maxLines = 1)
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
    }
}

@Composable
private fun WideFigure(value: String, label: Int, roomy: Boolean, color: Color = TextPrimary) {
    Column {
        Text(value, style = MaterialTheme.typography.displayMedium.copy(fontSize = if (roomy) 40.sp else 28.sp, lineHeight = if (roomy) 44.sp else 32.sp), color = color, maxLines = 1)
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSoft, maxLines = 1)
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, color = TextPrimary)

@Composable
private fun YearChart(stats: WatchStats, barHeight: Dp, gap: Dp, longNames: Boolean, onOpenYear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stats.year.toString(), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(pluralStringResource(R.plurals.stats_year_count, stats.watchedThisYear, stats.watchedThisYear), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        SecondaryButton(stringResource(R.string.year_title), onOpenYear, icon = R.drawable.ic_wl_stats, minHeight = 48.dp)
    }
    Spacer(Modifier.height(16.dp))
    val symbols = DateFormatSymbols(UiText.locale)
    val max = stats.monthly.max().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
        stats.monthly.forEachIndexed { index, count ->
            val current = index == stats.currentMonth
            val description = stringResource(R.string.stats_month_value, symbols.months[index], count)
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    count.toString(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (current) TextPrimary else TextSecondary, maxLines = 1, softWrap = false
                )
                Box(
                    Modifier.fillMaxWidth().height((barHeight * (count.toFloat() / max)).coerceAtLeast(3.dp))
                        .clip(RoundedCornerShape(if (longNames) 8.dp else 6.dp)).background(if (current) AccentLine else BarColor)
                )
                val month = symbols.shortMonths[index].take(if (longNames) 3 else 1)
                Text(month, style = MaterialTheme.typography.bodySmall.copy(fontSize = if (longNames) 13.sp else 12.sp), color = TextSecondary, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun TopRated(stats: WatchStats, wide: Boolean, onOpen: (MediaItem) -> Unit) {
    Heading(stringResource(R.string.stats_top_rated))
    Spacer(Modifier.height(12.dp))
    if (stats.topRated.isEmpty()) {
        DialogText(stringResource(R.string.stats_no_ratings))
        return
    }
    Row(Modifier.widthIn(max = 620.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp)) {
        repeat(3) { index ->
            val media = stats.topRated.getOrNull(index)
            if (media == null) {
                Spacer(Modifier.weight(1f))
            } else {
                Column(Modifier.weight(1f).tvFocusable(shape = Shapes.poster, onClick = { onOpen(media) }).semantics { role = Role.Button }) {
                    Artwork(media.posterUrl, media.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f), Shapes.poster)
                    Spacer(Modifier.height(7.dp))
                    Text(media.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (wide) {
                        Text(stringResource(R.string.my_list_your_rating, media.userRating ?: 0), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    } else {
                        Text(media.userRating.toString(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = WarmAccent)
                    }
                }
            }
        }
    }
}

@Composable
private fun Genres(stats: WatchStats) {
    Heading(stringResource(R.string.stats_genres))
    val max = stats.topGenres.first().second
    stats.topGenres.forEach { (genre, count) ->
        Spacer(Modifier.height(14.dp))
        Row {
            Text(genre, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            Text(count.toString(), style = MaterialTheme.typography.titleMedium, color = TextSecondary)
        }
        Spacer(Modifier.height(7.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(SurfaceColor)) {
            Box(Modifier.fillMaxWidth(count.toFloat() / max).height(6.dp).clip(RoundedCornerShape(3.dp)).background(AccentLine))
        }
    }
}

@Composable
private fun Cast(stats: WatchStats) {
    Heading(stringResource(R.string.stats_actors))
    Spacer(Modifier.height(4.dp))
    stats.topCast.forEachIndexed { index, (name, count) ->
        ValueRow(name, stringResource(R.string.stats_productions_count, count), divider = index != stats.topCast.lastIndex)
    }
}

@Composable
private fun Collection(stats: WatchStats, favorites: Int) {
    Heading(stringResource(R.string.stats_collection))
    Spacer(Modifier.height(4.dp))
    ValueRow(
        stringResource(R.string.stats_average_score),
        stats.averageRating?.let { "${UiText.rating(it)} / 10" } ?: stringResource(R.string.detail_no_rating_yet)
    )
    ValueRow(stringResource(R.string.stats_total_records), stats.totalRecords.toString())
    ValueRow(stringResource(R.string.stats_watched), stats.watched.toString())
    ValueRow(stringResource(R.string.stats_to_watch), stats.toWatch.toString())
    ValueRow(stringResource(R.string.stats_favorites), favorites.toString(), divider = false)
}

@Composable
private fun ValueRow(label: String, value: String, divider: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSecondary)
    }
    if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
}
