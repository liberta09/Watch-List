package com.kaan.watchlist.screens.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.MyListTabKind
import com.kaan.watchlist.domain.model.MyListTabs
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.FilterChip
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.episodeProgress
import com.kaan.watchlist.ui.components.posterGridCells
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.Hairline
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.util.PlayProgressItem
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

private const val ALL = "ALL"

@Composable
fun MyListTab(
    viewModel: MediaViewModel,
    bottomSpace: Dp,
    onMediaClick: (MediaItem) -> Unit,
    onNavigateToStats: () -> Unit,
    onGoToDiscover: () -> Unit
) {
    val myList by viewModel.myList.collectAsState()
    val playProgress by viewModel.playProgress.collectAsState()
    val nextEpisodes by viewModel.nextEpisodes.collectAsState()

    var selectedTab by rememberSaveable { mutableStateOf(MyListTabKind.WATCHING) }
    var filterType by rememberSaveable { mutableStateOf(ALL) } // ALL, MOVIE, TV
    var filterGenre by rememberSaveable { mutableStateOf(ALL) }
    var sortBy by rememberSaveable { mutableStateOf("ADDED_DESC") }
    var showSortSheet by remember { mutableStateOf(false) }

    val playByKey = remember(playProgress) { playProgress.associateBy { it.tmdbId to it.mediaType } }
    val groups = remember(myList, playByKey) { MyListTabs.split(myList, playByKey.keys) }
    val allGenres = remember(myList) { myList.flatMap { it.genres }.distinct().sorted() }
    // Listeden çıkan bir tür filtrede takılı kalmasın.
    val genre = filterGenre.takeIf { it in allGenres } ?: ALL

    LaunchedEffect(groups[MyListTabKind.WATCHING]) {
        viewModel.loadNextEpisodes(groups[MyListTabKind.WATCHING].orEmpty())
    }

    val shown = groups[selectedTab].orEmpty()
        .filter { (filterType == ALL || it.type.name == filterType) && (genre == ALL || genre in it.genres) }
        .distinctBy { it.mediaKey }
        .sortedWith(comparator(sortBy))

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = ScreenPadding, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.home_tab_my_list), style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.weight(1f))
            RoundIconButton(R.drawable.ic_wl_stats, stringResource(R.string.stats_title), onNavigateToStats)
        }

        Row(Modifier.padding(horizontal = ScreenPadding)) {
            ListTab(R.string.my_list_tab_watching, groups[MyListTabKind.WATCHING].orEmpty().size, selectedTab == MyListTabKind.WATCHING, Modifier.weight(1f)) { selectedTab = MyListTabKind.WATCHING }
            ListTab(R.string.my_list_tab_to_watch, groups[MyListTabKind.TO_WATCH].orEmpty().size, selectedTab == MyListTabKind.TO_WATCH, Modifier.weight(1f)) { selectedTab = MyListTabKind.TO_WATCH }
            ListTab(R.string.my_list_tab_watched, groups[MyListTabKind.WATCHED].orEmpty().size, selectedTab == MyListTabKind.WATCHED, Modifier.weight(1f)) { selectedTab = MyListTabKind.WATCHED }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = ScreenPadding, end = 14.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(stringResource(R.string.my_list_all), filterType == ALL, { filterType = ALL })
            FilterChip(stringResource(R.string.my_list_movie), filterType == MediaType.MOVIE.name, { filterType = MediaType.MOVIE.name })
            FilterChip(stringResource(R.string.my_list_tv), filterType == MediaType.TV.name, { filterType = MediaType.TV.name })
            Row(
                modifier = Modifier
                    .weight(1f)
                    .tvFocusable(shape = Shapes.chip, onClick = { showSortSheet = true })
                    .semantics { role = Role.Button }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val filtered = genre != ALL
                WlIcon(R.drawable.ic_wl_sort, tint = if (filtered) AccentText else TextSecondary, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (filtered) genre else stringResource(sortLabel(sortBy)),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (filtered) AccentText else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (shown.isEmpty()) {
            val tabEmpty = groups[selectedTab].orEmpty().isEmpty()
            MessagePane(
                text = stringResource(
                    when {
                        !tabEmpty -> R.string.my_list_no_match
                        selectedTab == MyListTabKind.WATCHING -> R.string.my_list_empty_watching
                        selectedTab == MyListTabKind.TO_WATCH -> R.string.my_list_empty_to_watch
                        else -> R.string.my_list_empty_watched
                    }
                ),
                actionText = stringResource(if (tabEmpty) R.string.go_to_discover else R.string.my_list_clear_filter),
                onAction = { if (tabEmpty) onGoToDiscover() else { filterType = ALL; filterGenre = ALL } },
                modifier = Modifier.padding(bottom = bottomSpace)
            )
        } else {
            LazyVerticalGrid(
                columns = posterGridCells(),
                contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = if (rememberIsTv()) 6.dp else 0.dp, bottom = bottomSpace),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown, key = { "${it.type}-${it.id}" }) { media ->
                    val play = playByKey[media.mediaKey]
                    MediaCard(
                        media = media,
                        onClick = { onMediaClick(media) },
                        fillWidth = true,
                        subtitle = cardInfo(media, selectedTab, play, media.mediaKey in nextEpisodes, nextEpisodes[media.mediaKey]),
                        progress = media.episodeProgress() ?: play?.let { it.percent / 100f },
                        onToggleWatched = { viewModel.toggleWatchedStatus(it) },
                        onToggleList = { viewModel.toggleList(it) }
                    )
                }
            }
        }
    }

    if (showSortSheet) {
        SortSheet(sortBy, { sortBy = it }, allGenres, genre, { filterGenre = it }, onDismiss = { showSortSheet = false })
    }
}

/** İzliyorum'da kalınan yer, İzlendi'de "Puanın 9", diğerlerinde yıl. */
@Composable
private fun cardInfo(
    media: MediaItem,
    tab: MyListTabKind,
    play: PlayProgressItem?,
    nextKnown: Boolean,
    next: com.kaan.watchlist.domain.model.NextEpisode?
): String? = when {
    tab == MyListTabKind.WATCHED -> media.userRating?.let { stringResource(R.string.my_list_your_rating, it) }
    tab == MyListTabKind.TO_WATCH -> null
    media.type == MediaType.TV && next != null -> UiText.episode(next.season, next.episode)
    media.type == MediaType.TV && nextKnown -> media.totalEpisodes?.let { stringResource(R.string.detail_season_progress, media.watchedEpisodes.size, it) }
    play != null -> UiText.playProgress(play, withType = false)
    else -> null
}

@Composable
private fun ListTab(title: Int, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, onClick = onClick)
            .semantics { role = Role.Tab; this.selected = selected }
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
            Text(
                "${stringResource(title)} $count",
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) TextPrimary else TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
        Box(Modifier.fillMaxWidth().height(3.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().height(if (selected) 3.dp else 1.dp).background(if (selected) AccentLine else Hairline))
        }
    }
}

private fun sortLabel(key: String): Int = when (key) {
    "VOTE_DESC" -> R.string.sort_tmdb_score_short
    "RATING_DESC" -> R.string.sort_my_score_short
    "NAME_ASC" -> R.string.sort_name_short
    "WATCHED_DESC" -> R.string.sort_date_watched_short
    else -> R.string.sort_date_added_short
}

private fun comparator(sortBy: String): Comparator<MediaItem> = Comparator { a, b ->
    when (sortBy) {
        "VOTE_DESC" -> (b.voteAverage ?: 0.0).compareTo(a.voteAverage ?: 0.0)
        "RATING_DESC" -> (b.userRating ?: 0).compareTo(a.userRating ?: 0)
        "NAME_ASC" -> a.title.compareTo(b.title, ignoreCase = true)
        "WATCHED_DESC" -> (b.watchedAt ?: 0L).compareTo(a.watchedAt ?: 0L)
        else -> (b.addedAt ?: 0L).compareTo(a.addedAt ?: 0L)
    }
}

/** Sıralama ve tür (kategori) filtresi aynı pencerede. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SortSheet(
    sortBy: String,
    onSort: (String) -> Unit,
    genres: List<String>,
    genre: String,
    onGenre: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlSheet(onDismiss, stringResource(R.string.sort_title)) {
        listOf(
            "ADDED_DESC" to R.string.sort_date_added,
            "VOTE_DESC" to R.string.sort_tmdb_score,
            "RATING_DESC" to R.string.sort_my_score,
            "NAME_ASC" to R.string.sort_name,
            "WATCHED_DESC" to R.string.sort_date_watched
        ).forEachIndexed { index, (key, label) ->
            OptionRow(stringResource(label), sortBy == key, { onSort(key); onDismiss() }, if (index == 0) focus else null)
        }
        if (genres.size > 1) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.genres), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            FlowRow {
                FilterChip(stringResource(R.string.my_list_all_genres), genre == ALL, { onGenre(ALL); onDismiss() })
                genres.forEach { FilterChip(it, genre == it, { onGenre(it); onDismiss() }) }
            }
        }
    }
}
