package com.nearsentry.sentry

/**
 * Generic control surface used by the Flutter bridge for everything added after 0.1.0.1.
 *
 * It lives in the native library (not in the app module) so the authorization decision of every
 * call is unit-tested: the result is either a value or [ControlResult.NeedsAuth], and the Activity
 * only has to show the fingerprint/PIN prompt and run the returned action. UI never decides.
 */
sealed class ControlResult {
    data class Value(val value: Any?) : ControlResult()

    /** The caller must authenticate; [action] re-validates state and performs the change. */
    class NeedsAuth(val authAction: AuthAction, val action: () -> Any?) : ControlResult()

    data class Unknown(val method: String) : ControlResult()
}

class ControlApi(private val coordinator: ProtectionCoordinator) {
    fun handle(method: String, args: Map<String, Any?>): ControlResult = when (method) {
        "updateSettings" -> {
            val weakens = coordinator.settingsWouldWeaken(args)
            if (weakens) {
                ControlResult.NeedsAuth(AuthAction.WEAKEN_SETTINGS) { coordinator.updateSettings(args); null }
            } else {
                coordinator.updateSettings(args)
                ControlResult.Value(null)
            }
        }

        "disarm" -> {
            if (coordinator.state() == NativeProtectionState.DISARMED) {
                ControlResult.Value(null)
            } else {
                ControlResult.NeedsAuth(AuthAction.DISARM) { coordinator.disarm("user_authenticated"); null }
            }
        }

        "enrollAnchor" -> {
            val id = args["id"] as? String ?: ""
            val current = coordinator.enrolledAnchorId()
            if (current != null && current != id) {
                ControlResult.NeedsAuth(AuthAction.CHANGE_ANCHOR) { coordinator.enrollAnchor(id); null }
            } else {
                coordinator.enrollAnchor(id)
                ControlResult.Value(null)
            }
        }

        "selectProfile" -> {
            val id = (args["id"] as? String)?.takeIf { it.isNotEmpty() }
            val active = coordinator.activeProfile()
            if (active?.locked == true && id != active.id) {
                ControlResult.NeedsAuth(AuthAction.LEAVE_MAXIMUM) { coordinator.selectProfile(id, authenticated = true); null }
            } else {
                coordinator.selectProfile(id)
                ControlResult.Value(null)
            }
        }

        "saveProfile" -> {
            val id = (args["id"] as? String)?.takeIf { it.isNotEmpty() }
            val grace = (args["graceSeconds"] as? Number)?.toInt() ?: 0
            val sensitivity = args["sensitivity"] as? String ?: "normal"
            val far = args["falseAlarmReduction"] as? Boolean ?: false
            val ext = (args["extensionMaxMs"] as? Number)?.toInt() ?: 0
            val name = args["name"] as? String ?: ""
            val existing = coordinator.profile(id)
            val weaker = existing != null && coordinator.activeProfile()?.id == id &&
                (grace > existing.graceSeconds ||
                    Sensitivity.parse(sensitivity).ordinal < existing.sensitivity.ordinal ||
                    (far && !existing.falseAlarmReduction))
            val apply = { coordinator.saveProfile(id, name, grace, sensitivity, far, ext); null }
            if (weaker) ControlResult.NeedsAuth(AuthAction.WEAKEN_SETTINGS, apply) else { apply(); ControlResult.Value(null) }
        }

        "deleteProfile" -> {
            val id = args["id"] as? String ?: ""
            if (coordinator.activeProfile()?.let { it.id == id && it.locked } == true) {
                ControlResult.NeedsAuth(AuthAction.LEAVE_MAXIMUM) { coordinator.deleteProfile(id); null }
            } else {
                coordinator.deleteProfile(id)
                ControlResult.Value(null)
            }
        }

        "saveRule" -> automationChange { coordinator.saveRule(args) }
        "deleteRule" -> automationChange { coordinator.deleteRule(args["id"] as? String ?: "") }
        "configureAutoProfiles" -> {
            val enabled = args["enabled"] as? Boolean ?: false
            val fallback = (args["fallbackProfileId"] as? String)?.takeIf { it.isNotEmpty() }
            val apply = { coordinator.configureAutoProfiles(enabled, fallback); null }
            // Turning automation on, or changing it while on, can select weaker protection.
            if (enabled || coordinator.autoProfilesEnabled()) {
                ControlResult.NeedsAuth(AuthAction.CHANGE_AUTOMATION, apply)
            } else {
                apply()
                ControlResult.Value(null)
            }
        }

        "resumeAutomaticProfiles" -> {
            coordinator.resumeAutomaticProfiles()
            ControlResult.Value(null)
        }

        "resetAdaptiveCalibration" -> {
            coordinator.resetAdaptiveCalibration()
            ControlResult.Value(null)
        }

        // ---- 0.1.0.12 - 0.1.0.47 (ADR-0018)
        "queryFeatures" -> ControlResult.Value(coordinator.features())
        "queryJournal" -> ControlResult.Value(
            coordinator.queryJournal(
                args["type"] as? String, args["text"] as? String, (args["days"] as? Number)?.toInt() ?: 0,
            ),
        )
        "exportJournal" -> ControlResult.NeedsAuth(AuthAction.EXPORT_JOURNAL) { coordinator.exportJournal() }
        "queryIncidents" -> ControlResult.Value(coordinator.incidents())
        "labelIncident" -> ControlResult.Value(
            coordinator.labelIncident(args["id"] as? String ?: "", (args["label"] as? String)?.takeIf { it.isNotEmpty() }),
        )
        "deleteIncident" -> {
            val id = args["id"] as? String ?: ""
            ControlResult.NeedsAuth(AuthAction.DELETE_DATA) { coordinator.deleteIncident(id) }
        }
        "startDiagnostics" -> { coordinator.startDiagnostics(); ControlResult.Value(null) }
        "queryDiagnostics" -> ControlResult.Value(coordinator.diagnostics())
        "queryReliability" -> ControlResult.Value(
            coordinator.reliabilityReport() + ("power" to coordinator.powerReport()) +
                ("window" to coordinator.incidentMetrics((args["days"] as? Number)?.toInt() ?: 0)),
        )

        "updateFeatures" -> {
            val values = args.filterKeys { it != "_" }
            when {
                coordinator.featuresTouchPhoneLock(values) ->
                    ControlResult.NeedsAuth(AuthAction.ENABLE_PHONE_LOCK) { coordinator.updateFeatures(values); null }
                coordinator.featuresWouldWeaken(values) ->
                    ControlResult.NeedsAuth(AuthAction.WEAKEN_SETTINGS) { coordinator.updateFeatures(values); null }
                else -> { coordinator.updateFeatures(values); ControlResult.Value(null) }
            }
        }

        "setLanguage" -> ControlResult.Value(coordinator.setLanguage(args["code"] as? String ?: ""))
        "previewEffects" -> { coordinator.previewEffects(); ControlResult.Value(null) }
        "findWatch" -> { coordinator.findWatch(); ControlResult.Value(null) }
        "findWatchStop" -> { coordinator.stopFindWatch(); ControlResult.Value(null) }
        "findPhoneStop" -> { coordinator.findPhone(false); ControlResult.Value(null) }

        "exportBackup" -> {
            val passphrase = args["passphrase"] as? String ?: ""
            ControlResult.NeedsAuth(AuthAction.EXPORT_BACKUP) { coordinator.exportBackup(passphrase) }
        }

        // Reads only; the values shown come from the owner's own file and passphrase.
        "previewRestore" -> ControlResult.Value(
            coordinator.previewRestore(args["backup"] as? String ?: "", args["passphrase"] as? String ?: ""),
        )

        "restoreBackup" -> {
            val backup = args["backup"] as? String ?: ""
            val passphrase = args["passphrase"] as? String ?: ""
            ControlResult.NeedsAuth(AuthAction.IMPORT_BACKUP) { coordinator.restoreBackup(backup, passphrase) }
        }

        "deleteData" -> ControlResult.NeedsAuth(AuthAction.DELETE_DATA) { coordinator.deleteStoredData(); null }

        // 0.1.0.19 (ADR-0019): starting needs the owner; confirming is only possible inside that bounded pairing.
        "beginPairing" -> ControlResult.NeedsAuth(AuthAction.PAIR_WATCH) { coordinator.beginPairing(); null }
        "confirmPairing" -> ControlResult.Value(coordinator.confirmPairing())
        "cancelPairing" -> { coordinator.cancelPairing(); ControlResult.Value(null) }
        "unpairWatch" -> ControlResult.NeedsAuth(AuthAction.UNPAIR_WATCH) { coordinator.unpairWatch(); null }

        else -> ControlResult.Unknown(method)
    }

    private fun automationChange(change: () -> Unit): ControlResult =
        if (coordinator.autoProfilesEnabled()) {
            ControlResult.NeedsAuth(AuthAction.CHANGE_AUTOMATION) { change(); null }
        } else {
            change()
            ControlResult.Value(null)
        }
}
