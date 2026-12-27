package com.abdorefvt.mishkat

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object NotificationScheduler {
    private const val REGULAR_REQUEST_CODE = 4201
    private const val LEGACY_ADHKAR_REQUEST_CODE = 4202
    private const val FRIDAY_REQUEST_CODE = 4220
    private val PRAYER_REQUEST_CODES = intArrayOf(4210, 4211, 4212)
    private val LEGACY_DEFERRED_REQUEST_CODES = intArrayOf(4251, 4252, 4253, 4254, 4255)
    private val PRAYER_TIMES = arrayOf(intArrayOf(10, 30), intArrayOf(16, 30), intArrayOf(21, 30))

    fun scheduleAll(context: Context) {
        if (!NotificationContent.isReady) return
        // Remove alarms left by older scheduler implementations before installing
        // the single current schedule. In particular, old deferred reminders used
        // request codes 4251..4255 and could fire long after their original slot.
        cancelLegacyRegularAlarm(context)
        cancelLegacyAdhkarAlarm(context)
        cancelLegacyDeferredAlarms(context)
        scheduleRegular(context)
        schedulePrayerReminders(context)
        scheduleFridayReminder(context)
    }

    fun schedule(context: Context) = scheduleAll(context)

    fun scheduleRegular(context: Context) {
        val legacy = PendingIntent.getBroadcast(context, REGULAR_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (legacy != null) {
            context.getSystemService(AlarmManager::class.java).cancel(legacy)
            legacy.cancel()
        }
        val next = Calendar.getInstance().apply {
            set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            val nextEvenHour = ((get(Calendar.HOUR_OF_DAY) / 3) + 1) * 3
            if (nextEvenHour >= 24) { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0) }
            else set(Calendar.HOUR_OF_DAY, nextEvenHour)
        }.timeInMillis
        scheduleAlarm(context, REGULAR_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_REGULAR), next)
    }

    private fun cancelLegacyRegularAlarm(context: Context) {
        val pending = PendingIntent.getBroadcast(context, REGULAR_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (pending != null) {
            context.getSystemService(AlarmManager::class.java).cancel(pending)
            pending.cancel()
        }
    }

    private fun cancelLegacyDeferredAlarms(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        for (requestCode in LEGACY_DEFERRED_REQUEST_CODES) {
            val pending = PendingIntent.getBroadcast(context, requestCode,
                Intent(context, NotificationAlarmReceiver::class.java)
                    .setAction(NotificationAlarmReceiver.ACTION_DEFERRED),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pending != null) {
                alarms.cancel(pending)
                pending.cancel()
            }
        }
    }

    fun cancelLegacyAdhkarAlarm(context: Context) {
        val pending = PendingIntent.getBroadcast(context, LEGACY_ADHKAR_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_ADHKAR),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (pending != null) {
            context.getSystemService(AlarmManager::class.java).cancel(pending); pending.cancel()
        }
    }

    fun schedulePrayerReminders(context: Context) {
        PRAYER_TIMES.indices.forEach { schedulePrayerReminder(context, it) }
    }

    fun schedulePrayerReminder(context: Context, index: Int) {
        if (index !in PRAYER_TIMES.indices) return
        val (hour, minute) = PRAYER_TIMES[index]
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        scheduleAlarm(context, PRAYER_REQUEST_CODES[index],
            Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_PRAYER_REMINDER)
                .putExtra(EXTRA_PRAYER_INDEX, index), next)
    }

    fun scheduleFridayReminder(context: Context) {
        val next = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.FRIDAY)
            set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.WEEK_OF_YEAR, 1)
        }.timeInMillis
        scheduleAlarm(context, FRIDAY_REQUEST_CODE,
            Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_FRIDAY_REMINDER), next)
    }

    private fun scheduleAlarm(context: Context, requestCode: Int, intent: Intent, triggerAt: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarms.cancel(pending)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarms.canScheduleExactAlarms())
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        else alarms.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    const val ACTION_REGULAR = "com.abdorefvt.mishkat.ACTION_REGULAR_REMINDER"
    const val ACTION_ADHKAR = "com.abdorefvt.mishkat.ACTION_ADHKAR_REMINDER"
    const val ACTION_PRAYER_REMINDER = "com.abdorefvt.mishkat.ACTION_PRAYER_REMINDER"
    const val ACTION_FRIDAY_REMINDER = "com.abdorefvt.mishkat.ACTION_FRIDAY_REMINDER"
    const val EXTRA_PRAYER_INDEX = "prayer_reminder_index"
}
