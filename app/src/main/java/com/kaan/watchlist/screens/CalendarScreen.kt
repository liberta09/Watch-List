package com.kaan.watchlist.screens

import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.CalendarEntry
import com.kaan.watchlist.domain.model.CalendarMonth
import com.kaan.watchlist.domain.model.CalendarRules
import com.kaan.watchlist.domain.model.CalendarTitle
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.PageHeader
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SkeletonBox
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.skeletonColor
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.CalendarCell
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmText
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Locale

/** Takvim: ay ızgarası ve altında (geniş ekranda sağında) gün gün liste. Hesap [CalendarRules] içindedir. */
@Composable
fun CalendarScreen(navController: NavController, viewModel: MediaViewModel) {
    val board = viewModel.calendar
    val myList by viewModel.myList.collectAsState()
    val alarms by viewModel.alarms.collectAsState()
    val alarmInfo by viewModel.alarmInfo.collectAsState()
    val play by viewModel.playProgress.collectAsState()
    val data by board.data.collectAsState()
    val loading by board.loading.collectAsState()
    val today = AlarmTime.today()
    val range = remember(today) { CalendarRules.months(today) }
    // Kaç ay ileride veya geride olduğu saklanır; ekran dönünce aynı ay kalır.
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val month = remember(today, offset) { CalendarMonth.of(today).plus(offset) }
    LaunchedEffect(month) { board.open(month) }
    DisposableEffect(Unit) { onDispose { board.close() } }

    val titles = remember(myList, alarms, alarmInfo, play, data) { board.titles(myList, alarms, viewModel.currentAlarmInfo(alarms), viewModel.playKeys(play), data) }
    val days = remember(titles, data, month) { board.days(titles, data, month.first, month.last) }
    val listed = remember(days, month, today, selected) { CalendarRules.listed(days, month, today, selected) }

    val window = rememberWindowSize()
    val side = window.side
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val backFocus = remember { FocusRequester() }
    val openedFocus = remember { FocusRequester() }
    val returning = opened != null && listed.any { (date, entries) -> entries.any { rowKey(date, it.title) == opened } }
    RequestTvFocus(if (returning) openedFocus else backFocus)

    val openDay: (String) -> Unit = { date ->
        selected = date
        val target = CalendarRules.listed(days, month, today, date).keys.takeWhile { it < date }.sumOf { 1 + days.getValue(it).size } + if (window.isWide) 0 else 1
        scope.launch { listState.animateScrollToItem(target) }
    }
    val open: (String, CalendarTitle) -> Unit = { date, title ->
        opened = rowKey(date, title)
        navController.navigate(Screen.Detail.createRoute(title.type, title.id))
    }
    val grid: @Composable () -> Unit = {
        MonthGrid(
            month, days, today, window,
            onPrevious = { offset--; selected = null }.takeIf { month > range.start },
            onNext = { offset++; selected = null }.takeIf { month < range.endInclusive },
            onDay = openDay
        )
    }
    val rows: LazyListScope.() -> Unit = {
        if (listed.isEmpty()) {
            item(key = "empty") {
                when {
                    loading -> LoadingRows()
                    titles.isEmpty() -> EmptyCalendar()
                    else -> Box(Modifier.padding(top = 10.dp)) { DialogText(stringResource(if (days.isEmpty()) R.string.calendar_month_empty else R.string.calendar_month_rest_empty)) }
                }
            }
        }
        listed.forEach { (date, entries) ->
            item(key = date) { DayHeading(date, today) }
            entries.forEach { entry ->
                val key = rowKey(date, entry.title)
                item(key = key) { EntryRow(entry, openedFocus.takeIf { key == opened }) { open(date, entry.title) } }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding()) {
        PageHeader(stringResource(R.string.calendar_title), { navController.popBackStack() }, focusRequester = backFocus)
        if (window.isWide) {
            val gridScroll = rememberScrollState()
            Row(Modifier.weight(1f).padding(horizontal = side)) {
                Column(Modifier.weight(1f).fillMaxHeight().scrollWithDpad(gridScroll).verticalScroll(gridScroll).navigationBarsPadding().padding(start = 4.dp, end = 4.dp, bottom = 24.dp)) { grid() }
                Spacer(Modifier.width(if (window.width >= 1100.dp) 60.dp else 28.dp))
                LazyColumn(
                    Modifier.width(if (window.width >= 1100.dp) 380.dp else 300.dp).fillMaxHeight().scrollWithDpad(listState), state = listState,
                    contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)
                ) { rows() }
            }
        } else {
            LazyColumn(Modifier.weight(1f).scrollWithDpad(listState).navigationBarsPadding(), state = listState, contentPadding = PaddingValues(start = side, end = side, bottom = 32.dp)) {
                item(key = "grid") { Box(Modifier.padding(bottom = 12.dp)) { grid() } }
                rows()
            }
        }
    }
}

private fun rowKey(date: String, title: CalendarTitle) = "$date-${title.type}-${title.id}"

@Composable
private fun MonthGrid(
    month: CalendarMonth, days: Map<String, List<CalendarEntry>>, today: String, window: WindowSize,
    onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onDay: (String) -> Unit
) {
    val locale = UiText.locale
    val gap = if (window.isWide) 8.dp else 6.dp
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                format(month.first, "LLLL yyyy", locale).replaceFirstChar { it.titlecase(locale) }, color = TextPrimary, modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (window.isWide) 34.sp else 28.sp, lineHeight = if (window.isWide) 44.sp else 38.sp, fontWeight = FontWeight.ExtraBold)
            )
            MonthButton(R.drawable.ic_wl_back, R.string.calendar_previous, onPrevious)
            MonthButton(R.drawable.ic_wl_chevron_right, R.string.calendar_next, onNext)
        }
        Spacer(Modifier.height(10.dp))
        val names = DateFormatSymbols(locale).shortWeekdays
        // Hücreler dar; büyük yazıda gün adları ve sayılar sınırlı büyür ki kırpılmasın.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
            Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(7) { index ->
                    Text(
                        names[(index + 1) % 7 + 1], color = TextSecondary, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                month.grid().chunked(7).forEach { week ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        week.forEach { date ->
                            DayCell(date, date in month, date == today, days[date].orEmpty(), if (window.isWide) 74.dp else 58.dp, Modifier.weight(1f)) { onDay(date) }
                        }
                    }
                }
            }
        }
    }
}

/** Gezilecek ay kalmayınca düğme yerinde durmaz; yeri boş kalır ki diğeri kaymasın. */
@Composable
private fun MonthButton(icon: Int, description: Int, onClick: (() -> Unit)?) {
    if (onClick == null) Spacer(Modifier.size(44.dp)) else RoundIconButton(icon, stringResource(description), onClick)
}

@Composable
private fun DayCell(date: String, inMonth: Boolean, isToday: Boolean, entries: List<CalendarEntry>, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val number = date.takeLast(2).toInt().toString()
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = if (height > 60.dp) 16.sp else 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    val first = entries.firstOrNull()
    val label = dayLabel(date, isToday) + if (first == null) "" else ": " + entries.joinToString(", ") { it.title.title }
    Box(
        modifier.height(height)
            .then(
                if (!isToday) Modifier else Modifier.drawBehind {
                    val out = 3.dp.toPx()
                    drawRoundRect(TextPrimary, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(15.dp.toPx()), Stroke(2.dp.toPx()))
                }
            )
            .then(if (first == null) Modifier.clearAndSetSemantics { if (inMonth) contentDescription = label } else Modifier.tvFocusable(shape = shape, onClick = onClick).clearAndSetSemantics { contentDescription = label; role = Role.Button })
            .clip(shape).background(if (inMonth) CalendarCell else AppBackground)
    ) {
        if (first == null) {
            Text(number, Modifier.align(Alignment.Center), color = if (inMonth) TextPrimary else TextMuted, style = style, maxLines = 1, softWrap = false)
            return@Box
        }
        val image = first.title.backdropPath?.let { "https://image.tmdb.org/t/p/w300$it" } ?: UiText.thumb(first.title.posterPath)
        AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(scrim(0.3f to 0f, 1f to 0.85f)))
        Text(number, Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp), color = TextPrimary, style = style, maxLines = 1, softWrap = false)
        if (entries.size > 1) {
            Text(
                "+${entries.size - 1}", color = TextPrimary, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(AppBackground.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp)
            )
        }
    }
}

private fun format(date: String, pattern: String, locale: Locale): String =
    SimpleDateFormat(pattern, locale).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!!)

/** "Bugün, 1 Ocak" veya "Pazar, 3 Ocak". */
@Composable
private fun dayLabel(date: String, isToday: Boolean): String {
    val locale = AlarmText.locale(LocalContext.current)
    val day = if (locale.language == "tr") "d MMMM" else "MMMM d"
    return if (isToday) stringResource(R.string.calendar_today, format(date, day, locale)) else format(date, "EEEE, $day", locale)
}

@Composable
private fun DayHeading(date: String, today: String) {
    Text(
        dayLabel(date, date == today), Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() }, color = TextSecondary,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    )
}

/** "2. sezon 5. bölüm", "2. sezon 5 ve 6. bölüm", "3. sezon, 8 bölüm birden" veya "Film". */
fun calendarEntryText(context: Context, entry: CalendarEntry): String {
    val episodes = entry.episodes
    val first = episodes.firstOrNull() ?: return context.getString(R.string.calendar_movie)
    val oneSeason = episodes.all { it.season == first.season }
    return when {
        episodes.size == 1 -> context.getString(R.string.info_season_episode, first.season, first.episode)
        oneSeason && episodes.size == 2 -> context.getString(R.string.calendar_two_episodes, first.season, first.episode, episodes[1].episode)
        oneSeason -> context.resources.getQuantityString(R.plurals.calendar_season_episodes, episodes.size, episodes.size, first.season)
        else -> context.resources.getQuantityString(R.plurals.calendar_episodes, episodes.size, episodes.size)
    }
}

@Composable
private fun EntryRow(entry: CalendarEntry, focus: FocusRequester?, onClick: () -> Unit) {
    val title = entry.title
    val alarm = stringResource(R.string.calendar_alarm_on)
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(12.dp), scaleOnFocus = 1.01f, focusRequester = focus, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }.heightIn(min = 76.dp).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(UiText.thumb(title.posterPath), title.title, Modifier.size(46.dp, 66.dp), RoundedCornerShape(9.dp), showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title.title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold))
            Text(calendarEntryText(LocalContext.current, entry), color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp))
        }
        if (title.hasAlarm) {
            Spacer(Modifier.width(10.dp))
            WlIcon(R.drawable.ic_wl_bell, tint = WarmAccent, size = 20.dp, description = alarm)
        }
    }
}

@Composable
private fun LoadingRows() {
    val color = skeletonColor()
    val label = stringResource(R.string.general_loading)
    Column(Modifier.padding(top = 18.dp).semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkeletonBox(color, Modifier.size(46.dp, 66.dp))
                Spacer(Modifier.width(14.dp))
                SkeletonBox(color, Modifier.width(150.dp).height(18.dp))
            }
        }
    }
}

@Composable
private fun EmptyCalendar() {
    Column(Modifier.padding(top = 14.dp)) {
        Text(stringResource(R.string.calendar_empty_title), color = TextPrimary, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.calendar_empty_text), color = TextSoft, style = MaterialTheme.typography.bodyMedium)
    }
}
