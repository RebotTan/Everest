package io.github.marckuku.listentime.book

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.marckuku.listentime.MainActivity
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.XmApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service (`mediaPlayback`) that keeps novel read-aloud running smoothly in the
 * background and on the lock screen with playback notification controls.
 */
class BookReadAloudService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val notificationManager: NotificationManager?
        get() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? XmApplication
        if (app == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val controller = app.bookReadAloud

        // Always enter foreground immediately to satisfy startForegroundService contract.
        enterForeground(buildNotification(controller.state.value))

        when (intent?.action) {
            ACTION_TOGGLE -> controller.togglePlayPause()
            ACTION_PREV_CHAPTER -> controller.previousChapter()
            ACTION_NEXT_CHAPTER -> controller.nextChapter()
            ACTION_STOP -> {
                controller.stop()
                stopServiceCleanly()
                return START_NOT_STICKY
            }
        }

        if (observerJob == null) {
            observerJob = scope.launch {
                controller.state.collect { st ->
                    if (!st.isActive) {
                        stopServiceCleanly()
                        return@collect
                    }
                    updateWakeLock(st.isSpeaking)
                    notificationManager?.notify(NOTIFICATION_ID, buildNotification(st))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as? XmApplication)?.bookReadAloud?.pause()
        stopServiceCleanly()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun enterForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun stopServiceCleanly() {
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val nm = notificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.book_tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(st: ReadAloudState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = st.bookName.ifBlank { getString(R.string.book_tts_title) }
        val statusSuffix = when (st.phase) {
            ReadAloudPhase.Loading -> getString(R.string.book_tts_loading)
            ReadAloudPhase.Paused -> getString(R.string.book_tts_paused)
            ReadAloudPhase.Error -> st.errorMessage ?: getString(R.string.book_tts_error)
            else -> null
        }
        val text = listOfNotNull(
            st.chapterTitle.takeIf { it.isNotBlank() },
            statusSuffix,
        ).joinToString(" · ").ifEmpty { getString(R.string.book_tts_title) }

        val toggleLabel = if (st.isSpeaking) {
            getString(R.string.book_tts_pause)
        } else {
            getString(R.string.book_tts_resume)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPi)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(st.isSpeaking)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.book_reader_prev_chapter), actionPendingIntent(ACTION_PREV_CHAPTER, 1))
            .addAction(0, toggleLabel, actionPendingIntent(ACTION_TOGGLE, 2))
            .addAction(0, getString(R.string.book_reader_next_chapter), actionPendingIntent(ACTION_NEXT_CHAPTER, 3))
            .addAction(0, getString(R.string.book_tts_stop), actionPendingIntent(ACTION_STOP, 4))
            .build()
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, BookReadAloudService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun updateWakeLock(shouldHold: Boolean) {
        if (shouldHold) {
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                ?.apply { setReferenceCounted(false) }
                ?.also { wakeLock = it }
            if (lock != null && !lock.isHeld) {
                runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock ->
            if (lock.isHeld) runCatching { lock.release() }
        }
    }

    companion object {
        private const val CHANNEL_ID = "book_read_aloud"
        private const val NOTIFICATION_ID = 4202
        private const val WAKE_LOCK_TAG = "ListenTime:BookReadAloud"
        private const val WAKE_LOCK_TIMEOUT_MS = 120 * 60 * 1000L

        private const val ACTION_TOGGLE = "io.github.marckuku.listentime.book.tts.TOGGLE"
        private const val ACTION_PREV_CHAPTER = "io.github.marckuku.listentime.book.tts.PREV_CHAPTER"
        private const val ACTION_NEXT_CHAPTER = "io.github.marckuku.listentime.book.tts.NEXT_CHAPTER"
        private const val ACTION_STOP = "io.github.marckuku.listentime.book.tts.STOP"

        fun start(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, BookReadAloudService::class.java)
            runCatching { ContextCompat.startForegroundService(appCtx, intent) }
        }
    }
}
