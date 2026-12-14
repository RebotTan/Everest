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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.marckuku.listentime.MainActivity
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.XmApplication
import io.github.marckuku.listentime.core.book.BookCacheStatus
import io.github.marckuku.listentime.core.book.BookCacheTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight foreground service (`dataSync`) that keeps explicit book-chapter caching running
 * smoothly when the app moves to the background or the screen turns off, showing a silent
 * progress notification with Pause/Resume and Cancel actions.
 */
class BookCacheService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotifyMs: Long = 0L
    private var lastAnyRunning: Boolean? = null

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
        val downloader = app.books.cacheDownloader

        // Always enter foreground first to satisfy startForegroundService contract before acting.
        val initialActive = downloader.tasks.value.values.filter { it.isActive }
        enterForeground(buildNotification(initialActive))

        when (intent?.action) {
            ACTION_PAUSE_ALL -> downloader.pauseAll()
            ACTION_RESUME_ALL -> downloader.resumeAll()
            ACTION_CANCEL_ALL -> {
                downloader.cancelAll()
                stopServiceCleanly()
                return START_NOT_STICKY
            }
        }

        if (observerJob == null) {
            observerJob = scope.launch {
                downloader.tasks.collect { map ->
                    val active = map.values.filter { it.isActive }
                    if (active.isEmpty()) {
                        stopServiceCleanly()
                        return@collect
                    }
                    val anyRunning = active.any { it.status == BookCacheStatus.Running }
                    updateWakeLock(anyRunning)
                    val now = SystemClock.elapsedRealtime()
                    val stateChanged = lastAnyRunning != anyRunning
                    if (stateChanged || now - lastNotifyMs >= NOTIFY_THROTTLE_MS) {
                        lastNotifyMs = now
                        lastAnyRunning = anyRunning
                        notificationManager?.notify(NOTIFICATION_ID, buildNotification(active))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as? XmApplication)?.books?.cacheDownloader?.pauseAll()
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
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun stopServiceCleanly() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val manager = notificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.book_cache_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(active: List<BookCacheTask>): Notification {
        val total = active.sumOf { it.totalTarget }.coerceAtLeast(1)
        val completed = active.sumOf { it.completed }.coerceIn(0, total)
        val anyRunning = active.any { it.status == BookCacheStatus.Running }

        val title = when (active.size) {
            0 -> getString(R.string.book_cache_title)
            1 -> active.first().bookName
            else -> getString(R.string.book_cache_notif_multi, active.size)
        }
        val text = if (anyRunning) {
            getString(R.string.book_cache_running, completed, total)
        } else {
            getString(R.string.book_cache_paused, completed, total)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleAction = if (anyRunning) ACTION_PAUSE_ALL else ACTION_RESUME_ALL
        val toggleLabel = getString(if (anyRunning) R.string.action_pause else R.string.action_resume)
        val togglePending = serviceActionIntent(1, toggleAction)
        val cancelPending = serviceActionIntent(2, ACTION_CANCEL_ALL)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent)
            .setProgress(total, completed, active.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, toggleLabel, togglePending)
            .addAction(0, getString(R.string.action_cancel), cancelPending)
            .build()
    }

    private fun serviceActionIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, BookCacheService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun updateWakeLock(running: Boolean) {
        if (!running) {
            releaseWakeLock()
            return
        }
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            ?.apply { setReferenceCounted(false) }
            ?.also { wakeLock = it }
            ?: return
        runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        runCatching { if (lock.isHeld) lock.release() }
    }

    companion object {
        private const val CHANNEL_ID = "book_cache"
        private const val NOTIFICATION_ID = 4102
        private const val NOTIFY_THROTTLE_MS = 500L
        private const val WAKE_LOCK_TAG = "ListenTime:BookCache"
        private const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L

        private const val ACTION_START = "io.github.marckuku.listentime.book.CACHE_START"
        private const val ACTION_PAUSE_ALL = "io.github.marckuku.listentime.book.CACHE_PAUSE_ALL"
        private const val ACTION_RESUME_ALL = "io.github.marckuku.listentime.book.CACHE_RESUME_ALL"
        private const val ACTION_CANCEL_ALL = "io.github.marckuku.listentime.book.CACHE_CANCEL_ALL"

        fun start(context: Context) {
            val intent = Intent(context, BookCacheService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context.applicationContext, intent) }
        }
    }
}
