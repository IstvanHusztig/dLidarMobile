@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.scanner.scans.ScannerScansImpl
import com.dlidar.mobile.domain.model.PassageSpan
import com.dlidar.mobile.domain.model.Scan
import com.dlidar.mobile.domain.model.ScanEvent
import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.testing.FakeScan
import com.dlidar.mobile.testing.FakeScanner
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The scans commands against the fake scanner, which plays the scanner's contract (open question 39). */
class ScansTest {

    private val fake = FakeScanner().apply {
        scans += FakeScan("c-scan-3", modified = 300, bytes = 30)
        scans += FakeScan("b-scan-2", modified = 200, bytes = 20, recording = true)
        scans += FakeScan("a-scan-1", modified = 100, bytes = 10)
    }

    private fun TestScope.connected(): Pair<ScannerRepositoryImpl, ScannerScansImpl> {
        val repository = ScannerRepositoryImpl(fake, DefaultProtocolSessionFactory(), backgroundScope, { Instant.EPOCH })
        repository.connect(ScannerCandidate("AA:BB", "dLidar", -50))
        runCurrent()
        return repository to ScannerScansImpl(repository)
    }

    private fun sent(cmd: String) = fake.requests.count { it["cmd"].toString() == "\"$cmd\"" }

    private fun remote(outcome: Outcome<*>) = ((outcome as Outcome.Failed).error as DomainError.Remote).code

    @After
    fun noProtocolViolations() {
        assertEquals(emptyList<String>(), fake.violations)
    }

    @Test
    fun `the list comes in pages, newest first`() = runTest {
        fake.scansPerAnswer = 2
        val (_, scans) = connected()

        val first = (scans.list() as Outcome.Ok<ScanPage>).value
        assertEquals(
            listOf(
                Scan("c-scan-3", Instant.ofEpochSecond(300), 30, false),
                Scan("b-scan-2", Instant.ofEpochSecond(200), 20, true),
            ),
            first.scans,
        )
        val second = (scans.list(first.more) as Outcome.Ok<ScanPage>).value
        assertEquals(listOf("a-scan-1"), second.scans.map { it.name })
        assertEquals(null, second.more)
    }

    @Test
    fun `rename and its refusals`() = runTest {
        val (_, scans) = connected()

        assertEquals(Outcome.Ok(Unit), scans.rename("a-scan-1", "barn north"))
        assertEquals("barn north", fake.scans.last().name)
        assertEquals("not_found", remote(scans.rename("gone", "x")))
        assertEquals("exists", remote(scans.rename("barn north", "c-scan-3")))
        assertEquals("bad_request", remote(scans.rename("barn north", "a/b")))
        assertEquals(Outcome.Failed(DomainError.Busy), scans.rename("b-scan-2", "x"))
    }

    @Test
    fun `delete and its refusals`() = runTest {
        val (_, scans) = connected()

        assertEquals(Outcome.Ok(Unit), scans.delete("a-scan-1"))
        assertEquals(listOf("c-scan-3", "b-scan-2"), fake.scans.map { it.name })
        assertEquals("not_found", remote(scans.delete("a-scan-1")))
        assertEquals(Outcome.Failed(DomainError.Busy), scans.delete("b-scan-2"))
    }

    @Test
    fun `an older scanner gets no scan command`() = runTest {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.SHUTDOWN_COMMANDS)
        val (repository, scans) = connected()

        assertFalse(repository.snapshot.value.canListScans)
        assertEquals(Outcome.Failed(DomainError.NotSupported), scans.list())
        assertEquals(Outcome.Failed(DomainError.NotSupported), scans.rename("a-scan-1", "x"))
        assertEquals(Outcome.Failed(DomainError.NotSupported), scans.delete("a-scan-1"))
        assertEquals(Outcome.Failed(DomainError.NotSupported), scans.summary("a-scan-1"))
        assertEquals(0, sent("scans.list") + sent("scans.rename") + sent("scans.delete") + sent("scans.summary"))
    }

    @Test
    fun `a scan summary carries its timed warnings, errors and blind passages`() = runTest {
        fake.scanSummaries["c-scan-3"] = FakeScanner.scanSummary(
            decision = "sensor stamps accepted",
            events = listOf(
                FakeScanner.scanEvent(null, "warning", "storage_slow", "The USB drive is slow."),
                FakeScanner.scanEvent(30.0, "warning", "blind_passage", "WARNING: blind passage", FakeScanner.savedPassage(30.0, 11.0, "recording_end")),
                FakeScanner.scanEvent(41.5, "error", "sensor_fault", "ERROR: the sensor reports a fault"),
                FakeScanner.scanEvent(50.0, "warning", "new_kind", "Something new."),
            ),
            truncated = 40,
        )
        val (repository, scans) = connected()
        assertTrue(repository.snapshot.value.canReadScanSummary)

        val report = (scans.summary("c-scan-3") as Outcome.Ok<ScanReport>).value
        assertEquals("sensor stamps accepted", report.summary?.decision)
        assertTrue(report.eventsRecorded)
        assertEquals(40, report.leftOut)
        assertEquals(
            listOf(
                ScanEvent(null, false, WarningKind.StorageSlow, "The USB drive is slow."),
                ScanEvent(30.0, false, WarningKind.BlindPassage, "WARNING: blind passage", PassageSpan(30.0, 11.0, endedWithRecording = true)),
                ScanEvent(41.5, true, WarningKind.SensorFault, "ERROR: the sensor reports a fault"),
                ScanEvent(50.0, false, WarningKind.Unknown("new_kind"), "Something new."),
            ),
            report.events,
        )
        assertEquals(listOf("c-scan-3"), fake.summaryRequests)
    }

    @Test
    fun `a scan summary without summary, from an older scan, or not to be read`() = runTest {
        fake.scanSummaries["c-scan-3"] = FakeScanner.scanSummary(
            decision = null,
            events = listOf(FakeScanner.scanEvent(12.0, "warning", "blind_passage", "WARNING: blind passage", FakeScanner.savedPassage(12.0, null))),
            eventsRecorded = false,
        )
        val (_, scans) = connected()

        val report = (scans.summary("c-scan-3") as Outcome.Ok<ScanReport>).value
        assertEquals(null, report.summary)
        assertFalse(report.eventsRecorded)
        assertEquals(0, report.leftOut)
        assertEquals(PassageSpan(12.0, null, endedWithRecording = false), report.events.single().passage)
        assertEquals(Outcome.Failed(DomainError.Busy), scans.summary("b-scan-2"))
        assertEquals("not_found", remote(scans.summary("gone")))
    }

    @Test
    fun `each command is offered on its own`() = runTest {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.SHUTDOWN_COMMANDS + "scans.list")
        val (repository, scans) = connected()

        assertTrue(repository.snapshot.value.canListScans)
        assertFalse(repository.snapshot.value.canDeleteScans)
        assertTrue(scans.list() is Outcome.Ok)
        assertEquals(Outcome.Failed(DomainError.NotSupported), scans.delete("a-scan-1"))
    }

    @Test
    fun `not connected sends nothing`() = runTest {
        val (repository, scans) = connected()
        repository.disconnect()
        runCurrent()

        assertEquals(Outcome.Failed(DomainError.NotConnected), scans.delete("a-scan-1"))
        assertEquals(0, sent("scans.delete"))
    }
}
