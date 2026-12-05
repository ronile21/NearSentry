package com.nearsentry.sentry

import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 0.1.0.19 / 0.1.0.20 - authenticated phone<->watch transport, PHONE SIDE.
 *
 * Messages carry `nonce` and `mac` = HMAC-SHA256(pairKey, canonical(fields without mac)) truncated to 16 bytes.
 * Inbound verification distinguishes OK / MISSING / BAD / REPLAY. Downgrade resistance: once a valid MAC has been
 * seen from the paired watch, unsigned inbound messages are rejected in every mode.
 *
 * STATUS (ADR-0018): the watch-side verifier in Monkey C is NOT implemented or compiled in this repository, so
 * [Mode.ENFORCE] is refused until the owner records `watchSupportsMac` after a hardware-verified watch build, and the
 * key is never transmitted to the watch by this code. The default mode is OFF and changes nothing on the wire.
 * Residual risks: the key lives in app-private storage (no hardware keystore binding in this module) and the first
 * provisioning would be trust-on-first-use.
 */
class TransportAuth(private val store: SentryStore, private val random: SecureRandom = SecureRandom()) {
    enum class Mode { OFF, SIGN_ONLY, ENFORCE }
    enum class Verdict { OK, MISSING, BAD, REPLAY }

    private var mode = Mode.OFF
    private var watchSupportsMac = false
    private var validSeen = false
    private var key: ByteArray? = null
    private val recentNonces = ArrayDeque<String>()
    var lastVerdict: Verdict? = null
        private set

    init {
        runCatching {
            val j = JSONObject(store.blob(KEY) ?: "{}")
            mode = runCatching { Mode.valueOf(j.optString("mode", "OFF")) }.getOrDefault(Mode.OFF)
            watchSupportsMac = j.optBoolean("watchSupportsMac", false)
            validSeen = j.optBoolean("validSeen", false)
            key = j.optString("key").takeIf { it.length == 64 }?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()
            if (mode == Mode.ENFORCE && !watchSupportsMac) mode = Mode.SIGN_ONLY
        }
    }

    private fun persist() {
        store.saveBlob(KEY, JSONObject().put("mode", mode.name).put("watchSupportsMac", watchSupportsMac)
            .put("validSeen", validSeen).put("key", key?.joinToString("") { "%02x".format(it) } ?: "").toString())
    }

    fun mode(): Mode = mode
    fun hasKey(): Boolean = key != null

    /** Creates a fresh pairing key (also used on re-enrollment, which invalidates the old one). */
    fun rotateKey() {
        key = ByteArray(32).also(random::nextBytes)
        validSeen = false
        recentNonces.clear()
        persist()
    }

    /** Returns false when the mode is not allowed yet; the caller reports the reason. */
    fun setMode(next: Mode): Boolean {
        if (next == Mode.ENFORCE && !watchSupportsMac) return false
        if (next != Mode.OFF && key == null) rotateKey()
        mode = next
        persist()
        return true
    }

    /** Recorded only after the owner verified a watch build that really checks the MAC (hardware case HV-AUTH). */
    fun recordWatchSupport(supported: Boolean) {
        watchSupportsMac = supported
        if (!supported && mode == Mode.ENFORCE) mode = Mode.SIGN_ONLY
        persist()
    }

    fun sign(payload: Map<String, Any>): Map<String, Any> {
        val k = key
        if (mode == Mode.OFF || k == null) return payload
        val withNonce = payload + ("nonce" to hex(ByteArray(8).also(random::nextBytes)))
        return withNonce + ("mac" to mac(k, withNonce))
    }

    fun verify(payload: Map<String, Any?>): Verdict {
        val k = key
        val verdict = when {
            k == null || mode == Mode.OFF -> Verdict.OK
            else -> {
                val mac = payload["mac"]?.toString()
                val nonce = payload["nonce"]?.toString()
                when {
                    mac == null || nonce == null -> Verdict.MISSING
                    !constantTimeEquals(mac, mac(k, payload.filterKeys { it != "mac" })) -> Verdict.BAD
                    nonce in recentNonces -> Verdict.REPLAY
                    else -> {
                        recentNonces.addLast(nonce)
                        while (recentNonces.size > NONCE_WINDOW) recentNonces.removeFirst()
                        if (!validSeen) { validSeen = true; persist() }
                        Verdict.OK
                    }
                }
            }
        }
        lastVerdict = verdict
        return verdict
    }

    /** Whether an inbound message with this verdict may be applied. */
    fun accepts(verdict: Verdict): Boolean = when {
        verdict == Verdict.OK -> true
        mode == Mode.ENFORCE -> false
        // Downgrade resistance: a watch that has proven it signs can no longer fall back to unsigned messages.
        validSeen && mode != Mode.OFF -> false
        else -> true // SIGN_ONLY before the first valid MAC: observe only
    }

    fun status(): Map<String, Any?> = mapOf(
        "mode" to mode.name.lowercase(), "hasKey" to hasKey(), "watchSupportsMac" to watchSupportsMac,
        "validMacSeen" to validSeen, "lastVerdict" to lastVerdict?.name?.lowercase(),
    )

    private fun canonical(fields: Map<String, Any?>): String =
        fields.filterKeys { it != "mac" }.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }

    private fun mac(k: ByteArray, fields: Map<String, Any?>): String {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(k, "HmacSHA256"))
        return hex(m.doFinal(canonical(fields).toByteArray(Charsets.UTF_8)).copyOf(16))
    }

    private fun constantTimeEquals(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    companion object {
        const val KEY = "transport"
        const val NONCE_WINDOW = 64
    }
}
