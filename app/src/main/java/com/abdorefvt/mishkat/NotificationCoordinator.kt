package com.abdorefvt.mishkat

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/** Persistent rotation and single-notification dispatch coordination. */
object NotificationCoordinator {
    const val TYPE_VERSE = 0
    const val TYPE_HADITH = 1
    const val TYPE_DHIKR = 2
    const val KEY_NEXT_TYPE = "next_notification_type"
    private const val PREFS = "mishkat_notification_dispatch"
    private const val KEY_LAST_SHOWN = "last_notification_shown_at"
    private const val KEY_PENDING_FIXED = "pending_fixed_at"
    private const val GAP_MS = 5 * 60 * 1000L
    private const val REQUEST_CODE = 4259

    @Synchronized
    fun acquireSlot(context: Context, fixed: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_SHOWN, 0L)
        if (now - last < GAP_MS) {
            if (fixed) prefs.edit().putLong(KEY_PENDING_FIXED, now).apply()
            return false
        }
        val pendingFixed = prefs.getLong(KEY_PENDING_FIXED, 0L)
        if (!fixed && pendingFixed > 0L) return false
        if (fixed) prefs.edit().remove(KEY_PENDING_FIXED).apply()
        prefs.edit().putLong(KEY_LAST_SHOWN, now).apply()
        return true
    }

    fun scheduleDeferred(context: Context, type: Int?, fixed: Boolean, index: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_SHOWN, 0L)
        val at = maxOf(System.currentTimeMillis() + 1000L, last + GAP_MS)
        val intent = Intent(context, NotificationAlarmReceiver::class.java)
            .setAction(NotificationAlarmReceiver.ACTION_DEFERRED)
            .putExtra(NotificationAlarmReceiver.EXTRA_TYPE, type ?: -1)
            .putExtra(NotificationAlarmReceiver.EXTRA_FIXED, fixed)
            .putExtra(NotificationAlarmReceiver.EXTRA_INDEX, index)
        val pending = PendingIntent.getBroadcast(
            context, REQUEST_CODE + if (fixed) (index + 1) else 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarms.setExact(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
}
