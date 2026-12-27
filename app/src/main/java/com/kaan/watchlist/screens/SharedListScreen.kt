package com.kaan.watchlist.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.OpenShareResult
import com.kaan.watchlist.domain.model.SharedList
import com.kaan.watchlist.domain.model.SharedMediaItem
import com.kaan.watchlist.domain.model.hasMedia
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.ScreenHeader
import com.kaan.watchlist.ui.components.SkeletonGrid
import com.kaan.watchlist.ui.components.posterGridCells
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Paylaşan kişinin puanı ve izledi bilgisi taşınmaz; bunlar kartta ayrıca yazılır. */
private fun SharedMediaItem.toMedia() = MediaItem(
    id = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = null,
    year = releaseDate.orEmpty().take(4),
    overview = "",
    type = if (type == "MOVIE") MediaType.MOVIE else MediaType.TV,
    releaseDate = releaseDate
)

@Composable
fun SharedListScreen(navController: NavController, viewModel: MediaViewModel, code: String) {
    val context = LocalContext.current
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    var sharedList by remember { mutableStateOf<SharedList?>(null) }
    var loadError by remember { mutableStateOf(R.string.shared_list_not_found) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableStateOf(0) }
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)

    LaunchedEffect(code, attempt) {
        loading = true
        viewModel.fetchSharedList(code) { result ->
            sharedList = (result as? OpenShareResult.Found)?.list
            loadError = (result as? OpenShareResult.Failed)?.error?.message ?: R.string.shared_list_not_found
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding().navigationBarsPadding()) {
        val list = sharedList
        ScreenHeader(
            title = list?.title?.ifBlank { null } ?: stringResource(R.string.settings_unnamed_list),
            subtitle = list?.let { stringResource(R.string.shared_list_owner, it.ownerName) },
            onBack = { navController.popBackStack() },
            backDescription = stringResource(R.string.general_back),
            focusRequester = backFocus
        )
        when {
            loading -> SkeletonGrid(Modifier.padding(horizontal = ScreenPadding))
            list == null -> MessagePane(
                stringResource(loadError),
                actionText = stringResource(R.string.general_retry),
                onAction = { attempt++ }
            )
            list.items.isEmpty() -> MessagePane(stringResource(R.string.empty_list))
            else -> {
                PrimaryButton(
                    stringResource(R.string.shared_list_add_all),
                    onClick = {
                        val newItems = list.items.filter { shared -> shared.toMedia().let { !viewModel.myList.value.hasMedia(it.id, it.type) } }
                        if (newItems.isEmpty()) {
                            Toast.makeText(context, context.getString(R.string.toast_already_in_list), Toast.LENGTH_SHORT).show()
                        } else {
                            newItems.forEach { shared ->
                                viewModel.addToList(
                                    shared.toMedia().copy(isWatched = shared.isWatched, userRating = shared.userRating, nextEpisodeAirDate = shared.releaseDate),
                                    watched = shared.isWatched
                                )
                            }
                            Toast.makeText(context, context.getString(R.string.toast_added), Toast.LENGTH_SHORT).show()
                        }
                    },
                    icon = R.drawable.ic_wl_plus,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)
                )
                LazyVerticalGrid(
                    columns = posterGridCells(),
                    contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 16.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(list.items) { shared ->
                        val media = viewModel.withUserState(shared.toMedia(), myList, favorites)
                        val rating = shared.userRating
                        MediaCard(
                            media = media,
                            onClick = {
                                viewModel.cacheMedia(shared.toMedia())
                                navController.navigate(Screen.Detail.createRoute(media.type, media.id))
                            },
                            fillWidth = true,
                            subtitle = when {
                                rating != null -> stringResource(R.string.shared_list_rating, rating)
                                shared.isWatched -> stringResource(R.string.shared_list_watched)
                                else -> null
                            },
                            onToggleWatched = { viewModel.toggleWatchedOrAdd(it) },
                            onToggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) }
                        )
                    }
                }
            }
        }
    }
}
