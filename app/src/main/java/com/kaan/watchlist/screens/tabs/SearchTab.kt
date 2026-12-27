package com.kaan.watchlist.screens.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SkeletonGrid
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.posterGridCells
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.viewmodel.MediaViewModel

@Composable
fun SearchTab(viewModel: MediaViewModel, bottomSpace: Dp, onMediaClick: (MediaItem) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }

    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val searchError by viewModel.searchError.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isTv = rememberIsTv()

    LaunchedEffect(Unit) {
        keyboardController?.hide()
        // TV'de odak silinirse kumanda boşa düşer.
        if (!isTv) focusManager.clearFocus()
    }

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        Column(Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.home_tab_search), style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.padding(vertical = 2.dp))
            Spacer(Modifier.height(14.dp))
            WlTextField(
                value = query,
                onValueChange = {
                    query = it
                    viewModel.search(it)
                },
                label = stringResource(R.string.search_placeholder),
                leadingIcon = R.drawable.ic_wl_search,
                imeAction = ImeAction.Search,
                onImeAction = {
                    keyboardController?.hide()
                    if (!isTv) focusManager.clearFocus()
                },
                trailing = if (query.isEmpty()) null else {
                    {
                        RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.search_clear), tint = TextMuted, onClick = {
                            query = ""
                            viewModel.search("")
                        })
                    }
                }
            )
        }

        val error = searchError
        when {
            isSearching -> SkeletonGrid(Modifier.padding(horizontal = ScreenPadding))
            error != null -> MessagePane(
                text = error,
                actionText = stringResource(R.string.general_retry),
                onAction = { viewModel.search(query) },
                modifier = Modifier.padding(bottom = bottomSpace)
            )
            searchResults.isEmpty() -> MessagePane(stringResource(R.string.search_hint), Modifier.padding(bottom = bottomSpace))
            else -> LazyVerticalGrid(
                columns = posterGridCells(),
                contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = if (rememberIsTv()) 6.dp else 0.dp, bottom = bottomSpace),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(searchResults) { media ->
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
