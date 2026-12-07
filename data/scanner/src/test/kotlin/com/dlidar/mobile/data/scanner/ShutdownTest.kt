@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.scanner.command.SystemShutdownCommand
import com.dlidar.mobile.data.scanner.power.ScannerPowerImpl
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.testing.FakeScanner
import com.dlidar.mobile.testing.FakeStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** system.shutdown against the fake scanner, which plays the scanner's contract (open question 38). */
class ShutdownTest {

    private val fake = FakeScanner()

    private fun TestScope.connected(): Pair<ScannerRepositoryImpl, ScannerPowerImpl> {
        val repository = ScannerRepositoryImpl(fake, DefaultProtocolSessionFactory(), backgroundScope, { Instant.EPOCH })
        repository.connect(ScannerCandidate("AA:BB", "dLidar", -50))
        runCurrent()
        return repository to ScannerPowerImpl(repository)
    }

    private val shutdownRequests: List<JsonObject>
        get() = fake.requests.filter { it["cmd"].toString() == "\"system.shutdown\"" }

    @After
    fun noProtocolViolations() {
        assertEquals(emptyList<String>(), fake.violations)
    }

    @Test
    fun `the result is not read`() {
        assertEquals(Unit, SystemShutdownCommand.decode(JsonObject(emptyMap())))
        assertEquals(Unit, SystemShutdownCommand.decode(buildJsonObject { put("accepted", true) }))
        assertNull(SystemShutdownCommand.args())
    }

    @Test
    fun `hello listing the command offers shutdown, until the link drops`() = runTest {
        val (repository, _) = connected()
        assertTrue(repository.snapshot.value.canShutDown)

        // The next connection's hello decides anew.
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.LOG_COMMANDS)
        fake.dropLink()
        advanceTimeBy(1_100)
        runCurrent()
        assertFalse(repository.snapshot.value.canShutDown)
    }

    @Test
    fun `an older scanner gets no shutdown`() = runTest {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.LOG_COMMANDS)
        val (repository, power) = connected()

        assertFalse(repository.snapshot.value.canShutDown)
        assertEquals(Outcome.Failed(DomainError.NotSupported), power.shutDown())
        assertTrue(shutdownRequests.isEmpty())
    }

    @Test
    fun `an accepted shutdown sends one request without arguments`() = runTest {
        val (_, power) = connected()

        assertEquals(Outcome.Ok(Unit), power.shutDown())
        assertEquals(1, fake.shutdownsAccepted)
        assertNull(shutdownRequests.single()["args"])
    }

    @Test
    fun `any successful answer counts as accepted`() = runTest {
        fake.shutdownResult = JsonObject(emptyMap())
        val (_, power) = connected()

        assertEquals(Outcome.Ok(Unit), power.shutDown())
    }

    @Test
    fun `a recording is saved first, with its state events`() = runTest {
        fake.status = FakeStatus(state = "recording")
        val (repository, power) = connected()

        assertEquals(Outcome.Ok(Unit), power.shutDown())
        runCurrent()
        assertEquals(1, fake.shutdownsAccepted)
        assertEquals(RecordingState.Idle, repository.snapshot.value.status?.state)
    }

    @Test
    fun `an error answer is passed on`() = runTest {
        fake.scriptedErrors["system.shutdown"] = ArrayDeque(listOf("bad_request"))
        val (_, power) = connected()

        assertTrue(power.shutDown() is Outcome.Failed)
        assertEquals(0, fake.shutdownsAccepted)
    }

    @Test
    fun `no answer is a timeout`() = runTest {
        fake.silentCommands += "system.shutdown"
        val (_, power) = connected()

        assertEquals(Outcome.Failed(DomainError.Timeout), power.shutDown())
        assertEquals(1, shutdownRequests.size)
    }

    @Test
    fun `a link lost before the answer is reported`() = runTest {
        fake.silentCommands += "system.shutdown"
        val (_, power) = connected()

        val outcome = async { power.shutDown() }
        runCurrent()
        fake.dropLink()

        assertEquals(Outcome.Failed(DomainError.LinkLost), outcome.await())
    }

    @Test
    fun `nothing is sent without a live session`() = runTest {
        val (repository, power) = connected()
        repository.disconnect()
        runCurrent()

        assertEquals(Outcome.Failed(DomainError.NotConnected), power.shutDown())
        assertTrue(shutdownRequests.isEmpty())
    }
}
