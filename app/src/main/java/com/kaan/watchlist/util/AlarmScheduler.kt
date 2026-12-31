package com.kaan.watchlist.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.kaan.watchlist.data.repository.LocalOwnerRules
import java.util.concurrent.TimeUnit

/**
 * Günlük alarm kontrolü: bir sonraki bildirim saatine gecikmeli tek iş; her çalışma yenisini planlar. İşin adında hedef
 * zamanı vardır, böylece çalışmakta olan iş yenisini planlarken kendini iptal etmez.
 *
 * Android zamanı gelen işi başka işlerle birleştirmek için yarım saate kadar bekletebildiğinden, aynı saate izin
 * gerektirmeyen yaklaşık bir sistem alarmı da kurulur ve kontrolü o başlatır. İkisi aynı hedefi iki kez kontrol etmez.
 */
object AlarmScheduler {
    private const val NEXT_RUN = "alarm_next_run"
    private const val WINDOW_MS = 10 * 60_000L

    private fun prefs(context: Context) = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private fun name(target: Long) = "alarm_daily_$target"

    /** Sıradaki iş yoksa planlar, bildirim saati değiştiyse eskisini kaldırır. [running]: çağıran işin kendi hedefi. */
    @Synchronized
    fun ensure(context: Context, clockChanged: Boolean = false, running: Long = 0) {
        val prefs = prefs(context)
        val manager = WorkManager.getInstance(context)
        // 1.2.2 ve öncesinin günlük taraması.
        manager.cancelUniqueWork("upcoming_check")

        val now = System.currentTimeMillis()
        val next = AlarmTime.nextRun(now, AlarmTime.get(prefs))
        val planned = prefs.getLong(NEXT_RUN, 0)
        // Zamanı geçmiş iş kaldırılmaz: cihaz uykudayken beklemiştir, birazdan çalışır.
        if (planned > now && planned != next && planned != running) manager.cancelUniqueWork(name(planned))
        val request = OneTimeWorkRequestBuilder<AlarmWorker>()
            .setInitialDelay(next - now, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(AlarmWorker.TARGET to next))
            .build()
        // Saat elle değişince kalan bekleme süresi de yanlıştır; iş aynı hedefle yeniden kurulur.
        manager.enqueueUniqueWork(name(next), if (clockChanged) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
        wakeAt(context, next)
        prefs.edit().putLong(NEXT_RUN, next).apply()
    }

    /** Zamanı 10 dakikaya kadar kayabilen alarm; kesin alarm izni istemez. */
    private fun wakeAt(context: Context, target: Long) {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_CHECK).putExtra(AlarmWorker.TARGET, target)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            context.getSystemService(AlarmManager::class.java)?.setWindow(AlarmManager.RTC_WAKEUP, target, WINDOW_MS, pending)
        } catch (e: RuntimeException) {
            // Alarm kurulamazsa kontrolü günlük iş yapar.
            Log.e("Alarm", "Sistem alarmı kurulamadı", e)
        }
    }

    /** [target]: günlük kontrolün zamanı; sistem işi bekletmeden başlatsın. Elle başlatılan kontrolde 0. */
    fun checkNow(context: Context, target: Long = 0) {
        val request = OneTimeWorkRequestBuilder<AlarmWorker>().setInputData(workDataOf(AlarmWorker.CHECK to target))
        if (target != 0L && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork("alarm_check_now", ExistingWorkPolicy.KEEP, request.build())
    }

    /** Ertesi gün bildirim saatinde bir kez. */
    fun remindTomorrow(context: Context, key: String, notice: String) {
        val prefs = prefs(context)
        val owner = prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) ?: return
        val now = System.currentTimeMillis()
        val request = OneTimeWorkRequestBuilder<AlarmReminderWorker>()
            .setInitialDelay(AlarmTime.nextRun(now, AlarmTime.get(prefs), tomorrow = true) - now, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(AlarmReminderWorker.OWNER to owner, AlarmReminderWorker.KEY to key, AlarmReminderWorker.NOTICE to notice))
            .addTag(reminderTag(owner))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("alarm_reminder_${owner}_$key", ExistingWorkPolicy.REPLACE, request)
    }

    /** Silinen hesabın bekleyen hatırlatmaları. */
    fun forget(context: Context, owner: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag(reminderTag(owner))
    }

    private fun reminderTag(owner: String) = "alarm_reminder_$owner"
}
