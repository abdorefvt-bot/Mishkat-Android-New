package com.abdorefvt.mishkat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

/** Keeps WebView audio alive in the background and displays the current recitation. */
class MediaPlaybackService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var isPlaying = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mishkat:BackgroundAudio")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UPDATE_STATE) {
            isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, isPlaying)
        }

        if (!isPlaying) {
            releasePlaybackWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        // The foreground notification exists only while audio is actually playing.
        startForeground(NOTIFICATION_ID, buildNotification())
        acquirePlaybackWakeLock()
        return START_NOT_STICKY
    }

    private fun acquirePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) lock.acquire()
    }

    private fun releasePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) lock.release()
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, NOTIFICATION_REQUEST_CODE, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("مشكاة")
            .setContentText("التلاوة تعمل في الخلفية")
            .setContentIntent(contentIntent)
            .setColor(android.graphics.Color.rgb(110, 32, 51))
            .setColorized(true)
            .setShowWhen(false)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تشغيل التلاوة في الخلفية", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "إبقاء التلاوة مستمرة أثناء استخدام تطبيقات أخرى"
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        releasePlaybackWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releasePlaybackWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "mishkat_background_audio_v2"
        const val NOTIFICATION_ID = 4101
        const val ACTION_UPDATE_STATE = "com.abdorefvt.mishkat.UPDATE_MEDIA_STATE"
        const val EXTRA_IS_PLAYING = "is_playing"
        private const val NOTIFICATION_REQUEST_CODE = 4102
    }
}
