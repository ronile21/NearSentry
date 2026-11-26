package com.nearsentry.sentry

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SentryRepositoryTest {
    private lateinit var context: Context
    private lateinit var repository: SentryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("nearsentry", Context.MODE_PRIVATE).edit().clear().commit()
        repository = SentryRepository(context)
    }

    private fun record(n: Int) = TelemetryRecord(
        wallTimestamp = "t$n",
        monotonicMs = n.toLong(),
        previousState = "a",
        nextState = "b",
        trigger = "trigger$n",
        source = "test",
        detail = "d",
        anchorId = "x",
        rssi = null,
        confidence = null,
        runtimeGeneration = 1,
        appVersion = "test",
    )

    @Test
    fun defaultsAreSafe() {
        val settings = repository.settings()
        assertEquals(3, settings.graceSeconds)
        assertTrue(settings.soundEnabled)
        assertTrue(settings.vibrationEnabled)
        assertFalse(settings.simulationMode)
        assertFalse(repository.armedIntended())
        assertNull(repository.anchorId())
    }

    @Test
    fun settingsAreClampedOnWriteAndRead() {
        repository.saveSettings(repository.settings().copy(graceSeconds = 99, telemetryRetention = 1))
        assertEquals(15, repository.settings().graceSeconds)
        assertEquals(50, repository.settings().telemetryRetention)
        repository.saveSettings(repository.settings().copy(graceSeconds = -4))
        assertEquals(1, repository.settings().graceSeconds)
    }

    @Test
    fun armedIntentAndAnchorSurviveANewRepositoryInstance() {
        repository.saveAnchor("42", "Fenix 7X")
        repository.setArmedIntended(true)
        val reopened = SentryRepository(context)
        assertTrue(reopened.armedIntended())
        assertEquals("42", reopened.anchorId())
        assertEquals("Fenix 7X", reopened.anchorName())
    }

    @Test
    fun runtimeGenerationAndWatchEpochOnlyIncrease() {
        assertEquals(1, repository.nextRuntimeGeneration())
        assertEquals(2, repository.nextRuntimeGeneration())
        assertEquals(2, repository.runtimeGeneration())
        assertEquals(10, repository.nextWatchEpoch(floor = 10))
        assertEquals(11, repository.nextWatchEpoch(floor = 3))
        assertEquals(500, repository.nextWatchEpoch(floor = 500))
    }

    @Test
    fun telemetryIsReturnedNewestFirstAndBoundedByRetention() {
        repository.saveSettings(repository.settings().copy(telemetryRetention = 50))
        for (n in 1..60) repository.appendTelemetry(record(n))
        val entries = repository.telemetry()
        assertEquals(50, entries.size)
        assertEquals("trigger60", entries.first()["trigger"])
        assertEquals("trigger11", entries.last()["trigger"])
    }

    @Test
    fun loweringRetentionTrimsExistingTelemetry() {
        repository.saveSettings(repository.settings().copy(telemetryRetention = 1000))
        for (n in 1..120) repository.appendTelemetry(record(n))
        repository.saveSettings(repository.settings().copy(telemetryRetention = 50))
        assertEquals(50, repository.telemetry().size)
    }

    @Test
    fun corruptTelemetryIsDiscardedInsteadOfCrashing() {
        context.getSharedPreferences("nearsentry", Context.MODE_PRIVATE)
            .edit().putString("telemetry", "{not json").commit()
        assertTrue(repository.telemetry().isEmpty())
        repository.appendTelemetry(record(1))
        assertEquals(1, repository.telemetry().size)
    }

    @Test
    fun telemetryNeverContainsAnythingBeyondTheDeclaredSchema() {
        repository.appendTelemetry(record(1))
        val keys = repository.telemetry().single().keys
        assertEquals(
            setOf(
                "eventId", "wallTimestamp", "monotonicMs", "previousState", "nextState",
                "trigger", "source", "detail", "anchorId", "rssi", "confidence",
                "runtimeGeneration", "appVersion",
            ),
            keys,
        )
    }
}
