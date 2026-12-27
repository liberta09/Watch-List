package com.kaan.watchlist.screens.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.posterGridCells
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.viewmodel.MediaViewModel

@Composable
fun FavoritesTab(viewModel: MediaViewModel, bottomSpace: Dp, onMediaClick: (MediaItem) -> Unit, onGoToDiscover: () -> Unit) {
    val favorites by viewModel.favorites.collectAsState()
    val myList by viewModel.myList.collectAsState()

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        Column(Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.home_tab_favorites), style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.padding(vertical = 2.dp))
            if (favorites.isNotEmpty()) {
                Text(stringResource(R.string.favorites_total_count, favorites.size), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }

        if (favorites.isEmpty()) {
            MessagePane(
                text = stringResource(R.string.empty_favorites),
                actionText = stringResource(R.string.go_to_discover),
                onAction = onGoToDiscover,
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
                items(favorites.distinctBy { it.mediaKey }, key = { "${it.type}-${it.id}" }) { media ->
                    val userMedia = viewModel.withUserState(media, myList, favorites)
                    MediaCard(
                        media = userMedia,
                        onClick = { onMediaClick(userMedia) },
                        fillWidth = true,
                        onToggleWatched = { viewModel.toggleWatchedOrAdd(it) },
                        onToggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) }
                    )
                }
            }
        }
    }
}
