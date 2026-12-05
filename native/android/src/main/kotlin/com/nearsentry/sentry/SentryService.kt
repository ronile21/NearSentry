package com.nearsentry.sentry

import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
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

        val message = runtime.snapshot()["message"]?.toString().orEmpty()
        ServiceCompat.startForeground(
            this,
            AlarmController.MONITORING_NOTIFICATION_ID,
            MonitoringNotification.build(this, runtime.state(), message),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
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
        runtime.startMonitoringIfArmed()
        return START_STICKY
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
}
