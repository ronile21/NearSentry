package com.nearsentry.app

import android.Manifest
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.nearsentry.sentry.AuthAction
import com.nearsentry.sentry.ControlApi
import com.nearsentry.sentry.ControlResult
import com.nearsentry.sentry.DismissalAuthenticator
import com.nearsentry.sentry.DismissalOutcome
import com.nearsentry.sentry.NativeProtectionState
import com.nearsentry.sentry.ProtectionCoordinator
import com.nearsentry.sentry.ProtectionTileService
import com.nearsentry.sentry.ProtectionWidget
import com.nearsentry.sentry.SentryRuntime
import com.nearsentry.sentry.SentryService
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterFragmentActivity() {
    private lateinit var runtime: ProtectionCoordinator
    private lateinit var controlApi: ControlApi
    private var pendingPermissionResult: MethodChannel.Result? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            val refused = granted.filterValues { !it }.keys
            pendingPermissionResult?.success(refused.isEmpty())
            pendingPermissionResult = null
            // Android no longer shows its dialog after repeated refusals: only its settings page can still fix it.
            if (refused.isNotEmpty() && refused.none { shouldShowRequestPermissionRationale(it) }) openAppSettings()
            val location = granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (location && runtime.state() != NativeProtectionState.DISARMED) SentryService.refreshType(this)
            runtime.publishSnapshot()
        }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        runtime = SentryRuntime.get(applicationContext)
        controlApi = ControlApi(runtime)
        runtime.resumeIfIntendedArmed()

        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            CONTROL_CHANNEL,
        ).setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "getCurrentSnapshot" -> result.success(runtime.snapshot())
                    "getSettings" -> result.success(runtime.settings())
                    "getRecentTelemetry" -> result.success(runtime.telemetry())
                    "getAvailableAnchors" -> result.success(runtime.availableAnchors())
                    "pingWatch" -> {
                        runtime.pingWatch()
                        result.success(null)
                    }
                    "testWatchAlarm" -> {
                        runtime.testWatchAlarm()
                        result.success(null)
                    }
                    "stopWatchAlarm" -> {
                        runtime.stopWatchAlarm()
                        result.success(null)
                    }
                    "arm" -> {
                        runtime.arm()
                        result.success(null)
                    }
                    "requestAuthenticatedDismissal" -> authenticateDismissal(result)
                    "declareFlightMode" -> authenticateThen(
                        result,
                        required = NativeProtectionState.PROTECTED,
                        prompt = AuthAction.DECLARE_FLIGHT,
                    ) { runtime.declareFlightMode() }
                    "confirmChallenge" -> authenticateThen(
                        result,
                        required = NativeProtectionState.CHALLENGE,
                        prompt = AuthAction.CONFIRM_CHALLENGE,
                    ) { runtime.confirmChallenge() }
                    "endFlightMode" -> {
                        runtime.endFlightMode()
                        result.success(null)
                    }
                    "requestPhoneLockGrant" -> {
                        // 0.1.0.18: opens the SYSTEM device-admin dialog; NearSentry never grants itself.
                        startActivity(com.nearsentry.sentry.AndroidPhoneLocker(this).grantIntent())
                        result.success(null)
                    }
                    // 0.1.0.40 / 0.1.0.41: Android shows its own dialog; false = this phone or launcher has none.
                    "requestPinWidget" -> result.success(requestPinWidget())
                    "requestAddTile" -> result.success(requestAddTile())
                    "requestPrerequisiteAction" ->
                        handlePrerequisiteAction(call.argument<String>("id").orEmpty(), result)
                    "simulate" -> {
                        runtime.simulate(call.argument<String>("action").orEmpty())
                        result.success(null)
                    }
                    else -> handleControl(call.method, call.arguments, result)
                }
            } catch (error: Exception) {
                result.error("NEARSENTRY_ERROR", error.message, null)
            }
        }

        EventChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            EVENT_CHANNEL,
        ).setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                runtime.setEventSink { event -> runOnUiThread { events?.success(event) } }
                runtime.publishSnapshot()
            }

            override fun onCancel(arguments: Any?) {
                runtime.setEventSink(null)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (::runtime.isInitialized) {
            runtime.publishSnapshot()
        }
    }

    private fun authenticateDismissal(result: MethodChannel.Result) {
        if (runtime.state() != NativeProtectionState.ALARM) {
            result.success(false)
            return
        }
        DismissalAuthenticator(this, AuthAction.DISMISS_ALARM).authenticate { outcome ->
            when (outcome) {
                DismissalOutcome.Success -> {
                    runtime.authenticatedDismissal()
                    result.success(true)
                }
                DismissalOutcome.Cancelled -> result.success(false)
                is DismissalOutcome.Failed ->
                    result.error("AUTH_FAILED", outcome.message, null)
                is DismissalOutcome.Unavailable ->
                    result.error("AUTH_UNAVAILABLE", outcome.message, null)
            }
        }
    }

    /**
     * Everything added after 0.1.0.1 goes through the native [ControlApi], which decides (and unit
     * tests) whether fingerprint/PIN is required. This Activity only shows the prompt and runs the
     * action the native layer returned, once, through a single-use [AuthSession] ticket.
     */
    private fun handleControl(method: String, arguments: Any?, result: MethodChannel.Result) {
        val args = (arguments as? Map<*, *>)
            ?.entries?.associate { it.key.toString() to it.value } ?: emptyMap()
        when (val outcome = controlApi.handle(method, args)) {
            is ControlResult.Value -> result.success(outcome.value ?: true)
            is ControlResult.Unknown -> result.notImplemented()
            is ControlResult.NeedsAuth -> authenticateControl(result, outcome)
        }
    }

    private fun authenticateControl(result: MethodChannel.Result, needs: ControlResult.NeedsAuth) {
        val session = SentryRuntime.authSession
        val ticket = session.begin(needs.authAction)
        if (ticket == null) {
            result.error("AUTH_BUSY", "Another authentication is already in progress", null)
            return
        }
        DismissalAuthenticator(this, needs.authAction)
            .authenticate { outcome ->
                when (outcome) {
                    DismissalOutcome.Success -> {
                        if (!session.complete(ticket)) {
                            result.error("AUTH_STALE", "Authentication expired; try again", null)
                        } else {
                            try {
                                result.success(needs.action() ?: true)
                            } catch (error: Exception) {
                                result.error("NEARSENTRY_ERROR", error.message, null)
                            }
                        }
                    }
                    DismissalOutcome.Cancelled -> {
                        session.abort(ticket)
                        result.success(false)
                    }
                    is DismissalOutcome.Failed -> {
                        session.abort(ticket)
                        result.error("AUTH_FAILED", outcome.message, null)
                    }
                    is DismissalOutcome.Unavailable -> {
                        session.abort(ticket)
                        result.error("AUTH_UNAVAILABLE", outcome.message, null)
                    }
                }
            }
    }

    /**
     * Runs [action] only after a successful fingerprint/PIN prompt and only while the runtime is in
     * the [required] state (so a stale UI can never trigger it). Cancel returns false.
     */
    private fun authenticateThen(
        result: MethodChannel.Result,
        required: NativeProtectionState,
        prompt: AuthAction,
        action: () -> Unit,
    ) {
        if (runtime.state() != required) {
            result.success(false)
            return
        }
        DismissalAuthenticator(this, prompt).authenticate { outcome ->
            when (outcome) {
                DismissalOutcome.Success -> try {
                    action()
                    result.success(true)
                } catch (error: Exception) {
                    result.error("NEARSENTRY_ERROR", error.message, null)
                }
                DismissalOutcome.Cancelled -> result.success(false)
                is DismissalOutcome.Failed ->
                    result.error("AUTH_FAILED", outcome.message, null)
                is DismissalOutcome.Unavailable ->
                    result.error("AUTH_UNAVAILABLE", outcome.message, null)
            }
        }
    }

    private fun requestPinWidget(): Boolean {
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(ComponentName(this, ProtectionWidget::class.java), null, null)
    }

    private fun requestAddTile(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, ProtectionTileService::class.java), "NearSentry",
            Icon.createWithResource(this, android.R.drawable.ic_lock_idle_lock), mainExecutor,
        ) { }
        return true
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }

    private fun requestPermissions(permissions: List<String>, result: MethodChannel.Result) {
        if (pendingPermissionResult != null) {
            result.success(false)
            return
        }
        pendingPermissionResult = result
        permissionLauncher.launch(permissions.toTypedArray())
    }

    private fun handlePrerequisiteAction(id: String, result: MethodChannel.Result) {
        when (id) {
            "bluetoothPermission", "notificationPermission" -> {
                val permissions = mutableListOf<String>()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    permissions += Manifest.permission.BLUETOOTH_CONNECT
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissions += Manifest.permission.POST_NOTIFICATIONS
                }
                val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                when {
                    missing.isNotEmpty() -> requestPermissions(missing, result)
                    id == "notificationPermission" -> {
                        // The permission is there but notifications were switched off in Android settings.
                        startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
                        )
                        result.success(true)
                    }
                    else -> result.success(true)
                }
            }

            // Asked only when the owner turns on a location feature (0.1.0.10 / 0.1.0.35).
            "locationPermission" -> requestPermissions(
                listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), result,
            )

            "bluetoothEnabled" -> {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                result.success(true)
            }

            "batteryOptimization" -> {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                result.success(true)
            }

            "fullScreenIntent" -> {
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                            data = Uri.parse("package:$packageName")
                        },
                    )
                }
                result.success(true)
            }

            else -> result.success(false)
        }
    }

    companion object {
        private const val CONTROL_CHANNEL = "nearsentry/control"
        private const val EVENT_CHANNEL = "nearsentry/events"
    }
}
