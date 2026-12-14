package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.domain.model.ScannerCandidate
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
    fun `critical rules`() {
        assertTrue(SystemHealth(80.0, 98, 6000).temperatureCritical)
        assertFalse(SystemHealth(79.9, 98, 6000).temperatureCritical)
        assertFalse(SystemHealth(null, null, null).temperatureCritical)
        assertTrue(SystemHealth(60.0, 49, 0).fanCritical)
        assertFalse(SystemHealth(40.0, 0, 0).fanCritical)
        assertFalse(SystemHealth(60.0, 49, null).fanCritical)
    }

    @Test
    fun `each turn to critical is reported once, again only after it was back to normal`() = runTest {
        val repository = connected()
        val seen = mutableListOf<SystemHealth>()
        backgroundScope.launch { WatchSystemCritical(repository)().collect { seen += it } }
        runCurrent()

        // The scanner sends a reading every few seconds at most; the snapshot keeps only the newest.
        fun reading(temp: Double, percent: Int, rpm: Int) {
            fake.system(temp, percent, rpm)
            runCurrent()
        }
        reading(81.0, 98, 6000)
        reading(83.0, 98, 6000)
        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_001)
        runCurrent()
        reading(82.0, 98, 0)
        reading(70.0, 69, 4000)
        reading(80.5, 98, 6000)

        assertEquals(
            listOf(SystemHealth(81.0, 98, 6000), SystemHealth(82.0, 98, 0), SystemHealth(80.5, 98, 6000)),
            seen,
        )
    }
}
