package com.nearsentry.sentry

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 0.1.0.47 - encrypted configuration backup. AES-256-GCM, key from the owner's passphrase through PBKDF2-HMAC-SHA256.
 * The backup contains configuration only (settings, features, profiles, rules, calibration); it never contains the
 * trusted watch or its pairing key, the journal, telemetry, incidents or any biometric material. Location RULES are
 * configuration, so the places they name are inside the encrypted part. A wrong passphrase or a modified file fails
 * authentication of the GCM tag and restores nothing. Exporting and restoring both require authentication.
 */
object ConfigBackup {
    const val FORMAT = 1
    const val MIN_PASSPHRASE = 10
    const val ITERATIONS = 210_000
    private val random = SecureRandom()

    val DOCUMENT_KEYS = listOf("profiles", "rules", "features", "calibration")

    class BackupException(val code: String) : Exception(code)

    fun export(store: SentryStore, passphrase: String, iterations: Int = ITERATIONS): String {
        if (passphrase.length < MIN_PASSPHRASE) throw BackupException("passphrase_too_short")
        val s = store.settings()
        val payload = JSONObject()
            .put("settings", JSONObject()
                .put("graceSeconds", s.graceSeconds).put("soundEnabled", s.soundEnabled)
                .put("vibrationEnabled", s.vibrationEnabled).put("alarmClearPolicy", s.alarmClearPolicy)
                .put("sensitivity", s.sensitivity.name.lowercase()).put("falseAlarmReduction", s.falseAlarmReduction)
                .put("extensionMaxMs", s.extensionMaxMs).put("adaptiveSensitivity", s.adaptiveSensitivity)
                .put("alarmVolumePercent", s.alarmVolumePercent))
        val docs = JSONObject()
        for (key in DOCUMENT_KEYS) store.blob(key)?.let { docs.put(key, it) }
        payload.put("documents", docs)

        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return JSONObject().put("format", FORMAT).put("kdf", "pbkdf2-sha256").put("iterations", iterations)
            .put("salt", b64.encodeToString(salt)).put("iv", b64.encodeToString(iv))
            .put("data", b64.encodeToString(encrypted)).toString()
    }

    /** Decrypts and structurally validates a backup. Nothing is written; see [restore]. */
    fun decrypt(backup: String, passphrase: String): JSONObject {
        val envelope = try { JSONObject(backup) } catch (_: Exception) { throw BackupException("not_a_backup") }
        if (envelope.optInt("format") != FORMAT) throw BackupException("unsupported_format")
        val iterations = envelope.optInt("iterations", 0)
        if (iterations < 1_000 || iterations > 2_000_000) throw BackupException("bad_parameters")
        return try {
            val b64 = Base64.getDecoder()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key(passphrase, b64.decode(envelope.getString("salt")), iterations),
                GCMParameterSpec(128, b64.decode(envelope.getString("iv"))),
            )
            JSONObject(String(cipher.doFinal(b64.decode(envelope.getString("data"))), Charsets.UTF_8))
        } catch (_: java.security.GeneralSecurityException) {
            throw BackupException("wrong_passphrase_or_corrupt")
        } catch (_: Exception) {
            throw BackupException("not_a_backup")
        }
    }

    /**
     * Validates every value with the same [ConfigValidator] used for live changes BEFORE writing anything,
     * so a hostile or damaged backup cannot install out-of-range values. Returns the number of documents restored.
     */
    fun restore(store: SentryStore, backup: String, passphrase: String): Int = apply(store, prepare(store, backup, passphrase))

    /** A completely validated restore that has not touched the store yet. */
    class Prepared internal constructor(
        val before: SentrySettings,
        val settings: SentrySettings,
        internal val documents: Map<String, String>,
    )

    fun prepare(store: SentryStore, backup: String, passphrase: String): Prepared {
        val payload = decrypt(backup, passphrase)
        val settingsJson = payload.optJSONObject("settings") ?: throw BackupException("missing_settings")
        val values = mutableMapOf<String, Any?>()
        for (key in settingsJson.keys()) values[key] = settingsJson.get(key)
        val errors = ConfigValidator.validate(values)
        if (errors.isNotEmpty()) throw BackupException("invalid_settings:" + errors.first().field)
        val current = store.settings()
        val restored = current.copy(
            graceSeconds = settingsJson.optInt("graceSeconds", current.graceSeconds),
            soundEnabled = settingsJson.optBoolean("soundEnabled", current.soundEnabled),
            vibrationEnabled = settingsJson.optBoolean("vibrationEnabled", current.vibrationEnabled),
            alarmClearPolicy = AlarmClearPolicy.normalize(settingsJson.optString("alarmClearPolicy")),
            sensitivity = Sensitivity.parse(settingsJson.optString("sensitivity", "normal")),
            falseAlarmReduction = settingsJson.optBoolean("falseAlarmReduction", current.falseAlarmReduction),
            extensionMaxMs = settingsJson.optInt("extensionMaxMs", current.extensionMaxMs),
            adaptiveSensitivity = settingsJson.optBoolean("adaptiveSensitivity", current.adaptiveSensitivity),
            alarmVolumePercent = settingsJson.optInt("alarmVolumePercent", current.alarmVolumePercent),
            configRevision = current.configRevision + 1,
        ).let {
            // HIGH sensitivity and false-alarm reduction are mutually exclusive (see ConfigValidator rules).
            if (it.sensitivity == Sensitivity.HIGH && it.falseAlarmReduction) it.copy(falseAlarmReduction = false) else it
        }
        val docs = payload.optJSONObject("documents") ?: JSONObject()
        // Validate the documents before the first write (they self-heal to defaults on parse failure, so check shape).
        for (key in docs.keys()) {
            if (key !in DOCUMENT_KEYS) throw BackupException("unknown_document:$key")
            runCatching { JSONObject(docs.getString(key)) }.getOrNull() ?: throw BackupException("bad_document:$key")
        }
        return Prepared(current, restored, DOCUMENT_KEYS.filter { docs.has(it) }.associateWith { docs.getString(it) })
    }

    /** All or nothing: a failing write puts back every value written before it. */
    fun apply(store: SentryStore, prepared: Prepared): Int {
        val previous = prepared.documents.keys.associateWith { store.blob(it) }
        try {
            for ((key, value) in prepared.documents) store.saveBlob(key, value)
            store.saveSettings(prepared.settings)
        } catch (_: Exception) {
            runCatching { store.saveSettings(prepared.before) }
            for ((key, value) in previous) runCatching { store.saveBlob(key, value ?: "{}") }
            throw BackupException("write_failed_rolled_back")
        }
        return prepared.documents.size
    }

    /** 0.1.0.47: what a restore would change, for the owner to read before confirming. Nothing is written. */
    fun preview(store: SentryStore, backup: String, passphrase: String): List<Map<String, Any?>> {
        val prepared = prepare(store, backup, passphrase)
        val old = summary(prepared.before)
        val new = summary(prepared.settings)
        val rows = new.filter { (k, v) -> old[k] != v }
            .map { (k, v) -> mapOf<String, Any?>("field" to k, "from" to old[k].toString(), "to" to v.toString()) }
            .toMutableList()
        for ((key, value) in prepared.documents) {
            if (key == FeatureSettings.KEY) {
                val before = FeatureSettings.fromJson(store.blob(key)).toMap()
                FeatureSettings.fromJson(value).toMap().filter { (k, v) -> before[k] != v }
                    .forEach { (k, v) -> rows += mapOf("field" to k, "from" to before[k].toString(), "to" to v.toString()) }
            } else if (store.blob(key) != value) {
                rows += mapOf("field" to key, "from" to "current", "to" to "backup")
            }
        }
        return rows
    }

    private fun summary(s: SentrySettings): Map<String, Any> = linkedMapOf(
        "graceSeconds" to s.graceSeconds, "soundEnabled" to s.soundEnabled, "vibrationEnabled" to s.vibrationEnabled,
        "alarmClearPolicy" to s.alarmClearPolicy, "sensitivity" to s.sensitivity.name.lowercase(),
        "falseAlarmReduction" to s.falseAlarmReduction, "extensionMaxMs" to s.extensionMaxMs,
        "adaptiveSensitivity" to s.adaptiveSensitivity, "alarmVolumePercent" to s.alarmVolumePercent,
    )

    private fun key(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
