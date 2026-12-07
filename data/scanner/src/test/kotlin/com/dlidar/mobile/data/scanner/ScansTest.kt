@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.scanner.scans.ScannerScansImpl
import com.dlidar.mobile.domain.model.Scan
import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScannerCandidate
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
        assertEquals(0, sent("scans.list") + sent("scans.rename") + sent("scans.delete"))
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
