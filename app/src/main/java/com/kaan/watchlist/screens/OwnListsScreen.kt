package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRules
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.friends.FriendsFrame
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.PageHeader
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Listelerim: kullanıcının kendi listeleri, son değişen önde. */
@Composable
fun OwnListsScreen(navController: NavController, viewModel: MediaViewModel) {
    val lists by viewModel.ownLists.collectAsState()
    val window = rememberWindowSize()
    val grid = rememberLazyGridState()
    val backFocus = remember { FocusRequester() }
    val openedFocus = remember { FocusRequester() }
    val newFocus = remember { FocusRequester() }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val invites by viewModel.groups.invites.collectAsState()
    val me by viewModel.accountId.collectAsState()
    val inviteFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { viewModel.friends.refresh() }
    RequestTvFocus(if (lists.any { it.id == opened }) openedFocus else if (invites.isNotEmpty()) inviteFocus else if (lists.isEmpty()) newFocus else backFocus)

    val limit = pluralStringResource(R.plurals.lists_limit, OwnListRules.MAX_LISTS, OwnListRules.MAX_LISTS)
    val create: () -> Unit = { if (lists.size >= OwnListRules.MAX_LISTS) viewModel.showMessage(limit) else naming = true }
    val open: (String) -> Unit = { id ->
        opened = id
        navController.navigate(Screen.OwnList.createRoute(id))
    }

    FriendsFrame(viewModel) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            PageHeader(stringResource(R.string.lists_title), { navController.popBackStack() }, focusRequester = backFocus) {
                if (lists.isNotEmpty()) PrimaryButton(stringResource(R.string.lists_new), create, icon = R.drawable.ic_wl_plus, minHeight = 44.dp)
            }
            if (lists.isEmpty()) {
                val scroll = rememberScrollState()
                Column(
                    Modifier.weight(1f).fillMaxWidth().scrollWithDpad(scroll).verticalScroll(scroll).navigationBarsPadding().padding(horizontal = window.side, vertical = 24.dp),
                    if (invites.isEmpty()) Arrangement.Center else Arrangement.Top
                ) {
                    invites.forEachIndexed { index, invite ->
                        InviteRow(viewModel, invite, inviteFocus.takeIf { index == 0 }, open)
                        Spacer(Modifier.height(if (index == invites.lastIndex) 32.dp else 12.dp))
                    }
                    Column(Modifier.widthIn(max = 480.dp)) {
                        WlIcon(R.drawable.ic_wl_lists, tint = WarmAccent, size = 40.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.lists_welcome_title), color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.lists_welcome_text), color = TextSoft, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(22.dp))
                        PrimaryButton(stringResource(R.string.lists_new), create, Modifier.fillMaxWidth(), R.drawable.ic_wl_plus, minHeight = 52.dp, focusRequester = newFocus)
                    }
                }
            } else {
                val wide = window.isWide
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) 2 else 1), state = grid, modifier = Modifier.weight(1f).fillMaxWidth().scrollWithDpad(grid),
                    contentPadding = PaddingValues(start = window.side - 6.dp, end = window.side - 6.dp, top = if (wide) 14.dp else 8.dp, bottom = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (wide) 52.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 36.dp else 12.dp)
                ) {
                    itemsIndexed(invites, key = { _, invite -> "invite_${invite.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, invite ->
                        Box(Modifier.padding(horizontal = 6.dp)) { InviteRow(viewModel, invite, inviteFocus.takeIf { index == 0 }, open) }
                    }
                    items(lists, key = { it.id }) { list -> ListRow(list, me, window, openedFocus.takeIf { list.id == opened }) { open(list.id) } }
                }
            }
        }
    }
    if (naming) ListNameDialog(stringResource(R.string.lists_new), "", stringResource(R.string.lists_create), { naming = false }) { name ->
        naming = false
        viewModel.createList(name)?.let(open)
    }
}

@Composable
private fun ListRow(list: OwnList, me: String?, window: WindowSize, focus: FocusRequester?, onClick: () -> Unit) {
    val large = window.isWide && window.width >= 1100.dp
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(16.dp), scaleOnFocus = 1.01f, focusRequester = focus, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosterFan(list.items.take(3), if (large) 112 else 72)
        Spacer(Modifier.width(if (large) 26.dp else 18.dp))
        Column(Modifier.weight(1f)) {
            val size = if (large) 22 else 18
            Text(
                list.name, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = FontWeight.ExtraBold)
            )
            Spacer(Modifier.height(4.dp))
            Text(pluralStringResource(R.plurals.lists_count, list.items.size, list.items.size), color = TextSecondary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp))
            list.group?.let { Text(sharedWith(it, me), color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)) }
        }
    }
}

/** Listenin ilk üç afişi; arkadakiler sağa kayık ve koyu. [width]: bir afişin eni. */
@Composable
private fun PosterFan(items: List<OwnListItem>, width: Int) {
    val shape = RoundedCornerShape((width / 8).dp)
    val ring = 3.dp
    Box(Modifier.width((width * 2.2f).dp).height((width * 1.5f).dp).clearAndSetSemantics { }) {
        if (items.isEmpty()) {
            Box(Modifier.size(width.dp, (width * 1.5f).dp).clip(shape).background(SurfaceColor), contentAlignment = Alignment.Center) { WlIcon(R.drawable.ic_wl_lists, tint = TextMuted) }
        }
        items.forEachIndexed { index, item ->
            // Koyu halka, afişi arkasındakinden ayırır.
            Box(
                Modifier.zIndex(3f - index).padding(start = (width * 0.6f * index).dp).width((width + 3).dp).height((width * 1.5f).dp)
                    .background(AppBackground, RoundedCornerShape(topEnd = (width / 8 + 3).dp, bottomEnd = (width / 8 + 3).dp)).padding(end = ring)
            ) {
                Artwork(UiText.thumb(item.posterPath), item.title, Modifier.fillMaxSize(), shape)
                if (index > 0) Box(Modifier.fillMaxSize().clip(shape).background(AppBackground.copy(alpha = 0.25f * index)))
            }
        }
    }
}
