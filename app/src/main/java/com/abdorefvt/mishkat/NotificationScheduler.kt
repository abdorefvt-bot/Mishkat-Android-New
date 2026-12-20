package com.abdorefvt.mishkat

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object NotificationScheduler {
    private const val REGULAR_REQUEST_CODE = 4201
    private const val ADHKAR_REQUEST_CODE = 4202
    private val PRAYER_REQUEST_CODES = intArrayOf(4210, 4211, 4212)
    private val PRAYER_TIMES = arrayOf(
        intArrayOf(10, 30),
        intArrayOf(15, 30),
        intArrayOf(20, 30)
    )

    fun scheduleAll(context: Context) {
        if (!NotificationContent.isReady) return
        scheduleRegular(context)
        scheduleAdhkar(context)
        schedulePrayerReminders(context)
    }

    fun schedule(context: Context) = scheduleAll(context)

    fun scheduleRegular(context: Context) {
        // Remove the previous version's action-less alarm so it cannot duplicate a reminder after update.
        val legacyPending = PendingIntent.getBroadcast(
            context,
            REGULAR_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (legacyPending != null) {
            context.getSystemService(AlarmManager::class.java).cancel(legacyPending)
            legacyPending.cancel()
        }

        val next = Calendar.getInstance().apply {
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val nextEvenHour = ((get(Calendar.HOUR_OF_DAY) / 2) + 1) * 2
            if (nextEvenHour >= 24) {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
            } else {
                set(Calendar.HOUR_OF_DAY, nextEvenHour)
            }
        }.timeInMillis
        scheduleAlarm(context, REGULAR_REQUEST_CODE, Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_REGULAR), next)
    }

    fun scheduleAdhkar(context: Context) {
        val next = Calendar.getInstance().apply {
            // Keep adhkar 15 minutes past the hour to avoid colliding with
            // the even-hour verse/hadith reminders and half-hour prayer reminders.
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val nextThreeHour = ((get(Calendar.HOUR_OF_DAY) / 3) + 1) * 3
            if (nextThreeHour >= 24) {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
            } else {
                set(Calendar.HOUR_OF_DAY, nextThreeHour)
            }
        }.timeInMillis
        scheduleAlarm(context, ADHKAR_REQUEST_CODE, Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_ADHKAR), next)
    }

    fun schedulePrayerReminders(context: Context) {
        PRAYER_TIMES.indices.forEach { schedulePrayerReminder(context, it) }
    }

    fun schedulePrayerReminder(context: Context, index: Int) {
        if (index !in PRAYER_TIMES.indices) return
        val (hour, minute) = PRAYER_TIMES[index]
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val intent = Intent(context, NotificationAlarmReceiver::class.java)
            .setAction(ACTION_PRAYER_REMINDER)
            .putExtra(EXTRA_PRAYER_INDEX, index)
        scheduleAlarm(context, PRAYER_REQUEST_CODES[index], intent, next)
    }

    private fun scheduleAlarm(context: Context, requestCode: Int, intent: Intent, triggerAt: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pending)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    const val ACTION_REGULAR = "com.abdorefvt.mishkat.ACTION_REGULAR_REMINDER"
    const val ACTION_ADHKAR = "com.abdorefvt.mishkat.ACTION_ADHKAR_REMINDER"
    const val ACTION_PRAYER_REMINDER = "com.abdorefvt.mishkat.ACTION_PRAYER_REMINDER"
    const val EXTRA_PRAYER_INDEX = "prayer_reminder_index"
}
