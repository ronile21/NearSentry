package com.nearsentry.sentry

import java.util.PriorityQueue

/**
 * Deterministic virtual platform.
 *
 * Two clocks model Android precisely:
 *  - `elapsed` (SystemClock.elapsedRealtime): keeps counting through deep sleep.
 *  - `uptime` (what Handler delays follow): stops while the CPU sleeps.
 * [advance] moves both; [deepSleep] moves only `elapsed`.
 */
class VirtualTime : MonotonicClock, TaskScheduler {
    var elapsed = 1_000_000L
        private set
    private var uptime = 0L
    private var sequence = 0L

    private class Entry(val due: Long, val seq: Long, val task: Runnable, var cancelled: Boolean = false)

    private val queue = PriorityQueue<Entry>(compareBy<Entry>({ it.due }, { it.seq }))

    override fun elapsedMs(): Long = elapsed

    override fun postDelayed(delayMs: Long, task: Runnable): Cancellable {
        val entry = Entry(uptime + delayMs.coerceAtLeast(0), sequence++, task)
        queue.add(entry)
        return Cancellable { entry.cancelled = true }
    }

    fun advance(ms: Long) {
        val target = uptime + ms
        while (true) {
            val next = queue.peek() ?: break
            if (next.due > target) break
            queue.poll()
            if (next.cancelled) continue
            val step = next.due - uptime
            uptime = next.due
            elapsed += step
            next.task.run()
        }
        elapsed += target - uptime
        uptime = target
    }

    /** Device sleeps: wall/elapsed time passes, scheduler delays do not. */
    fun deepSleep(ms: Long) {
        elapsed += ms
    }

    fun runPending() = advance(0)

    fun pendingCount(): Int = queue.count { !it.cancelled }
}

class FakeStore : SentryStore {
    var settings = SentrySettings(
        onboardingComplete = true,
        graceSeconds = 3,
        soundEnabled = true,
        vibrationEnabled = true,
        telemetryRetention = 250,
        simulationMode = false,
    )
    private var anchorId: String? = "garmin-1"
    private var anchorName: String? = "Fenix 7X"
    private var armed = false
    private var generation = 0
    val records = mutableListOf<TelemetryRecord>()

    override fun settings() = settings
    override fun saveSettings(settings: SentrySettings) {
        this.settings = settings
    }

    override fun anchorId() = anchorId
    override fun anchorName() = anchorName
    override fun saveAnchor(id: String, name: String) {
        anchorId = id
        anchorName = name
    }

    fun clearAnchor() {
        anchorId = null
    }

    override fun armedIntended() = armed
    override fun setArmedIntended(value: Boolean) {
        armed = value
    }

    var flightStarted = 0L
    override fun flightStartedEpochSeconds() = flightStarted
    override fun setFlightStartedEpochSeconds(value: Long) {
        flightStarted = value
    }

    var flightSeenOff = false
    override fun flightRadioSeenOff() = flightSeenOff
    override fun setFlightRadioSeenOff(value: Boolean) {
        flightSeenOff = value
    }

    override fun nextRuntimeGeneration() = ++generation
    private var watchEpoch = 0
    override fun nextWatchEpoch(floor: Int): Int {
        watchEpoch = maxOf(watchEpoch + 1, floor)
        return watchEpoch
    }
    override fun runtimeGeneration() = generation
    val blobs = mutableMapOf<String, String>()
    override fun blob(key: String): String? = blobs[key]
    override fun saveBlob(key: String, value: String) {
        blobs[key] = value
    }
    override fun appendTelemetry(record: TelemetryRecord) {
        records += record
    }

    override fun telemetry(): List<Map<String, Any?>> = records.reversed().map { it.toMap() }
}

class FakePrerequisites : PrerequisitePort {
    var failing: List<String> = emptyList()
    var airplane = false
    override fun snapshot(): List<Map<String, Any?>> = emptyList()
    override fun failingRequired(): List<String> = failing
    override fun airplaneModeOn(): Boolean = airplane
}

class FakeMonitor(private val time: VirtualTime) : AnchorMonitor {
    var listener: ((AnchorObservation) -> Unit)? = null
    var startCount = 0
    var stopCount = 0
    var refreshCount = 0
    var respondToRefresh = true
    var currentStatus = AnchorStatus.PRESENT

    override fun start(enrolledAnchorId: String?, listener: (AnchorObservation) -> Unit) {
        startCount++
        this.listener = listener
    }

    override fun stop() {
        stopCount++
        listener = null
    }

    override fun refresh() {
        refreshCount++
        if (respondToRefresh) emit(currentStatus, "refresh")
    }

    override fun availableAnchors() = listOf(AnchorDescriptor("garmin-1", "Fenix 7X", "connected"))

    fun emit(status: AnchorStatus, reason: String = "test", rssi: Int? = null) {
        currentStatus = if (status == AnchorStatus.UNKNOWN) currentStatus else status
        listener?.invoke(
            AnchorObservation(
                anchorId = "garmin-1",
                monotonicTimestampMs = time.elapsedMs(),
                status = status,
                source = "test_monitor",
                rssi = rssi,
                confidence = "high",
                diagnosticReason = reason,
            ),
        )
    }
}

class FakeWatch(private val time: VirtualTime? = null) : WatchLink {
    /** When true the fake watch acknowledges every state command like a healthy watch app. */
    var autoAck = true
    var inbound: ((Map<String, Any?>) -> Unit)? = null
    val sent = mutableListOf<Map<String, Any>>()
    val openRequests = mutableListOf<Boolean>()
    var listenCalls = 0
    var sendStatus = "watch:message_success"

    override fun setInboundListener(listener: ((Map<String, Any?>) -> Unit)?) {
        inbound = listener
    }

    override fun setTraceListener(listener: ((String) -> Unit)?) = Unit

    override fun listen(anchorId: String?, callback: (String) -> Unit) {
        listenCalls++
        callback("watch:listen_registered")
    }

    override fun send(
        anchorId: String?,
        payload: Map<String, Any>,
        requestOpen: Boolean,
        callback: (String) -> Unit,
    ) {
        sent += payload
        openRequests += requestOpen
        callback(sendStatus)
        val command = payload["command"].toString()
        if (autoAck && command in WatchProtocol.RELIABLE_COMMANDS) {
            time?.postDelayed(50) { inbound?.invoke(ack(payload)) }
        }
    }

    fun ack(payload: Map<String, Any>, status: String = "ok"): Map<String, Any?> = mapOf(
        "type" to "ACK",
        "protocol" to 2,
        "command" to payload["command"],
        "status" to status,
        "armed" to (payload["command"] == "ARMED" || payload["command"] == "ALARM"),
        "epoch" to payload["epoch"],
        "seq" to payload["seq"],
    )

    fun commands(): List<String> = sent.map { it["command"].toString() }
}

class FakeAlarm : AlarmEffects {
    var startCount = 0
    var stopCount = 0
    var active = false
    var lastStarted: SentrySettings? = null
    var elevations = 0
    var flashOn = false
    var locating = false
    var previews = 0
    override fun start(settings: SentrySettings) {
        startCount++
        active = true
        lastStarted = settings
    }

    override fun elevate(settings: SentrySettings) { elevations++ }
    override fun flash(on: Boolean) { flashOn = on }
    override fun locate(on: Boolean) { locating = on }
    override fun preview(settings: SentrySettings, flash: Boolean) { previews++ }

    override fun stop() {
        stopCount++
        active = false
    }
}

class FakeHost : HostControl {
    var startCount = 0
    var stopCount = 0
    var failStart: Exception? = null
    override fun startMonitoringService() {
        failStart?.let { throw it }
        startCount++
    }

    override fun stopMonitoringService() {
        stopCount++
    }
}

class FakeNotifier : HealthNotifier {
    val statuses = mutableListOf<Pair<NativeProtectionState, String>>()
    val degradedReasons = mutableListOf<String>()
    var clearCount = 0
    override fun showStatus(state: NativeProtectionState, message: String) {
        statuses += state to message
    }

    override fun degraded(reason: String) {
        degradedReasons += reason
    }

    override fun clearDegraded() {
        clearCount++
    }

    val challenges = mutableListOf<Long>()
    var challengeClearCount = 0
    override fun showChallenge(windowMs: Long) {
        challenges += windowMs
    }

    override fun clearChallenge() {
        challengeClearCount++
    }
}

class FakeWakeLock : WakeLockPort {
    var held = false
    var acquireCount = 0
    var lastMaxHoldMs = 0L
    override fun acquire(maxHoldMs: Long) {
        held = true
        acquireCount++
        lastMaxHoldMs = maxHoldMs
    }

    override fun release() {
        held = false
    }
}

class FakeTicker : HealthTicker {
    var running = false
    private var tick: (() -> Unit)? = null
    override fun start(intervalMs: Long, tick: () -> Unit) {
        running = true
        this.tick = tick
    }

    override fun stop() {
        running = false
    }

    fun fire() = tick?.invoke()
}

class FakeLocation : LocationSource {
    var fix: LocationFix? = null
    var cap = LocationCapability.AVAILABLE
    override fun capability() = cap
    override fun lastFix() = fix
}

class FakeMotion : MotionSource {
    var running = false
    var cap = MotionCapability.AVAILABLE
    private var listener: ((MotionSample) -> Unit)? = null
    override fun capability() = cap
    override fun start(listener: (MotionSample) -> Unit) {
        running = true
        this.listener = listener
    }

    override fun stop() {
        running = false
        listener = null
    }

    fun emit(sample: MotionSample) {
        listener?.invoke(sample)
    }
}

/** Wires a complete coordinator over the virtual platform. */
class FakeLocker(var cap: LockCapability = LockCapability.AVAILABLE) : PhoneLocker {
    var locks = 0
    override fun capability() = cap
    override fun lockNow(): Boolean { locks++; return cap == LockCapability.AVAILABLE }
}

/** Reversible stand-in for the Keystore; [lost] models a Keystore that dropped its key. */
class FakeVault : SecretVault {
    var lost = false
    var refuseSeal = false
    override fun seal(secret: ByteArray): String {
        check(!refuseSeal) { "keystore refused" }
        return LinkCrypto.hex(secret.reversedArray())
    }

    override fun open(sealed: String): ByteArray? = if (lost) null else LinkCrypto.unhex(sealed, 32)?.reversedArray()
}

class Rig(startEpochSeconds: Long = 1_000L) {
    val vault = FakeVault()
    /** Mutable wall clock (seconds) used for flight-mode duration and watch epochs. */
    var wallSeconds = startEpochSeconds
    val time = VirtualTime()
    val store = FakeStore()
    val prerequisites = FakePrerequisites()
    val monitor = FakeMonitor(time)
    val watch = FakeWatch(time)
    val alarm = FakeAlarm()
    val host = FakeHost()
    val notifier = FakeNotifier()
    val wake = FakeWakeLock()
    val ticker = FakeTicker()
    val location = FakeLocation()
    val motion = FakeMotion()
    val locker = FakeLocker()
    var coordinator = build()

    fun build() = ProtectionCoordinator(
        store = store,
        prerequisites = prerequisites,
        monitor = monitor,
        watch = watch,
        alarm = alarm,
        host = host,
        notifier = notifier,
        clock = time,
        scheduler = time,
        wakeLock = wake,
        ticker = ticker,
        appVersion = "test",
        wallClock = { "2026-01-01T00:00:00Z" },
        epochSeconds = { wallSeconds },
        motion = motion,
        location = location,
        zone = java.time.ZoneOffset.UTC,
        phoneLocker = locker,
        secretVault = vault,
    )

    /** Simulates the process being killed and recreated with durable state intact. */
    fun restartProcess() {
        coordinator = build()
    }

    val state get() = coordinator.state()

    /** Simulates what SentryService does once Android starts it. */
    fun startService() {
        coordinator.onServiceStarted()
        coordinator.startMonitoringIfArmed()
        time.runPending()
    }

    fun emit(status: AnchorStatus, reason: String = "test", rssi: Int? = null) {
        monitor.emit(status, reason, rssi)
        time.runPending()
    }

    fun armAndProtect() {
        coordinator.arm()
        startService()
        emit(AnchorStatus.PRESENT)
    }
}
