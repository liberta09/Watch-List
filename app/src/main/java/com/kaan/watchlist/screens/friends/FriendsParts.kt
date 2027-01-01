package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kaan.watchlist.domain.friends.FriendSpot
import com.kaan.watchlist.domain.friends.TogetherRules
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Arkadaşlar ekranlarının zemini ve alttaki bilgi çubuğu. */
@Composable
internal fun FriendsFrame(viewModel: MediaViewModel, overlay: @Composable BoxScope.() -> Unit = {}, content: @Composable () -> Unit) {
    val message by viewModel.message.collectAsState()
    val isTv = rememberIsTv()
    val contentFocus = remember { FocusRequester() }
    val undoFocus = remember { FocusRequester() }
    var undoFocused by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(AppBackground)) {
        Box(
            Modifier.fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (isTv && message?.onUndo != null && event.key == Key.DirectionDown) {
                        if (event.type == KeyEventType.KeyDown) runCatching { undoFocus.requestFocus() }
                        true
                    } else {
                        false
                    }
                }
                .focusRequester(contentFocus).focusRestorer().focusGroup()
        ) { content() }
        overlay()
        MessageBar(
            message = message,
            onUndo = { if (isTv) runCatching { contentFocus.requestFocus() }; viewModel.undoMessage(it) },
            onTimeout = { if (undoFocused) runCatching { contentFocus.requestFocus() }; viewModel.dismissMessage(it) },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 20.dp)
                .onFocusChanged { undoFocused = it.hasFocus }
                .leaveWithDpad(isTv) { runCatching { contentFocus.requestFocus() } },
            undoFocus = undoFocus
        )
    }
}

/**
 * Bölüm çizgisi: izlenenler mavi, kullanıcı ve arkadaşlar bölümlerinin üstünde. Uzun sezonda parçalar küçülür, yakın duranlar tek
 * yığında toplanır ve numaralar seyrekleşir. [description] ekran okuyucuya çizginin tamamını anlatır.
 */
@Composable
internal fun EpisodeLine(
    count: Int,
    mine: Int,
    friends: List<FriendSpot>,
    letter: (String?) -> String,
    color: (String) -> Color,
    description: String,
    modifier: Modifier = Modifier,
    avatar: Dp = 36.dp,
    showNumbers: Boolean = true
) {
    BoxWithConstraints(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        val full = maxWidth
        val cell = full / count.coerceAtLeast(1)
        val step = avatar * 0.36f
        val stacks = remember(count, mine, friends, cell) { TogetherRules.stacks(mine, friends, if (count > TogetherRules.LONG_SEASON) ((avatar * 0.8f) / cell).toDouble() else 1.0) }
        Column {
            Box(Modifier.fillMaxWidth().height(avatar + 8.dp)) {
                stacks.forEach { stack ->
                    val size = stack.uids.size + if (stack.extra > 0) 1 else 0
                    val width = avatar + step * (size - 1)
                    val left = (cell * (stack.episode - 0.5f) - width / 2).coerceIn(0.dp, (full - width).coerceAtLeast(0.dp))
                    val own = null in stack.uids
                    // Kullanıcının dairesi hep en üstte ve açık çerçeveli.
                    Box(Modifier.padding(start = left).zIndex(if (own) 1f else 0f)) {
                        stack.uids.forEachIndexed { index, uid ->
                            FriendAvatar(
                                letter(uid), uid?.let(color), avatar, Modifier.padding(start = step * index).zIndex((size - index).toFloat()),
                                border = if (uid == null) TextPrimary else AppBackground
                            )
                        }
                        if (stack.extra > 0) FriendAvatar("+${stack.extra}", SelectedSurface, avatar, Modifier.padding(start = step * (size - 1)), border = AppBackground, textColor = TextPrimary)
                    }
                }
            }
            val gap = if (cell >= 24.dp) 4.dp else if (cell >= 7.dp) 2.dp else 0.dp
            if (gap > 0.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(count) { index ->
                        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (index < mine) AccentLine else LineTrack))
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(LineTrack)) {
                    Box(Modifier.fillMaxWidth(mine / count.toFloat()).fillMaxHeight().background(AccentLine))
                }
            }
            if (showNumbers) {
                val labelWidth = 34.dp
                val labels = remember(count, mine, cell) { TogetherRules.labels(count, mine, (full / 30.dp).toInt().coerceAtLeast(2)) }
                Box(Modifier.fillMaxWidth().padding(top = 7.dp)) {
                    labels.forEach { number ->
                        val left = (cell * (number - 0.5f) - labelWidth / 2)
                        Text(
                            number.toString(), maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (number == mine) FontWeight.ExtraBold else FontWeight.SemiBold),
                            color = if (number == mine) TextPrimary else TextSecondary,
                            modifier = Modifier.offset(x = left.coerceIn(-8.dp, full - labelWidth + 8.dp)).width(labelWidth)
                        )
                    }
                }
            }
        }
    }
}

/** Kilit simgesi ve yanındaki açıklama. */
@Composable
internal fun LockNote(text: String, modifier: Modifier = Modifier, color: Color = TextSoft, tint: Color = TextSoft, size: Dp = 15.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        WlIcon(com.kaan.watchlist.R.drawable.ic_wl_lock, tint = tint, size = size)
        Spacer(Modifier.width(if (size > 15.dp) 12.dp else 6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (size > 15.dp) FontWeight.Normal else FontWeight.SemiBold), color = color)
    }
}
