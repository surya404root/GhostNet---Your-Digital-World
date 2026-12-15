package io.github.surya404root.ghostnet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps the process alive while GhostVault host mode is on. The listener itself lives in
 * [io.github.surya404root.ghostnet.net.GhostNode]; this service only provides the foreground
 * notification Android requires. Android limits "data sync" foreground services, so host mode
 * switches itself off after a few hours and the user can turn it on again.
 */
class HostService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable {
        (application as GhostNetApp).container.settings.setVaultHost(false)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle("GhostVault host is on")
            .setContentText("Authorized devices on your network can reach your vault.")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, MAX_RUN_MS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "GhostVault host", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private companion object {
        const val CHANNEL = "ghostvault_host"
        const val NOTIFICATION_ID = 1
        const val MAX_RUN_MS = 5L * 60 * 60 * 1000 + 30L * 60 * 1000
    }
}
