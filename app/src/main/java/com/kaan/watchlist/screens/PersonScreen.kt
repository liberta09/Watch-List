package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.PersonAlarmRules
import com.kaan.watchlist.domain.model.PersonCredit
import com.kaan.watchlist.domain.model.PersonInfo
import com.kaan.watchlist.domain.model.PersonRules
import com.kaan.watchlist.domain.model.PersonSort
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.friends.FriendsFrame
import com.kaan.watchlist.screens.tabs.SortButton
import com.kaan.watchlist.screens.tabs.fullRow
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.PersonPhoto
import com.kaan.watchlist.ui.components.PosterTile
import com.kaan.watchlist.ui.components.ProgressLine
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.SkeletonBox
import com.kaan.watchlist.ui.components.SkeletonGrid
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.layoutBleed
import com.kaan.watchlist.ui.components.posterColumns
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberNotificationAccess
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.skeletonColor
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.EpisodeTrack
import com.kaan.watchlist.ui.theme.OnWarmAccent
import com.kaan.watchlist.ui.theme.RoundOnImage
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import com.kaan.watchlist.viewmodel.PersonState
import kotlinx.coroutines.launch

/** Oyuncunun yapımları, kaçının izlendiği ve alarmı. */
@Composable
fun PersonScreen(navController: NavController, viewModel: MediaViewModel, personId: Int) {
    val states by viewModel.person.states.collectAsState()
    val state = states[personId]
    LaunchedEffect(personId, state == null) { viewModel.person.load(personId) }
    val window = rememberWindowSize()
    val backFocus = remember { FocusRequester() }
    val back: () -> Unit = { navController.popBackStack() }

    FriendsFrame(viewModel) {
        when (state) {
            is PersonState.Ready -> PersonContent(navController, viewModel, state.person, window, backFocus, back)
            null, PersonState.Loading -> {
                RequestTvFocus(backFocus)
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    BackButton(window, back, backFocus, overImage = false)
                    PersonSkeleton(window)
                }
            }
            else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                val retryFocus = remember { FocusRequester() }
                RequestTvFocus(if (state == PersonState.NotFound) backFocus else retryFocus)
                BackButton(window, back, backFocus, overImage = false)
                val retry = state != PersonState.NotFound
                MessagePane(
                    text = stringResource(
                        when (state) {
                            PersonState.NotFound -> R.string.person_not_found
                            PersonState.Offline -> R.string.person_offline
                            else -> R.string.person_failed
                        }
                    ),
                    title = stringResource(if (state == PersonState.Offline) R.string.pick_offline_title else R.string.error_title),
                    actionText = if (retry) stringResource(R.string.general_retry) else null,
                    onAction = if (retry) ({ viewModel.person.load(personId) }) else null,
                    modifier = Modifier.weight(1f), focusRequester = retryFocus
                )
            }
        }
    }
}

@Composable
private fun BackButton(window: WindowSize, onBack: () -> Unit, focus: FocusRequester, overImage: Boolean) {
    RoundIconButton(
        R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, background = if (overImage) RoundOnImage else SurfaceColor, focusRequester = focus,
        modifier = Modifier.padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, top = if (window.isPhone || window.isShort) 6.dp else 16.dp)
    )
}

@Composable
private fun PersonContent(navController: NavController, viewModel: MediaViewModel, person: PersonInfo, window: WindowSize, backFocus: FocusRequester, onBack: () -> Unit) {
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    var sort by rememberSaveable { mutableStateOf(PersonSort.KNOWN) }
    var showSort by remember { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val titles = remember(person, sort) { PersonRules.sorted(person.titles, sort) }
    val watched = remember(person, myList, favorites) { PersonRules.watched(person.titles, myList, favorites) }

    val openedFocus = remember { FocusRequester() }
    val returning = opened != null && titles.any { PersonAlarmRules.keyOf(it) == opened }
    RequestTvFocus(if (returning) openedFocus else backFocus)
    val open: (PersonCredit) -> Unit = {
        opened = PersonAlarmRules.keyOf(it)
        viewModel.cacheMedia(it.toMediaItem())
        navController.navigate(Screen.Detail.createRoute(it.type, it.id))
    }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val grid: @Composable (Modifier, Int, PaddingValues, @Composable () -> Unit) -> Unit = { modifier, columns, padding, head ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns), state = gridState, modifier = modifier.scrollWithDpad(gridState), contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(if (window.isPhone) 12.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(if (window.isPhone) 18.dp else 22.dp)
        ) {
            fullRow("head") { head() }
            if (titles.isEmpty()) fullRow("empty") { DialogText(stringResource(R.string.person_no_titles)) }
            items(titles, key = { PersonAlarmRules.keyOf(it) }, contentType = { "title" }) { title ->
                val soon = title.date == null
                PosterTile(
                    posterUrl = UiText.posterUrl(title.posterPath), title = title.title,
                    subtitle = if (soon) listOf(stringResource(R.string.person_soon), title.role).filter { it.isNotEmpty() }.joinToString(", ") else title.role.ifEmpty { title.year },
                    watched = title.key in watched, onClick = { open(title) }, subtitleColor = if (soon) WarmAccent else TextSecondary,
                    focusRequester = openedFocus.takeIf { PersonAlarmRules.keyOf(title) == opened }
                )
            }
        }
    }
    val titleRow: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.person_titles), color = TextPrimary, modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge.copy(fontSize = if (window.isPhone) 19.sp else 21.sp, lineHeight = 26.sp)
            )
            SortButton(stringResource(sortText(sort)), active = false, large = !window.isPhone) { showSort = true }
        }
    }

    if (window.isWide) {
        val roomy = window.width >= 1100.dp
        val left = if (roomy) 300.dp else 250.dp
        val photo = (window.height - 330.dp).coerceIn(140.dp, left)
        val side = rememberScrollState()
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BackButton(window, onBack, backFocus, overImage = false)
            Row(Modifier.weight(1f).fillMaxWidth().padding(start = window.side, end = window.side - 8.dp)) {
                Column(Modifier.width(left).fillMaxHeight().scrollWithDpad(side).verticalScroll(side).navigationBarsPadding().padding(top = 14.dp, bottom = 24.dp)) {
                    PersonPhoto(photoOf(person.photo), person.name, Modifier.size(photo).clip(RoundedCornerShape(24.dp)), photo * 0.4f, Alignment.TopCenter)
                    Spacer(Modifier.height(18.dp))
                    PersonAbout(viewModel, person, watched.size, 40)
                }
                Spacer(Modifier.width(if (roomy) 52.dp else 22.dp))
                // Odak çerçevesi ve büyüyen afiş kenarda kesilmesin.
                grid(Modifier.weight(1f), 5, PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 40.dp)) { titleRow() }
            }
        }
    } else {
        val height = if (window.isShort) 200.dp else 330.dp
        Box(Modifier.fillMaxSize()) {
            grid(Modifier.fillMaxSize(), posterColumns(window), PaddingValues(start = window.side, end = window.side, bottom = 48.dp)) {
                Column {
                    Box(Modifier.layoutBleed(window.side).fillMaxWidth().height(height)) {
                        PersonPhoto(photoOf(person.photo), person.name, Modifier.fillMaxSize(), 110.dp, Alignment.TopCenter)
                        Box(Modifier.fillMaxSize().background(scrim(0f to 0.3f, 0.4f to 0f, 0.98f to 1f)))
                    }
                    Column(Modifier.offsetUp(54.dp).widthIn(max = 560.dp)) { PersonAbout(viewModel, person, watched.size, 38) }
                    Spacer(Modifier.height(22.dp))
                    titleRow()
                }
            }
            val scrolled by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 600 } }
            StatusBarShade(scrolled)
            Box(Modifier.statusBarsPadding()) { BackButton(window, onBack, backFocus, overImage = true) }
        }
    }

    if (showSort) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlSheet({ showSort = false }, stringResource(R.string.sort_title)) {
            PersonSort.entries.forEach {
                OptionRow(stringResource(sortText(it)), it == sort, { sort = it; showSort = false; scope.launch { gridState.scrollToItem(0) } }, if (it == sort) focus else null)
            }
        }
    }
}

private fun sortText(sort: PersonSort) = if (sort == PersonSort.KNOWN) R.string.person_sort_known else R.string.person_sort_newest

private fun photoOf(path: String?): String = if (path.isNullOrBlank()) "" else "https://image.tmdb.org/t/p/h632$path"

/** Yazı, fotoğrafın karardığı alt kısmının üstüne biner ve altında boşluk bırakmaz. */
private fun Modifier.offsetUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}

/** Ad, yaş, izlenen sayısı ve alarm düğmesi. */
@Composable
private fun PersonAbout(viewModel: MediaViewModel, person: PersonInfo, watched: Int, nameSize: Int) {
    val isTv = rememberIsTv()
    val people by viewModel.people.collectAsState()
    val access = rememberNotificationAccess(viewModel)
    val on = people.any { it.id == person.id }
    val total = person.titles.size

    val size = if (person.name.length > 16) nameSize - 8 else nameSize
    Text(
        person.name, color = TextPrimary, modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.displayMedium.copy(fontSize = size.sp, lineHeight = (size + 3).sp, fontWeight = FontWeight.ExtraBold)
    )
    Spacer(Modifier.height(4.dp))
    Text(lifeText(person), color = TextSoft, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
    Spacer(Modifier.height(18.dp))
    Row(Modifier.semantics(mergeDescendants = true) { }) {
        Text(watched.toString(), color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold), modifier = Modifier.alignByBaseline())
        Spacer(Modifier.width(8.dp))
        Text(pluralStringResource(R.plurals.person_watched, watched, total), color = TextSoft, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), modifier = Modifier.alignByBaseline())
    }
    Spacer(Modifier.height(8.dp))
    ProgressLine(if (total == 0) 0f else watched / total.toFloat(), Modifier.clip(RoundedCornerShape(3.dp)), height = 6.dp, track = EpisodeTrack)
    Spacer(Modifier.height(18.dp))
    val limit = pluralStringResource(R.plurals.person_alarm_limit, PersonAlarmRules.MAX, PersonAlarmRules.MAX)
    SecondaryButton(
        stringResource(if (on) R.string.alarm_on else R.string.alarm_setup),
        onClick = {
            when {
                on -> viewModel.removePersonAlarm(person.id, undo = false)
                viewModel.setPersonAlarm(person) -> if (!isTv) access.askPermission { }
                else -> viewModel.showMessage(limit)
            }
        },
        modifier = Modifier.fillMaxWidth(), icon = if (on) R.drawable.ic_wl_bell_fill else R.drawable.ic_wl_bell, minHeight = 52.dp,
        background = if (on) WarmAccent else ButtonDark, contentColor = if (on) OnWarmAccent else TextPrimary
    )
    if (on) {
        Spacer(Modifier.height(10.dp))
        Text(stringResource(if (isTv) R.string.alarm_tv_note else R.string.person_alarm_note), color = TextSecondary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp))
        if (access.problem != null && !isTv) {
            Spacer(Modifier.height(12.dp))
            NotificationWarning(access.problem) { access.fix() }
        }
    }
}

/** "Oyuncu, 34 yaşında"; vefat etmişse "Oyuncu, 1938–2019". */
@Composable
private fun lifeText(person: PersonInfo): String {
    val age = PersonRules.age(person.birthday, person.deathday, AlarmTime.today())
    val years = PersonRules.years(person.birthday, person.deathday)
    return when {
        age != null -> pluralStringResource(R.plurals.person_age, age, age)
        years != null -> stringResource(R.string.person_years, years)
        else -> stringResource(R.string.person_actor)
    }
}

@Composable
private fun PersonSkeleton(window: WindowSize) {
    val color = skeletonColor()
    val label = stringResource(R.string.general_loading)
    Row(Modifier.fillMaxSize().semantics { contentDescription = label }.padding(horizontal = window.side, vertical = 14.dp)) {
        if (window.isWide) {
            Column(Modifier.width(if (window.width >= 1100.dp) 300.dp else 250.dp)) {
                SkeletonBox(color, Modifier.size((window.height - 330.dp).coerceIn(140.dp, 300.dp)))
                Spacer(Modifier.height(18.dp))
                SkeletonBox(color, Modifier.fillMaxWidth(0.8f).height(36.dp))
            }
            Spacer(Modifier.width(60.dp))
            SkeletonGrid(Modifier.weight(1f))
        } else {
            Column {
                SkeletonBox(color, Modifier.fillMaxWidth().height(if (window.isShort) 120.dp else 240.dp))
                Spacer(Modifier.height(18.dp))
                SkeletonBox(color, Modifier.fillMaxWidth(0.6f).height(36.dp))
                Spacer(Modifier.height(24.dp))
                SkeletonGrid(rows = 1)
            }
        }
    }
}
