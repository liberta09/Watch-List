package com.kaan.watchlist.util

import android.content.Context
import android.os.Build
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
 */
object AlarmScheduler {
    private const val NEXT_RUN = "alarm_next_run"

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
        prefs.edit().putLong(NEXT_RUN, next).apply()
    }

    /** [handOver]: günlük işin internet açılınca sürmesi için bıraktığı kontrol; sistem öne alsın. */
    fun checkNow(context: Context, handOver: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<AlarmWorker>()
        if (handOver && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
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
