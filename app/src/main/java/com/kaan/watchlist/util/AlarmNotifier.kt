package com.kaan.watchlist.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import com.google.gson.Gson
import com.kaan.watchlist.MainActivity
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PersonAlarm
import com.kaan.watchlist.domain.model.PersonCredit
import com.kaan.watchlist.ui.theme.WarmAccent
import kotlinx.coroutines.withTimeoutOrNull

/** Alarm bildirimlerini gösterir. */
object AlarmNotifier {
    private const val CHANNEL = "upcoming_channel"
    private const val GROUP = "alarms"
    private const val SUMMARY_ID = 1002
    private const val REMINDER = "_reminder"

    /** Bildirim izni var ve uygulamanın bildirimleri sistemde açık. */
    fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notify_channel_upcoming), NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** [reminder]: "Yarın hatırlat" ile ertelenen bildirim; aynı yapımın o günkü bildiriminin yerine geçmez. */
    @SuppressLint("MissingPermission")
    suspend fun post(app: Context, notice: AlarmNotice, grouped: Boolean, reminder: Boolean = false) {
        val context = AlarmText.localized(app)
        createChannel(context)
        val today = AlarmTime.today()
        val key = MediaAlarm.keyOf(notice.type, notice.id)
        val tag = notice.type.name + if (reminder) REMINDER else ""
        val poster = poster(app, notice.posterPath)
        val body = AlarmText.body(context, notice, today)

        // Her düğmenin adresi ayrıdır; aynı numaralı film ile dizinin düğmeleri birbirinin yerine geçmez.
        fun uri(action: String) = Uri.parse("watchlist://alarm/$tag/${notice.id}/$action")
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun open(action: String) = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri(action))
                .putExtra("open_media_id", notice.id).putExtra("open_media_type", notice.type.name).putExtra(EXTRA_TAG, tag)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            flags
        )
        val snooze = PendingIntent.getBroadcast(
            app, 0,
            Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_SNOOZE).setData(uri("snooze"))
                .putExtra(AlarmReceiver.EXTRA_KEY, key).putExtra(AlarmReceiver.EXTRA_NOTICE, Gson().toJson(notice))
                .putExtra(EXTRA_TAG, tag).putExtra(EXTRA_ID, notice.id),
            flags
        )
        val play = notice.playable(today)?.let { event ->
            PendingIntent.getActivity(
                app, 0,
                Intent(app, PlayOpenActivity::class.java).setData(uri("play"))
                    .putExtra(PlayOpenActivity.EXTRA_URL, PlayLink.build(notice.type, notice.id, event.season, event.episode))
                    .putExtra(EXTRA_TAG, tag).putExtra(EXTRA_ID, notice.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags
            )
        }

        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_wl_bell_fill)
            .setColor(WarmAccent.toArgb())
            .setContentTitle(AlarmText.title(context, notice, today))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setLargeIcon(poster)
            .setAutoCancel(true)
            .setContentIntent(open("open"))
        if (play != null) builder.addAction(0, context.getString(R.string.detail_watch_on_play), play)
        else builder.addAction(0, context.getString(R.string.notify_details), open("details"))
        builder.addAction(0, context.getString(R.string.notify_remind_tomorrow), snooze)
        // Grupta ses bir kez, başlıkla çalar.
        if (grouped) builder.setGroup(GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        NotificationManagerCompat.from(app).notify(tag, notice.id, builder.build())
    }

    /** Çok sayıda bildirim tek başlık altında toplanır. */
    @SuppressLint("MissingPermission")
    fun postSummary(app: Context, notices: List<AlarmNotice>) {
        val context = AlarmText.localized(app)
        createChannel(context)
        val title = context.resources.getQuantityString(R.plurals.notify_summary, notices.size, notices.size)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        notices.take(6).forEach { style.addLine(AlarmText.body(context, it, AlarmTime.today())) }
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java).setData(Uri.parse("watchlist://alarm/summary")).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        NotificationManagerCompat.from(app).notify(
            GROUP, SUMMARY_ID,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_wl_bell_fill).setColor(WarmAccent.toArgb())
                .setContentTitle(title).setContentText(notices.joinToString(", ") { it.name }).setStyle(style)
                .setGroup(GROUP).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                .setAutoCancel(true).setContentIntent(open).build()
        )
    }

    /** Oyuncunun yeni duyurulan yapımları tek bildirimde; bir tane varsa onun ayrıntısı, birden çoksa oyuncunun sayfası açılır. */
    @SuppressLint("MissingPermission")
    suspend fun postPerson(app: Context, person: PersonAlarm, titles: List<PersonCredit>) {
        val context = AlarmText.localized(app)
        createChannel(context)
        val single = titles.singleOrNull()
        val body = if (single != null) context.getString(if (single.type == MediaType.MOVIE) R.string.person_news_movie else R.string.person_news_show, single.title)
        else context.resources.getQuantityString(R.plurals.person_news, titles.size, titles.size, titles.joinToString(", ") { it.title })
        val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("watchlist://person/${person.id}"))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (single != null) intent.putExtra("open_media_id", single.id).putExtra("open_media_type", single.type.name) else intent.putExtra(EXTRA_PERSON, person.id)
        NotificationManagerCompat.from(app).notify(
            PERSON, person.id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_wl_bell_fill).setColor(WarmAccent.toArgb())
                .setContentTitle(person.name).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setLargeIcon(poster(app, single?.posterPath ?: person.photo)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .build()
        )
    }

    /** Düğmeye basılınca bildirimi kapatır; sistem bunu yalnızca bildirimin kendisine basılınca yapar. */
    fun dismiss(context: Context, intent: Intent) {
        val tag = intent.getStringExtra(EXTRA_TAG) ?: return
        val id = intent.getIntExtra(EXTRA_ID, intent.getIntExtra("open_media_id", 0))
        NotificationManagerCompat.from(context).cancel(tag, id)
    }

    /** Afiş alınamazsa bildirim onsuz gönderilir. */
    private suspend fun poster(context: Context, path: String?): Bitmap? {
        if (path == null) return null
        return withTimeoutOrNull(8_000) {
            runCatching {
                val request = ImageRequest.Builder(context).data("https://image.tmdb.org/t/p/w342$path").allowHardware(false).build()
                context.imageLoader.execute(request).drawable?.toBitmap()
            }.getOrNull()
        }
    }

    /** Birden çok yeni yapımda açılacak oyuncu sayfası. */
    const val EXTRA_PERSON = "open_person_id"
    private const val PERSON = "person"
    private const val EXTRA_TAG = "notification_tag"
    private const val EXTRA_ID = "notification_id"
}
