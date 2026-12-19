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
        // Every alarm schedules the next two-hour slot, including when notifications are disabled.
        NotificationScheduler.schedule(context)

        if (!NotificationContent.isReady) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
        val slot = (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) / 2) % 3
        val (list, key, prefix) = when (slot) {
            0 -> Triple(NotificationContent.verses, "verse_index", "")
            1 -> Triple(NotificationContent.adhkar, "dhikr_index", "")
            else -> Triple(NotificationContent.hadiths, "hadith_index", "قال رسول الله صلى الله عليه وسلم ")
        }
        val index = prefs.getInt(key, 0).mod(list.size)
        val raw = list[index]
        val isVerse = slot == 0
        val isHadith = slot == 2
        val title: String? = when {
            isHadith -> "قال رسول الله صلى الله عليه وسلم"
            else -> null
        }
        val body = when {
            isVerse -> "﴿ $raw ﴾"
            isHadith -> "«$raw»"
            else -> raw
        }
        val expandedText = if (isHadith) "$title\\n$body" else body
        prefs.edit().putInt(key, (index + 1) % list.size).apply()

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تذكيرات مشكاة", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        manager.notify(
            4300,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
                .setAutoCancel(true)
                .build()
        )
    }

    companion object { private const val CHANNEL_ID = "mishkat_reminders" }
}
