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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Keeps the download server and downloads alive in the background, with a persistent notification. */
class FetchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        DownloadEngine.init(this)
        if (server == null) {
            server = LocalServer(this, Prefs.secret(this)).also { it.start(5000, false) }
            _running.value = true
        }
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        _running.value = false
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Hilal Fetch server", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Hilal Fetch")
            .setContentText("Accepting downloads from Firefox on port $SERVER_PORT")
            .setOngoing(true)
            .build()

    companion object {
        const val ACTION_STOP = "app.hilal.fetch.STOP"
        private const val CHANNEL_ID = "hilal_fetch_server"
        private const val NOTIF_ID = 1

        private var server: LocalServer? = null
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        fun start(ctx: Context) = androidx.core.content.ContextCompat.startForegroundService(
            ctx, Intent(ctx, FetchService::class.java)
        )

        fun stop(ctx: Context) = ctx.startService(
            Intent(ctx, FetchService::class.java).setAction(ACTION_STOP)
        )
    }
}
