package app.hilal.fetch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** Keeps aria2 alive in the background with a persistent notification. */
class FetchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        Aria2Engine.start(this, Prefs.secret(this))
        return START_STICKY
    }

    override fun onDestroy() {
        Aria2Engine.stop()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Hilal Fetch engine", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Hilal Fetch")
            .setContentText("Downloads engine is running on port ${Aria2Engine.PORT}")
            .setOngoing(true)
            .build()

    companion object {
        const val ACTION_STOP = "app.hilal.fetch.STOP"
        private const val CHANNEL_ID = "hilal_fetch_engine"
        private const val NOTIF_ID = 1

        fun start(ctx: Context) = androidx.core.content.ContextCompat.startForegroundService(
            ctx, Intent(ctx, FetchService::class.java)
        )

        fun stop(ctx: Context) = ctx.startService(
            Intent(ctx, FetchService::class.java).setAction(ACTION_STOP)
        )
    }
}
