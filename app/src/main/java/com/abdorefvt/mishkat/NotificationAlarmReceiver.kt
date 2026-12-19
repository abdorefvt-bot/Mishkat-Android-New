package com.abdorefvt.mishkat

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class NotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!NotificationContent.isReady) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val prefs = context.getSharedPreferences("mishkat_rotation", Context.MODE_PRIVATE)
        val slot = (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) / 2) % 3
        val (kind, list, key, prefix) = when (slot) {
            0 -> Quad("verse", NotificationContent.verses, "verse_index", "")
            1 -> Quad("dhikr", NotificationContent.adhkar, "dhikr_index", "")
            else -> Quad("hadith", NotificationContent.hadiths, "hadith_index", "قال رسول الله صلى الله عليه وسلم ")
        }
        val index = prefs.getInt(key, 0).mod(list.size)
        val body = prefix + list[index]
        prefs.edit().putInt(key, (index + 1) % list.size).apply()

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "تذكيرات مشكاة", NotificationManager.IMPORTANCE_DEFAULT))
        }
        manager.notify(4300 + slot, NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(" ")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build())
    }

    private data class Quad(val kind: String, val list: List<String>, val key: String, val prefix: String)

    companion object { private const val CHANNEL_ID = "mishkat_reminders" }
}
