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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MediaPreviewDialog
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SkeletonBox
import com.kaan.watchlist.ui.components.SkeletonGrid
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.posterColumns
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.skeletonColor
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.CheckBlue
import com.kaan.watchlist.ui.theme.OnCheck
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Arama: kutu boşken son aramalar ve haftanın trendleri, yazınca sonuçlar. Telefonda satır, geniş ekranda ızgara. */
@Composable
fun SearchTab(viewModel: MediaViewModel, bottomSpace: Dp, onMediaClick: (MediaItem) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }

    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val searchError by viewModel.searchError.collectAsState()
    val trending by viewModel.trending.collectAsState()
    val isLoading by viewModel.isDiscoverLoading.collectAsState()
    val recent by viewModel.recentSearches.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()

    val window = rememberWindowSize()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isTv = rememberIsTv()

    LaunchedEffect(Unit) {
        keyboardController?.hide()
        // TV'de odak silinirse kumanda boşa düşer.
        if (!isTv) focusManager.clearFocus()
    }

    val setQuery: (String) -> Unit = { query = it; viewModel.search(it) }
    val browsing = query.isBlank()
    val actions = SearchActions(
        open = { media ->
            if (!browsing) viewModel.rememberSearch(query)
            onMediaClick(media)
        },
        toggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) },
        toggleWatched = { viewModel.toggleWatchedOrAdd(it) }
    )

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        Column(
            Modifier.fillMaxWidth().padding(start = window.side, end = window.side, top = if (window.isPhone || window.isShort) 12.dp else 28.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (window.isPhone) {
                Text(stringResource(R.string.home_tab_search), style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
            }
            val large = !window.isPhone && !window.isShort
            WlTextField(
                value = query,
                onValueChange = setQuery,
                label = stringResource(if (window.isPhone) R.string.search_placeholder else R.string.search_placeholder_wide),
                modifier = Modifier.widthIn(max = if (window.isPhone) Dp.Unspecified else 760.dp),
                leadingIcon = R.drawable.ic_wl_search,
                minHeight = if (large) 66 else 56,
                shape = RoundedCornerShape(if (window.isPhone) 18.dp else 33.dp),
                large = large,
                imeAction = ImeAction.Search,
                onImeAction = {
                    if (query.trim().length >= 3) viewModel.rememberSearch(query)
                    keyboardController?.hide()
                    if (!isTv) focusManager.clearFocus()
                },
                trailing = if (query.isEmpty()) null else {
                    { RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.search_clear), tint = TextMuted, onClick = { setQuery("") }) }
                }
            )
        }

        val error = searchError
        val shown = (if (browsing) trending else searchResults).distinctBy { it.mediaKey }.map { viewModel.withUserState(it, myList, favorites) }
        val busy = if (browsing) isLoading && trending.isEmpty() else isSearching
        when {
            !browsing && error != null -> MessagePane(
                text = error,
                actionText = stringResource(R.string.general_retry),
                onAction = { viewModel.search(query) },
                modifier = Modifier.padding(bottom = bottomSpace)
            )
            !browsing && !busy && shown.isEmpty() -> MessagePane(stringResource(R.string.search_hint), Modifier.padding(bottom = bottomSpace))
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(if (window.isPhone) 1 else posterColumns(window)),
                contentPadding = PaddingValues(start = window.side, end = window.side, bottom = bottomSpace),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(if (window.isPhone) 0.dp else 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (browsing) {
                    if (recent.isNotEmpty()) fullRow("recent") { Recent(recent, window, setQuery, viewModel::clearRecentSearches) }
                    fullRow("title") {
                        Text(
                            stringResource(if (window.isPhone) R.string.search_most_watched else R.string.hero_trending),
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = if (window.isPhone) 19.sp else 21.sp), color = TextPrimary,
                            modifier = Modifier.padding(top = 8.dp, bottom = if (window.isPhone) 8.dp else 0.dp)
                        )
                    }
                }
                when {
                    busy -> fullRow("loading") { if (window.isPhone) SkeletonLines() else SkeletonGrid() }
                    shown.isEmpty() -> fullRow("empty") {
                        Column(horizontalAlignment = Alignment.Start) {
                            DialogText(stringResource(R.string.search_trending_empty))
                            TextAction(stringResource(R.string.general_retry), { viewModel.loadHomeData() })
                        }
                    }
                    else -> itemsIndexed(shown, key = { _, it -> "${it.type}-${it.id}" }) { index, media ->
                        val rank = (index + 1).takeIf { browsing }
                        if (window.isPhone) {
                            ResultRow(media, rank, actions) {
                                if (!browsing) viewModel.rememberSearch(query)
                                actions.toggleList(media)
                            }
                        } else {
                            MediaCard(
                                media = media,
                                onClick = { actions.open(media) },
                                fillWidth = true,
                                large = true,
                                title = if (rank != null) stringResource(R.string.search_ranked_title, rank, media.title) else media.title,
                                subtitle = UiText.typeAndYear(media),
                                onToggleWatched = actions.toggleWatched,
                                onToggleList = actions.toggleList
                            )
                        }
                    }
                }
            }
        }
    }
}

private class SearchActions(val open: (MediaItem) -> Unit, val toggleList: (MediaItem) -> Unit, val toggleWatched: (MediaItem) -> Unit)

internal fun LazyGridScope.fullRow(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Recent(queries: List<String>, window: WindowSize, onPick: (String) -> Unit, onClear: () -> Unit) {
    val clearLabel = stringResource(R.string.search_recent_clear)
    val chips: @Composable () -> Unit = {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, if (window.isPhone) Alignment.Start else Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            queries.forEach { text ->
                Box(
                    Modifier.minimumInteractiveComponentSize()
                        .tvFocusable(shape = RoundedCornerShape(22.dp), onClick = { onPick(text) })
                        .semantics { role = Role.Button }
                        .clip(RoundedCornerShape(22.dp)).background(SurfaceColor)
                        .heightIn(min = 44.dp).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!window.isPhone) TextAction(stringResource(R.string.search_clear), onClear, Modifier.semantics { contentDescription = clearLabel })
        }
    }
    if (window.isPhone) {
        Column(Modifier.padding(top = 6.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.search_recent), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                TextAction(stringResource(R.string.search_clear), onClear, Modifier.offset(x = 6.dp).semantics { contentDescription = clearLabel })
            }
            chips()
        }
    } else {
        chips()
    }
}

/** Telefondaki satır: sıra (yalnızca trendlerde), afiş, ad ve sağda ekle / listede düğmesi. */
@Composable
private fun ResultRow(media: MediaItem, rank: Int?, actions: SearchActions, onToggleList: () -> Unit) {
    var showPreview by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = { actions.open(media) }, onLongClick = { showPreview = true })
                .semantics { role = Role.Button }
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rank != null) {
                Text(
                    rank.toString(), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp), color = if (rank <= 3) WarmAccent else TextMuted,
                    maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 40.dp).padding(end = 6.dp)
                )
            }
            Artwork(media.posterUrl, media.title, Modifier.width(54.dp).height(76.dp), RoundedCornerShape(10.dp), showTitle = false)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(media.title, style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(UiText.typeAndYear(media), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
            }
        }
        Spacer(Modifier.width(10.dp))
        RoundIconButton(
            icon = if (media.isInList) R.drawable.ic_wl_check else R.drawable.ic_wl_plus,
            description = stringResource(if (media.isInList) R.string.search_remove else R.string.search_add, media.title),
            onClick = onToggleList,
            background = if (media.isInList) CheckBlue else SurfaceColor,
            tint = if (media.isInList) OnCheck else TextPrimary
        )
    }
    if (showPreview) {
        MediaPreviewDialog(media, onDismiss = { showPreview = false }, onOpen = { actions.open(media) }, actions.toggleList, actions.toggleWatched)
    }
}

@Composable
private fun SkeletonLines() {
    val color = skeletonColor()
    Column {
        repeat(6) {
            Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBox(color, Modifier.width(54.dp).height(76.dp))
                Spacer(Modifier.width(14.dp))
                SkeletonBox(color, Modifier.fillMaxWidth(0.6f).height(18.dp))
            }
        }
    }
}
