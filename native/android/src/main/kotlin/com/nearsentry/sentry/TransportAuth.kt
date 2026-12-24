package com.nearsentry.sentry

import org.json.JSONObject
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the pairing key at rest. Production uses an AES key that never leaves the Android Keystore
 * ([AndroidSecretVault]); the key is unsealed once per process so no alarm path ever waits for the Keystore.
 */
interface SecretVault {
    fun seal(secret: ByteArray): String

    /** Null when the sealed value cannot be opened any more (Keystore reset, damaged data). */
    fun open(sealed: String): ByteArray?
}

/** Used when no secure storage was wired: pairing then fails visibly instead of keeping a key in the clear. */
object NoSecretVault : SecretVault {
    override fun seal(secret: ByteArray): String = throw IllegalStateException("no secure storage")
    override fun open(sealed: String): ByteArray? = null
}

/** Byte-level rules shared with `NearSentryAuth.mc`; the vectors in WATCH_PROTOCOL.md are generated from here. */
object LinkCrypto {
    /** Fields covered by the MAC, in this order. A field that is not listed is never read by a paired receiver. */
    val PHONE_FIELDS = listOf(
        "protocol", "command", "graceMs", "reason", "epoch", "seq", "autoClear", "flightMs", "warnMs",
        "bidi", "alert", "tone",
    )
    val WATCH_FIELDS = listOf(
        "type", "protocol", "command", "status", "armed", "knownEpoch", "epoch", "seq", "action", "wepoch", "cseq",
    )
    const val PHONE_TO_WATCH = "P2W"
    const val WATCH_TO_PHONE = "W2P"
    private const val MAC_BYTES = 16

    /** `DIR|name=value|name=value`; the direction prefix makes a reflected message invalid. */
    fun canonical(direction: String, fields: List<String>, payload: Map<String, Any?>): String =
        fields.filter { payload[it] != null }.joinToString("|", prefix = "$direction|") { "$it=${text(payload[it])}" }

    // Connect IQ delivers whole numbers as Integer or Long; both print the same digits.
    private fun text(value: Any?): String = when (value) {
        is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        is Float -> if (value % 1f == 0f) value.toLong().toString() else value.toString()
        else -> value.toString()
    }

    fun hmac(key: ByteArray, message: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(message)

    fun mac(key: ByteArray, text: String): String = hex(hmac(key, text.toByteArray(Charsets.UTF_8)).copyOf(MAC_BYTES))

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").apply { parts.forEach(::update) }.digest()

    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    fun unhex(value: String?, bytes: Int): ByteArray? {
        if (value == null || value.length != bytes * 2 || value.any { it !in "0123456789abcdef" }) return null
        return ByteArray(bytes) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    // ---- pairing derivations; every input is the exact byte string that travelled on the wire

    fun commitment(phonePub: ByteArray, phoneNonce: ByteArray) =
        hex(sha256("NSP1|commit|".toByteArray(), phonePub, phoneNonce))

    /** Six digits shown on both screens (numeric comparison). */
    fun code(phonePub: ByteArray, watchPub: ByteArray, phoneNonce: ByteArray, watchNonce: ByteArray): String {
        val digest = sha256("NSP1|code|".toByteArray(), phonePub, watchPub, phoneNonce, watchNonce)
        var value = 0
        for (i in 0 until 4) value = (value * 256 + (digest[i].toInt() and 0xff)) % 1_000_000
        return value.toString().padStart(6, '0')
    }

    fun linkKey(
        secret: ByteArray, phonePub: ByteArray, watchPub: ByteArray, phoneNonce: ByteArray, watchNonce: ByteArray,
    ) = hmac(secret, "NSP1|key|".toByteArray() + phonePub + watchPub + phoneNonce + watchNonce)

    fun proof(key: ByteArray, direction: String, step: String) = mac(key, "$direction|pair-$step")
}

/** ECDH P-256 in the byte order Connect IQ uses: X and Y as 32-byte little-endian words, no 0x04 prefix. */
internal class PairingKeys(random: SecureRandom) {
    private val pair: KeyPair = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()

    val publicBytes: ByteArray = (pair.public as ECPublicKey).w.let { word(it.affineX) + word(it.affineY) }

    /** Null when [peer] is not a point on the curve (an invalid-curve key must never reach the key agreement). */
    fun secretWith(peer: ByteArray): ByteArray? {
        if (peer.size != 64) return null
        val point = ECPoint(number(peer.copyOfRange(0, 32)), number(peer.copyOfRange(32, 64)))
        val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
        val p = (params.curve.field as ECFieldFp).p
        val x = point.affineX
        val y = point.affineY
        if (x >= p || y >= p) return null
        val right = x.modPow(BigInteger.valueOf(3), p).add(params.curve.a.multiply(x)).add(params.curve.b).mod(p)
        if (y.multiply(y).mod(p) != right) return null
        val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params))
        return KeyAgreement.getInstance("ECDH").apply { init(pair.private); doPhase(key, true) }.generateSecret()
    }

    private fun word(value: BigInteger): ByteArray {
        val big = value.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else it }
        return (ByteArray(32 - big.size) + big).reversedArray()
    }

    private fun number(littleEndian: ByteArray) = BigInteger(1, littleEndian.reversedArray())
}

/**
 * 0.1.0.19 / 0.1.0.20 - authenticated phone<->watch link, phone side (ADR-0019; watch side: `NearSentryAuth.mc`).
 *
 * Unpaired (default): nothing changes on the wire. Paired: every phone message is signed and every watch ACK or
 * CONTROL must carry a valid MAC, there is no "optional" mode to downgrade to. Watch control messages are also bound
 * to a persisted (wepoch, cseq) high-water mark, so an old signed STOP stays invalid after a restart.
 */
class TransportAuth(
    private val store: SentryStore,
    private val vault: SecretVault,
    private val epochSeconds: () -> Long,
    private val random: SecureRandom = SecureRandom(),
) {
    enum class Verdict { OK, MISSING, BAD, KEY_LOST }

    var paired = false
        private set
    private var key: ByteArray? = null
    private var sealed = ""
    private var anchorId = ""
    private var pairedAt = 0L
    private var lastEpoch = -1
    private var lastSeq = -1
    var lastVerdict: Verdict? = null
        private set

    init {
        runCatching {
            val j = JSONObject(store.blob(KEY) ?: "{}")
            if (j.optInt("v") == FORMAT && j.optBoolean("paired")) {
                paired = true
                sealed = j.optString("sealed")
                anchorId = j.optString("anchor")
                pairedAt = j.optLong("at")
                lastEpoch = j.optInt("wepoch", -1)
                lastSeq = j.optInt("cseq", -1)
                key = vault.open(sealed)?.takeIf { it.size == 32 }
            }
        }
    }

    val keyLost: Boolean get() = paired && key == null

    /** True when the link was paired with a different watch than [current]. */
    fun belongsToOther(current: String?): Boolean = paired && anchorId != current.orEmpty()

    internal fun install(newKey: ByteArray, anchor: String) {
        sealed = vault.seal(newKey)
        key = newKey
        paired = true
        anchorId = anchor
        pairedAt = epochSeconds()
        lastEpoch = -1
        lastSeq = -1
        lastVerdict = null
        persist()
    }

    fun forget() {
        key = null
        paired = false
        sealed = ""
        anchorId = ""
        lastEpoch = -1
        lastSeq = -1
        lastVerdict = null
        store.saveBlob(KEY, "{}")
    }

    private fun persist() {
        store.saveBlob(
            KEY,
            JSONObject().put("v", FORMAT).put("paired", paired).put("sealed", sealed).put("anchor", anchorId)
                .put("at", pairedAt).put("wepoch", lastEpoch).put("cseq", lastSeq).toString(),
        )
    }

    /** Never throws: a signing problem must not stop an ALARM (a paired watch still accepts an unsigned ALARM). */
    fun sign(payload: Map<String, Any>): Map<String, Any> {
        val k = key ?: return payload
        val text = LinkCrypto.canonical(LinkCrypto.PHONE_TO_WATCH, LinkCrypto.PHONE_FIELDS, payload)
        return payload + ("mac" to LinkCrypto.mac(k, text))
    }

    fun verify(payload: Map<String, Any?>): Verdict {
        val k = key
        val mac = payload["mac"]?.toString()
        val verdict = when {
            !paired -> Verdict.OK
            k == null -> Verdict.KEY_LOST
            mac == null -> Verdict.MISSING
            LinkCrypto.same(
                mac,
                LinkCrypto.mac(k, LinkCrypto.canonical(LinkCrypto.WATCH_TO_PHONE, LinkCrypto.WATCH_FIELDS, payload)),
            ) -> Verdict.OK
            else -> Verdict.BAD
        }
        lastVerdict = verdict
        return verdict
    }

    /** Persisted replay window for signed watch controls; true (and recorded) only for a strictly newer message. */
    fun acceptControl(payload: Map<String, Any?>): Boolean {
        if (!paired) return true
        val epoch = (payload["wepoch"] as? Number)?.toInt() ?: return false
        val seq = (payload["cseq"] as? Number)?.toInt() ?: return false
        if (!WatchProtocol.isNewer(epoch, seq, lastEpoch, lastSeq)) return false
        lastEpoch = epoch
        lastSeq = seq
        persist()
        return true
    }

    fun status(): Map<String, Any?> = mapOf(
        "paired" to paired, "keyLost" to keyLost, "lastVerdict" to lastVerdict?.name?.lowercase(),
        "ageDays" to if (paired) ((epochSeconds() - pairedAt) / 86_400).coerceAtLeast(0) else null,
    )

    companion object {
        const val KEY = "transport"
        const val FORMAT = 2
    }
}

/**
 * Owner-verified pairing (ECDH P-256 with the numeric-comparison pattern of Bluetooth Secure Simple Pairing):
 *
 *     phone -> PAIR_BEGIN  pub, commit(nonce)
 *     watch -> REPLY       pub, nonce            both screens can now show the same six digits
 *     phone -> PAIR_NONCE  nonce                 the watch checks the commitment first
 *     watch -> ACCEPT      proof(key)            the owner pressed START on the watch
 *     phone -> PAIR_COMMIT proof(key)            the owner tapped "codes match" on the phone
 *
 * The commitment stops someone in the middle from searching for a key that yields the same digits. The key exists on
 * a device only after its owner step AND a valid proof from the other side. Nothing here logs or returns the key.
 */
class LinkPairing(
    private val auth: TransportAuth,
    private val clock: MonotonicClock,
    scheduler: TaskScheduler,
    private val send: (Map<String, Any>, Boolean) -> Unit,
    private val changed: (String) -> Unit,
    private val random: SecureRandom = SecureRandom(),
) {
    enum class Phase { IDLE, WAITING_FOR_WATCH, COMPARE, DONE, FAILED }

    private val timer = DeadlineTimer(clock, scheduler)
    private var keys: PairingKeys? = null
    private var nonce = ByteArray(0)
    private var watchPub = ByteArray(0)
    private var watchNonce = ByteArray(0)
    private var candidate: ByteArray? = null
    private var anchor = ""
    private var ownerConfirmed = false
    private var watchAccepted = false
    var phase = Phase.IDLE
        private set
    var reason: String? = null
        private set
    var code: String? = null
        private set

    val running: Boolean get() = phase == Phase.WAITING_FOR_WATCH || phase == Phase.COMPARE

    fun begin(anchorId: String) {
        reset()
        anchor = anchorId
        val own = PairingKeys(random)
        keys = own
        nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        phase = Phase.WAITING_FOR_WATCH
        timer.start(clock.elapsedMs() + TIMEOUT_MS) { fail("timeout") }
        send(
            mapOf(
                "protocol" to WatchProtocol.VERSION, "command" to "PAIR_BEGIN",
                "pub" to LinkCrypto.hex(own.publicBytes),
                "commit" to LinkCrypto.commitment(own.publicBytes, nonce),
            ),
            true,
        )
        changed("started")
    }

    fun onWatchMessage(payload: Map<String, Any?>) {
        if (!running) return
        when (payload["step"]?.toString()) {
            "REPLY" -> onReply(payload)
            "ACCEPT" -> onAccept(payload)
            "REFUSED" -> fail("watch_" + SecurityJournal.sanitize(payload["reason"]?.toString() ?: "refused", 24))
        }
    }

    private fun onReply(payload: Map<String, Any?>) {
        if (phase != Phase.WAITING_FOR_WATCH) return
        val own = keys ?: return
        val pub = LinkCrypto.unhex(payload["pub"]?.toString(), 64) ?: return fail("bad_reply")
        val theirs = LinkCrypto.unhex(payload["nonce"]?.toString(), NONCE_BYTES) ?: return fail("bad_reply")
        val secret = own.secretWith(pub) ?: return fail("bad_reply")
        watchPub = pub
        watchNonce = theirs
        candidate = LinkCrypto.linkKey(secret, own.publicBytes, pub, nonce, theirs)
        code = LinkCrypto.code(own.publicBytes, pub, nonce, theirs)
        phase = Phase.COMPARE
        send(
            mapOf("protocol" to WatchProtocol.VERSION, "command" to "PAIR_NONCE", "nonce" to LinkCrypto.hex(nonce)),
            false,
        )
        changed("compare")
    }

    private fun onAccept(payload: Map<String, Any?>) {
        if (phase != Phase.COMPARE) return
        val proof = payload["proof"]?.toString() ?: return fail("bad_proof")
        val own = keys ?: return
        val expected = candidate ?: return
        if (!LinkCrypto.same(proof, LinkCrypto.proof(expected, LinkCrypto.WATCH_TO_PHONE, "accept"))) {
            // Garmin documents the public key byte order but not that of the shared secret; try the other one once.
            val reversed = own.secretWith(watchPub)?.reversedArray() ?: return fail("bad_proof")
            val alternative = LinkCrypto.linkKey(reversed, own.publicBytes, watchPub, nonce, watchNonce)
            if (!LinkCrypto.same(proof, LinkCrypto.proof(alternative, LinkCrypto.WATCH_TO_PHONE, "accept"))) {
                return fail("bad_proof")
            }
            candidate = alternative
        }
        watchAccepted = true
        finishIfAgreed()
    }

    /** The owner compared the digits on the phone. */
    fun confirm(): Boolean {
        if (phase != Phase.COMPARE) return false
        ownerConfirmed = true
        finishIfAgreed()
        return true
    }

    fun ownerHasConfirmed() = ownerConfirmed

    private fun finishIfAgreed() {
        val k = candidate ?: return
        if (!watchAccepted || !ownerConfirmed) return changed("half_confirmed")
        // Stored first: if the Keystore refuses, neither side ends up believing it is paired.
        try {
            auth.install(k, anchor)
        } catch (_: Exception) {
            auth.forget()
            return fail("secure_storage")
        }
        send(
            mapOf(
                "protocol" to WatchProtocol.VERSION, "command" to "PAIR_COMMIT",
                "proof" to LinkCrypto.proof(k, LinkCrypto.PHONE_TO_WATCH, "commit"),
            ),
            false,
        )
        clearSecrets()
        phase = Phase.DONE
        changed("paired")
    }

    fun cancel(why: String = "cancelled") {
        if (!running) return
        send(mapOf("protocol" to WatchProtocol.VERSION, "command" to "PAIR_CANCEL"), false)
        fail(why)
    }

    private fun fail(why: String) {
        clearSecrets()
        phase = Phase.FAILED
        reason = why
        changed("failed_$why")
    }

    private fun reset() {
        clearSecrets()
        phase = Phase.IDLE
        reason = null
    }

    private fun clearSecrets() {
        timer.cancel()
        keys = null
        candidate = null
        code = null
        ownerConfirmed = false
        watchAccepted = false
    }

    fun status(): Map<String, Any?> = mapOf(
        "phase" to phase.name.lowercase(), "reason" to reason, "code" to code, "ownerConfirmed" to ownerConfirmed,
        "watchAccepted" to watchAccepted,
    )

    companion object {
        const val NONCE_BYTES = 16
        const val TIMEOUT_MS = 120_000L
    }
}
