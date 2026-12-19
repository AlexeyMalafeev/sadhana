package sadhana.app.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import sadhana.app.MainActivity
import sadhana.app.R
import sadhana.app.SadhanaApp
import sadhana.app.ui.describe

/**
 * Keeps the practice running with the screen off: a foreground "media playback" service with a
 * countdown notification and pause / skip buttons, plus a partial wake lock.
 */
class SessionService : LifecycleService() {
    private var wakeLock: PowerManager.WakeLock? = null
    private val controller get() = (application as SadhanaApp).controller

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Practice", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> begin()
            ACTION_PAUSE -> controller.togglePause()
            ACTION_SKIP -> controller.skip()
            ACTION_STOP -> controller.stop()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build("Starting…", "", 0L, false),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sadhana:practice")
                .apply { acquire(3 * 60 * 60 * 1000L) }
        }
        lifecycleScope.launch {
            var lastKey = ""
            controller.state.collectLatest { st ->
                if (st == null) return@collectLatest
                val (title, text) = describe(st)
                // Rebuild only when something visible changes; the chronometer counts down by itself.
                val key = "$title|$text|${st.paused}|${st.remainingMs / 5000}"
                if (key == lastKey) return@collectLatest
                lastKey = key
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, build(title, text, st.remainingMs, st.paused, st.plan.free))
            }
        }
    }

    private fun build(title: String, text: String, remainingMs: Long, paused: Boolean, free: Boolean = false): Notification {
        fun action(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, SessionService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .apply {
                if (!paused && remainingMs > 0) {
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                    setWhen(System.currentTimeMillis() + remainingMs)
                    setShowWhen(true)
                }
            }
            .addAction(0, if (paused) "Resume" else "Pause", action(ACTION_PAUSE))
            .apply { if (!free) addAction(0, "Skip", action(ACTION_SKIP)) }
            .addAction(0, "End", action(ACTION_STOP))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0, 1))
            .build()
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "practice"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "start"
        const val ACTION_PAUSE = "pause"
        const val ACTION_SKIP = "skip"
        const val ACTION_STOP = "stop"
    }
}
