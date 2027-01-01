package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.ActionResult
import com.kaan.watchlist.data.repository.FoundUser
import com.kaan.watchlist.data.repository.FriendsError
import com.kaan.watchlist.data.repository.FriendsRepository
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.data.repository.SendResult
import com.kaan.watchlist.domain.friends.Person
import com.kaan.watchlist.domain.friends.Usernames
import com.kaan.watchlist.domain.model.WatchStats
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay

/** [invited]: davet bağlantısındaki ad. Yalnızca arama sonucu gösterilir, istek kendiliğinden gitmez. */
@Composable
fun AddFriendScreen(navController: NavController, viewModel: MediaViewModel, invited: String?) {
    val account by viewModel.friends.account.collectAsState()
    val back: () -> Unit = { navController.popBackStack() }
    when (account.status) {
        FriendsStatus.GUEST -> LaunchedEffect(Unit) { back() }
        FriendsStatus.LOADING -> FriendsFrame(viewModel) {
            val load by viewModel.friends.load.collectAsState()
            LaunchedEffect(Unit) { viewModel.friends.refresh() }
            Column(Modifier.statusBarsPadding().padding(12.dp)) {
                RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), back)
                load.error?.let { MessagePane(stringResource(errorText(it)), actionText = stringResource(R.string.general_retry), onAction = { viewModel.friends.refresh(force = true) }) }
            }
        }
        // Davetle gelen kişi özelliği açınca aynı ekranda aramaya devam eder.
        FriendsStatus.OFF -> FriendsIntro(viewModel, onClose = back)
        FriendsStatus.ON -> AddFriend(viewModel, invited, back)
    }
}

@Composable
private fun AddFriend(viewModel: MediaViewModel, invited: String?, onBack: () -> Unit) {
    val window = rememberWindowSize()
    val context = LocalContext.current
    val account by viewModel.friends.account.collectAsState()
    val requests by viewModel.friends.requests.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val cover = remember(myList) { WatchStats.coverItem(myList)?.backdropUrl }
    var query by rememberSaveable { mutableStateOf(invited.orEmpty()) }
    var result by remember { mutableStateOf<FoundUser?>(null) }
    var busy by remember { mutableStateOf(emptySet<String>()) }
    // Kabul edilen istek listeden düşer; satırı bu ekranda "Arkadaşsınız" olarak kalır.
    var accepted by remember { mutableStateOf(emptyList<Person>()) }
    val inviteFocus = remember { FocusRequester() }
    RequestTvFocus(inviteFocus)
    val people = (requests + accepted + account.sent).distinctBy { it.uid }
    val colors = rememberFriendColors(people)
    LaunchedEffect(Unit) { viewModel.friends.refresh() }

    LaunchedEffect(query) {
        result = null
        if (!Usernames.isValid(query)) return@LaunchedEffect
        delay(600)
        result = viewModel.friends.find(query)
        while ((result as? FoundUser.Failed)?.error == FriendsError.NETWORK) {
            delay(5_000)
            result = viewModel.friends.find(query)
        }
    }

    fun run(person: Person, action: suspend FriendsRepository.() -> Unit) {
        if (person.uid in busy) return
        busy = busy + person.uid
        viewModel.friendAction {
            try {
                action()
            } finally {
                busy = busy - person.uid
            }
        }
    }
    fun say(text: Int, vararg args: Any) = viewModel.showMessage(context.getString(text, *args))
    val accept: (Person) -> Unit = { person ->
        run(person) {
            when (val answer = accept(person)) {
                ActionResult.OK -> accepted = accepted + person
                else -> answer.message?.let { say(it) }
            }
        }
    }
    val decline: (Person) -> Unit = { person -> run(person) { decline(person).message?.let { say(it) } } }
    val withdraw: (Person) -> Unit = { person -> run(person) { withdraw(person).message?.let { say(it) } } }
    val send: (Person) -> Unit = { person ->
        run(person) {
            when (sendRequest(person)) {
                SendResult.SENT -> say(R.string.friends_request_sent)
                SendResult.FRIENDS -> {
                    accepted = accepted + person
                    say(R.string.friends_now_friends, person.name)
                }
                SendResult.NETWORK -> say(R.string.friends_offline)
                SendResult.LIMIT -> say(R.string.friends_limit)
                SendResult.DENIED -> say(R.string.friends_action_failed)
            }
        }
    }

    val own: @Composable () -> Unit = {
        InviteCard(account.me?.username.orEmpty(), inviteFocus, onCopied = { viewModel.showMessage(context.getString(R.string.friends_copied)) })
        Spacer(Modifier.height(16.dp))
        WlTextField(
            value = query, onValueChange = { query = Usernames.clean(it.trimStart().removePrefix("@")) }, label = stringResource(R.string.friends_search_hint),
            leadingIcon = R.drawable.ic_wl_search, imeAction = ImeAction.Search, shape = RoundedCornerShape(18.dp),
            trailing = if (query.isEmpty()) null else {
                { RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.search_clear), { query = "" }, tint = TextMuted) }
            }
        )
        when (val found = result) {
            null -> if (query.isNotEmpty() && Usernames.isValid(query)) Note(stringResource(R.string.friends_name_checking))
            FoundUser.None -> Note(stringResource(R.string.friends_search_none))
            FoundUser.Self -> Note(stringResource(R.string.friends_search_self))
            is FoundUser.Failed -> Note(stringResource(if (found.error == FriendsError.NETWORK) R.string.friends_offline else R.string.friends_unavailable))
            is FoundUser.Found -> {
                val person = found.person
                PersonRow(person, colors[person.uid] ?: FriendColors[0], if (person.name == person.username) "@${person.username}" else person.name, "@${person.username}".takeIf { person.name != person.username }) {
                    when {
                        data.person(person.uid) != null || accepted.any { it.uid == person.uid } -> Done()
                        requests.any { it.uid == person.uid } -> SmallButton(stringResource(R.string.friends_accept), person.uid !in busy) { accept(person) }
                        account.sent.any { it.uid == person.uid } -> Text(stringResource(R.string.friends_waiting), style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        else -> SmallButton(stringResource(R.string.friends_send_request), person.uid !in busy) { send(person) }
                    }
                }
            }
        }
    }
    val lists: @Composable () -> Unit = {
        val shown = (requests + accepted).distinctBy { it.uid }
        Heading(stringResource(R.string.friends_requests))
        if (shown.isEmpty()) Note(stringResource(R.string.friends_requests_none))
        shown.forEach { person ->
            PersonRow(person, colors[person.uid] ?: FriendColors[0], person.name, "@${person.username}") {
                if (accepted.any { it.uid == person.uid }) Done()
                else {
                    val text = stringResource(R.string.friends_decline, person.name)
                    Box(
                        Modifier.padding(2.dp).tvFocusable(shape = Shapes.chip, onClick = { decline(person) }).semantics { role = Role.Button; contentDescription = text }
                            .size(44.dp).clip(Shapes.chip).background(SurfaceColor),
                        contentAlignment = Alignment.Center
                    ) { WlIcon(R.drawable.ic_wl_close, tint = TextSoft, size = 18.dp) }
                    Spacer(Modifier.width(6.dp))
                    SmallButton(stringResource(R.string.friends_accept), person.uid !in busy) { accept(person) }
                }
            }
        }
        if (account.sent.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Heading(stringResource(R.string.friends_sent))
            account.sent.forEach { person ->
                PersonRow(person, SelectedSurface, if (person.name == person.username) "@${person.username}" else person.name, stringResource(R.string.friends_waiting), letterColor = TextSoft) {
                    TextAction(stringResource(R.string.friends_withdraw), { withdraw(person) }, enabled = person.uid !in busy)
                }
            }
        }
    }

    FriendsFrame(viewModel) {
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxSize().scrollWithDpad(scroll).verticalScroll(scroll).imePadding()) {
            if (window.isWide) Backdrop(cover, if (window.isShort) 200.dp else 330.dp, ProfileScrim)
            Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(start = window.side, end = window.side, top = if (window.isPhone) 6.dp else 16.dp, bottom = 40.dp)) {
                RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, Modifier.offset(x = if (window.isWide) (-2).dp else (-12).dp), background = if (window.isWide) RoundOnImage else Color.Transparent)
                Spacer(Modifier.height(if (!window.isWide) 8.dp else if (window.height < 620.dp) 20.dp else 60.dp))
                Text(
                    stringResource(R.string.friends_add), color = TextPrimary,
                    style = MaterialTheme.typography.headlineLarge.let { if (window.isWide) it.copy(fontSize = 48.sp, lineHeight = 52.sp) else it }
                )
                Spacer(Modifier.height(if (window.isWide) 28.dp else 16.dp))
                if (window.isWide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (window.width < 1100.dp) 32.dp else 72.dp)) {
                        Column(Modifier.weight(1f)) { own() }
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(PanelColor).padding(start = 28.dp, end = 28.dp, top = 26.dp, bottom = 16.dp)) { lists() }
                    }
                } else {
                    Column(Modifier.widthIn(max = 600.dp)) {
                        own()
                        Spacer(Modifier.height(28.dp))
                        lists()
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSecondary,
    modifier = Modifier.padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }
)

@Composable
private fun Done() = Text(stringResource(R.string.friends_are_friends), style = MaterialTheme.typography.labelMedium, color = PositiveText, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun SmallButton(text: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.padding(2.dp).tvFocusable(shape = Shapes.chip, onClick = { if (enabled) onClick() }).semantics { role = Role.Button }
        .clip(Shapes.chip).background(if (enabled) ButtonLight else ButtonLight.copy(alpha = 0.55f)).heightIn(min = 44.dp).padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center
) { Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = OnButtonLight, maxLines = 1) }

@Composable
private fun PersonRow(person: Person, color: Color, title: String, subtitle: String?, letterColor: Color = AppBackground, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        FriendAvatar(person.letter, color, 48.dp, textColor = letterColor)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

/** Altın renkli kart: kullanıcı adı ve davet düğmeleri. */
@Composable
private fun InviteCard(username: String, focus: FocusRequester, onCopied: () -> Unit) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(WarmAccent).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)) {
        Text(stringResource(R.string.friends_username), style = MaterialTheme.typography.titleMedium, color = OnWarmAccent)
        // Uzun ad satıra sığacak kadar küçülür, kesilmez.
        BoxWithConstraints {
            val largest = if (window.isWide) 64f else 48f
            val fits = with(LocalDensity.current) { maxWidth.toSp().value } / ((username.length + 1) * 0.58f)
            val size = minOf(largest, fits)
            Text("@$username", style = MaterialTheme.typography.displayMedium.copy(fontSize = size.sp, lineHeight = (size + 5).sp), color = OnWarmAccent, maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.friends_link_hint), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, lineHeight = 22.sp), color = OnWarmAccent)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(stringResource(R.string.friends_invite), R.drawable.ic_wl_send, true, Modifier.weight(1.45f).fillMaxHeight(), focus) { shareInvite(context, username) }
            CardButton(stringResource(R.string.friends_copy), R.drawable.ic_wl_copy, false, Modifier.weight(1f).fillMaxHeight()) { copyInvite(context, username); onCopied() }
        }
    }
}

@Composable
private fun CardButton(text: String, icon: Int, filled: Boolean, modifier: Modifier, focus: FocusRequester? = null, onClick: () -> Unit) {
    val content = if (filled) TextPrimary else OnWarmAccent
    Row(
        modifier.tvFocusable(shape = Shapes.button, focusRequester = focus, focusBorderWidth = 3.dp, focusBorderColor = CheckBlue, onClick = onClick).semantics { role = Role.Button }.clip(Shapes.button)
            .then(if (filled) Modifier.background(OnWarmAccent) else Modifier.border(2.dp, OnWarmAccent, Shapes.button))
            .heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(icon, tint = content, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
