package com.kaan.watchlist.screens.tabs

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.domain.model.WatchStats
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.navigation.InfoPage
import com.kaan.watchlist.screens.tabs.settings.FriendsSection
import com.kaan.watchlist.screens.tabs.settings.AccountSection
import com.kaan.watchlist.screens.tabs.settings.AppSection
import com.kaan.watchlist.screens.tabs.settings.LanguageSection
import com.kaan.watchlist.screens.tabs.settings.NotificationsSection
import com.kaan.watchlist.screens.tabs.settings.rememberAlarmGroups
import com.kaan.watchlist.screens.tabs.settings.SharesState
import com.kaan.watchlist.screens.tabs.settings.SharingSection
import com.kaan.watchlist.screens.tabs.settings.TraktSection
import com.kaan.watchlist.screens.tabs.settings.TraktStatus
import com.kaan.watchlist.screens.tabs.settings.rememberSharesState
import com.kaan.watchlist.screens.tabs.settings.rememberTraktStatus
import com.kaan.watchlist.ui.components.Backdrop
import com.kaan.watchlist.ui.components.ProfileScrim
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.sideScrim
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.AvatarBottom
import com.kaan.watchlist.ui.theme.AvatarTop
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.PanelColor
import com.kaan.watchlist.ui.theme.PanelDivider
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

private enum class SettingsSection(val title: Int, val icon: Int) {
    ACCOUNT(R.string.settings_group_account, R.drawable.ic_wl_user),
    FRIENDS(R.string.friends_title, R.drawable.ic_wl_users),
    SHARING(R.string.settings_group_sharing, R.drawable.ic_wl_upload),
    TRAKT(R.string.settings_trakt_title, R.drawable.ic_wl_sync),
    NOTIFICATIONS(R.string.settings_notifications_title, R.drawable.ic_wl_bell),
    LANGUAGE(R.string.settings_group_language, R.drawable.ic_wl_globe),
    APP(R.string.settings_group_app, R.drawable.ic_wl_phone)
}

/**
 * Ayarlar: üstte profil ve sayılar, altında yedi bölüm. Telefonda bölüm kendi sayfasında açılır, geniş ekranda
 * solda bölümler, sağda seçili bölümün içeriği durur.
 */
@Composable
fun SettingsTab(
    viewModel: MediaViewModel,
    bottomSpace: Dp,
    onLogout: () -> Unit,
    onOpenTelegramWeb: () -> Unit,
    onNavigateToSharedList: (String) -> Unit,
    onOpenStats: () -> Unit,
    onOpenInfo: (InfoPage) -> Unit,
    onOpenFriends: () -> Unit,
    onOpenAlarm: (MediaAlarm) -> Unit,
    onOpenPerson: (Int) -> Unit,
    openedPerson: Int?,
    personFocus: FocusRequester
) {
    val window = rememberWindowSize()
    val isTv = rememberIsTv()
    val myList by viewModel.myList.collectAsState()
    val stats = remember(myList) { WatchStats.of(myList) }
    val cover = remember(myList) { WatchStats.coverItem(myList)?.backdropUrl }
    val shares = rememberSharesState(viewModel)
    val trakt = rememberTraktStatus(viewModel)
    val sections = SettingsSection.entries
    var open by rememberSaveable { mutableStateOf<SettingsSection?>(null) }

    val content: @Composable (SettingsSection) -> Unit = { section ->
        when (section) {
            SettingsSection.ACCOUNT -> AccountSection(viewModel, onLogout)
            SettingsSection.FRIENDS -> FriendsSection(viewModel, onOpenFriends)
            SettingsSection.SHARING -> SharingSection(viewModel, shares, onNavigateToSharedList)
            SettingsSection.TRAKT -> TraktSection(viewModel, trakt)
            SettingsSection.NOTIFICATIONS -> NotificationsSection(viewModel, onOpenAlarm, onOpenPerson, openedPerson, personFocus)
            SettingsSection.LANGUAGE -> LanguageSection(viewModel)
            SettingsSection.APP -> AppSection(viewModel, onOpenTelegramWeb, onOpenInfo)
        }
    }

    val current = open
    if (!window.isWide && current != null) {
        BackHandler { open = null }
        SectionPage(current, window, bottomSpace, onBack = { open = null }) { content(current) }
        return
    }

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(AppBackground)) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            if (window.isWide) {
                Backdrop(cover, if (window.isShort) 200.dp else 300.dp, ProfileScrim, if (isTv) sideScrim(0f to 1f, 0.12f to 0f) else SolidColor(Color.Transparent))
                Column(
                    Modifier.statusBarsPadding()
                        .padding(start = window.side, end = window.side, top = if (window.isShort) 32.dp else 72.dp, bottom = bottomSpace)
                ) {
                    WideProfile(stats, window, onOpenStats)
                    Spacer(Modifier.height(36.dp))
                    val selected = current ?: SettingsSection.SHARING
                    Row(horizontalArrangement = Arrangement.spacedBy(if (window.width < 1100.dp) 24.dp else 40.dp)) {
                        Column(Modifier.width(if (window.width < 1100.dp) 290.dp else 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            sections.forEach { section ->
                                SideItem(section, sectionValue(section, viewModel, shares, trakt), section == selected) { open = section }
                            }
                        }
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(PanelColor)
                                .heightIn(min = 300.dp).padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 14.dp)
                        ) {
                            Text(stringResource(selected.title), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                            Spacer(Modifier.height(12.dp))
                            content(selected)
                        }
                    }
                }
            } else {
                Backdrop(cover, 270.dp, ProfileScrim)
                Column(Modifier.padding(start = window.side, end = window.side, top = if (window.isShort) 84.dp else 150.dp, bottom = bottomSpace)) {
                    PhoneProfile(stats, onOpenStats)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(PanelColor).padding(horizontal = 6.dp, vertical = 4.dp)) {
                        sections.forEachIndexed { index, section ->
                            SectionRow(section, sectionValue(section, viewModel, shares, trakt)) { open = section }
                            if (index != sections.lastIndex) {
                                Spacer(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(1.dp).background(PanelDivider))
                            }
                        }
                    }
                }
            }
        }
        StatusBarShade(scroll.value > 200)
    }
}

/** Satırın sağındaki güncel değer. */
@Composable
private fun sectionValue(section: SettingsSection, viewModel: MediaViewModel, shares: SharesState, trakt: TraktStatus): String? = when (section) {
    SettingsSection.ACCOUNT -> null
    SettingsSection.FRIENDS -> {
        val account by viewModel.friends.account.collectAsState()
        if (account.isOn) account.me?.let { "@${it.username}" } else stringResource(R.string.settings_value_off)
    }
    SettingsSection.SHARING -> shares.list?.let {
        if (it.isEmpty()) stringResource(R.string.settings_value_no_shares) else pluralStringResource(R.plurals.settings_value_shares, it.size, it.size)
    }
    SettingsSection.TRAKT -> when {
        !viewModel.traktConfigured -> stringResource(R.string.settings_value_unavailable)
        !trakt.connected -> stringResource(R.string.settings_value_not_connected)
        trakt.expired -> stringResource(R.string.settings_value_expired)
        trakt.pending > 0 -> pluralStringResource(R.plurals.settings_value_pending, trakt.pending, trakt.pending)
        else -> stringResource(R.string.settings_value_connected)
    }
    SettingsSection.NOTIFICATIONS -> {
        val enabled by viewModel.notificationsEnabled.collectAsState()
        val people by viewModel.people.collectAsState()
        val count = rememberAlarmGroups(viewModel).count + people.size
        when {
            !enabled && !rememberIsTv() -> stringResource(R.string.settings_value_off)
            count > 0 -> pluralStringResource(R.plurals.alarm_count, count, count)
            else -> stringResource(R.string.alarm_none)
        }
    }
    SettingsSection.LANGUAGE -> {
        val locales = AppCompatDelegate.getApplicationLocales()
        stringResource(
            when (if (locales.isEmpty) null else locales.get(0)?.language) {
                "tr" -> R.string.settings_lang_tr
                "en" -> R.string.settings_lang_en
                else -> R.string.settings_lang_system_title
            }
        )
    }
    SettingsSection.APP -> {
        val status by viewModel.updateStatus.collectAsState()
        when (status) {
            is UpdateStatus.UpToDate -> stringResource(R.string.settings_value_up_to_date, BuildConfig.VERSION_NAME)
            is UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_value_update, BuildConfig.VERSION_NAME)
            else -> BuildConfig.VERSION_NAME
        }
    }
}

/** Telefonda açılan bölüm sayfası; sistem geri tuşu ve ok Ayarlar'a döner. */
@Composable
private fun SectionPage(section: SettingsSection, window: WindowSize, bottomSpace: Dp, onBack: () -> Unit, content: @Composable () -> Unit) {
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus, section)
    Column(
        Modifier.fillMaxSize().background(AppBackground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = window.side, end = window.side, top = 8.dp, bottom = bottomSpace)
    ) {
        RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.settings_back), onBack, Modifier.offset(x = (-12).dp), focusRequester = backFocus)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(section.title), style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun SectionRow(section: SettingsSection, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .tvFocusable(shape = Shapes.button, scaleOnFocus = 1f, onClick = onClick)
            .semantics { role = Role.Button }
            .heightIn(min = 58.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(section.icon, tint = AccentText, size = 23.dp)
        Spacer(Modifier.width(14.dp))
        Text(stringResource(section.title), style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 1)
        Text(
            value.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
        )
        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 17.dp)
    }
}

@Composable
private fun SideItem(section: SettingsSection, value: String?, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val color = if (selected) OnButtonLight else TextPrimary
    Row(
        Modifier.fillMaxWidth()
            .tvFocusable(shape = shape, scaleOnFocus = 1.02f, onClick = onClick)
            .semantics { role = Role.Tab; this.selected = selected }
            .clip(shape)
            .background(if (selected) ButtonLight else Color.Transparent)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(section.icon, tint = color, size = 22.dp)
        Spacer(Modifier.width(14.dp))
        Text(stringResource(section.title), style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
        Text(
            value.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = if (selected) OnButtonLight.copy(alpha = 0.72f) else TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f).padding(start = 12.dp)
        )
    }
}

private class Profile(val name: String, val email: String)

@Composable
private fun rememberProfile(): Profile = remember {
    val email = AuthRepository.currentEmail.orEmpty()
    val name = AuthRepository.currentUserName.orEmpty().trim()
    // Ad verilmemişse e-postanın @ öncesi gösterilir.
    Profile(if (name.isEmpty() || name == email) email.substringBefore('@') else name, email)
}

@Composable
private fun Avatar(name: String, size: Dp, letterSp: Int) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(AvatarTop, AvatarBottom)))
            .border(4.dp, AppBackground, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.firstOrNull()?.toString()?.uppercase(UiText.locale).orEmpty(),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = letterSp.sp, lineHeight = (letterSp + 4).sp), color = OnButtonLight, maxLines = 1
        )
    }
}

@Composable
private fun averageText(stats: WatchStats): String = stats.averageRating?.let { UiText.rating(it) } ?: stringResource(R.string.stats_none)

@Composable
private fun PhoneProfile(stats: WatchStats, onOpenStats: () -> Unit) {
    val profile = rememberProfile()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(profile.name, 84.dp, 35)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(profile.name, style = MaterialTheme.typography.headlineLarge.copy(lineHeight = 36.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(profile.email, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(16.dp))
    val openStats = stringResource(R.string.settings_open_stats)
    Row(
        Modifier.fillMaxWidth()
            .tvFocusable(shape = Shapes.button, scaleOnFocus = 1f, onClick = onOpenStats)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = openStats }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Figure(stats.watched.toString(), R.string.settings_figure_watched, 28, Modifier.weight(1f))
        Figure(stats.episodes.toString(), R.string.settings_figure_episodes, 28, Modifier.weight(1f))
        Figure(averageText(stats), R.string.settings_figure_average, 28, Modifier.weight(1f), WarmAccent)
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun WideProfile(stats: WatchStats, window: WindowSize, onOpenStats: () -> Unit) {
    val profile = rememberProfile()
    val roomy = window.width >= 1100.dp
    Row(verticalAlignment = Alignment.Bottom) {
        Avatar(profile.name, if (roomy) 104.dp else 84.dp, if (roomy) 43 else 35)
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f).padding(bottom = 6.dp)) {
            Text(
                profile.name, style = MaterialTheme.typography.headlineLarge.copy(fontSize = if (roomy) 44.sp else 34.sp, lineHeight = if (roomy) 48.sp else 40.sp),
                color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(profile.email, style = MaterialTheme.typography.bodyLarge, color = TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(24.dp))
        val openStats = stringResource(R.string.settings_open_stats)
        Row(
            Modifier.tvFocusable(shape = Shapes.button, onClick = onOpenStats)
                .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = openStats }
                .padding(bottom = 6.dp, top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (roomy) 44.dp else 26.dp)
        ) {
            Figure(stats.watched.toString(), R.string.settings_figure_watched, 30)
            Figure(stats.episodes.toString(), R.string.settings_figure_episodes, 30)
            Figure(
                if (stats.hours > 0) stringResource(R.string.settings_hours_short, stats.hours) else stringResource(R.string.info_minutes, stats.totalMinutes),
                R.string.settings_figure_time, 30
            )
            Figure(averageText(stats), R.string.settings_figure_average, 30, color = WarmAccent)
        }
    }
}

@Composable
private fun Figure(value: String, label: Int, sizeSp: Int, modifier: Modifier = Modifier, color: Color = TextPrimary) {
    Column(modifier.widthIn(min = 40.dp)) {
        Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontSize = sizeSp.sp, lineHeight = (sizeSp + 4).sp), color = color, maxLines = 1)
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSoft, maxLines = 2)
    }
}
