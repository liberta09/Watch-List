package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Kullanıcının beğenilen hareketleri. Beğeniler oturumdaki hesabın kimliğiyle arandığı için başka hesabınki görünemez. */
@Composable
internal fun rememberLiked(viewModel: MediaViewModel): List<LikedActivity> {
    val account by viewModel.friends.account.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val activity by viewModel.friends.ownActivity.collectAsState()
    val seen by viewModel.friends.likesSeen.collectAsState()
    val me = account.me?.uid
    return remember(me, account.muted, data, activity, seen) {
        LikeRules.liked(activity, data.likes[me].orEmpty(), me, data.people, account.muted, seen)
    }
}

/** "Elif ve Mert beğendi". [showNew]: yeni beğeninin noktası. */
@Composable
internal fun LikesCard(news: LikeNews, colors: Map<String, Color>, modifier: Modifier = Modifier, showNew: Boolean = true, onClick: () -> Unit) {
    val title = likeTitle(news.people)
    val titles = news.titles.joinToString(", ")
    val dot = showNew && news.isNew
    val description = listOfNotNull(title, titles, if (dot) stringResource(R.string.friends_liked_new) else null).joinToString(", ")
    NewsCard(news.people.take(3), colors, title, modifier, onClick, description, dot) {
        Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            WlIcon(R.drawable.ic_wl_heart_fill, tint = LikeActive, size = 14.dp)
            Spacer(Modifier.width(5.dp))
            Text(titles, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Beğenilen hareketlerin": telefonda alttan, geniş ekranda ortada. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LikesWindow(liked: List<LikedActivity>, color: (String) -> Color, now: Long, onClose: () -> Unit, onOpen: (SocialActivity) -> Unit) {
    if (LocalUpdateRequired.current) return
    if (rememberWindowSize().isPhone) {
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = SurfaceColor,
            contentColor = TextPrimary,
            scrimColor = AppBackground.copy(alpha = 0.66f),
            dragHandle = null
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 18.dp)) {
                LikesList(liked, color, now, PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp), onClose, onOpen)
            }
        }
    } else {
        Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.padding(24.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(SurfaceColor).padding(top = 22.dp)) {
                LikesList(liked, color, now, PaddingValues(start = 30.dp, end = 30.dp, top = 10.dp, bottom = 20.dp), onClose, onOpen)
            }
        }
    }
}

@Composable
private fun ColumnScope.LikesList(liked: List<LikedActivity>, color: (String) -> Color, now: Long, padding: PaddingValues, onClose: () -> Unit, onOpen: (SocialActivity) -> Unit) {
    val phone = rememberWindowSize().isPhone
    val side = if (phone) 20.dp else 30.dp
    val firstFocus = remember { FocusRequester() }
    RequestTvFocus(firstFocus)
    Row(Modifier.padding(start = side, end = side - 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.friends_liked_title), color = TextPrimary, modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (phone) 22.sp else 24.sp, lineHeight = if (phone) 27.sp else 29.sp)
        )
        Spacer(Modifier.width(12.dp))
        RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.general_close), onClose, background = ButtonDark)
    }
    val (new, old) = remember(liked) { liked.partition { it.isNew } }
    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = padding) {
        group(R.string.friends_liked_recent, new, 0.dp, firstFocus, color, now, onOpen)
        group(R.string.friends_liked_before, old, if (new.isEmpty()) 0.dp else 12.dp, firstFocus.takeIf { new.isEmpty() }, color, now, onOpen)
    }
}

private fun LazyListScope.group(
    title: Int, items: List<LikedActivity>, top: Dp, firstFocus: FocusRequester?, color: (String) -> Color, now: Long, onOpen: (SocialActivity) -> Unit
) {
    if (items.isEmpty()) return
    item(key = title, contentType = "title") {
        Text(stringResource(title), style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TextSecondary, modifier = Modifier.padding(top = top, bottom = 2.dp).semantics { heading() })
    }
    itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "row" }) { index, item ->
        LikedRow(item, color, now, firstFocus.takeIf { index == 0 }) { onOpen(item.activity) }
    }
}

@Composable
private fun LikedRow(item: LikedActivity, color: (String) -> Color, now: Long, focus: FocusRequester?, onClick: () -> Unit) {
    val activity = item.activity
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, focusRequester = focus, onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(imageUrl(activity.poster, "w185"), activity.title, Modifier.width(50.dp).height(74.dp), RoundedCornerShape(10.dp), showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(activity.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(ownText(activity, now), style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.padding(top = 1.dp))
            Row(Modifier.padding(top = 5.dp)) {
                Box(Modifier.padding(top = 2.dp)) { WlIcon(R.drawable.ic_wl_heart_fill, tint = LikeActive, size = 15.dp) }
                Spacer(Modifier.width(7.dp))
                Text(joinNames(item.likers.map { it.name }), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold), color = TextPrimary)
            }
        }
        Spacer(Modifier.width(10.dp))
        AvatarStack(item.likers.take(3).map { it.letter to color(it.uid) }, 34.dp, 11.dp, SurfaceColor, extra = item.likers.size - 3)
    }
}
