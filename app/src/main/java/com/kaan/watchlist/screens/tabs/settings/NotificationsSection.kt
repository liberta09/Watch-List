package com.kaan.watchlist.screens.tabs.settings

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.AlarmGroups
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PersonAlarm
import com.kaan.watchlist.screens.NotificationWarning
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.PersonPhoto
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberNotificationAccess
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.PanelColor
import com.kaan.watchlist.ui.theme.SegmentTrack
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmScheduler
import com.kaan.watchlist.util.AlarmStore
import com.kaan.watchlist.util.AlarmText
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.util.NotificationHelper
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

@Composable
internal fun rememberAlarmGroups(viewModel: MediaViewModel): AlarmGroups {
    val alarms by viewModel.alarms.collectAsState()
    val infos by viewModel.alarmInfo.collectAsState()
    // Günlük kontrol sayfa açıkken tarihleri yenileyebilir.
    val changes by AlarmStore.changes.collectAsState()
    return remember(alarms, infos, changes) { AlarmRules.group(alarms.values, viewModel.currentAlarmInfo(alarms), AlarmTime.today()) }
}

/** Ana anahtar, bildirim saati ve kurulu alarmlar. TV'de bildirim yoktur; orada yalnızca alarmlar durur. */
@Composable
internal fun NotificationsSection(viewModel: MediaViewModel, onOpen: (MediaAlarm) -> Unit, onOpenPerson: (Int) -> Unit, openedPerson: Int?, personFocus: FocusRequester) {
    val context = LocalContext.current
    val isTv = rememberIsTv()
    val window = rememberWindowSize()
    // Sağ panel iki sütuna bölünecek kadar geniş mi?
    val twoColumns = window.width >= 1100.dp
    val enabled by viewModel.notificationsEnabled.collectAsState()
    val minutes by viewModel.noticeTime.collectAsState()
    val access = rememberNotificationAccess(viewModel)
    val groups = rememberAlarmGroups(viewModel)
    val people by viewModel.people.collectAsState()
    var pickTime by rememberSaveable { mutableStateOf(false) }

    Column {
        if (isTv) {
            Text(stringResource(R.string.alarm_tv_note), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        } else {
            val switch: @Composable (Modifier, Boolean) -> Unit = { modifier, divider ->
                Box(modifier) {
                    SettingRow(
                        stringResource(R.string.settings_notifications_title),
                        onClick = { if (enabled) viewModel.setNotificationsEnabled(false) else access.fix() },
                        description = stringResource(R.string.settings_notifications_new_desc),
                        checked = enabled, divider = divider
                    )
                }
            }
            val time: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier) {
                    SettingRow(
                        stringResource(R.string.settings_notification_time), onClick = { pickTime = true },
                        value = AlarmTime.format(context, minutes), chevron = false, divider = false
                    )
                }
            }
            when {
                twoColumns -> Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    switch(Modifier.weight(1f), true)
                    time(Modifier.weight(1f))
                }
                window.isWide -> Column { switch(Modifier, true); time(Modifier) }
                else -> Column(Modifier.clip(RoundedCornerShape(20.dp)).background(PanelColor).padding(horizontal = 18.dp, vertical = 2.dp)) {
                    switch(Modifier, true)
                    time(Modifier)
                }
            }
            if (access.problem != null) {
                Spacer(Modifier.height(12.dp))
                NotificationWarning(access.problem) { access.fix() }
            }
        }

        Text(
            stringResource(R.string.alarm_mine), style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 26.sp), color = TextPrimary,
            modifier = Modifier.padding(top = if (window.isWide) 18.dp else 26.dp)
        )
        if (groups.count == 0 && people.isEmpty()) {
            Text(stringResource(R.string.alarm_empty), style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
        }
        val group: @Composable (Int, List<Pair<MediaAlarm, AlarmInfo>>, Modifier) -> Unit = { title, alarms, modifier ->
            if (alarms.isNotEmpty()) {
                Column(modifier) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = TextSecondary, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                    alarms.forEach { (alarm, info) ->
                        AlarmRow(alarm, info, onOpen = { onOpen(alarm) }, onRemove = { viewModel.removeAlarm(alarm.key) })
                    }
                }
            }
        }
        if (twoColumns) {
            val sections = listOf(R.string.alarm_this_week to groups.thisWeek, R.string.alarm_upcoming to groups.upcoming, R.string.alarm_waiting to groups.waiting)
                .filter { it.second.isNotEmpty() }
            sections.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    pair.forEach { (title, alarms) -> group(title, alarms, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            group(R.string.alarm_this_week, groups.thisWeek, Modifier)
            group(R.string.alarm_upcoming, groups.upcoming, Modifier)
            group(R.string.alarm_waiting, groups.waiting, Modifier)
        }
        if (people.isNotEmpty()) {
            Text(stringResource(R.string.cast), style = MaterialTheme.typography.titleSmall, color = TextSecondary, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            people.chunked(if (twoColumns) 2 else 1).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    row.forEach { person -> PersonRow(person, Modifier.weight(1f), personFocus.takeIf { person.id == openedPerson }, { onOpenPerson(person.id) }) { viewModel.removePersonAlarm(person.id, undo = true) } }
                    if (twoColumns && row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (!isTv) {
            Spacer(Modifier.height(18.dp))
            SettingRow(
                stringResource(R.string.settings_check_upcoming_now),
                onClick = {
                    AlarmScheduler.checkNow(context)
                    Toast.makeText(context, context.getString(R.string.toast_check_started), Toast.LENGTH_SHORT).show()
                },
                description = stringResource(R.string.settings_check_upcoming_desc)
            )
            SettingRow(
                stringResource(R.string.settings_test_notification),
                onClick = {
                    if (!enabled) Toast.makeText(context, context.getString(R.string.toast_notifications_disabled), Toast.LENGTH_SHORT).show()
                    else access.askPermission { problem -> if (problem == null) NotificationHelper.sendTestNotification(context) }
                },
                divider = false
            )
        }
    }

    if (pickTime) {
        TimeDialog(minutes, window, onDismiss = { pickTime = false }) {
            viewModel.setNoticeTime(it)
            pickTime = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, window: WindowSize, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    val colors = TimePickerDefaults.colors(
        clockDialColor = SegmentTrack, clockDialSelectedContentColor = OnButtonLight, clockDialUnselectedContentColor = TextPrimary, selectorColor = AccentText,
        periodSelectorBorderColor = OutlineColor, periodSelectorSelectedContainerColor = ButtonLight, periodSelectorSelectedContentColor = OnButtonLight,
        periodSelectorUnselectedContentColor = TextSoft, timeSelectorSelectedContainerColor = ButtonLight, timeSelectorSelectedContentColor = OnButtonLight,
        timeSelectorUnselectedContainerColor = SegmentTrack, timeSelectorUnselectedContentColor = TextPrimary
    )
    WlDialog(
        onDismissRequest = onDismiss, title = stringResource(R.string.settings_notification_time),
        buttons = { DialogButtons(stringResource(R.string.general_save), { onPick(state.hour * 60 + state.minute) }, stringResource(R.string.general_cancel), onDismiss) }
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Saat kadranı basık pencereye sığmaz.
            if (window.height < 620.dp) TimeInput(state, colors = colors) else TimePicker(state, colors = colors)
        }
    }
}

@Composable
private fun AlarmRow(alarm: MediaAlarm, info: AlarmInfo, onOpen: () -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val today = AlarmTime.today()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.01f, onClick = onOpen).semantics { role = Role.Button }.padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = alarm.posterPath?.let { "https://image.tmdb.org/t/p/w154$it" }, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp, 69.dp).clip(RoundedCornerShape(9.dp)).background(OutlineColor)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(alarm.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(AlarmText.about(context, alarm, info, today), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                AlarmRules.nextDate(alarm, info, today)?.let {
                    Text(AlarmText.day(context, it, today), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = WarmAccent)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        RemoveBell(alarm.title, onRemove)
    }
}

/** Alarm kurulan oyuncu. */
@Composable
private fun PersonRow(person: PersonAlarm, modifier: Modifier, focus: FocusRequester?, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.01f, onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PersonPhoto(UiText.thumb(person.photo), person.name, Modifier.size(52.dp).clip(CircleShape), 21.dp)
            Spacer(Modifier.width(14.dp))
            Text(
                person.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = TextPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.width(10.dp))
        RemoveBell(person.name, onRemove)
    }
}

@Composable
private fun RemoveBell(name: String, onRemove: () -> Unit) {
    val remove = stringResource(R.string.alarm_remove_for, name)
    Box(
        Modifier.size(48.dp).tvFocusable(shape = CircleShape, onClick = onRemove).semantics { role = Role.Button; contentDescription = remove }
            .clip(CircleShape).background(WarmAccent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) { WlIcon(R.drawable.ic_wl_bell_fill, tint = WarmAccent, size = 22.dp) }
}
