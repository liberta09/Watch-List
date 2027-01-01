package com.kaan.watchlist.screens.friends

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.ActionResult
import com.kaan.watchlist.data.repository.FriendsError
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.ui.theme.FriendColors
import com.kaan.watchlist.util.UiText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

/** Kişilerin ekranlardaki değişmeyen renkleri. */
@Composable
fun rememberFriendColors(people: List<Person>): Map<String, Color> =
    remember(people) { PeopleRules.colors(people).mapValues { FriendColors[it.value] } }

fun imageUrl(path: String?, size: String): String = path?.let { "https://image.tmdb.org/t/p/$size$it" }.orEmpty()

fun localDay(time: Long): Long = Math.floorDiv(time + TimeZone.getDefault().getOffset(time), 24L * 60 * 60 * 1000)

private val isTurkish: Boolean get() = UiText.locale.language != "en"

@Composable
fun dayTitle(day: FeedDay): String = when (day.daysAgo) {
    0 -> stringResource(R.string.friends_today)
    1 -> stringResource(R.string.friends_yesterday)
    else -> SimpleDateFormat(if (isTurkish) "d MMMM" else "MMMM d", UiText.locale).format(Date(day.time))
}

/** Bugünkü hareketlerde geçen süre, öncekilerde saat. */
@Composable
fun timeText(at: Long, now: Long): String {
    val minutes = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        localDay(at) != localDay(now) -> SimpleDateFormat(if (isTurkish) "HH.mm" else "HH:mm", UiText.locale).format(Date(at))
        minutes < 1 -> stringResource(R.string.friends_now)
        minutes < 60 -> stringResource(R.string.friends_minutes, minutes.toInt())
        else -> stringResource(R.string.friends_hours, (minutes / 60).toInt())
    }
}

@Composable
fun noteText(note: PlaceNote, name: String): String = when (note) {
    is PlaceNote.Ahead -> pluralStringResource(R.plurals.friends_ahead, note.episodes, note.episodes, name)
    is PlaceNote.Behind -> pluralStringResource(R.plurals.friends_behind, note.episodes, note.episodes, name)
    is PlaceNote.Same -> stringResource(R.string.friends_same, name)
    is PlaceNote.Finished -> stringResource(R.string.friends_finished_season, name)
}

/** Keşfet'teki satırın başlığı. */
@Composable
fun rowNoteText(note: PlaceNote, name: String): String = when (note) {
    is PlaceNote.Ahead -> pluralStringResource(R.plurals.friends_row_ahead, note.episodes, note.episodes, name)
    is PlaceNote.Behind -> pluralStringResource(R.plurals.friends_row_behind, note.episodes, note.episodes, name)
    is PlaceNote.Same -> stringResource(R.string.friends_row_same, name)
    is PlaceNote.Finished -> stringResource(R.string.friends_row_finished, name)
}

@Composable
fun feedText(activity: SocialActivity, own: MediaItem?, friendAt: EpisodeAt?): String {
    val text = when (val text = FeedRules.text(activity, own, friendAt)) {
        FeedText.MovieWatched -> stringResource(R.string.friends_movie_watched)
        FeedText.ShowFinished -> stringResource(R.string.friends_show_finished)
        FeedText.Started -> stringResource(R.string.friends_started)
        FeedText.Favorite -> return stringResource(R.string.friends_favorite)
        FeedText.Rated -> stringResource(R.string.friends_rated)
        is FeedText.SeasonFinished -> stringResource(R.string.friends_season_finished, text.season)
        is FeedText.EpisodeCount -> pluralStringResource(R.plurals.friends_episodes_watched, text.count, text.count)
        is FeedText.Ahead -> when (val distance = text.distance) {
            is Distance.Seasons -> pluralStringResource(R.plurals.friends_you_ahead_season, distance.ahead, distance.ahead)
            is Distance.Episodes -> pluralStringResource(R.plurals.friends_you_ahead, distance.ahead, distance.ahead)
            Distance.Same -> ""
        }
        is FeedText.Episodes -> {
            val numbers = text.numbers
            if (numbers.size == 1) stringResource(R.string.friends_episode_one, text.season, numbers[0])
            else {
                val list = if (numbers.size > 3) "${numbers.first()}-${numbers.last()}"
                else stringResource(R.string.friends_and, numbers.dropLast(1).joinToString(", "), numbers.last().toString())
                stringResource(R.string.friends_episode_list, pluralStringResource(R.plurals.friends_episodes_watched, text.count, text.count), text.season, list)
            }
        }
    }
    return if (activity.favorite) stringResource(R.string.friends_also_favorite, text) else text
}

@Composable
fun lockText(lock: SpoilerLock): String = when (lock) {
    is SpoilerLock.UntilEpisode -> lock.season?.let { stringResource(R.string.friends_lock_season, it, lock.episode) } ?: stringResource(R.string.friends_lock_episode, lock.episode)
    SpoilerLock.UntilFinished -> stringResource(R.string.friends_lock_show)
}

/** "2 bölüm önde", "aynı bölümdesiniz". */
@Composable
fun distanceText(distance: Distance): String = when (distance) {
    Distance.Same -> stringResource(R.string.friends_same_episode)
    is Distance.Episodes -> if (distance.ahead > 0) pluralStringResource(R.plurals.friends_ahead_short, distance.ahead, distance.ahead)
    else pluralStringResource(R.plurals.friends_behind_short, -distance.ahead, -distance.ahead)
    is Distance.Seasons -> if (distance.ahead > 0) pluralStringResource(R.plurals.friends_ahead_season_short, distance.ahead, distance.ahead)
    else pluralStringResource(R.plurals.friends_behind_season_short, -distance.ahead, -distance.ahead)
}

fun errorText(error: FriendsError): Int = if (error == FriendsError.NETWORK) R.string.friends_offline else R.string.friends_error

/** Başarısız işlemin yazısı; başarılıysa null. */
val ActionResult.message: Int?
    get() = when (this) {
        ActionResult.OK -> null
        ActionResult.NETWORK -> R.string.friends_offline
        ActionResult.LIMIT -> R.string.friends_limit
        ActionResult.DENIED -> R.string.friends_action_failed
    }

/** Adın geçtiği davet yazısı; bağlantı açılmasa da kişi adla bulunabilir. */
fun inviteText(context: Context, username: String): String =
    context.getString(R.string.friends_invite_text, username, "https://neos-615e5.web.app/davet.html?u=$username")

fun shareInvite(context: Context, username: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, inviteText(context, username))
    try {
        context.startActivity(Intent.createChooser(intent, null))
    } catch (e: ActivityNotFoundException) {
        copyInvite(context, username)
    }
}

fun copyInvite(context: Context, username: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Watch List", inviteText(context, username)))
}
