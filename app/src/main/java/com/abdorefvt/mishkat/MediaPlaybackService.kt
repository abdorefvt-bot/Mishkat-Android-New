package com.abdorefvt.mishkat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.net.URL

/** Keeps WebView audio alive in the background and displays the current recitation. */
class MediaPlaybackService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var isPlaying = false
    private var trackTitle = "تشغيل التلاوة"
    private var readerName = "مشكاة"
    private var readerImageUrl = ""
    @Volatile private var imageRequestUrl = ""

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mishkat:BackgroundAudio")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE_STATE -> isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, isPlaying)
            ACTION_UPDATE_METADATA -> {
                trackTitle = intent.getStringExtra(EXTRA_TRACK_TITLE)?.takeIf { it.isNotBlank() } ?: trackTitle
                readerName = intent.getStringExtra(EXTRA_READER_NAME)?.takeIf { it.isNotBlank() } ?: readerName
                val nextImage = intent.getStringExtra(EXTRA_READER_IMAGE).orEmpty()
                if (nextImage != readerImageUrl) {
                    readerImageUrl = nextImage
                    loadReaderImage(nextImage)
                }
            }
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        if (isPlaying) acquirePlaybackWakeLock() else releasePlaybackWakeLock()
        return START_NOT_STICKY
    }

    private fun loadReaderImage(imageUrl: String) {
        if (imageUrl.isBlank() || !imageUrl.startsWith("https://")) return
        imageRequestUrl = imageUrl
        Thread {
            try {
                val connection = URL(imageUrl).openConnection().apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val bitmap = connection.getInputStream().use { BitmapFactory.decodeStream(it) }
                if (bitmap != null && imageRequestUrl == imageUrl) {
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(bitmap))
                }
            } catch (_: Exception) { }
        }.start()
    }

    private fun acquirePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) lock.acquire()
    }

    private fun releasePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) lock.release()
    }

    private fun buildNotification(bitmap: android.graphics.Bitmap? = null): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, NOTIFICATION_REQUEST_CODE, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val description = "$trackTitle • $readerName"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(bitmap)
            .setContentTitle(trackTitle)
            .setContentText(readerName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(description))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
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
        const val ACTION_UPDATE_METADATA = "com.abdorefvt.mishkat.UPDATE_MEDIA_METADATA"
        const val EXTRA_IS_PLAYING = "is_playing"
        const val EXTRA_TRACK_TITLE = "track_title"
        const val EXTRA_READER_NAME = "reader_name"
        const val EXTRA_READER_IMAGE = "reader_image"
        private const val NOTIFICATION_REQUEST_CODE = 4102
    }
}
