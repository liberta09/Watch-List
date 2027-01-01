package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Bir arkadaşın bu yapımdaki yeri. */
internal class TitleFriend(val person: Person, val color: Color, val title: SharedTitle, val at: EpisodeAt?)

/** Detayı açık yapımı izleyen arkadaşlar; en ileride olan önce. Özellik kapalıysa boştur ve hiçbir istek gitmez. */
@Composable
internal fun rememberTitleFriends(viewModel: MediaViewModel, media: MediaItem): List<TitleFriend> {
    val account by viewModel.friends.account.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val titles by viewModel.friends.titles.collectAsState()
    val key = SocialKeys.of(media.type, media.id)
    LaunchedEffect(key, account.status) { viewModel.friends.loadTitle(key) }
    val colors = rememberFriendColors(data.people)
    return remember(key, titles, data, colors) {
        data.people.mapNotNull { person ->
            val watching = data.watching[person.uid]?.get(key)
            val title = titles[key]?.get(person.uid) ?: watching?.let { SharedTitle(it.title, it.poster, it.position, it.done) } ?: return@mapNotNull null
            TitleFriend(person, colors[person.uid] ?: FriendColors[0], title, listOfNotNull(title.position, watching?.position).maxOrNull())
        }.sortedWith(compareByDescending<TitleFriend> { it.at }.thenByDescending { it.title.rating ?: 0 })
    }
}

/** Yapım sayfasındaki satır: kim nerede, kaç verdi. Kullanıcıdan ileride olanın puanı yazılmaz. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TitleFriendsRow(friends: List<TitleFriend>, media: MediaItem, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    if (friends.isEmpty()) return
    val mine = media.position
    // Yazı hiç kısalmaz; sığmayan kişi alt satıra geçer.
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(if (rememberWindowSize().isPhone) 4.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        friends.take(9).forEach { friend ->
            val at = friend.at
            val lock = SpoilerRules.lock(media.takeIf { it.isInList || it.isFavorite }, at, friend.title.done)
            val place = when {
                friend.title.done -> stringResource(R.string.friends_watched_it)
                at != null && at.season == (mine?.season ?: at.season) -> stringResource(R.string.friends_in_episode, at.episode)
                at != null -> stringResource(R.string.friends_in_season, at.season)
                else -> null
            }
            val rating = friend.title.rating
            val (text, color) = when {
                rating != null && lock == null -> stringResource(R.string.friends_gave, rating) to WarmAccent
                place != null -> place to TextSoft
                rating != null -> stringResource(R.string.friends_rating_hidden) to TextSoft
                else -> stringResource(R.string.friends_its_favorite) to TextSoft
            }
            val description = "${friend.person.name}, $text"
            Row(
                Modifier.widthIn(min = 104.dp, max = 220.dp).tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.01f, onClick = { onOpen(friend.person.uid) }).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description }.heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FriendAvatar(friend.person.letter, friend.color, 40.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(friend.person.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Bölüm satırındaki küçük daireler. */
@Composable
internal fun EpisodeFriends(friends: List<TitleFriend>, season: Int, episode: Int) {
    val here = friends.filter { !it.title.done && it.at == EpisodeAt(season, episode) }
    if (here.isEmpty()) return
    val shown = if (here.size > 3) 2 else here.size
    val description = here.joinToString(", ") { it.person.name }
    Box(Modifier.padding(horizontal = 4.dp).semantics { contentDescription = description }) {
        AvatarStack(here.take(shown).map { it.person.letter to it.color }, 28.dp, 10.dp, if (rememberWindowSize().isWide) PanelColor else AppBackground, extra = here.size - shown)
    }
}

/**
 * Keşfet'teki arkadaş satırı. Birlikte izlenen dizi varsa kimin nerede olduğu, yoksa bugünkü en yeni hareket yazar.
 * Görülmemiş beğeni varsa haber odur. Arkadaş veya haber yoksa hiç çizilmez.
 */
@Composable
internal fun friendsNews(viewModel: MediaViewModel): FriendsNews? {
    val account by viewModel.friends.account.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val counts by viewModel.friends.counts.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val liked = rememberLiked(viewModel)
    LaunchedEffect(account.status) { viewModel.friends.refresh() }
    if (!account.isOn || data.people.isEmpty()) return null
    return remember(account.muted, data, counts, myList, liked) {
        LikeRules.news(liked)?.takeIf { it.isNew }?.let { return@remember FriendsNews(null, null, emptyList(), emptyList(), data.people, it) }
        val now = System.currentTimeMillis()
        val show = TogetherRules.shows(myList, data.watching.filterKeys { it !in account.muted }, counts, now).firstOrNull()
        val today = FeedRules.feed(data.activity, account.muted).filter { localDay(it.activity.at) == localDay(now) }
        val note = show?.let { TogetherRules.notes(it).firstOrNull() }
        if (note == null && today.isEmpty()) return@remember null
        val uids = (listOfNotNull(note?.uid) + show?.friends.orEmpty().map { it.uid } + today.map { it.uid }).distinct().take(3)
        FriendsNews(note, show?.title, today, uids.mapNotNull(data::person), data.people)
    }
}

internal class FriendsNews(val note: PlaceNote?, val show: String?, val today: List<FeedEntry>, val faces: List<Person>, val people: List<Person>, val likes: LikeNews? = null)

@Composable
internal fun FriendsNewsCard(news: FriendsNews, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = rememberFriendColors(news.people)
    if (news.likes != null) return LikesCard(news.likes, colors, modifier, showNew = false, onClick = onClick)
    fun name(uid: String) = news.people.find { it.uid == uid }?.name.orEmpty()
    val latest = news.today.firstOrNull()
    val title = news.note?.let { rowNoteText(it, name(it.uid)) } ?: latest?.let { "${name(it.uid)}, ${it.activity.title}" }.orEmpty()
    val subtitle = if (news.today.isNotEmpty()) pluralStringResource(R.plurals.friends_row_news, news.today.size, news.today.size) else news.show.orEmpty()
    NewsCard(news.faces, colors, title, modifier, onClick) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Arkadaş haberlerinin ortak kartı. [description] verilirse ekran okuyucu onu okur. */
@Composable
internal fun NewsCard(
    faces: List<Person>,
    colors: Map<String, Color>,
    title: String,
    modifier: Modifier,
    onClick: () -> Unit,
    description: String? = null,
    dot: Boolean = false,
    subtitle: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().tvFocusable(shape = shape, scaleOnFocus = 1.01f, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button; if (description != null) contentDescription = description }
            .clip(shape).background(SurfaceColor).heightIn(min = 64.dp).padding(start = 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarStack(faces.map { it.letter to (colors[it.uid] ?: FriendColors[0]) }, 38.dp, 12.dp, SurfaceColor)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle()
        }
        Spacer(Modifier.width(8.dp))
        if (dot) {
            Box(Modifier.size(9.dp).background(WarmAccent, CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
    }
}
