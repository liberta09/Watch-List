package com.kaan.watchlist.screens.tabs

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.CalendarRules
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.OnWarmAccent
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmText
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.util.Calendar

/** Keşfet'in giriş kartları: Ne izlesem?, Takvim ve geniş ekranda yıllık hedef. */
@Composable
internal fun DiscoverEntries(viewModel: MediaViewModel, window: WindowSize, modifier: Modifier, onPick: () -> Unit, onCalendar: () -> Unit, onGoal: () -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(if (window.isPhone) 10.dp else 16.dp)) {
        EntryCard(stringResource(R.string.pick_title), stringResource(R.string.discover_pick_text), R.drawable.ic_wl_dice, window, Modifier.weight(if (window.isPhone) 1.25f else 1f), warm = true, onClick = onPick)
        EntryCard(stringResource(R.string.calendar_title), calendarNews(viewModel), R.drawable.ic_wl_calendar, window, Modifier.weight(1f), onClick = onCalendar)
        if (!window.isPhone) {
            val goals by viewModel.goals.collectAsState()
            val myList by viewModel.myList.collectAsState()
            val year = Calendar.getInstance().get(Calendar.YEAR)
            val goal = goals[year]
            val count = remember(myList, year) { GoalRules.watchedIn(myList, year).size }
            EntryCard(
                if (goal == null) stringResource(R.string.goal_set) else pluralStringResource(R.plurals.goal_count, goal, count, goal),
                stringResource(if (goal == null) R.string.discover_goal_text else R.string.goal_your_goal, year),
                R.drawable.ic_wl_trophy, window, Modifier.weight(1f), onClick = onGoal
            )
        }
    }
}

/** "Bugün 1 bölüm", yoksa en yakın gün: "Yarın 2 bölüm", "4 Ocak, 1 film". */
@Composable
private fun calendarNews(viewModel: MediaViewModel): String {
    val board = viewModel.calendar
    val myList by viewModel.myList.collectAsState()
    val alarms by viewModel.alarms.collectAsState()
    val alarmInfo by viewModel.alarmInfo.collectAsState()
    val play by viewModel.playProgress.collectAsState()
    val data by board.data.collectAsState()
    val today = AlarmTime.today()
    LaunchedEffect(myList, alarms, today) { board.loadToday() }
    val news = remember(myList, alarms, alarmInfo, play, data, today) {
        val titles = board.titles(myList, alarms, viewModel.currentAlarmInfo(alarms), viewModel.playKeys(play), data)
        CalendarRules.news(board.days(titles, data, today, CalendarRules.months(today).endInclusive.last), today)
    } ?: return stringResource(R.string.discover_calendar_text)
    val episodes = if (news.episodes > 0) pluralStringResource(R.plurals.discover_episodes, news.episodes, news.episodes) else null
    val movies = if (news.movies > 0) pluralStringResource(R.plurals.discover_movies, news.movies, news.movies) else null
    val count = listOfNotNull(episodes, movies).joinToString(", ")
    return when (Days.until(news.date, today)) {
        0L -> stringResource(R.string.discover_today, count)
        1L -> stringResource(R.string.discover_tomorrow, count)
        else -> "${AlarmText.day(LocalContext.current, news.date, today, weekday = false)}, $count"
    }
}

/** Yazı tek satıra sığmıyorsa sağ alttaki simgenin yeri boş kalır; iki satır veya büyük yazı onunla üst üste binmez. */
private fun Modifier.besideIcon() = layout { measurable, constraints ->
    val fits = measurable.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth
    val text = measurable.measure(if (fits) constraints else constraints.offset(horizontal = -38.dp.roundToPx()))
    layout(text.width, text.height) { text.place(0, 0) }
}

@Composable
private fun EntryCard(title: String, text: String, @DrawableRes icon: Int, window: WindowSize, modifier: Modifier, warm: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.fillMaxHeight().tvFocusable(shape = shape, scaleOnFocus = 1.02f, onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }
            .clip(shape).background(if (warm) WarmAccent else SurfaceColor).heightIn(min = if (window.isPhone) 104.dp else 108.dp)
    ) {
        Column(Modifier.padding(start = 18.dp, end = 14.dp, top = 15.dp, bottom = 12.dp)) {
            Text(title, color = if (warm) OnWarmAccent else TextPrimary, style = MaterialTheme.typography.titleLarge.copy(fontSize = if (window.isPhone) 21.sp else 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold))
            Spacer(Modifier.height(4.dp))
            Text(text, Modifier.besideIcon(), color = if (warm) OnWarmAccent else TextSoft, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (warm) FontWeight.Medium else FontWeight.Normal))
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 12.dp)) { WlIcon(icon, tint = if (warm) OnWarmAccent else WarmAccent, size = if (warm) 30.dp else 28.dp) }
    }
}
