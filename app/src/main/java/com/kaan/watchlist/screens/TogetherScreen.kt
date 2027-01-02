package com.kaan.watchlist.screens

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.GroupListBlock
import com.kaan.watchlist.data.repository.RoundPage
import com.kaan.watchlist.domain.friends.DeckCard
import com.kaan.watchlist.domain.friends.RoundState
import com.kaan.watchlist.domain.friends.SocialKeys
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.friends.ActionMenu
import com.kaan.watchlist.screens.friends.FriendsFrame
import com.kaan.watchlist.screens.friends.MenuAction
import com.kaan.watchlist.screens.friends.imageUrl
import com.kaan.watchlist.screens.friends.joinNames
import com.kaan.watchlist.screens.friends.rememberFriendColors
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.util.PlayLink
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CardShape = RoundedCornerShape(22.dp)

/** Arkadaşınla seç: süren tur, eşleşme ve turun sonu. Tur yoksa "Ne izlesem?" seçimleriyle yenisi kurulur. */
@Composable
fun TogetherScreen(navController: NavController, viewModel: MediaViewModel, uid: String) {
    val context = LocalContext.current
    val page by viewModel.rounds.page.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val account by viewModel.friends.account.collectAsState()
    val colors = rememberFriendColors(data.people)
    val friend = data.person(uid)
    val playInstalled = remember { PlayLink.isInstalled(context) }
    val backFocus = remember { FocusRequester() }
    var match by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = { navController.popBackStack() }

    DisposableEffect(uid) {
        val owner = Any()
        viewModel.friends.refresh()
        viewModel.rounds.open(uid, viewModel.pick.choices.value.withPlay(playInstalled), owner)
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) viewModel.rounds.close(owner) }
    }

    val people = Pair(account.me?.letter.orEmpty(), friend?.letter.orEmpty() to (colors[uid] ?: FriendColors[0]))
    val name = friend?.name.orEmpty()
    val state = (page as? RoundPage.Open)?.state
    // Gösterilmemiş eşleşme kendiliğinden bir kez açılır; birlikte gelenler aynı sayfada adlarıyla yazar.
    LaunchedEffect(state?.matches, match) {
        if (state == null || match != null) return@LaunchedEffect
        viewModel.rounds.unseenMatch(state)?.let {
            match = it.key
            viewModel.rounds.markShown(state)
        }
    }
    val openDetail: (DeckCard) -> Unit = { card ->
        SocialKeys.parse(card.key)?.let { (id, type) ->
            viewModel.cardOf(card)?.let(viewModel::cacheMedia)
            navController.navigate(Screen.Detail.createRoute(type, id))
        }
    }

    FriendsFrame(viewModel) {
        val matched = state?.deck?.find { it.key == match }?.takeIf { it.key in state.matches }
        if (state != null && matched != null) {
            androidx.activity.compose.BackHandler { match = null }
            MatchContent(viewModel, state, matched, people, playInstalled, onDetail = { openDetail(matched) }) { match = null }
        } else {
            val title = if (name.isEmpty()) stringResource(R.string.together_title) else stringResource(R.string.together_with, name)
            val header: @Composable () -> Unit = {
                PageHeader(title, back, focusRequester = backFocus) {
                    if (friend != null) AvatarStack(listOf(people.first to null, people.second), 36.dp, 12.dp, AppBackground)
                    if (state != null) RoundIconButton(R.drawable.ic_wl_more, stringResource(R.string.friends_more), { menu = true }, Modifier.padding(start = 4.dp))
                }
            }
            when (val current = page) {
                is RoundPage.Open ->
                    if (current.state.next != null) CardContent(viewModel, current.state, name, header)
                    else DoneContent(viewModel, current.state, name, header, openDetail) { if (current.state.isFriendDone) viewModel.rounds.startNew() else asking = true }
                RoundPage.Loading, RoundPage.Building -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    RequestTvFocus(backFocus)
                    header()
                    Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        CircularProgressIndicator(Modifier.size(36.dp), color = WarmAccent, trackColor = SurfaceColor)
                        if (current is RoundPage.Building) {
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.together_building), color = TextSoft, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                else -> ProblemContent(current, name, header, back) { viewModel.rounds.retry() }
            }
        }
    }

    if (menu) ActionMenu(listOf(MenuAction(R.string.together_new) { asking = true }), onDismiss = { menu = false })
    if (asking) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlDialog(
            onDismissRequest = { asking = false }, title = stringResource(R.string.together_new_ask),
            buttons = {
                DialogButtons(stringResource(R.string.together_new), {
                    asking = false
                    viewModel.rounds.startNew()
                }, stringResource(R.string.general_cancel), { asking = false }, confirmFocus = focus)
            }
        ) { DialogText(stringResource(R.string.together_new_text)) }
    }
}

@Composable
private fun metaOf(card: DeckCard, item: MediaItem?): String {
    val minutes = card.minutes?.let { duration(it) }
    val length = if (minutes != null && SocialKeys.parse(card.key)?.second == MediaType.TV) stringResource(R.string.together_episode, minutes) else minutes
    return listOfNotNull(card.year?.toString(), item?.genres?.firstOrNull()?.lowercase(UiText.locale), length).joinToString(", ")
}

@Composable
private fun CardContent(viewModel: MediaViewModel, state: RoundState, name: String, header: @Composable () -> Unit) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    val details by viewModel.cardDetails.collectAsState()
    val block by viewModel.groups.block.collectAsState()
    val upcoming = state.upcoming
    val card = upcoming.first()
    val item = details[card.key]
    LaunchedEffect(card.key) { upcoming.take(3).forEach { viewModel.loadCard(it) } }

    val scope = rememberCoroutineScope()
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val offset = remember(card.key) { Animatable(0f) }
    var leaving by remember(card.key) { mutableStateOf(false) }
    val exit = with(LocalDensity.current) { 520.dp.toPx() }
    val answer: (Boolean) -> Unit = { yes ->
        if (!leaving) {
            leaving = true
            scope.launch {
                if (!still) offset.animateTo(if (yes) exit else -exit, tween(220))
                viewModel.rounds.vote(card.key, yes)
            }
        }
    }
    val yesFocus = remember { FocusRequester() }
    RequestTvFocus(yesFocus)

    val stack: @Composable (Dp) -> Unit = { height -> CardStack(upcoming, height, offset, still, leaving, onRelease = { scope.launch { offset.animateTo(0f) } }, onDrag = { scope.launch { offset.snapTo(offset.value + it) } }, onAnswer = answer) }
    val count: @Composable () -> Unit = {
        Text(
            stringResource(R.string.together_count, state.deck.size - upcoming.size + 1, state.deck.size), color = WarmAccent,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        )
    }
    val buttons: @Composable () -> Unit = {
        // Kumandada sol ve sağ yalnızca iki düğme arasında gezer, üstteki düğmelere kaçmaz.
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            AnswerButton(R.string.together_no, R.drawable.ic_wl_close, ButtonDark, TextPrimary, null, Modifier.focusProperties { left = FocusRequester.Cancel }) { answer(false) }
            AnswerButton(R.string.together_yes, R.drawable.ic_wl_check, WarmAccent, OnWarmAccent, yesFocus, Modifier.focusProperties { right = FocusRequester.Cancel }) { answer(true) }
        }
    }
    val note = when {
        block == GroupListBlock.OFFLINE -> stringResource(R.string.together_queued)
        state.friendSeen == 0 -> stringResource(R.string.together_not_started, name)
        state.isFriendDone -> stringResource(R.string.together_finished, name)
        else -> pluralStringResource(R.plurals.together_seen, state.friendSeen, name, state.friendSeen)
    }
    val title = card.title
    val meta = metaOf(card, item)
    val scroll = rememberScrollState()

    if (window.isWide || window.isShort) Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        header()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val large = window.width >= 1100.dp
            val height = (maxHeight - if (window.isShort) 28.dp else 64.dp).coerceIn(140.dp, 540.dp)
            Row(Modifier.fillMaxSize().padding(start = window.side + if (large) 136.dp else 0.dp, end = window.side), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(bottom = 16.dp)) { stack(height) }
                Spacer(Modifier.width(if (large) 120.dp else 64.dp))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll), Arrangement.Center) {
                    Column(Modifier.widthIn(max = 520.dp).padding(vertical = 8.dp)) {
                        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                            count()
                            Text(title, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis, style = wideTitle(window, title, 60), modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(8.dp))
                            Text(meta, color = TextOnImage, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp))
                        }
                        val overview = item?.overview.orEmpty()
                        if (overview.isNotBlank() && !window.isShort) {
                            Spacer(Modifier.height(14.dp))
                            Text(overview, color = TextSoft, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp))
                        }
                        Spacer(Modifier.height(if (window.isShort) 14.dp else 28.dp))
                        buttons()
                        Spacer(Modifier.height(if (window.isShort) 12.dp else 22.dp))
                        Text(note, color = TextMuted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp))
                    }
                }
            }
        }
    } else BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // Büyük yazıda afiş küçülür; yine sığmazsa sayfa kayar.
        val text = LocalDensity.current.fontScale
        val height = (maxHeight - 176.dp - 160.dp * text).coerceIn(210.dp, if (window.isPhone) 414.dp else 600.dp)
        Column(Modifier.fillMaxSize().scrollWithDpad(scroll).verticalScroll(scroll).heightIn(min = maxHeight), horizontalAlignment = Alignment.CenterHorizontally) {
            header()
            Spacer(Modifier.height(12.dp))
            stack(height)
            Spacer(Modifier.height(34.dp).weight(1f))
            Column(Modifier.padding(horizontal = window.side).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                count()
                val size = if (title.length > 26) 23 else 30
                Text(
                    title, color = TextPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = FontWeight.ExtraBold)
                )
                Text(meta, color = TextOnImage, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
            }
            Spacer(Modifier.height(18.dp))
            buttons()
            Text(
                note, color = TextMuted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 20.dp)
            )
        }
    }
}

/** Üstteki kart sağa "Olur", sola "Olmaz" için sürüklenir; arkasında sıradaki iki yapım durur. */
@Composable
private fun CardStack(cards: List<DeckCard>, height: Dp, offset: Animatable<Float, *>, still: Boolean, leaving: Boolean, onRelease: () -> Unit, onDrag: (Float) -> Unit, onAnswer: (Boolean) -> Unit) {
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    Box(Modifier.size(height * 2 / 3, height).clearAndSetSemantics { }) {
        cards.drop(1).take(2).asReversed().forEach { card ->
            val near = card === cards[1]
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (near) 3.5f else 7f; translationX = (if (near) 10.dp else 22.dp).toPx() }.clip(CardShape)) {
                Artwork(imageUrl(card.poster, "w500"), card.title, Modifier.fillMaxSize(), CardShape)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (near) 0.45f else 0.65f)))
            }
        }
        val card = cards.first()
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    translationX = offset.value
                    if (!still) rotationZ = offset.value / size.width * 9f
                }
                .draggable(
                    rememberDraggableState { onDrag(it) }, Orientation.Horizontal, enabled = !leaving,
                    onDragStopped = { speed -> if (abs(offset.value) > limit || (abs(speed) > 1800f && speed * offset.value > 0)) onAnswer(offset.value > 0) else onRelease() }
                )
        ) { Artwork(imageUrl(card.poster, "w500"), card.title, Modifier.fillMaxSize(), CardShape) }
    }
}

@Composable
private fun AnswerButton(text: Int, icon: Int, background: Color, content: Color, focus: FocusRequester?, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(36.dp)
    Row(
        modifier.tvFocusable(shape = shape, focusRequester = focus, onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }
            .clip(shape).background(background).widthIn(min = 128.dp).heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        Arrangement.Center, Alignment.CenterVertically
    ) {
        WlIcon(icon, tint = content, size = 22.dp)
        Spacer(Modifier.width(9.dp))
        Text(stringResource(text), color = content, maxLines = 1, style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold))
    }
}

@Composable
private fun MatchContent(viewModel: MediaViewModel, state: RoundState, card: DeckCard, people: Pair<String, Pair<String, Color>>, playInstalled: Boolean, onDetail: () -> Unit, onContinue: () -> Unit) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    val details by viewModel.cardDetails.collectAsState()
    val scroll = rememberScrollState()
    val mainFocus = remember { FocusRequester() }
    RequestTvFocus(mainFocus, card.key)
    LaunchedEffect(card.key) { viewModel.loadCard(card) }
    val image = details[card.key]?.backdropUrl.orEmpty().ifEmpty { imageUrl(card.poster, "w780") }
    val wide = window.isWide || window.isShort
    val align = if (wide) TextAlign.Start else TextAlign.Center

    BoxWithConstraints(Modifier.fillMaxSize().scrollWithDpad(scroll)) {
        val page = maxHeight
        if (wide) {
            AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(sideScrim(0f to 0.94f, 0.46f to 0.74f, 0.82f to 0.15f)))
        } else {
            Backdrop(image, page * 0.57f, scrim(0f to 0.4f, 0.46f to 0.1f, 0.985f to 1f, 1f to 1f))
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = page).statusBarsPadding().navigationBarsPadding().padding(start = window.side, end = window.side, top = if (window.isShort) 56.dp else 110.dp, bottom = 34.dp),
                if (wide) Arrangement.Center else Arrangement.Bottom, if (wide) Alignment.Start else Alignment.CenterHorizontally
            ) {
                Column(Modifier.widthIn(max = if (wide) 640.dp else 520.dp), horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
                    AvatarStack(listOf(people.first to null, people.second), if (window.isShort) 44.dp else 64.dp, 16.dp, AppBackground, borderWidth = 4.dp)
                    Spacer(Modifier.height(14.dp))
                    val title = stringResource(R.string.together_match)
                    Text(
                        title, color = TextPrimary, textAlign = align, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                        style = if (wide) wideTitle(window, "", 68) else MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, lineHeight = 43.sp, fontWeight = FontWeight.ExtraBold)
                    )
                    Spacer(Modifier.height(10.dp))
                    val minutes = card.minutes?.let { duration(it) }
                    val length = if (minutes != null && SocialKeys.parse(card.key)?.second == MediaType.TV) stringResource(R.string.together_episode, minutes) else minutes
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = WarmAccent, fontWeight = FontWeight.Bold)) { append(card.title) }
                            if (length != null) append(", $length")
                        },
                        color = TextOnImage, textAlign = align, style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (wide) 20.sp else 16.sp, lineHeight = if (wide) 28.sp else 25.sp)
                    )
                    Spacer(Modifier.height(if (window.isShort) 16.dp else 24.dp))
                    Row(Modifier.widthIn(max = 420.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val (id, type) = SocialKeys.parse(card.key) ?: return@Row
                        if (playInstalled) PrimaryButton(stringResource(R.string.detail_watch_on_play), { PlayLink.open(context, PlayLink.build(type, id)) }, Modifier.weight(1.2f).fillMaxHeight(), R.drawable.ic_wl_play, minHeight = 52.dp, focusRequester = mainFocus)
                        else PrimaryButton(stringResource(R.string.together_details), onDetail, Modifier.weight(1.2f).fillMaxHeight(), minHeight = 52.dp, focusRequester = mainFocus)
                        SecondaryButton(stringResource(R.string.together_continue), onContinue, Modifier.weight(1f).fillMaxHeight(), minHeight = 52.dp, background = ButtonDark)
                    }
                    val others = state.matched.filter { it.key != card.key }
                    if (others.isNotEmpty()) {
                        Spacer(Modifier.height(18.dp))
                        val names = if (others.size > MAX_NAMES) others.take(MAX_NAMES).joinToString(", ") { it.title } + "…" else joinNames(others.map { it.title })
                        Text(pluralStringResource(R.plurals.together_more, others.size, others.size, names), color = if (wide) TextSoft else TextMuted, textAlign = align, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp))
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding().padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, top = if (window.isPhone || window.isShort) 8.dp else 26.dp)) {
            RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.general_close), onContinue, background = RoundOnImage)
        }
    }
}

/** Deste bitti: eşleşmeler ve arkadaşın durumu. */
@Composable
private fun DoneContent(viewModel: MediaViewModel, state: RoundState, name: String, header: @Composable () -> Unit, onOpen: (DeckCard) -> Unit, onNew: () -> Unit) {
    val window = rememberWindowSize()
    val details by viewModel.cardDetails.collectAsState()
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    val matched = state.matched
    RequestTvFocus(focus)
    LaunchedEffect(matched.map { it.key }) { matched.forEach { viewModel.loadCard(it) } }
    Column(Modifier.fillMaxSize().statusBarsPadding().scrollWithDpad(scroll)) {
        header()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).navigationBarsPadding().padding(start = window.side, end = window.side, top = 16.dp, bottom = 32.dp)) {
            Column(Modifier.widthIn(max = 620.dp)) {
                Text(
                    if (matched.isNotEmpty()) pluralStringResource(R.plurals.together_matches, matched.size, matched.size) else stringResource(if (state.isFriendDone) R.string.together_none else R.string.together_done),
                    color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        !state.isFriendDone -> stringResource(R.string.together_waiting, name)
                        matched.isEmpty() -> stringResource(R.string.together_none_text)
                        else -> stringResource(R.string.together_both_done)
                    },
                    color = TextSoft, style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(18.dp))
                matched.forEach { card ->
                    Row(
                        Modifier.fillMaxWidth().tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = { onOpen(card) }).semantics(mergeDescendants = true) { role = Role.Button }.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(imageUrl(card.poster, "w185"), card.title, Modifier.size(56.dp, 84.dp), RoundedCornerShape(10.dp), showTitle = false)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(card.title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                            Text(metaOf(card, details[card.key]), color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp))
                        }
                        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                SecondaryButton(
                    stringResource(R.string.together_new), onNew, if (window.isPhone) Modifier.fillMaxWidth() else Modifier.widthIn(min = 300.dp), R.drawable.ic_wl_dice,
                    minHeight = 56.dp, background = WarmAccent, contentColor = OnWarmAccent, focusRequester = focus
                )
            }
        }
    }
}

@Composable
private fun ProblemContent(page: RoundPage, name: String, header: @Composable () -> Unit, onBack: () -> Unit, onRetry: () -> Unit) {
    val window = rememberWindowSize()
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus, page)
    val (title, text) = when (page) {
        RoundPage.TooFew -> R.string.together_few_title to R.string.together_few_text
        RoundPage.Offline -> R.string.pick_offline_title to R.string.together_offline
        RoundPage.Gone -> R.string.together_gone_title to R.string.together_gone_text
        else -> R.string.feature_unavailable to R.string.feature_unavailable_text
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().scrollWithDpad(scroll)) {
        header()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).navigationBarsPadding().padding(horizontal = window.side, vertical = 24.dp), Arrangement.Center) {
            Column(Modifier.widthIn(max = 480.dp)) {
                WlIcon(R.drawable.ic_wl_users, tint = WarmAccent, size = 40.dp)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(title), color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Text(if (page == RoundPage.Gone) stringResource(text, name) else stringResource(text), color = TextSoft, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(22.dp))
                when (page) {
                    RoundPage.Offline, RoundPage.Unavailable -> {
                        PrimaryButton(stringResource(R.string.general_retry), onRetry, Modifier.fillMaxWidth(), focusRequester = focus)
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(stringResource(R.string.general_back), onBack, Modifier.fillMaxWidth())
                    }
                    else -> PrimaryButton(stringResource(if (page == RoundPage.TooFew) R.string.pick_change else R.string.general_back), onBack, Modifier.fillMaxWidth(), focusRequester = focus)
                }
            }
        }
    }
}

private const val MAX_NAMES = 3
