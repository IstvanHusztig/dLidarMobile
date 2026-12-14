package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.usecase.WatchSystemCritical
import com.dlidar.mobile.testing.FakeScanner
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SystemHealthTest {
    private val fake = FakeScanner()

    private fun TestScope.connected() =
        ScannerRepositoryImpl(fake, DefaultProtocolSessionFactory(), backgroundScope, { Instant.EPOCH }).also {
            it.connect(ScannerCandidate("AA:BB", "dLidar", -50))
            runCurrent()
        }

    @After
    fun noProtocolViolations() = assertEquals(emptyList<String>(), fake.violations)

    @Test
    fun `the system event and status get bring the temperature and fan`() = runTest {
        val repository = connected()
        assertNull(repository.snapshot.value.system)

        fake.system(cpuTempC = 47.9, fanPercent = 29, fanRpm = 3180)
        runCurrent()
        assertEquals(SystemHealth(47.9, 29, 3180), repository.snapshot.value.system)

        fake.system(cpuTempC = 50.0, fanPercent = null, fanRpm = null)
        repository.refreshStatus()
        runCurrent()
        assertEquals(SystemHealth(50.0, null, null), repository.snapshot.value.system)
    }

    @Test
    fun `the sensor event and status get bring the sensor's own status`() = runTest {
        val repository = connected()
        assertNull(repository.snapshot.value.sensor)

        fake.sensor(connected = false, state = null, cause = "the sensor sends no status: check its power and its Ethernet cable.")
        runCurrent()
        assertEquals(
            SensorStatus(false, null, false, false, null, "the sensor sends no status: check its power and its Ethernet cable."),
            repository.snapshot.value.sensor,
        )

        fake.sensor(connected = true, state = "error", fault = true, text = "Mid-360S state error, core 55.86 C; fatal 0x0116", coreTempC = 55.86)
        repository.refreshStatus()
        runCurrent()
        assertEquals(SensorStatus(true, "error", true, false, "Mid-360S state error, core 55.86 C; fatal 0x0116", null, coreTempC = 55.86), repository.snapshot.value.sensor)
    }

    @Test
    fun `the fan turning critical while the temperature already is buzzes, and again after it recovered`() = runTest {
        val repository = connected()
        val seen = mutableListOf<SystemHealth>()
        backgroundScope.launch { WatchSystemCritical(repository)().collect { seen += it } }
        runCurrent()

        // Spin-up reads 0 rpm once without fan_stopped: no alarm.
        for ((rpm, stopped) in listOf(0 to false, 6000 to false, 0 to true, 5000 to false, 0 to true)) {
            fake.system(85.0, 98, rpm, stopped)
            runCurrent()
        }

        assertEquals(
            listOf(SystemHealth(85.0, 98, 0, false), SystemHealth(85.0, 98, 0, true), SystemHealth(85.0, 98, 0, true)),
            seen,
        )
    }

    @Test
    fun `critical rules`() {
        assertTrue(SystemHealth(80.0, 98, 6000).temperatureCritical)
        assertFalse(SystemHealth(79.9, 98, 6000).temperatureCritical)
        assertFalse(SystemHealth(null, null, null).temperatureCritical)
        assertTrue(SystemHealth(60.0, 49, 0, fanStopped = true).fanCritical)
        assertFalse(SystemHealth(60.0, 49, 0, fanStopped = false).fanCritical)
        assertFalse(SystemHealth(60.0, 49, null, fanStopped = null).fanCritical)
    }

    @Test
    fun `each turn to critical is reported once, again only after it was back to normal`() = runTest {
        val repository = connected()
        val seen = mutableListOf<SystemHealth>()
        backgroundScope.launch { WatchSystemCritical(repository)().collect { seen += it } }
        runCurrent()

        // The scanner sends a reading every few seconds at most; the snapshot keeps only the newest.
        fun reading(temp: Double, percent: Int, rpm: Int, stopped: Boolean = false) {
            fake.system(temp, percent, rpm, stopped)
            runCurrent()
        }
        reading(81.0, 98, 6000)
        reading(83.0, 98, 6000)
        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_001)
        runCurrent()
        reading(82.0, 98, 0, stopped = true)
        reading(70.0, 69, 4000)
        reading(80.5, 98, 6000)

        assertEquals(
            listOf(SystemHealth(81.0, 98, 6000, false), SystemHealth(82.0, 98, 0, true), SystemHealth(80.5, 98, 6000, false)),
            seen,
        )
    }
}
