package com.abdorefvt.mishkat

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class NotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val incomingAction = intent?.action ?: return
        val isDeferred = incomingAction == ACTION_DEFERRED
        val action = if (isDeferred) intent.getStringExtra(EXTRA_DEFERRED_ACTION) else incomingAction
        val prayerIndex = intent.getIntExtra(NotificationScheduler.EXTRA_PRAYER_INDEX, -1)
        if (action == null) return
        if (action == NotificationScheduler.ACTION_ADHKAR) {
            NotificationScheduler.cancelLegacyAdhkarAlarm(context)
            return
        }

        if (!isDeferred) {
            when (action) {
                NotificationScheduler.ACTION_PRAYER_REMINDER -> NotificationScheduler.schedulePrayerReminder(context, prayerIndex)
                else -> NotificationScheduler.scheduleRegular(context)
            }
        }

        if (isDeferred) {
            if (!allowDeferredDelivery(context, action, prayerIndex)) return
        } else if (!reserveNotificationSlot(context, action, prayerIndex)) {
            return
        }
        if (!NotificationContent.isReady) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تذكيرات مشكاة", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        when (action) {
            NotificationScheduler.ACTION_PRAYER_REMINDER -> {
                if (prayerIndex !in 0..2) return
                showNotification(context, manager, 4310 + prayerIndex, null, "لا تنسَ تسجيل صلواتك")
            }
            NotificationScheduler.ACTION_REGULAR -> showRegularNotification(context, manager)
        }
    }

    private fun reserveNotificationSlot(context: Context, action: String, prayerIndex: Int): Boolean {
        synchronized(DISPATCH_LOCK) {
            val prefs = context.getSharedPreferences(DISPATCH_PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val nextAllowed = prefs.getLong(KEY_NEXT_ALLOWED, 0L)
            val deliveryAt = maxOf(now, nextAllowed)
            prefs.edit().putLong(KEY_NEXT_ALLOWED, deliveryAt + MINIMUM_GAP_MS).apply()
            if (deliveryAt == now) {
                prefs.edit().putLong(KEY_LAST_SHOWN, now).apply()
                return true
            }

            val deferred = Intent(context, NotificationAlarmReceiver::class.java)
                .setAction(ACTION_DEFERRED)
                .putExtra(EXTRA_DEFERRED_ACTION, action)
                .putExtra(NotificationScheduler.EXTRA_PRAYER_INDEX, prayerIndex)
            val pending = PendingIntent.getBroadcast(
                context, deferredRequestCode(action, prayerIndex), deferred,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarms = context.getSystemService(AlarmManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deliveryAt, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deliveryAt, pending)
            } else {
                alarms.setExact(AlarmManager.RTC_WAKEUP, deliveryAt, pending)
            }
            return false
        }
    }

    private fun allowDeferredDelivery(context: Context, action: String, prayerIndex: Int): Boolean {
        synchronized(DISPATCH_LOCK) {
            val prefs = context.getSharedPreferences(DISPATCH_PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastShown = prefs.getLong(KEY_LAST_SHOWN, 0L)
            if (now - lastShown < MINIMUM_GAP_MS) {
                val retryAt = lastShown + MINIMUM_GAP_MS
                val deferred = Intent(context, NotificationAlarmReceiver::class.java)
                    .setAction(ACTION_DEFERRED)
                    .putExtra(EXTRA_DEFERRED_ACTION, action)
                    .putExtra(NotificationScheduler.EXTRA_PRAYER_INDEX, prayerIndex)
                val pending = PendingIntent.getBroadcast(
                    context, deferredRequestCode(action, prayerIndex), deferred,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarms = context.getSystemService(AlarmManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms()) {
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, retryAt, pending)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, retryAt, pending)
                } else {
                    alarms.setExact(AlarmManager.RTC_WAKEUP, retryAt, pending)
                }
                return false
            }
            prefs.edit().putLong(KEY_LAST_SHOWN, now).apply()
            return true
        }
    }

    private fun deferredRequestCode(action: String, prayerIndex: Int): Int = when (action) {
        NotificationScheduler.ACTION_REGULAR -> 4251
        NotificationScheduler.ACTION_ADHKAR -> 4252
        else -> 4253 + prayerIndex.coerceIn(0, 2)
    }

    private fun showRegularNotification(context: Context, manager: NotificationManager) {
        val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
        val slot = (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) / 3) % 3
        val (list, key, isVerse) = when (slot) {
            0 -> Triple(NotificationContent.verses, "verse_index", true)
            1 -> Triple(NotificationContent.hadiths, "hadith_index", false)
            else -> Triple(NotificationContent.adhkar, "dhikr_index", false)
        }
        val index = prefs.getInt(key, 0).mod(list.size)
        val raw = list[index]
        val body = if (isVerse) "﴿ $raw ﴾" else raw
        prefs.edit().putInt(key, (index + 1) % list.size).apply()
        showNotification(context, manager, 4300, null, body)
    }

    private fun showNotification(context: Context, manager: NotificationManager, id: Int, title: String?, body: String) {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            4400,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentPendingIntent)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
        if (!title.isNullOrBlank()) builder.setContentTitle(title)
        manager.notify(id, builder.build())
    }

    companion object {
        private const val CHANNEL_ID = "mishkat_reminders"
        private const val ACTION_DEFERRED = "com.abdorefvt.mishkat.ACTION_DEFERRED_REMINDER"
        private const val EXTRA_DEFERRED_ACTION = "deferred_reminder_action"
        private const val DISPATCH_PREFS = "mishkat_notification_dispatch"
        private const val KEY_NEXT_ALLOWED = "next_allowed_notification_at"
        private const val KEY_LAST_SHOWN = "last_notification_shown_at"
        private const val MINIMUM_GAP_MS = 5 * 60 * 1000L
        private val DISPATCH_LOCK = Any()
    }
}
