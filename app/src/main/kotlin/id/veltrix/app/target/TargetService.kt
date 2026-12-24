package id.veltrix.app.target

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
import id.veltrix.app.R
import id.veltrix.app.core.AppLog
import id.veltrix.app.ui.TargetActivity

private const val CHANNEL = "target"
private const val ALERTS = "requests"
private const val ID = 1
private const val ALERT_ID = 2

/** Keeps the target server alive and visible while Target Mode is on. */
class TargetService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> {
                foreground(false)
                TargetController.hub(this).serviceStarted(this)
            }
            STOP_SESSION -> TargetController.hub(this).stopSession()
            DISABLE -> TargetController.hub(this).disable()
            PROJECTION -> {
                val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra("data", Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra("data")
                // The mediaProjection service type is only legal after consent, and required before use.
                if (data != null) foreground(true)
                TargetController.hub(this).projectionResult(intent.getIntExtra("code", 0), data)
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    fun foreground(projecting: Boolean) {
        var type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        if (projecting) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        try {
            startForeground(ID, notification(projecting), type)
        } catch (e: RuntimeException) {
            AppLog.add("foreground service refused: ${e.javaClass.simpleName}")
        }
    }

    fun refresh(projecting: Boolean) = getSystemService(NotificationManager::class.java).notify(ID, notification(projecting))

    private fun action(name: String) = PendingIntent.getService(this, name.hashCode(),
        Intent(this, TargetService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(projecting: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_target), NotificationManager.IMPORTANCE_LOW))
        val name = TargetController.hub(this).status.connectedName
        val text = when {
            projecting && name != null -> getString(R.string.notify_streaming, name)
            name != null -> getString(R.string.notify_connected, name)
            else -> getString(R.string.notify_waiting)
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, TargetActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.target_mode))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
        if (name != null) builder.addAction(Notification.Action.Builder(null, getString(R.string.stop_session), action(STOP_SESSION)).build())
        builder.addAction(Notification.Action.Builder(null, getString(R.string.disable_target), action(DISABLE)).build())
        return builder.build()
    }

    /** High-priority prompt for pairing or screen consent when the app is not in front. */
    fun alert(text: String, intent: Intent) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(ALERTS, getString(R.string.channel_requests), NotificationManager.IMPORTANCE_HIGH))
        val tap = PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(ALERT_ID, Notification.Builder(this, ALERTS)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.target_mode))
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build())
    }

    fun clearAlert() = getSystemService(NotificationManager::class.java).cancel(ALERT_ID)

    override fun onDestroy() {
        TargetController.hub(this).serviceDestroyed()
        super.onDestroy()
    }

    companion object {
        const val START = "start"
        const val STOP_SESSION = "stop_session"
        const val DISABLE = "disable"
        const val PROJECTION = "projection"
        fun intent(c: Context, action: String) = Intent(c, TargetService::class.java).setAction(action)
    }
}
