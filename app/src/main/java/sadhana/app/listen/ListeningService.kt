package sadhana.app.listen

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import sadhana.app.MainActivity
import sadhana.app.R
import sadhana.app.SadhanaApp
import sadhana.core.audio.Ambience
import java.text.DateFormat
import java.util.Date

/**
 * Keeps the Listening Room playing with the screen off: a foreground "media playback" service
 * with a notification (what is playing, when the timer ends, a Stop button) and a partial wake
 * lock. It stops itself when the player stops.
 */
class ListeningService : LifecycleService() {
    private var wakeLock: PowerManager.WakeLock? = null
    private val player get() = (application as SadhanaApp).listening

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Listening Room", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) { player.stop(); return START_NOT_STICKY }
        val st = player.state.value
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(st), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (st == null) { stopSelf(); return START_NOT_STICKY }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sadhana:listening")
                .apply { acquire(4 * 60 * 60 * 1000L) }
            lifecycleScope.launch {
                player.state.collectLatest { s ->
                    if (s == null) {
                        ServiceCompat.stopForeground(this@ListeningService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (s.scaleLabel != null) {
                        // Android drops rapid notification updates when skipping through presets.
                        delay(300)
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(s))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun build(st: ListeningPlayer.State?): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, ListeningService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN, "listen"), PendingIntent.FLAG_IMMUTABLE)
        val parts = mutableListOf<String>()
        st?.scaleLabel?.let { parts += it }
        if (st != null && st.ambience != Ambience.NONE) parts += "with ${st.ambience.label.lowercase()}"
        st?.endsAt?.let { parts += "stops at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(st?.let { it.preset.title(it.options.arrangement, it.options.mehfil, it.options.mehfilVersion) } ?: "Listening Room")
            .setContentText(if (parts.isEmpty()) "Listening Room" else "Listening Room · " + parts.joinToString(", "))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Stop", stop)
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0))
            .build()
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "listening"
        const val NOTIFICATION_ID = 2
        const val ACTION_STOP = "stop"
    }
}
