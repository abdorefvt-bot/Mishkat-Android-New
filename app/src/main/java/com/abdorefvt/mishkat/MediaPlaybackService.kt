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
import androidx.media.app.NotificationCompat.MediaStyle
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * Keeps WebView audio alive in the background and exposes native media controls.
 * Android's media session supplies the system seek bar and playback actions.
 */
class MediaPlaybackService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSessionCompat? = null
    private var isPlaying = false
    private var durationMs = 0L
    private var positionMs = 0L

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mishkat:BackgroundAudio")
        mediaSession = MediaSessionCompat(this, "MishkatPlayback").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = sendControl(ACTION_CONTROL_TOGGLE)
                override fun onPause() = sendControl(ACTION_CONTROL_TOGGLE)
                override fun onSeekTo(pos: Long) { sendControl(ACTION_CONTROL_SEEK, pos) }
            })
            isActive = true
        }
        updateMediaSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONTROL_TOGGLE -> sendControl(ACTION_CONTROL_TOGGLE)
            ACTION_CONTROL_SEEK -> sendControl(ACTION_CONTROL_SEEK, intent.getLongExtra(EXTRA_POSITION, 0L))
            ACTION_UPDATE_STATE -> {
                isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, isPlaying)
                positionMs = intent.getLongExtra(EXTRA_POSITION, positionMs).coerceAtLeast(0L)
                durationMs = intent.getLongExtra(EXTRA_DURATION, durationMs).coerceAtLeast(0L)
            }
        }
        updateMediaSession()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (isPlaying) acquirePlaybackWakeLock() else releasePlaybackWakeLock()
        return START_NOT_STICKY
    }

    private fun sendControl(action: String, position: Long? = null) {
        val control = Intent(ACTION_MEDIA_CONTROL).setPackage(packageName)
            .putExtra(EXTRA_CONTROL_ACTION, action)
        if (position != null) control.putExtra(EXTRA_POSITION, position)
        sendBroadcast(control)
    }

    private fun updateMediaSession() {
        val session = mediaSession ?: return
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "تشغيل التلاوة")
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "مشكاة")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
                .build()
        )
        val actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SEEK_TO
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(
                    if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    positionMs,
                    if (isPlaying) 1f else 0f
                )
                .build()
        )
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
        val returnToAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_RESTORE_POSITION, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this, NOTIFICATION_REQUEST_CODE, returnToAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this, TOGGLE_REQUEST_CODE,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_CONTROL_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleAction = NotificationCompat.Action.Builder(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (isPlaying) "إيقاف مؤقت" else "تشغيل",
            toggleIntent
        ).build()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mishkat")
            .setContentText("تشغيل التلاوة في الخلفية")
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(toggleAction)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0)
            )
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
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "mishkat_background_audio_v2"
        const val NOTIFICATION_ID = 4101
        const val ACTION_UPDATE_STATE = "com.abdorefvt.mishkat.UPDATE_MEDIA_STATE"
        const val ACTION_MEDIA_CONTROL = "com.abdorefvt.mishkat.MEDIA_CONTROL"
        const val ACTION_CONTROL_TOGGLE = "com.abdorefvt.mishkat.CONTROL_TOGGLE"
        const val ACTION_CONTROL_SEEK = "com.abdorefvt.mishkat.CONTROL_SEEK"
        const val EXTRA_CONTROL_ACTION = "control_action"
        const val EXTRA_IS_PLAYING = "is_playing"
        const val EXTRA_POSITION = "position_ms"
        const val EXTRA_DURATION = "duration_ms"
        private const val NOTIFICATION_REQUEST_CODE = 4102
        private const val TOGGLE_REQUEST_CODE = 4103
    }
}
