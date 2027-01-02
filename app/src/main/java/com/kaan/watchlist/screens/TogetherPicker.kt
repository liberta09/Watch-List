package com.kaan.watchlist.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.FriendsError
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.data.repository.RoundPeek
import com.kaan.watchlist.domain.friends.RoundStep
import com.kaan.watchlist.screens.friends.errorText
import com.kaan.watchlist.screens.friends.joinNames
import com.kaan.watchlist.screens.friends.rememberFriendColors
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel

/** "Ne izlesem?" sayfasındaki satır: iki arkadaşın dairesi, varsa bekleyen tur. Misafirde çıkmaz. */
@Composable
internal fun TogetherRow(viewModel: MediaViewModel, modifier: Modifier, onFriends: () -> Unit, onPick: () -> Unit) {
    val account by viewModel.friends.account.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val peeks by viewModel.rounds.peeks.collectAsState()
    if (account.status == FriendsStatus.GUEST) return
    LaunchedEffect(account.status) { viewModel.rounds.refresh() }
    val colors = rememberFriendColors(data.people)
    val inviting = data.people.filter { peeks[it.uid]?.step == RoundStep.INVITED }.sortedByDescending { peeks[it.uid]?.at }
    val shown = (inviting + data.people).distinctBy { it.uid }.take(2)
    Row(
        modifier.tvFocusable(
            shape = Shapes.button, scaleOnFocus = 1.01f,
            onClick = { if (account.status == FriendsStatus.OFF || (data.loaded && data.people.isEmpty())) onFriends() else onPick() }
        ).semantics(mergeDescendants = true) { role = Role.Button }.heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (shown.isEmpty()) Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { WlIcon(R.drawable.ic_wl_users, tint = TextSoft) }
        else AvatarStack(shown.map { it.letter to colors[it.uid] }, 38.dp, 12.dp, AppBackground)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.together_title), color = TextPrimary, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
            if (inviting.isNotEmpty()) Text(
                if (inviting.size == 1) stringResource(R.string.together_wants, inviting[0].name) else stringResource(R.string.together_want, joinNames(inviting.take(3).map { it.name })),
                color = WarmAccent, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp)
            )
        }
        Spacer(Modifier.width(8.dp))
        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
    }
}

/** Kiminle seçileceği; süren turlar üstte. */
@Composable
internal fun TogetherPicker(viewModel: MediaViewModel, onDismiss: () -> Unit, onFriends: () -> Unit, onSelect: (String) -> Unit) {
    val data by viewModel.friends.data.collectAsState()
    val account by viewModel.friends.account.collectAsState()
    val load by viewModel.friends.load.collectAsState()
    val peeks by viewModel.rounds.peeks.collectAsState()
    val peekLoad by viewModel.rounds.peekLoad.collectAsState()
    val colors = rememberFriendColors(data.people)
    val focus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { viewModel.rounds.refresh() }
    // İnternetsiz açılışta durum bilinmiyordu; kapalı veya boş çıktıysa arkadaşlar sayfası açılır.
    val empty = account.status == FriendsStatus.OFF || (data.loaded && data.people.isEmpty())
    LaunchedEffect(empty) { if (empty) onFriends() }
    val people = data.people.sortedBy { person ->
        when (peeks[person.uid]?.step) {
            RoundStep.INVITED -> 0
            RoundStep.CONTINUE -> 1
            RoundStep.WAITING -> 2
            RoundStep.FINISHED, null -> 3
        }
    }
    val unavailable = people.isNotEmpty() && people.all { peeks[it.uid]?.blocked == true }
    RequestTvFocus(if (people.isEmpty() || unavailable) closeFocus else focus, people.isEmpty() to unavailable)
    WlDialog(
        onDismissRequest = onDismiss, title = stringResource(R.string.together_who),
        buttons = { SecondaryButton(stringResource(R.string.general_cancel), onDismiss, Modifier.fillMaxWidth(), focusRequester = closeFocus) }
    ) {
        val error = load.error ?: peekLoad.error
        when {
            unavailable -> {
                DialogText(stringResource(R.string.feature_unavailable))
                DialogText(stringResource(R.string.feature_unavailable_text))
            }
            people.isEmpty() && error == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = WarmAccent) }
            else -> people.forEachIndexed { index, person ->
                Row(
                    Modifier.fillMaxWidth().tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, focusRequester = if (index == 0) focus else null, onClick = { onSelect(person.uid) })
                        .semantics(mergeDescendants = true) { role = Role.Button }.heightIn(min = 60.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FriendAvatar(person.letter, colors[person.uid], 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(person.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
                        peeks[person.uid]?.let { stepText(it) }?.let { (text, strong) ->
                            Text(stringResource(text), color = if (strong) WarmAccent else TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
                }
            }
        }
        if (error != null && !unavailable) {
            Text(stringResource(if (error == FriendsError.NETWORK) R.string.friends_offline else errorText(error)), color = ErrorText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp))
            TextAction(stringResource(R.string.general_retry), { viewModel.rounds.refresh(force = true) })
        }
    }
}

private fun stepText(peek: RoundPeek): Pair<Int, Boolean>? = when {
    peek.blocked -> R.string.feature_unavailable to false
    else -> when (peek.step) {
        RoundStep.INVITED -> R.string.together_step_invited to true
        RoundStep.CONTINUE -> R.string.together_continue to true
        RoundStep.WAITING -> R.string.together_step_waiting to false
        RoundStep.FINISHED -> R.string.together_step_finished to false
        null -> null
    }
}
