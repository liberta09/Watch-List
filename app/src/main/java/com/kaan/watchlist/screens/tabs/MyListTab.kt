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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.MyListTabKind
import com.kaan.watchlist.domain.model.MyListTabs
import com.kaan.watchlist.domain.model.NextEpisode
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.FilterChip
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.episodeProgress
import com.kaan.watchlist.ui.components.posterColumns
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.Hairline
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.PanelColor
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.util.PlayProgressItem
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

internal const val ALL = "ALL"
internal const val SORT_ADDED = "ADDED_DESC"

@Composable
fun MyListTab(
    viewModel: MediaViewModel,
    bottomSpace: Dp,
    onMediaClick: (MediaItem) -> Unit,
    onNavigateToStats: () -> Unit,
    onOpenLists: () -> Unit,
    listsFocus: FocusRequester?,
    onGoToDiscover: () -> Unit
) {
    val myList by viewModel.myList.collectAsState()
    val playProgress by viewModel.playProgress.collectAsState()
    val nextEpisodes by viewModel.nextEpisodes.collectAsState()

    var selectedTab by rememberSaveable { mutableStateOf(MyListTabKind.WATCHING) }
    var filterType by rememberSaveable { mutableStateOf(ALL) } // ALL, MOVIE, TV
    var filterGenre by rememberSaveable { mutableStateOf(ALL) }
    var sortBy by rememberSaveable { mutableStateOf(SORT_ADDED) }
    var showSortSheet by remember { mutableStateOf(false) }
    val window = rememberWindowSize()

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
        .sortedWith(mediaComparator(sortBy))

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        val tabs = listOf(
            MyListTabKind.WATCHING to R.string.my_list_tab_watching,
            MyListTabKind.TO_WATCH to R.string.my_list_tab_to_watch,
            MyListTabKind.WATCHED to R.string.my_list_tab_watched
        )
        // Büyük yazıda başlık, sekmeler ve "Listelerim" tek satıra sığmaz.
        val tabsBelow = window.isPhone || (window.width - window.side * 2) / LocalDensity.current.fontScale < 700.dp
        Row(
            Modifier.fillMaxWidth()
                .padding(start = window.side, end = if (window.isPhone) 8.dp else window.side, top = if (window.isPhone || window.isShort) 12.dp else 24.dp, bottom = if (window.isPhone) 6.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ScreenTitle(stringResource(R.string.home_tab_my_list), window, Modifier.weight(1f))
            if (!tabsBelow) {
                Row(Modifier.clip(RoundedCornerShape(28.dp)).background(PanelColor).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    tabs.forEach { (kind, title) -> SegmentTab(title, groups[kind].orEmpty().size, selectedTab == kind) { selectedTab = kind } }
                }
                Spacer(Modifier.width(8.dp))
            }
            SecondaryButton(stringResource(R.string.lists_title), onOpenLists, if (listsFocus != null) Modifier.focusRequester(listsFocus) else Modifier, R.drawable.ic_wl_lists, minHeight = 44.dp)
            Spacer(Modifier.width(4.dp))
            RoundIconButton(R.drawable.ic_wl_stats, stringResource(R.string.stats_title), onNavigateToStats)
        }

        if (tabsBelow) {
            Row(Modifier.padding(horizontal = window.side), verticalAlignment = Alignment.Bottom) {
                tabs.forEach { (kind, title) -> ListTab(title, groups[kind].orEmpty().size, selectedTab == kind, Modifier.weight(1f)) { selectedTab = kind } }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = window.side, end = window.side, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TypeChips(filterType) { filterType = it }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                val filtered = genre != ALL
                SortButton(if (filtered) genre else stringResource(sortLabel(sortBy)), active = filtered, large = !window.isPhone) { showSortSheet = true }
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
                columns = GridCells.Fixed(posterColumns(window)),
                contentPadding = PaddingValues(start = window.side, end = window.side, top = if (rememberIsTv()) 6.dp else 0.dp, bottom = bottomSpace),
                horizontalArrangement = Arrangement.spacedBy(if (window.isPhone) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (window.isPhone) 18.dp else 26.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown, key = { "${it.type}-${it.id}" }) { media ->
                    val play = playByKey[media.mediaKey]
                    MediaCard(
                        media = media,
                        onClick = { onMediaClick(media) },
                        fillWidth = true,
                        large = !window.isPhone,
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

/** Sekmelerin büyük başlığı; geniş ekranda daha iri. */
@Composable
internal fun ScreenTitle(text: String, window: WindowSize, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.headlineLarge
    Text(
        text, style = if (window.isPhone || window.isShort) style else style.copy(fontSize = 44.sp, lineHeight = 50.sp),
        color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier
    )
}

@Composable
internal fun TypeChips(selected: String, onSelect: (String) -> Unit) {
    FilterChip(stringResource(R.string.my_list_all), selected == ALL, { onSelect(ALL) })
    FilterChip(stringResource(R.string.my_list_movie), selected == MediaType.MOVIE.name, { onSelect(MediaType.MOVIE.name) })
    FilterChip(stringResource(R.string.my_list_tv), selected == MediaType.TV.name, { onSelect(MediaType.TV.name) })
}

@Composable
internal fun SortButton(text: String, active: Boolean, large: Boolean, onClick: () -> Unit) {
    val color = if (active) AccentText else TextSoft
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .tvFocusable(shape = Shapes.chip, onClick = onClick)
            .semantics { role = Role.Button }
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(R.drawable.ic_wl_sort, tint = color, size = 19.dp)
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = if (large) 15.sp else 14.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Geniş ekranda başlığın sağındaki sekme. */
@Composable
private fun SegmentTab(title: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier.tvFocusable(shape = shape, scaleOnFocus = 1f, onClick = onClick)
            .semantics { role = Role.Tab; this.selected = selected }
            .clip(shape)
            .background(if (selected) ButtonLight else Color.Transparent)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("${stringResource(title)} $count", style = MaterialTheme.typography.labelLarge, color = if (selected) OnButtonLight else TextSecondary, maxLines = 1)
    }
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

internal fun sortLabel(key: String): Int = when (key) {
    "VOTE_DESC" -> R.string.sort_tmdb_score_short
    "RATING_DESC" -> R.string.sort_my_score_short
    "NAME_ASC" -> R.string.sort_name_short
    "WATCHED_DESC" -> R.string.sort_date_watched_short
    else -> R.string.sort_date_added_short
}

internal fun mediaComparator(sortBy: String): Comparator<MediaItem> = Comparator { a, b ->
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
internal fun SortSheet(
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
            SORT_ADDED to R.string.sort_date_added,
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
