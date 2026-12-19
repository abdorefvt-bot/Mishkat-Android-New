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

class MediaPlaybackService : Service() {
    private lateinit var session: MediaSessionCompat
    private var playing = false
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mishkat:AudioPlayback")
        session = MediaSessionCompat(this, "MishkatPlayback").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    playing = true
                    acquirePlaybackWakeLock()
                    updateState()
                    sendMediaCommand(ACTION_PLAY)
                }
                override fun onPause() {
                    playing = false
                    releasePlaybackWakeLock()
                    updateState()
                    sendMediaCommand(ACTION_PAUSE)
                }
                override fun onStop() {
                    playing = false
                    releasePlaybackWakeLock()
                    sendMediaCommand(ACTION_STOP)
                    updateState()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            })
            setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS)
            setMetadata(MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "تلاوة القرآن الكريم")
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "مشغل القرآن")
                .build())
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> { playing = true; acquirePlaybackWakeLock(); startForeground(NOTIFICATION_ID, buildNotification()); updateState(); sendMediaCommand(ACTION_PLAY) }
            ACTION_PAUSE -> { playing = false; releasePlaybackWakeLock(); updateState(); startForeground(NOTIFICATION_ID, buildNotification()); sendMediaCommand(ACTION_PAUSE) }
            ACTION_STOP -> { playing = false; releasePlaybackWakeLock(); sendMediaCommand(ACTION_STOP); updateState(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
            else -> { playing = true; acquirePlaybackWakeLock(); startForeground(NOTIFICATION_ID, buildNotification()); updateState() }
        }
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

    private fun sendMediaCommand(action: String) {
        sendBroadcast(Intent(ACTION_MEDIA_COMMAND).setPackage(packageName).putExtra(EXTRA_COMMAND, action))
    }

    private fun updateState() {
        session.setPlaybackState(PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP)
            .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED, 0L, if (playing) 1f else 0f)
            .build())
        session.isActive = true
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val activityIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val playPause = servicePendingIntent(if (playing) ACTION_PAUSE else ACTION_PLAY, 1)
        val stop = servicePendingIntent(ACTION_STOP, 2)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("تلاوة القرآن الكريم")
            .setContentText("مشغل القرآن")
            .setContentIntent(activityIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "إيقاف مؤقت" else "تشغيل", playPause)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", stop)
            .setStyle(MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1))
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int) =
        PendingIntent.getService(this, requestCode, Intent(this, MediaPlaybackService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تشغيل التلاوة", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "التحكم في تشغيل التلاوة أثناء استخدام تطبيقات أخرى"
                })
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
        if (::session.isInitialized) { session.isActive = false; session.release() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PLAY = "com.abdorefvt.mishkat.PLAY"
        const val ACTION_PAUSE = "com.abdorefvt.mishkat.PAUSE"
        const val ACTION_STOP = "com.abdorefvt.mishkat.STOP"
        const val ACTION_MEDIA_COMMAND = "com.abdorefvt.mishkat.MEDIA_COMMAND"
        const val EXTRA_COMMAND = "command"
        const val CHANNEL_ID = "mishkat_media"
        const val NOTIFICATION_ID = 4101
    }
}
