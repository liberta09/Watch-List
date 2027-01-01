package com.kaan.watchlist.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmOptions
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.NotificationProblem
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlSwitch
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberNotificationAccess
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.ChipBorder
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OnWarmAccent
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.SegmentTrack
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmText
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Alarm penceresi. Detaydan, listeye ekleme bilgisinden veya uyarıdan açılır: telefonda alttan, geniş ekranda ortada. */
@Composable
fun AlarmHost(viewModel: MediaViewModel) {
    val context = LocalContext.current
    val isTv = rememberIsTv()
    val access = rememberNotificationAccess(viewModel)
    val target by viewModel.alarmTarget.collectAsState()
    val loading by viewModel.alarmLoading.collectAsState()
    val alarms by viewModel.alarms.collectAsState()
    val infos by viewModel.alarmInfo.collectAsState()
    val media = target ?: return
    val key = MediaAlarm.keyOf(media.type, media.id)
    val current = alarms[key]
    val info = infos[key] ?: current?.known ?: AlarmRules.infoOf(media)
    val options = AlarmRules.options(media.type, info, AlarmTime.today())

    if (options == AlarmOptions.NONE) {
        // Film bu arada vizyona girmiş; kurulacak bir şey kalmadı.
        val text = stringResource(R.string.alarm_not_needed)
        LaunchedEffect(key) {
            viewModel.closeAlarm()
            viewModel.showMessage(text)
        }
        return
    }

    AlarmWindow(viewModel::closeAlarm) {
        AlarmForm(
            media = media,
            info = info,
            options = options,
            loading = loading,
            current = current,
            // Yeni alarmda izin "Alarmı kur"a basınca zaten istenir.
            problem = access.problem.takeIf { !isTv && (current != null || it == NotificationProblem.OFF) },
            onFix = { access.fix() },
            onClose = viewModel::closeAlarm,
            onRemove = {
                viewModel.closeAlarm()
                viewModel.removeAlarm(key)
            },
            onSave = { alarm ->
                viewModel.closeAlarm()
                viewModel.setAlarm(alarm)
                val text = alarmSetText(context, alarm, info, viewModel.noticeTime.value)
                fun tell(problem: NotificationProblem?) = when (problem) {
                    null -> viewModel.showMessage(text, highlight = true)
                    else -> viewModel.showMessage(
                        context.getString(R.string.alarm_saved) + " " + context.getString(problem.text), highlight = true, action = problem.action
                    ) { access.fix() }
                }
                if (isTv) tell(null) else access.askPermission { tell(it) }
            }
        )
    }
}

/** "Alarm kuruldu. 4 Ocak Pazartesi 19.00'da haber vereceğiz." */
private fun alarmSetText(context: Context, alarm: MediaAlarm, info: AlarmInfo, minutes: Int): String {
    val today = AlarmTime.today()
    val days = AlarmRules.daysUntilNotice(alarm, info, today, AlarmTime.passedToday(minutes))
        ?: return context.getString(if (alarm.announcements && !alarm.episodes && !alarm.seasons) R.string.alarm_set_season else R.string.alarm_set_undated)
    return context.getString(
        R.string.alarm_set_at, AlarmText.day(context, AlarmTime.dayAfter(days), today), AlarmTime.format(context, minutes),
        AlarmTime.turkishSuffix(minutes, android.text.format.DateFormat.is24HourFormat(context))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmWindow(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (LocalUpdateRequired.current) return
    val scroll = rememberScrollState()
    val scrim = AppBackground.copy(alpha = 0.66f)
    if (rememberWindowSize().isPhone) {
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = SurfaceColor,
            contentColor = TextPrimary,
            scrimColor = scrim,
            dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 16.dp).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(ChipBorder)) }
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                content = content
            )
        }
    } else {
        Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                Modifier.scrollWithDpad(scroll).padding(24.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(SurfaceColor)
                    .verticalScroll(scroll).padding(start = 28.dp, end = 28.dp, top = 26.dp, bottom = 28.dp),
                content = content
            )
        }
    }
}

@Composable
private fun AlarmForm(
    media: MediaItem,
    info: AlarmInfo,
    options: AlarmOptions,
    loading: Boolean,
    current: MediaAlarm?,
    problem: NotificationProblem?,
    onFix: () -> Unit,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    onSave: (MediaAlarm) -> Unit
) {
    val context = LocalContext.current
    val today = AlarmTime.today()
    val state = "${media.type}_${media.id}"
    var episodes by rememberSaveable(state) { mutableStateOf(current?.episodes ?: true) }
    var seasons by rememberSaveable(state) { mutableStateOf(current?.seasons ?: true) }
    var announcements by rememberSaveable(state) { mutableStateOf(current?.announcements ?: true) }
    var release by rememberSaveable(state) { mutableStateOf(current?.release ?: true) }
    var daysBefore by rememberSaveable(state) { mutableStateOf(current?.daysBefore ?: 0) }
    val firstFocus = remember { FocusRequester() }
    RequestTvFocus(firstFocus)

    val subtitle = when (options) {
        AlarmOptions.ENDED_SHOW -> stringResource(R.string.alarm_ended_show)
        AlarmOptions.MOVIE -> info.release?.takeIf { Days.parse(it) != null }?.let { stringResource(R.string.alarm_movie_date, AlarmText.day(context, it, today)) }
        else -> info.next?.takeIf { (Days.until(it.date, today) ?: -1) >= 0 }?.let {
            stringResource(if (it.episode == 1) R.string.alarm_next_season else R.string.alarm_next_episode, AlarmText.day(context, it.date, today))
        }
    } ?: stringResource(if (loading) R.string.general_loading else R.string.alarm_no_date)

    Row(verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = media.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp, 78.dp).clip(RoundedCornerShape(10.dp)).background(OutlineColor)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.alarm_title, media.title), color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp, lineHeight = 27.sp)
            )
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp), color = WarmAccent)
        }
    }
    Spacer(Modifier.height(10.dp))

    when (options) {
        AlarmOptions.MOVIE -> ChoiceRow(R.string.alarm_release, R.string.alarm_release_desc, release, firstFocus, divider = false) { release = !release }
        AlarmOptions.ENDED_SHOW ->
            ChoiceRow(R.string.alarm_announcement_new, R.string.alarm_announcement_desc, announcements, firstFocus, divider = false) { announcements = !announcements }
        else -> {
            ChoiceRow(R.string.alarm_episode, R.string.alarm_episode_desc, episodes, firstFocus) { episodes = !episodes }
            ChoiceRow(R.string.alarm_season, R.string.alarm_season_desc, seasons) { seasons = !seasons }
            ChoiceRow(R.string.alarm_announcement, R.string.alarm_announcement_desc, announcements, divider = false) { announcements = !announcements }
        }
    }

    if (options != AlarmOptions.ENDED_SHOW) {
        Text(stringResource(R.string.alarm_when), style = MaterialTheme.typography.titleSmall, color = TextSoft, modifier = Modifier.padding(top = 10.dp, bottom = 9.dp))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).background(SegmentTrack).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MediaAlarm.DAYS_BEFORE.forEach { days ->
                val picked = days == daysBefore
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.02f, onClick = { daysBefore = days })
                        .semantics { role = Role.RadioButton; selected = picked }
                        .clip(Shapes.chip).background(if (picked) ButtonLight else Color.Transparent)
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(daysBeforeText(days)), textAlign = TextAlign.Center, maxLines = 2,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = if (picked) OnButtonLight else TextSoft
                    )
                }
            }
        }
    }

    if (problem != null) {
        Spacer(Modifier.height(12.dp))
        NotificationWarning(problem, onFix)
    }

    Spacer(Modifier.height(16.dp))
    val chosen = when (options) {
        AlarmOptions.MOVIE -> release
        AlarmOptions.ENDED_SHOW -> announcements
        else -> episodes || seasons || announcements
    }
    val save = {
        // Mevcut alarmın kurulma zamanı değişmez; bildirilmiş olaylar yeniden bildirilmez.
        val base = current ?: AlarmRules.create(media, info, System.currentTimeMillis())
        onSave(
            when (options) {
                AlarmOptions.MOVIE -> base.copy(release = release, daysBefore = daysBefore)
                AlarmOptions.ENDED_SHOW -> base.copy(announcements = announcements)
                else -> base.copy(episodes = episodes, seasons = seasons, announcements = announcements, daysBefore = daysBefore)
            }.copy(title = media.title, posterPath = media.posterPath ?: base.posterPath, known = info)
        )
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (current == null) {
            SecondaryButton(stringResource(R.string.alarm_cancel), onClose, Modifier.weight(1f).fillMaxHeight(), minHeight = 52.dp, background = ButtonDark)
            PrimaryButton(stringResource(R.string.alarm_set), save, Modifier.weight(1.4f).fillMaxHeight(), R.drawable.ic_wl_bell_fill, enabled = chosen, minHeight = 52.dp)
        } else {
            SecondaryButton(
                stringResource(R.string.alarm_remove), onRemove, Modifier.weight(1.2f).fillMaxHeight(), minHeight = 52.dp, background = ButtonDark, contentColor = DangerText
            )
            PrimaryButton(stringResource(R.string.general_save), save, Modifier.weight(1f).fillMaxHeight(), enabled = chosen, minHeight = 52.dp)
        }
    }
}

private fun daysBeforeText(days: Int): Int = when (days) {
    0 -> R.string.alarm_same_day
    1 -> R.string.alarm_day_before
    else -> R.string.alarm_week_before
}

@Composable
private fun ChoiceRow(title: Int, description: Int, checked: Boolean, focus: FocusRequester? = null, divider: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, focusRequester = focus, onClick = onClick)
            .semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }
            .heightIn(min = 63.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = TextPrimary)
            Text(stringResource(description), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Spacer(Modifier.width(16.dp))
        WlSwitch(checked)
    }
    if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineColor))
}

/** Bildirimler kapalıyken alarmın haber vermeyeceğini söyler ve açma yolunu gösterir. */
@Composable
fun NotificationWarning(problem: NotificationProblem, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Shapes.button).background(WarmAccent.copy(alpha = 0.12f)).padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(problem.text), style = MaterialTheme.typography.bodySmall, color = WarmAccent, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
        TextAction(stringResource(problem.action), onFix)
    }
}

/** Çıkmamış filmde "Play'de izle"nin yerindeki düğme. */
@Composable
fun MovieAlarmButton(alarm: MediaAlarm?, info: AlarmInfo, minutes: Int, onClick: () -> Unit, modifier: Modifier, focusRequester: FocusRequester) {
    val color = if (alarm != null) OnWarmAccent else OnButtonLight
    val days = Days.until(info.release, AlarmTime.today())?.toInt()
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.tvFocusable(shape = shape, focusRequester = focusRequester, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clip(shape).background(if (alarm != null) WarmAccent else ButtonLight)
            .heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(if (alarm != null) R.drawable.ic_wl_bell_fill else R.drawable.ic_wl_bell, tint = color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            val style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(if (alarm != null) R.string.alarm_is_set else R.string.alarm_setup), style = style, color = color)
            if (alarm != null) {
                Text(
                    if (days == null) stringResource(R.string.alarm_no_date)
                    else stringResource(if (alarm.daysBefore == 0) R.string.alarm_release_day else daysBeforeText(alarm.daysBefore)) + ", " + AlarmTime.format(LocalContext.current, minutes),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 17.sp), color = color
                )
            }
        }
        if (days != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                pluralStringResource(R.plurals.alarm_days, days, days), color = color,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            )
        }
    }
}
