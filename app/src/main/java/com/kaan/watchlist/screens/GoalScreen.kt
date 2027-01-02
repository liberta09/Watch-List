package com.kaan.watchlist.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.Badge
import com.kaan.watchlist.domain.model.BadgeKind
import com.kaan.watchlist.domain.model.BadgeRules
import com.kaan.watchlist.domain.model.GoalProgress
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.FilterChip
import com.kaan.watchlist.ui.components.PageHeader
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.BadgeColors
import com.kaan.watchlist.ui.theme.BadgeDash
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextOnImage
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.util.Calendar

private const val COLUMNS = 10

/** Hedef ve rozetler. Sayılar her açılışta izleme kaydından hesaplanır ([GoalRules], [BadgeRules]). */
@Composable
fun GoalScreen(navController: NavController, viewModel: MediaViewModel) {
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val now = remember { Calendar.getInstance() }
    val year = now.get(Calendar.YEAR)
    val goal = goals[year]
    val progress = remember(myList, goal) { goal?.let { GoalRules.progress(myList, it, now) } }
    val ownLists by viewModel.ownLists.collectAsState()
    val badges = remember(myList, favorites, ownLists) { BadgeRules.of(myList, favorites, ownLists).sortedByDescending { it.isEarned } }
    val window = rememberWindowSize()
    val scroll = rememberScrollState()
    val backFocus = remember { FocusRequester() }
    var editing by rememberSaveable { mutableStateOf(false) }
    RequestTvFocus(backFocus)

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding().scrollWithDpad(scroll)) {
        PageHeader(stringResource(R.string.goal_title), { navController.popBackStack() }, focusRequester = backFocus) {
            if (goal != null) SecondaryButton(stringResource(R.string.goal_change), { editing = true }, minHeight = 44.dp, background = ButtonDark)
        }
        val side = window.side
        Column(Modifier.weight(1f).verticalScroll(scroll).navigationBarsPadding().padding(start = side, end = side, top = 8.dp, bottom = 40.dp)) {
            if (window.isWide) {
                Row {
                    Column(Modifier.weight(1f).widthIn(max = 500.dp)) { GoalBlock(progress, year, window) { editing = true } }
                    Spacer(Modifier.width(if (window.width >= 1100.dp) 72.dp else 40.dp))
                    Column(Modifier.weight(1.16f)) { Badges(badges, window) }
                }
            } else {
                GoalBlock(progress, year, window) { editing = true }
                Spacer(Modifier.height(28.dp))
                Badges(badges, window)
            }
        }
    }
    if (editing) GoalDialog(year, goal, onDismiss = { editing = false }) { count ->
        viewModel.setGoal(year, count)
        editing = false
    }
}

@Composable
private fun GoalBlock(progress: GoalProgress?, year: Int, window: WindowSize, onSet: () -> Unit) {
    val wide = window.isWide
    val small = if (wide) 17.sp else 15.sp
    if (progress == null) {
        Text(stringResource(R.string.goal_welcome_title, year), color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.goal_welcome_text), color = TextOnImage, style = MaterialTheme.typography.bodyLarge.copy(fontSize = small))
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.goal_set), onSet, icon = R.drawable.ic_wl_trophy)
        return
    }
    Text(stringResource(R.string.goal_your_goal, year), color = WarmAccent, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    BigText(pluralStringResource(R.plurals.goal_count, progress.goal, progress.count, progress.goal), if (wide && !window.isShort) 72 else 46)
    Spacer(Modifier.height(6.dp))
    Text(planText(progress), color = TextOnImage, style = MaterialTheme.typography.bodyLarge.copy(fontSize = small))
    Spacer(Modifier.height(22.dp))
    if (progress.goal > GoalRules.GRID_MAX) {
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(SurfaceColor)) {
            Box(Modifier.fillMaxWidth((progress.count.toFloat() / progress.goal).coerceIn(0f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(WarmAccent))
        }
    } else {
        PosterGrid(progress, wide)
    }
}

/** Her film bir kare; hedef aşılınca fazladan izlenenler de kendi karesini alır. */
@Composable
private fun PosterGrid(progress: GoalProgress, wide: Boolean) {
    val gap = if (wide) 7.dp else 6.dp
    val shape = RoundedCornerShape(if (wide) 5.dp else 4.dp)
    // Ekran okuyucuda sayı zaten yukarıda okunuyor.
    Column(Modifier.widthIn(max = 440.dp).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in (0 until maxOf(progress.goal, progress.count)).chunked(COLUMNS)) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (index in row) {
                    val cell = Modifier.weight(1f).aspectRatio(2f / 3f)
                    val movie = progress.watched.getOrNull(index)
                    if (movie == null) Box(cell.background(SurfaceColor, shape)) else Artwork(UiText.thumb(movie.posterPath), movie.title, cell, shape, showTitle = false)
                }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun planText(progress: GoalProgress): String {
    val over = progress.count - progress.goal
    return when {
        over > 0 -> pluralStringResource(R.plurals.goal_over, over, over)
        over == 0 -> stringResource(R.string.goal_reached)
        progress.ahead > 0 -> pluralStringResource(R.plurals.goal_ahead, progress.ahead, progress.ahead)
        progress.ahead < 0 -> pluralStringResource(R.plurals.goal_behind, -progress.ahead, -progress.ahead)
        else -> stringResource(R.string.goal_on_plan)
    }
}

@Composable
private fun Badges(badges: List<Badge>, window: WindowSize) {
    val earned = badges.count { it.isEarned }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(stringResource(R.string.badges_title), color = TextPrimary, style = MaterialTheme.typography.titleLarge.copy(fontSize = if (window.isWide) 21.sp else 19.sp), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.badges_summary, earned, badges.size - earned), color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp))
    }
    Spacer(Modifier.height(if (window.isWide) 12.dp else 8.dp))
    badges.forEach { BadgeRow(it, window.isWide) }
}

@DrawableRes
private fun badgeIcon(kind: BadgeKind): Int = when (kind) {
    BadgeKind.FIRST_MOVIES -> R.drawable.ic_wl_star
    BadgeKind.EPISODES -> R.drawable.ic_wl_play
    BadgeKind.NIGHT_OWL -> R.drawable.ic_wl_moon
    BadgeKind.MARATHON -> R.drawable.ic_wl_clock
    BadgeKind.CRITIC -> R.drawable.ic_wl_heart
    BadgeKind.HOURS -> R.drawable.ic_wl_hourglass
    BadgeKind.COLLECTOR -> R.drawable.ic_wl_lists
    BadgeKind.CREW -> R.drawable.ic_wl_users
}

@Composable
private fun badgeName(kind: BadgeKind): String = stringResource(
    when (kind) {
        BadgeKind.FIRST_MOVIES -> R.string.badge_first_movies
        BadgeKind.EPISODES -> R.string.badge_episodes
        BadgeKind.NIGHT_OWL -> R.string.badge_night
        BadgeKind.MARATHON -> R.string.badge_marathon
        BadgeKind.CRITIC -> R.string.badge_critic
        BadgeKind.HOURS -> R.string.badge_hours
        BadgeKind.COLLECTOR -> R.string.badge_collector
        BadgeKind.CREW -> R.string.badge_crew
    }
)

@Composable
private fun badgeText(badge: Badge): String = when (badge.kind) {
    BadgeKind.FIRST_MOVIES -> R.string.badge_first_movies_done to R.string.badge_first_movies_left
    BadgeKind.EPISODES -> R.string.badge_episodes_done to R.string.badge_episodes_left
    BadgeKind.NIGHT_OWL -> R.string.badge_night_done to R.string.badge_night_left
    BadgeKind.MARATHON -> R.string.badge_marathon_done to R.string.badge_marathon_left
    BadgeKind.CRITIC -> R.string.badge_critic_done to R.string.badge_critic_left
    BadgeKind.HOURS -> R.string.badge_hours_done to R.string.badge_hours_left
    BadgeKind.COLLECTOR -> R.string.badge_collector_done to R.string.badge_collector_left
    BadgeKind.CREW -> R.string.badge_crew_done to R.string.badge_crew_left
}.let { (done, left) -> if (badge.isEarned) stringResource(done, badge.kind.target) else stringResource(left, badge.kind.target, badge.value) }

@Composable
private fun BadgeRow(badge: Badge, wide: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (wide) 82.dp else 72.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(56.dp).then(
                if (badge.isEarned) Modifier.background(BadgeColors[badge.kind.ordinal], CircleShape)
                else Modifier.drawBehind {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                    drawCircle(BadgeDash, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = dash))
                }
            ),
            contentAlignment = Alignment.Center
        ) { WlIcon(badgeIcon(badge.kind), tint = if (badge.isEarned) AppBackground else TextSecondary) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(badgeName(badge.kind), color = if (badge.isEarned) TextPrimary else TextSoft, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
            Text(badgeText(badge), color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp))
        }
    }
}

/** Hedef koyma, değiştirme ve kaldırma penceresi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDialog(year: Int, goal: Int?, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(goal?.toString() ?: GoalRules.PRESETS[1].toString()) }
    val count = GoalRules.parse(text)
    val saveFocus = remember { FocusRequester() }
    val save = { if (count != null) onSave(count) }
    // Yatay telefonda sayı kutusu kaydırmadan görünsün diye açıklama çıkmaz, kaldırma düğmesi kaydırılan kısma iner.
    val short = rememberWindowSize().isShort
    val remove: @Composable ColumnScope.() -> Unit = {
        if (goal != null) TextAction(stringResource(R.string.goal_remove), { onSave(null) }, Modifier.align(Alignment.CenterHorizontally), color = DangerText)
    }
    RequestTvFocus(saveFocus)
    WlDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.goal_dialog_title, year),
        buttons = {
            DialogButtons(stringResource(R.string.goal_save), save, stringResource(R.string.general_cancel), onDismiss, confirmEnabled = count != null, confirmFocus = saveFocus)
            if (!short) remove()
        }
    ) {
        if (!short) {
            DialogText(stringResource(R.string.goal_dialog_text))
            Spacer(Modifier.height(12.dp))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoalRules.PRESETS.forEach { preset -> FilterChip(preset.toString(), count == preset, { text = preset.toString() }) }
        }
        Spacer(Modifier.height(10.dp))
        WlTextField(
            text, { value -> text = value.filter(Char::isDigit).take(3) }, stringResource(R.string.goal_field), Modifier.fillMaxWidth(),
            keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, onImeAction = save, onDown = saveFocus
        )
        if (count == null) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.goal_range, GoalRules.MAX), color = ErrorText, style = MaterialTheme.typography.bodySmall)
        }
        if (short) remove()
    }
}
