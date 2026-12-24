package com.nearsentry.sentry

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.annotation.StringRes

/**
 * Presentation of the protection state on surfaces that cannot run the app UI (0.1.0.40 widget, 0.1.0.41 tile).
 *
 * Rule (AGENTS.md "fail visibly"): "Protected" is shown ONLY for the native state PROTECTED with no tamper
 * finding and a healthy journal. Every other state is shown as what it is. [trusted] is false whenever the
 * surface must not look reassuring.
 */
data class StatusPresentation(
    @StringRes val label: Int,
    @StringRes val detail: Int,
    val trusted: Boolean,
    val active: Boolean,
) {
    companion object {
        /** Never carries a reason code or a device name: these surfaces are visible to anyone holding the phone. */
        fun of(state: NativeProtectionState, attention: Boolean): StatusPresentation = when (state) {
            NativeProtectionState.PROTECTED ->
                if (attention) StatusPresentation(R.string.ns_state_check, R.string.ns_state_check_about, false, true)
                else StatusPresentation(R.string.ns_state_protected, R.string.ns_state_protected_about, true, true)
            NativeProtectionState.DISARMED -> StatusPresentation(R.string.ns_state_off, R.string.ns_state_off_about, false, false)
            NativeProtectionState.ARMING -> StatusPresentation(R.string.ns_state_starting, R.string.ns_state_starting_about, false, true)
            NativeProtectionState.GRACE -> StatusPresentation(R.string.ns_state_lost, R.string.ns_state_lost_about, false, true)
            NativeProtectionState.ALARM -> StatusPresentation(R.string.ns_state_alarm, R.string.ns_state_alarm_about, false, true)
            NativeProtectionState.DEGRADED -> StatusPresentation(R.string.ns_state_degraded, R.string.ns_state_degraded_about, false, true)
            NativeProtectionState.CHALLENGE -> StatusPresentation(R.string.ns_state_challenge, R.string.ns_state_challenge_about, false, true)
            NativeProtectionState.FLIGHT -> StatusPresentation(R.string.ns_state_flight, R.string.ns_state_flight_about, false, true)
        }
    }
}

internal object StatusSurfaces {
    @Volatile
    var last: StatusPresentation? = null

    fun launchIntent(context: Context): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Called from [SentryRuntime] for every presentation change. */
    fun publish(context: Context, presentation: StatusPresentation) {
        last = presentation
        ProtectionWidget.refreshAll(context, presentation)
        ProtectionTileService.requestRefresh(context)
    }
}

/** 0.1.0.40: status widget. A click opens the app; protection can only be switched off inside the app. */
class ProtectionWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // The process may be new (widget refresh after reboot): bind the runtime so the surface follows reality.
        val coordinator = SentryRuntime.get(context)
        SentryRuntime.bindSurfaces(context)
        val presentation = StatusSurfaces.last ?: StatusPresentation.of(coordinator.state(), false)
        for (id in ids) manager.updateAppWidget(id, views(context, presentation))
    }

    companion object {
        fun views(context: Context, p: StatusPresentation): RemoteViews {
            val words = NativeText.context(context)
            val v = RemoteViews(context.packageName, R.layout.nearsentry_widget)
            v.setTextViewText(R.id.nearsentry_widget_label, words.getString(p.label))
            v.setTextViewText(R.id.nearsentry_widget_detail, words.getString(p.detail))
            // All colours come from the same (light or dark) resources, so text can never match its background.
            v.setInt(R.id.nearsentry_widget_root, "setBackgroundColor", context.getColor(R.color.ns_widget_background))
            v.setTextColor(
                R.id.nearsentry_widget_label,
                context.getColor(if (p.trusted) R.color.ns_widget_trusted else R.color.ns_widget_attention),
            )
            v.setTextColor(R.id.nearsentry_widget_detail, context.getColor(R.color.ns_widget_text))
            v.setTextColor(R.id.nearsentry_widget_age, context.getColor(R.color.ns_widget_text))
            // Age since the last update, counted by the launcher even if this process is gone: a stale
            // "Protected" cannot look fresh.
            v.setChronometer(R.id.nearsentry_widget_age, SystemClock.elapsedRealtime(), null, true)
            StatusSurfaces.launchIntent(context)?.let { v.setOnClickPendingIntent(R.id.nearsentry_widget_root, it) }
            return v
        }

        fun refreshAll(context: Context, p: StatusPresentation) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ProtectionWidget::class.java))
            for (id in ids) manager.updateAppWidget(id, views(context, p))
        }
    }
}

/**
 * 0.1.0.41: Quick Settings tile. Tapping while off ARMS (adds protection, no authentication needed); tapping in
 * any other state opens the app, because switching protection off or dismissing an alarm needs fingerprint/PIN.
 */
class ProtectionTileService : TileService() {
    override fun onStartListening() {
        SentryRuntime.bindSurfaces(applicationContext)
        render(StatusSurfaces.last ?: StatusPresentation.of(SentryRuntime.get(applicationContext).state(), false))
    }

    // The Intent overload is used only below Android 14, where the PendingIntent one does not exist.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val coordinator = SentryRuntime.get(applicationContext)
        if (coordinator.state() == NativeProtectionState.DISARMED) {
            try {
                coordinator.arm()
                return
            } catch (_: Exception) {
                // Missing prerequisite etc.: fall through and show the app, which explains it.
            }
        }
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 8, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    private fun render(p: StatusPresentation) {
        val tile = qsTile ?: return
        tile.label = "NearSentry"
        val words = NativeText.context(this)
        val label = words.getString(p.label)
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = label else tile.label = label
        tile.contentDescription = "NearSentry, $label, ${words.getString(p.detail)}"
        tile.state = if (p.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, android.R.drawable.ic_lock_idle_lock)
        tile.updateTile()
    }

    companion object {
        fun requestRefresh(context: Context) {
            try {
                TileService.requestListeningState(context, ComponentName(context, ProtectionTileService::class.java))
            } catch (_: Exception) {
                // Tile not added: nothing to refresh.
            }
        }
    }
}
