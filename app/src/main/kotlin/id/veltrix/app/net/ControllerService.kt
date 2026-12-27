package id.veltrix.app.net

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import id.veltrix.app.R
import id.veltrix.app.core.AppLog
import id.veltrix.app.ui.MainActivity

/**
 * Keeps the controller process from being frozen while a session exists and asks Wi-Fi not to
 * power-save. Without it Android stops the heartbeats soon after the app leaves the screen.
 */
class ControllerService : Service() {
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("controller", getString(R.string.channel_controller), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 3, Intent(this, ControllerService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "controller")
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.notify_controlling))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.disconnect), stop).build())
            .build()
        try {
            startForeground(3, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) {
            AppLog.add("controller service refused: ${e.javaClass.simpleName}")
            stopSelf()
            return
        }
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifi = getSystemService(WifiManager::class.java).createWifiLock(mode, "veltrix:controller").apply { acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            ControllerClient.get(this).disconnect()
            if ("bt" in users) id.veltrix.app.bt.Hid.disconnect()
            if ("usb" in users) id.veltrix.app.usb.UsbHid.disconnect(this)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wifi?.takeIf { it.isHeld }?.release()
        wifi = null
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        private var running = false
        /** Which transports currently have a session: "wifi", "bt", "usb". */
        private val users = HashSet<String>()

        fun start(c: Context, user: String) {
            users.add(user)
            if (running) return
            // Refused if the app is already in the background; the session then simply has no extra protection.
            running = runCatching { c.startForegroundService(Intent(c, ControllerService::class.java)) }
                .onFailure { AppLog.add("cannot start controller service") }.isSuccess
        }

        fun stop(c: Context, user: String) {
            users.remove(user)
            if (users.isNotEmpty() || !running) return
            running = false
            c.stopService(Intent(c, ControllerService::class.java))
        }
    }
}
