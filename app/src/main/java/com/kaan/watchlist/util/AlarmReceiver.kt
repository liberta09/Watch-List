package com.kaan.watchlist.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** "Yarın hatırlat" düğmesi, günlük kontrolün saati ve günlük işin yeniden planlanmasını gerektiren sistem olayları. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SNOOZE -> {
                AlarmNotifier.dismiss(context, intent)
                val key = intent.getStringExtra(EXTRA_KEY) ?: return
                AlarmScheduler.remindTomorrow(context, key, intent.getStringExtra(EXTRA_NOTICE) ?: return)
            }
            ACTION_CHECK -> AlarmScheduler.checkNow(context, intent.getLongExtra(AlarmWorker.TARGET, 0))
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> AlarmScheduler.ensure(context, clockChanged = true)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> AlarmScheduler.ensure(context)
        }
    }

    companion object {
        const val ACTION_SNOOZE = "com.kaan.watchlist.ALARM_SNOOZE"
        const val ACTION_CHECK = "com.kaan.watchlist.ALARM_CHECK"
        const val EXTRA_KEY = "alarm_key"
        const val EXTRA_NOTICE = "alarm_notice"
    }
}
