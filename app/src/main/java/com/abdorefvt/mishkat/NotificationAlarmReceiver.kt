package com.abdorefvt.mishkat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class NotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        val prayerIndex = intent?.getIntExtra(NotificationScheduler.EXTRA_PRAYER_INDEX, -1) ?: -1

        when (action) {
            NotificationScheduler.ACTION_ADHKAR -> NotificationScheduler.scheduleAdhkar(context)
            NotificationScheduler.ACTION_PRAYER_REMINDER -> NotificationScheduler.schedulePrayerReminder(context, prayerIndex)
            else -> NotificationScheduler.scheduleRegular(context)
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
            NotificationScheduler.ACTION_ADHKAR -> {
                val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
                val index = prefs.getInt("dhikr_index", 0).mod(NotificationContent.adhkar.size)
                val dhikr = NotificationContent.adhkar[index]
                prefs.edit().putInt("dhikr_index", (index + 1) % NotificationContent.adhkar.size).apply()
                showNotification(context, manager, 4301, null, dhikr)
            }
            else -> showRegularNotification(context, manager)
        }
    }

    private fun showRegularNotification(context: Context, manager: NotificationManager) {
        val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
        val slot = (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) / 2) % 2
        val (list, key) = if (slot == 0) {
            Pair(NotificationContent.verses, "verse_index")
        } else {
            Pair(NotificationContent.hadiths, "hadith_index")
        }
        val index = prefs.getInt(key, 0).mod(list.size)
        val raw = list[index]
        val title: String? = if (slot == 0) null else "قال رسول الله صلى الله عليه وسلم"
        val body = if (slot == 0) "﴿ $raw ﴾" else "«$raw»"
        prefs.edit().putInt(key, (index + 1) % list.size).apply()
        showNotification(context, manager, 4300, title, body)
    }

    private fun showNotification(context: Context, manager: NotificationManager, id: Int, title: String?, body: String) {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
        if (!title.isNullOrBlank()) builder.setContentTitle(title)
        manager.notify(id, builder.build())
    }

    companion object {
        private const val CHANNEL_ID = "mishkat_reminders"
    }
}
