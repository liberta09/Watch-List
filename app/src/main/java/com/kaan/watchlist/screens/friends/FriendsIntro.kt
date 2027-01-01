package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.data.repository.NameCheck
import com.kaan.watchlist.domain.friends.FriendSettings
import com.kaan.watchlist.domain.friends.Usernames
import com.kaan.watchlist.domain.model.WatchStats
import com.kaan.watchlist.screens.tabs.settings.SettingRow
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay

/** Görselli sayfa: telefonda üstte görsel, geniş ekranda bütün zemin. İçerik altta durur, sığmazsa kayar. */
@Composable
internal fun CoverPage(cover: String?, phoneImage: Dp, focus: FocusRequester = remember { FocusRequester() }, content: @Composable () -> Unit) {
    val window = rememberWindowSize()
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(AppBackground)) {
        if (window.isWide) {
            if (!cover.isNullOrEmpty()) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.2f))
            Box(Modifier.fillMaxSize().background(scrim(0f to 0.45f, 0.4f to 0.45f, 1f to 0.97f)))
        } else {
            Backdrop(cover, phoneImage, scrim(0f to 0.35f, 0.3f to 0.2f, 0.62f to 0.7f, 0.92f to 1f, 1f to 1f))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = maxHeight
            Box(Modifier.fillMaxSize().scrollWithDpad(scroll).focusRequester(focus).focusGroup().verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().heightIn(min = height).imePadding().navigationBarsPadding().statusBarsPadding().padding(top = 72.dp), contentAlignment = Alignment.BottomStart) { content() }
            }
        }
    }
}

/** Ad kutusunun altındaki durum ve yazılanın uygun olup olmadığı; her tuşta değil, yazma durunca bakılır. */
@Composable
internal fun rememberNameCheck(viewModel: MediaViewModel, name: String): NameCheck? {
    var check by remember { mutableStateOf<NameCheck?>(null) }
    LaunchedEffect(name) {
        check = null
        if (!Usernames.isValid(name)) return@LaunchedEffect
        delay(600)
        check = viewModel.friends.checkName(name)
        // Bağlantı gelince kendiliğinden yeniden bakılsın.
        while (check == NameCheck.NETWORK) {
            delay(5_000)
            check = viewModel.friends.checkName(name)
        }
    }
    return check
}

@Composable
internal fun UsernameField(name: String, onChange: (String) -> Unit, check: NameCheck?, focus: FocusRequester = remember { FocusRequester() }, onDone: (() -> Unit)? = null) {
    val valid = Usernames.isValid(name)
    WlTextField(
        value = name, onValueChange = { onChange(Usernames.clean(it)) }, label = stringResource(R.string.friends_username),
        imeAction = ImeAction.Done, onImeAction = onDone, focusRequester = focus, prefix = "@",
        trailing = {
            if (valid && (check == NameCheck.FREE || check == NameCheck.MINE)) {
                WlIcon(R.drawable.ic_wl_check, tint = PositiveText, size = 17.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.friends_name_free), style = MaterialTheme.typography.labelMedium, color = PositiveText)
                Spacer(Modifier.width(12.dp))
            } else if (valid && check == null) {
                Text(stringResource(R.string.friends_name_checking), style = MaterialTheme.typography.labelMedium, color = TextMuted, modifier = Modifier.padding(end = 12.dp))
            }
        }
    )
    val problem = when {
        !valid -> if (name.isEmpty()) null else R.string.friends_name_rule
        check == NameCheck.TAKEN -> R.string.friends_name_taken
        check == NameCheck.UNAVAILABLE -> R.string.friends_unavailable
        check == NameCheck.NETWORK -> R.string.friends_offline
        else -> null
    }
    if (problem != null) Text(
        stringResource(problem), style = MaterialTheme.typography.bodySmall, color = if (valid) ErrorText else TextSecondary,
        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** Arkadaşların göreceği üç seçenek. */
@Composable
internal fun ShareToggles(settings: FriendSettings, onChange: (FriendSettings) -> Unit) {
    SettingRow(stringResource(R.string.friends_share_watched), { onChange(settings.copy(watched = !settings.watched)) }, stringResource(R.string.friends_share_watched_desc), checked = settings.watched)
    SettingRow(stringResource(R.string.friends_share_ratings), { onChange(settings.copy(ratings = !settings.ratings)) }, stringResource(R.string.friends_share_ratings_desc), checked = settings.ratings)
    SettingRow(stringResource(R.string.friends_share_favorites), { onChange(settings.copy(favorites = !settings.favorites)) }, stringResource(R.string.friends_share_favorites_desc), checked = settings.favorites, divider = false)
}

/** İlk açılış. "Arkadaşları aç" denmeden hiçbir şey yazılmaz. */
@Composable
internal fun FriendsIntro(viewModel: MediaViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    val myList by viewModel.myList.collectAsState()
    val cover = remember(myList) { WatchStats.coverItem(myList)?.backdropUrl }
    var name by rememberSaveable { mutableStateOf(viewModel.friends.suggestedName) }
    var watched by rememberSaveable { mutableStateOf(true) }
    var ratings by rememberSaveable { mutableStateOf(true) }
    var favorites by rememberSaveable { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    val check = rememberNameCheck(viewModel, name)
    val ready = !saving && Usernames.isValid(name) && (check == NameCheck.FREE || check == NameCheck.MINE)
    // Ad hazır geldiği için TV'de önce seçenekler odaklanır; klavye sayfayı örtmez.
    val firstFocus = remember { FocusRequester() }
    RequestTvFocus(firstFocus)
    val letter = AuthRepository.currentUserName?.trim()?.take(1).orEmpty()

    val open = {
        if (ready) {
            saving = true
            viewModel.friendAction {
                val result = enable(name, watched, ratings, favorites)
                saving = false
                val problem = when (result) {
                    NameCheck.TAKEN -> R.string.friends_name_taken
                    NameCheck.NETWORK -> R.string.friends_offline
                    NameCheck.UNAVAILABLE -> R.string.friends_unavailable
                    else -> null
                }
                if (problem != null) viewModel.showMessage(context.getString(problem))
            }
        }
    }
    val lead: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            FriendAvatar(letter, null, if (window.isPhone) 60.dp else 84.dp, border = AppBackground)
            Spacer(Modifier.height(if (window.isPhone) 10.dp else 16.dp))
            Text(
                stringResource(R.string.friends_intro_title), color = TextPrimary,
                style = if (window.isWide && !window.isShort) wideTitle(window, "", max = 76) else MaterialTheme.typography.displaySmall
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.friends_intro_text), style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (window.isWide) 19.sp else 16.sp, lineHeight = if (window.isWide) 28.sp else 23.sp), color = TextSoft)
        }
    }
    val form: @Composable () -> Unit = {
        Text(stringResource(R.string.friends_username), style = MaterialTheme.typography.labelMedium, color = TextSoft)
        Spacer(Modifier.height(8.dp))
        UsernameField(name, { name = it }, check)
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.friends_what_visible), style = MaterialTheme.typography.labelMedium, color = TextSoft)
        Column(Modifier.focusRequester(firstFocus).focusGroup()) {
            ShareToggles(FriendSettings(true, watched, ratings, favorites)) {
                watched = it.watched
                ratings = it.ratings
                favorites = it.favorites
            }
        }
        Spacer(Modifier.height(4.dp))
        LockNote(stringResource(R.string.friends_private_note), color = TextSoft, tint = WarmAccent, size = 18.dp)
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(if (saving) R.string.friends_enabling else R.string.friends_enable), { open() }, Modifier.fillMaxWidth(), enabled = ready, minHeight = 54.dp)
        TextAction(stringResource(R.string.friends_not_now), onClose, Modifier.fillMaxWidth(), color = TextSoft)
    }

    FriendsFrame(viewModel) {
        CoverPage(cover, phoneImage = 330.dp) {
            if (window.isWide) {
                Row(Modifier.fillMaxWidth().padding(horizontal = window.side).padding(bottom = if (window.isShort) 24.dp else 64.dp), verticalAlignment = Alignment.Bottom) {
                    lead(Modifier.weight(1f).padding(end = 48.dp))
                    Column(Modifier.width(if (window.width < 1100.dp) 400.dp else 440.dp).clip(RoundedCornerShape(28.dp)).background(PanelColor).padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 12.dp)) { form() }
                }
            } else {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = window.side).padding(top = 90.dp, bottom = 16.dp)) {
                    lead(Modifier)
                    Spacer(Modifier.height(24.dp))
                    form()
                }
            }
        }
    }
}
