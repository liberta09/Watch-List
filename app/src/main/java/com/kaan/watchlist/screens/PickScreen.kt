package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.domain.friends.SpoilerRules
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PickBlock
import com.kaan.watchlist.domain.model.PickChoices
import com.kaan.watchlist.domain.model.PickKind
import com.kaan.watchlist.domain.model.PickPlatform
import com.kaan.watchlist.domain.model.PickResult
import com.kaan.watchlist.domain.model.PickSource
import com.kaan.watchlist.domain.model.PickTime
import com.kaan.watchlist.domain.model.PickWait
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.friends.rememberTitleFriends
import com.kaan.watchlist.ui.components.Backdrop
import com.kaan.watchlist.ui.components.FriendAvatar
import com.kaan.watchlist.ui.components.PageHeader
import com.kaan.watchlist.ui.components.PosterCollage
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.sideScrim
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.components.wideTitle
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.Hairline
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OnWarmAccent
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextOnImage
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.PlayLink
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import com.kaan.watchlist.viewmodel.PickState
import kotlinx.coroutines.delay

/** Bu süreden sonra bağlantının yavaş olduğu söylenir. */
private const val SLOW_MS = 12_000L

/** "Ne izlesem?" soruları. Seçimler cihazda hatırlanır. */
@Composable
fun PickScreen(navController: NavController, viewModel: MediaViewModel) {
    val context = LocalContext.current
    val choices by viewModel.pick.choices.collectAsState()
    val trending by viewModel.trending.collectAsState()
    val popular by viewModel.popularMovies.collectAsState()
    val playInstalled = remember { PlayLink.isInstalled(context) }
    val window = rememberWindowSize()
    // Televizyonda bütün sorular ve düğme kaydırmadan görünsün.
    val compact = window.isWide && window.height < 600.dp
    val scroll = rememberScrollState()
    val mainFocus = remember { FocusRequester() }
    RequestTvFocus(mainFocus)
    val choose: (PickChoices) -> Unit = { viewModel.pick.choose(it) }
    val account by viewModel.friends.account.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val openFriends: () -> Unit = { navController.navigate(Screen.Friends.route) { launchSingleTop = true } }

    Box(Modifier.fillMaxSize().background(AppBackground)) {
        if (window.isWide && !window.isShort) {
            val posters = remember(trending, popular) { (trending + popular).distinctBy { it.mediaKey }.mapNotNull { it.posterUrl.ifEmpty { null } } }
            PosterCollage(posters, wide = true, Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.62f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().scrollWithDpad(scroll)) {
            PageHeader(stringResource(R.string.pick_title), { navController.popBackStack() })
            Column(Modifier.weight(1f).verticalScroll(scroll).navigationBarsPadding().padding(start = window.side, end = window.side, top = if (compact) 0.dp else 8.dp, bottom = if (compact) 12.dp else 32.dp).widthIn(max = if (compact) 680.dp else 600.dp)) {
                Question(R.string.pick_time, compact) {
                    PickTime.entries.forEach { time -> PickChip(stringResource(timeText(time)), choices.time == time) { choose(choices.copy(time = time)) } }
                }
                Question(R.string.pick_kind, compact) {
                    PickKind.entries.forEach { kind -> PickChip(stringResource(kindText(kind)), choices.kind == kind) { choose(choices.copy(kind = kind)) } }
                }
                Question(R.string.pick_where, compact) {
                    val shown = choices.withPlay(playInstalled)
                    PickPlatform.entries.filter { it != PickPlatform.PLAY || playInstalled }.forEach { platform ->
                        PickChip(stringResource(platformName(platform)), platform in shown.platforms) { choose(shown.toggle(platform)) }
                    }
                    PickChip(stringResource(R.string.pick_any), shown.platforms.isEmpty()) { choose(shown.toggle(null)) }
                }
                Question(R.string.pick_from, compact) {
                    PickChip(stringResource(R.string.pick_from_list), choices.source == PickSource.LIST) { choose(choices.copy(source = PickSource.LIST)) }
                    PickChip(stringResource(R.string.pick_from_new), choices.source == PickSource.NEW) { choose(choices.copy(source = PickSource.NEW)) }
                }
                Spacer(Modifier.height(4.dp))
                val go: @Composable (Modifier) -> Unit = { modifier ->
                    SecondaryButton(
                        stringResource(R.string.pick_go),
                        onClick = {
                            viewModel.pick.start(playInstalled)
                            navController.navigate(Screen.PickResult.route) { launchSingleTop = true }
                        },
                        modifier = modifier,
                        icon = R.drawable.ic_wl_dice, minHeight = 56.dp, background = WarmAccent, contentColor = OnWarmAccent, focusRequester = mainFocus
                    )
                }
                val together: @Composable (Modifier) -> Unit = { modifier -> TogetherRow(viewModel, modifier, openFriends) { choosing = true } }
                if (window.isPhone) {
                    go(Modifier.fillMaxWidth())
                    if (account.status != FriendsStatus.GUEST) {
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                        Spacer(Modifier.height(8.dp))
                    }
                    together(Modifier.fillMaxWidth())
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        go(Modifier.width(if (window.isWide) 300.dp else 250.dp))
                        together(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (choosing) TogetherPicker(viewModel, onDismiss = { choosing = false }, onFriends = { choosing = false; openFriends() }) { uid ->
        choosing = false
        navController.navigate(Screen.Together.createRoute(uid)) { launchSingleTop = true }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Question(title: Int, compact: Boolean, chips: @Composable () -> Unit) {
    Text(stringResource(title), color = TextPrimary, style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    Spacer(Modifier.height(if (compact) 15.dp else 24.dp))
}

@Composable
private fun PickChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.tvFocusable(shape = Shapes.button, onClick = onClick).semantics { role = Role.Button; this.selected = selected }
            .clip(Shapes.button).background(if (selected) ButtonLight else SurfaceColor).heightIn(min = 46.dp).padding(horizontal = 17.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (selected) OnButtonLight else TextSoft, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)) }
}

private fun timeText(time: PickTime) = when (time) {
    PickTime.ONE_HOUR -> R.string.pick_one_hour
    PickTime.TWO_HOURS -> R.string.pick_two_hours
    PickTime.ANY -> R.string.pick_any
}

private fun kindText(kind: PickKind) = when (kind) {
    PickKind.MOVIE -> R.string.pick_movie
    PickKind.TV -> R.string.pick_show
    PickKind.BOTH -> R.string.pick_both
}

private fun platformName(platform: PickPlatform) = when (platform) {
    PickPlatform.NETFLIX -> R.string.platform_netflix
    PickPlatform.PRIME -> R.string.platform_prime
    PickPlatform.DISNEY -> R.string.platform_disney
    PickPlatform.HBO -> R.string.platform_hbo
    PickPlatform.PLAY -> R.string.platform_play
}

/** "Netflix'te var". */
private fun platformText(platform: PickPlatform): Int? = when (platform) {
    PickPlatform.NETFLIX -> R.string.pick_on_netflix
    PickPlatform.PRIME -> R.string.pick_on_prime
    PickPlatform.DISNEY -> R.string.pick_on_disney
    PickPlatform.HBO -> R.string.pick_on_hbo
    PickPlatform.PLAY -> null
}

/** Öneri, bekleme ve "uygun yapım yok" halleri. */
@Composable
fun PickResultScreen(navController: NavController, viewModel: MediaViewModel) {
    val context = LocalContext.current
    val state by viewModel.pick.state.collectAsState()
    val playInstalled = remember { PlayLink.isInstalled(context) }
    val backFocus = remember { FocusRequester() }
    val back: () -> Unit = {
        viewModel.pick.stop()
        navController.popBackStack()
    }
    androidx.activity.compose.BackHandler(onBack = back)
    // Hesap veya dil değişti ya da uygulama arka planda kapandı: öneri artık yok, sorulara dönülür.
    if (state is PickState.Idle) LaunchedEffect(Unit) { if (!navController.popBackStack(Screen.Pick.route, inclusive = false)) navController.popBackStack() }

    Box(Modifier.fillMaxSize().background(AppBackground)) {
        when (val current = state) {
            is PickState.Found -> Suggestion(
                current, viewModel, playInstalled, backFocus, back,
                onDetail = {
                    viewModel.cacheMedia(current.item)
                    navController.navigate(Screen.Detail.createRoute(current.item.type, current.item.id))
                }
            )
            is PickState.None -> Message(current, backFocus, back, onRetry = { viewModel.pick.next() }, onRestart = { viewModel.pick.restart(playInstalled) })
            else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(SLOW_MS)
                    slow = true
                }
                RequestTvFocus(backFocus)
                PageHeader(stringResource(R.string.pick_title), back, focusRequester = backFocus)
                Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    CircularProgressIndicator(Modifier.size(36.dp), color = WarmAccent, trackColor = SurfaceColor)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(if (slow) R.string.pick_slow else R.string.pick_loading), color = TextSoft, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun Suggestion(found: PickState.Found, viewModel: MediaViewModel, playInstalled: Boolean, backFocus: FocusRequester, onBack: () -> Unit, onDetail: () -> Unit) {
    val window = rememberWindowSize()
    val item = found.item
    val scroll = rememberScrollState()
    val otherFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    // "Başka" ile gelindiyse odak yine ondadır.
    var again by rememberSaveable { mutableStateOf(false) }
    RequestTvFocus(if (again) otherFocus else playFocus, item.mediaKey)
    LaunchedEffect(item.mediaKey) { scroll.scrollTo(0) }
    val image = item.backdropUrl.ifEmpty { item.posterUrl }

    BoxWithConstraints(Modifier.fillMaxSize().scrollWithDpad(scroll)) {
        val page = maxHeight
        if (window.isPhone) {
            Backdrop(image, (page * 0.64f).coerceAtLeast(320.dp), scrim(0f to 0.5f, 0.31f to 0f, 0.53f to 0.1f, 0.84f to 0.9f, 1f to 1f))
        } else {
            AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(sideScrim(0f to 0.94f, 0.4f to 0.72f, 0.76f to 0f)))
            Box(Modifier.fillMaxSize().background(scrim(0.4f to 0f, 1f to 0.6f)))
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.heightIn(min = page).statusBarsPadding().navigationBarsPadding(), Arrangement.SpaceBetween) {
                PageHeader(stringResource(R.string.pick_title), onBack, focusRequester = backFocus)
                Column(Modifier.padding(start = window.side, end = window.side, top = 24.dp, bottom = if (window.isPhone) 20.dp else 32.dp).widthIn(max = 560.dp)) {
                    Text(stringResource(R.string.pick_tonight), color = WarmAccent, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                    Text(item.title, color = TextPrimary, style = if (window.isPhone) MaterialTheme.typography.displayMedium.copy(fontSize = if (item.title.length > 18) 34.sp else 44.sp, lineHeight = if (item.title.length > 18) 38.sp else 46.sp) else wideTitle(window, item.title, 76), modifier = Modifier.semantics { heading() })
                    val genre = item.genres.firstOrNull()?.lowercase(UiText.locale)
                    val platform = found.platform?.let(::platformText)?.let { stringResource(it) }
                    val meta = listOfNotNull(item.year.ifBlank { null }, genre, platform).joinToString(", ")
                    if (meta.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(meta, color = TextOnImage, style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (window.isPhone) 15.sp else 17.sp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Reasons(found, viewModel)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().widthIn(max = 470.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val main = Modifier.weight(1f)
                        if (playInstalled) {
                            val context = LocalContext.current
                            val url = found.next?.let { PlayLink.build(item.type, item.id, it.season, it.episode) } ?: PlayLink.build(item.type, item.id)
                            PrimaryButton(stringResource(R.string.detail_watch_on_play), { PlayLink.open(context, url) }, main, R.drawable.ic_wl_play, minHeight = 52.dp, focusRequester = playFocus)
                        } else {
                            PrimaryButton(stringResource(R.string.pick_details), onDetail, main, minHeight = 52.dp, focusRequester = playFocus)
                        }
                        SecondaryButton(stringResource(R.string.pick_another), { again = true; viewModel.pick.next() }, Modifier.weight(1f), R.drawable.ic_wl_refresh, minHeight = 52.dp, background = ButtonDark, focusRequester = otherFocus)
                    }
                    if (playInstalled) {
                        Spacer(Modifier.height(6.dp))
                        TextAction(stringResource(R.string.pick_details), onDetail, color = TextSoft)
                    }
                    if (platform != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.source_justwatch), color = TextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/** En çok üç gerçek neden; bilgisi olmayan satır çıkmaz. */
@Composable
private fun Reasons(found: PickState.Found, viewModel: MediaViewModel) {
    val item = found.item
    val wait = remember(item) {
        // Başlanmış dizi beklemiyordur.
        if (found.choices.source == PickSource.LIST && item.watchedEpisodes.isEmpty()) PickWait.of(item.addedAt, System.currentTimeMillis()) else null
    }
    if (wait != null) {
        val text = when (wait) {
            is PickWait.Weeks -> pluralStringResource(R.plurals.pick_waiting_weeks, wait.count, wait.count)
            is PickWait.Months -> pluralStringResource(R.plurals.pick_waiting_months, wait.count, wait.count)
            is PickWait.Years -> pluralStringResource(R.plurals.pick_waiting_years, wait.count, wait.count)
        }
        Reason(text) { WlIcon(R.drawable.ic_wl_bookmark, tint = WarmAccent, size = 18.dp) }
    }
    if (found.minutes != null && found.choices.time != PickTime.ANY) {
        Reason(stringResource(if (item.type == MediaType.TV) R.string.pick_fits_episode else R.string.pick_fits, duration(found.minutes))) { WlIcon(R.drawable.ic_wl_clock, tint = WarmAccent, size = 18.dp) }
    }
    val account by viewModel.friends.account.collectAsState()
    val friend = rememberTitleFriends(viewModel, item)
        .filter { it.person.uid !in account.muted && it.title.rating != null && SpoilerRules.lock(item.takeIf { own -> own.isInList || own.isFavorite }, it.at, it.title.done) == null }
        .maxByOrNull { it.title.rating ?: 0 }
    if (friend != null) {
        Reason("${friend.person.name} ${stringResource(R.string.friends_gave, friend.title.rating ?: 0).replaceFirstChar { it.lowercase(UiText.locale) }}") { FriendAvatar(friend.person.letter, friend.color, 22.dp) }
    }
}

@Composable
private fun Reason(text: String, icon: @Composable () -> Unit) {
    Row(Modifier.padding(bottom = 9.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterStart) { icon() }
        Spacer(Modifier.width(8.dp))
        Text(text, color = TextOnImage, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp))
    }
}

@Composable
internal fun duration(minutes: Int): String {
    val hours = pluralStringResource(R.plurals.pick_hours, minutes / 60, minutes / 60)
    val rest = pluralStringResource(R.plurals.pick_minutes, minutes % 60, minutes % 60)
    return if (minutes < 60) rest else if (minutes % 60 == 0) hours else "$hours $rest"
}

@Composable
private fun Message(state: PickState.None, backFocus: FocusRequester, onBack: () -> Unit, onRetry: () -> Unit, onRestart: () -> Unit) {
    val window = rememberWindowSize()
    val scroll = rememberScrollState()
    val mainFocus = remember { FocusRequester() }
    RequestTvFocus(mainFocus, state)
    val (title, text) = when (val result = state.result) {
        PickResult.AllSeen -> stringResource(R.string.pick_seen_title) to stringResource(if (state.ownList) R.string.lists_pick_seen else R.string.pick_seen_text)
        PickResult.Offline -> stringResource(R.string.pick_offline_title) to stringResource(if (state.ownList) R.string.lists_pick_offline else if (state.choices.source == PickSource.LIST) R.string.pick_offline_list else R.string.pick_offline_new)
        else -> stringResource(R.string.pick_none_title) to ((result as? PickResult.Nothing)?.block ?: PickBlock.TIME).let { if (state.ownList && it == PickBlock.LIST_EMPTY) stringResource(R.string.lists_pick_none) else blockText(it, state.choices) }
    }
    val backText = stringResource(if (state.ownList) R.string.lists_pick_back else R.string.pick_change)
    Column(Modifier.fillMaxSize().statusBarsPadding().scrollWithDpad(scroll)) {
        PageHeader(stringResource(R.string.pick_title), onBack, focusRequester = backFocus)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).navigationBarsPadding().padding(horizontal = window.side, vertical = 24.dp), Arrangement.Center) {
            Column(Modifier.widthIn(max = 480.dp)) {
                WlIcon(R.drawable.ic_wl_dice, tint = WarmAccent, size = 40.dp)
                Spacer(Modifier.height(16.dp))
                Text(title, color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Text(text, color = TextSoft, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(22.dp))
                when (state.result) {
                    PickResult.AllSeen -> PrimaryButton(stringResource(R.string.pick_restart), onRestart, Modifier.fillMaxWidth(), focusRequester = mainFocus)
                    PickResult.Offline -> PrimaryButton(stringResource(R.string.general_retry), onRetry, Modifier.fillMaxWidth(), focusRequester = mainFocus)
                    else -> PrimaryButton(backText, onBack, Modifier.fillMaxWidth(), focusRequester = mainFocus)
                }
                if (state.result == PickResult.AllSeen || state.result == PickResult.Offline) {
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(backText, onBack, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Hangi seçimin daralttığı. */
@Composable
private fun blockText(block: PickBlock, choices: PickChoices): String {
    val fromList = choices.source == PickSource.LIST
    return when (block) {
        PickBlock.LIST_EMPTY -> stringResource(R.string.pick_none_list)
        PickBlock.KIND -> stringResource(if (choices.kind == PickKind.MOVIE) R.string.pick_none_movie else R.string.pick_none_show)
        PickBlock.RELEASE -> stringResource(R.string.pick_none_release)
        PickBlock.TIME -> if (choices.time == PickTime.ANY) stringResource(R.string.pick_none_new) else stringResource(if (fromList) R.string.pick_none_time else R.string.pick_none_time_new, stringResource(timeText(choices.time)))
        PickBlock.PLATFORM -> {
            val names = choices.platforms.sorted().map { stringResource(platformName(it)) }.joinToString(", ")
            stringResource(if (fromList) R.string.pick_none_platform else R.string.pick_none_platform_new, names)
        }
    }
}
