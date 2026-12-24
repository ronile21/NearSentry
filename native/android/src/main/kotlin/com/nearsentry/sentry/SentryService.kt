package com.nearsentry.sentry

import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class SentryService : Service() {
    private lateinit var runtime: ProtectionCoordinator

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            runtime.onPrerequisitesChanged()
        }
    }

    override fun onCreate() {
        super.onCreate()
        runtime = SentryRuntime.get(applicationContext)

        enterForeground()
        ContextCompat.registerReceiver(
            this,
            bluetoothReceiver,
            IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                // Context for radio loss and for leaving flight mode with Bluetooth left on.
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        runtime.onServiceStarted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH_TYPE) enterForeground() else runtime.startMonitoringIfArmed()
        return START_STICKY
    }

    /**
     * The location type is added only when the owner granted a location permission. Android may refuse it (for example
     * after a restart from the background): then monitoring runs exactly as before, without location.
     */
    private fun enterForeground() {
        val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        val notification = MonitoringNotification.build(this, runtime.state())
        val id = AlarmController.MONITORING_NOTIFICATION_ID
        if (AndroidLocationSource(this).capability() == LocationCapability.AVAILABLE) {
            try {
                ServiceCompat.startForeground(this, id, notification, base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                return
            } catch (error: Exception) {
                Log.w("NearSentryService", "Location type refused: ${error.javaClass.simpleName}")
            }
        }
        ServiceCompat.startForeground(this, id, notification, base)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(bluetoothReceiver)
        } catch (_: IllegalArgumentException) {
        }
        runtime.onServiceStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_REFRESH_TYPE = "com.nearsentry.sentry.REFRESH_TYPE"

        /** Called by the visible app after a location permission change, while the service is already running. */
        fun refreshType(context: Context) {
            context.startService(Intent(context, SentryService::class.java).setAction(ACTION_REFRESH_TYPE))
        }
    }
}
