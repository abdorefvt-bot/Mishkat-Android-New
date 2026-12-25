package com.abdorefvt.mishkat

import android.Manifest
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
        val action = intent?.action ?: return
        when (action) {
            NotificationScheduler.ACTION_REGULAR -> {
                NotificationScheduler.scheduleRegular(context)
                deliver(context, NotificationCoordinator.TYPE_REGULAR, false, -1)
            }
            NotificationScheduler.ACTION_PRAYER_REMINDER -> {
                val index = intent.getIntExtra(NotificationScheduler.EXTRA_PRAYER_INDEX, -1)
                NotificationScheduler.schedulePrayerReminder(context, index)
                deliver(context, null, true, index)
            }
            NotificationScheduler.ACTION_FRIDAY_REMINDER -> {
                NotificationScheduler.scheduleFridayReminder(context)
                deliver(context, null, true, 3)
            }
            ACTION_DEFERRED -> {
                val type = intent.getIntExtra(EXTRA_TYPE, -1)
                val fixed = intent.getBooleanExtra(EXTRA_FIXED, false)
                val index = intent.getIntExtra(EXTRA_INDEX, -1)
                deliver(context, type.takeIf { it >= 0 }, fixed, index)
            }
            NotificationScheduler.ACTION_ADHKAR -> NotificationScheduler.cancelLegacyAdhkarAlarm(context)
        }
    }

    private fun deliver(context: Context, type: Int?, fixed: Boolean, index: Int) {
        if (!NotificationContent.isReady) return
        if (!NotificationCoordinator.acquireSlot(context, fixed)) {
            NotificationCoordinator.scheduleDeferred(context, type, fixed, index)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تذكيرات مشكاة", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        if (fixed) {
            val body = if (index == 3) "لا تنسَ قراءة سورة الكهف، فهي نورٌ بين الجمعتين." else "لا تنسَ تسجيل صلواتك."
            showNotification(context, manager, 4310 + index, null, body)
        } else {
            showRegularNotification(context, manager)
        }
    }

    private fun showRegularNotification(context: Context, manager: NotificationManager) {
        val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
        val type = prefs.getInt(NotificationCoordinator.KEY_NEXT_TYPE, NotificationCoordinator.TYPE_VERSE)
        val (list, key, bodyFor) = when (type) {
            NotificationCoordinator.TYPE_VERSE -> Triple(NotificationContent.verses, "verse_index") { raw: String -> "﴿$raw﴾" }
            NotificationCoordinator.TYPE_HADITH -> Triple(NotificationContent.hadiths, "hadith_index") { raw: String -> "قال رسول الله ﷺ\n$raw" }
            else -> Triple(NotificationContent.adhkar, "dhikr_index") { raw: String -> raw }
        }
        val index = prefs.getInt(key, 0).mod(list.size)
        val body = bodyFor(list[index])
        prefs.edit()
            .putInt(key, (index + 1) % list.size)
            .putInt(NotificationCoordinator.KEY_NEXT_TYPE, (type + 1) % 3)
            .apply()
        showNotification(context, manager, 4300, null, body)
    }

    private fun showNotification(context: Context, manager: NotificationManager, id: Int, title: String?, body: String) {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context, 4400, openAppIntent,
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
        const val ACTION_DEFERRED = "com.abdorefvt.mishkat.ACTION_DEFERRED_REMINDER"
        const val EXTRA_TYPE = "deferred_type"
        const val EXTRA_FIXED = "deferred_fixed"
        const val EXTRA_INDEX = "deferred_index"
    }
}
