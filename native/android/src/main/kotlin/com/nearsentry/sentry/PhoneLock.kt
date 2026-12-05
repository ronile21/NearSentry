package com.nearsentry.sentry

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * 0.1.0.18 - optional phone lock on a theft alarm.
 *
 * Android only allows an app to lock the screen through a device-admin grant with the `force-lock` policy, which
 * the OWNER must give in a system dialog. Locking does not prevent power-off, SIM removal or factory reset
 * (AGENTS.md), it only raises the bar while the thief still holds the phone. Without the grant the capability is
 * reported as NOT_GRANTED and the setting cannot be switched on.
 */
class PhoneLockAdmin : DeviceAdminReceiver()

class AndroidPhoneLocker(private val context: Context) : PhoneLocker {
    private val component = ComponentName(context, PhoneLockAdmin::class.java)
    private val policy get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    override fun capability(): LockCapability {
        val manager = policy ?: return LockCapability.UNAVAILABLE
        return if (manager.isAdminActive(component)) LockCapability.AVAILABLE else LockCapability.NOT_GRANTED
    }

    override fun lockNow(): Boolean = try {
        val manager = policy
        if (manager != null && manager.isAdminActive(component)) { manager.lockNow(); true } else false
    } catch (_: SecurityException) {
        false
    }

    /** Intent that opens the system grant dialog; started by the UI, never silently. */
    fun grantIntent(): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "NearSentry can lock the phone screen when a theft alarm starts. It cannot wipe or read anything.")
}
