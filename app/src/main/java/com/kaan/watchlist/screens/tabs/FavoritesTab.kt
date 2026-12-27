package com.kaan.watchlist.screens.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.flow.drop

/** Favoriler: en yüksek puanlı (hiç puan yoksa en son eklenen) büyük kartta, kalanlar ızgarada. */
@Composable
fun FavoritesTab(viewModel: MediaViewModel, bottomSpace: Dp, onMediaClick: (MediaItem) -> Unit, onGoToDiscover: () -> Unit) {
    val favorites by viewModel.favorites.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val window = rememberWindowSize()

    var filterType by rememberSaveable { mutableStateOf(ALL) }
    var sortBy by rememberSaveable { mutableStateOf(SORT_ADDED) }
    var showSortSheet by remember { mutableStateOf(false) }

    // Favoriler eklenme sırasıyla durur; en yeni sonda.
    val all = remember(favorites, myList) { favorites.distinctBy { it.mediaKey }.map { viewModel.withUserState(it, myList, favorites) }.asReversed() }
    val filtered = all.filter { filterType == ALL || it.type.name == filterType }
    val best = filtered.maxByOrNull { it.userRating ?: 0 }
    val rest = filtered.filter { it !== best }.let { if (sortBy == SORT_ADDED) it else it.sortedWith(mediaComparator(sortBy)) }

    val card: @Composable (MediaItem, Modifier) -> Unit = { media, modifier ->
        MediaCard(
            media = media,
            onClick = { onMediaClick(media) },
            modifier = modifier,
            fillWidth = true,
            large = !window.isPhone,
            subtitle = media.userRating?.let { stringResource(R.string.my_list_your_rating, it) },
            subtitleColor = if (media.userRating != null && window.isPhone) WarmAccent else TextSecondary,
            onToggleWatched = { viewModel.toggleWatchedOrAdd(it) },
            onToggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) }
        )
    }
    val filters: @Composable RowScope.() -> Unit = {
        TypeChips(filterType) { filterType = it }
    }
    val sort: @Composable () -> Unit = { SortButton(stringResource(sortLabel(sortBy)), active = false, large = !window.isPhone) { showSortSheet = true } }

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = window.side, end = window.side, top = if (window.isPhone || window.isShort) 12.dp else 24.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ScreenTitle(stringResource(R.string.home_tab_favorites), window, Modifier.weight(1f))
            if (window.isPhone) {
                if (all.isNotEmpty()) {
                    Text(pluralStringResource(R.plurals.favorites_count, all.size, all.size), style = MaterialTheme.typography.titleMedium, color = TextSecondary)
                }
            } else if (all.isNotEmpty()) {
                sort()
                Spacer(Modifier.width(18.dp))
                Row(content = filters)
            }
        }

        if (all.isEmpty()) {
            MessagePane(
                text = stringResource(R.string.empty_favorites),
                actionText = stringResource(R.string.go_to_discover),
                onAction = onGoToDiscover,
                modifier = Modifier.padding(bottom = bottomSpace)
            )
            return@Column
        }

        val columns = if (window.isPhone) 3 else if (window.width >= 1100.dp) 8 else if (window.isWide) 6 else 4
        // Geniş ekranda büyük kart sol yarıyı, iki satır yüksekliğinde kaplar.
        val beside = if (window.isWide) rest.take(columns) else emptyList()
        val gap = if (window.isPhone) 12.dp else 18.dp
        val rowGap = if (window.isPhone) 18.dp else 22.dp
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = window.side, end = window.side, top = if (rememberIsTv()) 6.dp else 0.dp, bottom = bottomSpace),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(rowGap),
            modifier = Modifier.fillMaxSize()
        ) {
            if (best != null) {
                fullRow("best") {
                    if (beside.isNotEmpty()) {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            BestCard(best, window, Modifier.weight(1f).fillMaxHeight()) { onMediaClick(best) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(rowGap)) {
                                repeat(2) { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                        repeat(columns / 2) { column ->
                                            val media = beside.getOrNull(row * columns / 2 + column)
                                            if (media != null) card(media, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        BestCard(best, window, Modifier.fillMaxWidth().height(if (window.isPhone) 212.dp else if (window.isShort) 200.dp else 300.dp)) { onMediaClick(best) }
                    }
                }
            }
            if (window.isPhone) {
                fullRow("filters") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        filters()
                        Spacer(Modifier.weight(1f))
                        sort()
                    }
                }
            }
            if (filtered.isEmpty()) {
                fullRow("empty") {
                    MessagePane(
                        text = stringResource(R.string.my_list_no_match),
                        actionText = stringResource(R.string.my_list_clear_filter),
                        onAction = { filterType = ALL },
                        modifier = Modifier.height(240.dp)
                    )
                }
            }
            items(rest.drop(beside.size), key = { "${it.type}-${it.id}" }) { media -> card(media, Modifier) }
        }
    }

    if (showSortSheet) {
        SortSheet(sortBy, { sortBy = it }, genres = emptyList(), genre = ALL, onGenre = {}, onDismiss = { showSortSheet = false })
    }
}

@Composable
private fun BestCard(media: MediaItem, window: WindowSize, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val rating = media.userRating
    val large = window.isWide && !window.isShort
    Box(modifier.tvFocusable(shape = shape, scaleOnFocus = 1.01f, onClick = onClick).semantics { role = Role.Button }.clip(shape).background(SurfaceColor)) {
        val image = media.backdropUrl.ifEmpty { media.posterUrl }
        if (image.isNotEmpty()) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        Box(Modifier.matchParentSize().background(if (large) scrim(0.45f to 0f, 1f to 0.9f) else scrim(0.3f to 0f, 0.62f to 0.55f, 1f to 0.88f)))
        val inset = if (large) 28.dp else 18.dp
        Column(Modifier.align(Alignment.BottomStart).padding(start = inset, end = inset, top = inset, bottom = if (large) 26.dp else 16.dp)) {
            if (rating != null) {
                Text(
                    if (window.isPhone) stringResource(R.string.favorites_best) else stringResource(R.string.favorites_best_score, rating),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = if (large) 15.sp else 13.sp), color = WarmAccent
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                media.title, style = MaterialTheme.typography.displayMedium.copy(fontSize = if (large) 48.sp else 27.sp, lineHeight = if (large) 52.sp else 32.sp),
                color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(if (large) 4.dp else 2.dp))
            val info = if (window.isPhone) {
                listOfNotNull(media.year.takeIf { it.isNotBlank() }, rating?.let { stringResource(R.string.favorites_your_score, it) }).joinToString(", ")
            } else UiText.detailMeta(media)
            Text(info, style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (large) 15.sp else 14.sp), color = TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
