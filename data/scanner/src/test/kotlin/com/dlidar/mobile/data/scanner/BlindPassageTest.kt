package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.usecase.WatchNewBlindPassages
import com.dlidar.mobile.domain.usecase.WatchNewSensorFaults
import com.dlidar.mobile.testing.FakeScanner
import com.dlidar.mobile.testing.FakeStatus
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BlindPassageTest {
    private val fake = FakeScanner()

    private fun TestScope.connected() =
        ScannerRepositoryImpl(fake, DefaultProtocolSessionFactory(), backgroundScope, { Instant.EPOCH }).also {
            it.connect(ScannerCandidate("AA:BB", "dLidar", -50))
            runCurrent()
            fake.changeStatus(FakeStatus(state = "recording"))
            runCurrent()
        }

    @After
    fun noProtocolViolations() = assertEquals(emptyList<String>(), fake.violations)

    @Test
    fun `a blind passage opens and ends, and stays out of the warning list`() = runTest {
        val repository = connected()

        fake.blindPassage(since = 12.0)
        runCurrent()
        assertEquals(BlindPassage(since = 12.0, decidedAt = 15.0), repository.snapshot.value.blindPassage)
        assertTrue(repository.snapshot.value.warnings.isEmpty())

        fake.blindPassageEnd(recoveredAt = 20.0)
        runCurrent()
        assertNull(repository.snapshot.value.blindPassage)
        assertTrue(repository.snapshot.value.warnings.isEmpty())
    }

    @Test
    fun `status get brings back a passage that opened while the link was down`() = runTest {
        val repository = connected()
        fake.dropLink()
        runCurrent()
        fake.blindPassage(since = 30.0)

        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(30.0, repository.snapshot.value.blindPassage?.since)
    }

    @Test
    fun `a blind passage without its passage object is a generic warning`() = runTest {
        val repository = connected()
        fake.warning("blind_passage", "WARNING: blind passage")
        runCurrent()

        assertNull(repository.snapshot.value.blindPassage)
        assertEquals("WARNING: blind passage", repository.snapshot.value.warnings.single().text)
    }

    @Test
    fun `each new passage is reported once, not again after a reconnect`() = runTest {
        val repository = connected()
        val seen = mutableListOf<Double>()
        backgroundScope.launch { WatchNewBlindPassages(repository)().collect { seen += it.since } }
        runCurrent()

        fake.blindPassage(since = 12.0)
        runCurrent()
        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_001)
        runCurrent()
        fake.blindPassageEnd(recoveredAt = 20.0, note = "recording_end")
        fake.blindPassage(since = 40.0)
        runCurrent()

        assertEquals(listOf(12.0, 40.0), seen)
    }

    @Test
    fun `each new sensor fault is reported once, not again on a status read or a reconnect`() = runTest {
        val repository = connected()
        val seen = mutableListOf<String>()
        backgroundScope.launch { WatchNewSensorFaults(repository)().collect { seen += it.text } }
        runCurrent()

        fake.warning("sensor_fault", "ERROR: the sensor reports a fault: fatal 0x0116")
        fake.warning("sensor_warning", "WARNING: the sensor reports: warning 0x0104 window dirty")
        runCurrent()
        repository.refreshStatus()
        runCurrent()
        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_001)
        runCurrent()
        fake.warning("sensor_fault", "ERROR: the sensor reports a fault: fatal 0x0116, core 60 C")
        runCurrent()

        assertEquals(listOf("ERROR: the sensor reports a fault: fatal 0x0116", "ERROR: the sensor reports a fault: fatal 0x0116, core 60 C"), seen)
    }
}
