package com.dlidar.mobile.presentation

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.scanner.ScannerRepositoryImpl
import com.dlidar.mobile.data.scanner.power.ScannerPowerImpl
import com.dlidar.mobile.data.scanner.scans.ScannerScansImpl
import com.dlidar.mobile.domain.usecase.DeleteScan
import com.dlidar.mobile.domain.usecase.ListScans
import com.dlidar.mobile.domain.usecase.ReadScanSummary
import com.dlidar.mobile.domain.usecase.RenameScan
import com.dlidar.mobile.presentation.status.ScanUseCases
import com.dlidar.mobile.data.scanner.wifi.ScannerWifiImpl
import com.dlidar.mobile.domain.model.Compatibility
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.WifiNetwork
import com.dlidar.mobile.domain.model.WifiSecurity
import com.dlidar.mobile.domain.model.WifiState
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.usecase.ConnectScanner
import com.dlidar.mobile.domain.usecase.DisconnectScanner
import com.dlidar.mobile.domain.usecase.DismissWarning
import com.dlidar.mobile.domain.usecase.JoinWifi
import com.dlidar.mobile.domain.usecase.ObserveScanner
import com.dlidar.mobile.domain.usecase.ReadScannerWifi
import com.dlidar.mobile.domain.usecase.RefreshStatus
import com.dlidar.mobile.domain.usecase.ShutDownScanner
import com.dlidar.mobile.domain.usecase.StartRecording
import com.dlidar.mobile.domain.usecase.StopRecording
import com.dlidar.mobile.presentation.status.StatusAction
import com.dlidar.mobile.presentation.status.StatusUiState
import com.dlidar.mobile.presentation.status.StatusUiState.Shutdown
import com.dlidar.mobile.presentation.status.StatusViewModel
import com.dlidar.mobile.testing.FakeScanner
import com.dlidar.mobile.testing.FakeStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** The status screen's ViewModel on the real repository and protocol stack, against the fake scanner. */
@OptIn(ExperimentalCoroutinesApi::class)
class StatusViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val fake = FakeScanner()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): Pair<StatusViewModel, ScannerRepositoryImpl> {
        val repository = ScannerRepositoryImpl(fake, DefaultProtocolSessionFactory(), backgroundScope, { Instant.EPOCH })
        val viewModel = StatusViewModel(
            ObserveScanner(repository),
            RefreshStatus(repository),
            ConnectScanner(repository),
            DisconnectScanner(repository),
            DismissWarning(repository),
            StartRecording(repository),
            StopRecording(repository),
            ReadScannerWifi(ScannerWifiImpl(repository)),
            ShutDownScanner(ScannerPowerImpl(repository), repository),
            ScannerScansImpl(repository).let { ScanUseCases(ListScans(it), RenameScan(it), DeleteScan(it), ReadScanSummary(it)) },
        )
        repository.connect(ScannerCandidate("AA:BB", "dLidar", -50))
        runCurrent()
        return viewModel to repository
    }

    @Test
    fun `the Wi-Fi row is read on connect and again when the screen is shown`() = runTest(dispatcher) {
        val (viewModel, repository) = viewModel()
        runCurrent()
        assertEquals(WifiState.Disconnected, viewModel.state.value.scannerWifi?.state)

        // Joined from the Wi-Fi setup; the status screen learns it when shown again.
        JoinWifi(ScannerWifiImpl(repository))(WifiNetwork("Home", WifiSecurity.Open, -50), null)
        viewModel.onAction(StatusAction.Shown)
        runCurrent()
        assertEquals("Home", viewModel.state.value.scannerWifi?.ssid)

        fake.dropLink()
        runCurrent()
        assertNull(viewModel.state.value.scannerWifi)
    }

    @Test
    fun `the screen follows a recording`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        assertTrue(viewModel.state.value.isLive)
        assertEquals(RecordingState.Idle, viewModel.state.value.status?.state)

        fake.changeStatus(FakeStatus(state = "recording"))
        fake.progress(3, 600)
        fake.warning("storage_slow", "The USB drive is slow; the recording may drop points.")
        runCurrent()
        viewModel.state.value.let {
            assertEquals(RecordingState.Recording, it.status?.state)
            assertEquals(3L, it.status?.chunks)
            assertEquals("The USB drive is slow; the recording may drop points.", it.warnings.single().text)
        }

        fake.changeStatus(fake.status.copy(state = "idle"))
        fake.summary()
        runCurrent()
        assertEquals("keep", viewModel.state.value.summary?.decision)
    }

    @Test
    fun `values stay visible but not live when the link drops`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.dropLink()
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.isLive)
        assertTrue(state.connection is ConnectionState.WaitingToRetry)
        assertEquals(RecordingState.Idle, state.status?.state)

        advanceTimeBy(1_100)
        runCurrent()
        assertTrue(viewModel.state.value.isLive)
    }

    @Test
    fun `a failed refresh is shown`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.silentCommands += "status.get"
        viewModel.onAction(StatusAction.Refresh)
        advanceTimeBy(5_100)
        runCurrent()
        assertEquals(DomainError.Timeout, viewModel.state.value.refreshError)

        // A new connection clears it.
        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_100)
        runCurrent()
        assertTrue(viewModel.state.value.isLive)
        assertEquals(null, viewModel.state.value.refreshError)
    }

    @Test
    fun `dismiss removes a warning and disconnect stops the link`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.warning("lens_dirty", "Clean the lens.")
        runCurrent()
        viewModel.onAction(StatusAction.DismissWarning(viewModel.state.value.warnings.single().id))
        runCurrent()
        assertTrue(viewModel.state.value.warnings.isEmpty())

        viewModel.onAction(StatusAction.Disconnect)
        runCurrent()
        assertEquals(ConnectionState.Disconnected, viewModel.state.value.connection)
        assertTrue(viewModel.state.value.canRetry)
        assertFalse(fake.isConnected)
    }

    @Test
    fun `start and stop follow the recording state`() = runTest(dispatcher) {
        fake.recordingAdvances = false
        val (viewModel, _) = viewModel()
        viewModel.state.value.let {
            assertTrue(it.showRecordingControls)
            assertTrue(it.canStart)
            assertFalse(it.canStop)
        }

        viewModel.onAction(StatusAction.StartRecording)
        runCurrent()
        assertEquals(RecordingState.Preparing, viewModel.state.value.status?.state)
        assertFalse(viewModel.state.value.canStart)
        assertTrue(viewModel.state.value.canStop)

        fake.changeStatus(fake.status.copy(state = "recording"))
        runCurrent()
        viewModel.onAction(StatusAction.StopRecording)
        runCurrent()
        viewModel.state.value.let {
            assertEquals(RecordingState.Finalizing, it.status?.state)
            assertTrue(it.saving)
            assertFalse(it.canStart)
            assertFalse(it.canStop)
        }
        assertEquals(listOf("recording.start", "recording.stop"), fake.commandNames.filter { it.startsWith("recording.") })
        assertEquals(emptyList<String>(), fake.violations)
    }

    @Test
    fun `busy is shown, and cleared when the state moves on`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        // The tap and the scanner's switch to finalizing cross: Start was still on.
        viewModel.onAction(StatusAction.StartRecording)
        fake.changeStatus(fake.status.copy(state = "finalizing"))
        runCurrent()
        assertTrue(viewModel.state.value.saving)
        assertEquals(
            StatusUiState.CommandFailure(StatusUiState.RecordingCommand.Start, DomainError.Busy),
            viewModel.state.value.commandFailure,
        )

        fake.changeStatus(fake.status.copy(state = "idle"))
        runCurrent()
        assertEquals(null, viewModel.state.value.commandFailure)
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun `a second tap while a command is on its way sends nothing`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.silentCommands += "recording.start"

        viewModel.onAction(StatusAction.StartRecording)
        runCurrent()
        assertFalse(viewModel.state.value.canStart)
        viewModel.onAction(StatusAction.StartRecording)
        runCurrent()
        assertEquals(1, fake.commandNames.count { it == "recording.start" })

        advanceTimeBy(5_100)
        runCurrent()
        assertEquals(DomainError.Timeout, viewModel.state.value.commandFailure?.error)
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun `a command lost with the link leaves no notice on the new connection`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.silentCommands += "recording.start"
        viewModel.onAction(StatusAction.StartRecording)
        runCurrent()

        fake.dropLink()
        runCurrent()
        advanceTimeBy(1_100)
        runCurrent()

        assertTrue(viewModel.state.value.isLive)
        assertEquals(null, viewModel.state.value.commandFailure)
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun `an older scanner shows no recording buttons`() = runTest(dispatcher) {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.OLD_COMMANDS)
        val (viewModel, _) = viewModel()
        assertTrue(viewModel.state.value.isLive)
        assertFalse(viewModel.state.value.showRecordingControls)
        assertFalse(viewModel.state.value.canStart)
    }

    @Test
    fun `another phone connected can be retried`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        fake.sendUnsolicitedError("too_many_clients")
        runCurrent()
        assertTrue(viewModel.state.value.connection is ConnectionState.Refused)
        assertTrue(viewModel.state.value.canRetry)

        viewModel.onAction(StatusAction.Retry)
        runCurrent()
        assertTrue(viewModel.state.value.isLive)
    }

    // --- Shutdown --------------------------------------------------------------------------

    private val shutdownRequests: Int get() = fake.commandNames.count { it == "system.shutdown" }

    /** One second of the countdown. */
    private fun TestScope.second(times: Int = 1) = repeat(times) {
        advanceTimeBy(1_000)
        runCurrent()
    }

    @Test
    fun `shut down is shown once hello is answered, and off only for an older scanner`() {
        val snapshot = ScannerSnapshot(
            connection = ConnectionState.Connected,
            compatibility = Compatibility.Compatible,
            canShutDown = true,
        )
        fun inState(state: RecordingState) = StatusUiState.from(snapshot.copy(status = ScannerStatus(state, 0, 0, true, "")))

        StatusUiState.from(snapshot).let {
            assertTrue(it.showShutdown)
            assertTrue(it.canShutDown)
        }
        // Spec: a recording does not block; the scanner saves it first.
        val states = listOf(
            RecordingState.Idle, RecordingState.Preparing, RecordingState.Recording, RecordingState.Finalizing,
            RecordingState.Error, RecordingState.Unknown("calibrating"),
        )
        for (state in states) assertTrue("$state", inState(state).canShutDown)

        // A scanner without the command: shown, but off.
        StatusUiState.from(snapshot.copy(canShutDown = false)).let {
            assertTrue(it.showShutdown)
            assertFalse(it.canShutDown)
        }
        // Before hello is answered nobody knows what the scanner takes.
        assertFalse(StatusUiState.from(snapshot.copy(compatibility = Compatibility.Unknown)).showShutdown)
        assertFalse(StatusUiState.from(snapshot.copy(connection = ConnectionState.Disconnected)).showShutdown)
        assertFalse(StatusUiState.from(snapshot.copy(connection = ConnectionState.Connecting(1))).showShutdown)
        assertFalse(StatusUiState.from(snapshot.copy(compatibility = Compatibility.UpdateAppRequired(2))).showShutdown)
        assertFalse(StatusUiState.from(snapshot.copy(compatibility = Compatibility.NotAnswering)).showShutdown)
        assertFalse(StatusUiState.from(snapshot.copy(connection = ConnectionState.Disconnected)).canShutDown)
    }

    @Test
    fun `an older scanner shows shut down switched off, and the action does nothing`() = runTest(dispatcher) {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.LOG_COMMANDS)
        val (viewModel, _) = viewModel()
        assertTrue(viewModel.state.value.showShutdown)
        assertFalse(viewModel.state.value.canShutDown)

        viewModel.onAction(StatusAction.ShutDown)
        second(10)
        assertNull(viewModel.state.value.shutdown)
        assertEquals(0, shutdownRequests)
    }

    @Test
    fun `the countdown runs from 5 to 1, then the shutdown is sent once`() = runTest(dispatcher) {
        fake.silentCommands += "system.shutdown"
        val (viewModel, _) = viewModel()
        assertTrue(viewModel.state.value.canShutDown)

        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        for (left in 5 downTo 1) {
            assertEquals(Shutdown.Countdown(left), viewModel.state.value.shutdown)
            assertEquals(0, shutdownRequests)
            advanceTimeBy(999)
            runCurrent()
            assertEquals(Shutdown.Countdown(left), viewModel.state.value.shutdown)
            advanceTimeBy(1)
            runCurrent()
        }

        // Nothing can be cancelled any more.
        assertEquals(Shutdown.Sending, viewModel.state.value.shutdown)
        assertEquals(1, shutdownRequests)
        viewModel.onAction(StatusAction.CancelShutdown)
        runCurrent()
        assertEquals(Shutdown.Sending, viewModel.state.value.shutdown)
        assertEquals(emptyList<String>(), fake.violations)
    }

    @Test
    fun `cancel stops the countdown and nothing is sent`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(2)
        assertEquals(Shutdown.Countdown(3), viewModel.state.value.shutdown)

        viewModel.onAction(StatusAction.CancelShutdown)
        runCurrent()
        assertNull(viewModel.state.value.shutdown)
        second(10)
        assertEquals(0, shutdownRequests)
        assertTrue(viewModel.state.value.isLive)

        // A new countdown starts from the top.
        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        assertEquals(Shutdown.Countdown(5), viewModel.state.value.shutdown)
    }

    @Test
    fun `a second press during the countdown changes nothing`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(2)
        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        assertEquals(Shutdown.Countdown(3), viewModel.state.value.shutdown)

        second(3)
        assertEquals(1, shutdownRequests)
    }

    @Test
    fun `a dropped link ends the countdown for good`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(2)

        fake.dropLink()
        runCurrent()
        assertNull(viewModel.state.value.shutdown)

        // Not sent after the reconnect either.
        second(10)
        assertTrue(viewModel.state.value.isLive)
        assertNull(viewModel.state.value.shutdown)
        assertFalse(viewModel.state.value.shutdownNotConfirmed)
        assertEquals(0, shutdownRequests)
    }

    @Test
    fun `a recording does not stop the shutdown, the scanner saves it first`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(2)

        // The button on the scanner.
        fake.changeStatus(fake.status.copy(state = "recording"))
        runCurrent()
        assertEquals(Shutdown.Countdown(3), viewModel.state.value.shutdown)
        assertTrue(viewModel.state.value.canShutDown)

        second(3)
        assertEquals(Shutdown.Done, viewModel.state.value.shutdown)
        assertEquals(1, fake.shutdownsAccepted)
        assertEquals("idle", fake.status.state)
    }

    @Test
    fun `an accepted shutdown closes the connection and stays shown until the screen is left`() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(5)

        assertEquals(Shutdown.Done, viewModel.state.value.shutdown)
        assertEquals(1, fake.shutdownsAccepted)
        assertEquals(ConnectionState.Disconnected, viewModel.state.value.connection)
        assertFalse(viewModel.state.value.shutdownNotConfirmed)

        // The Pi powers off; the app does not look for it.
        fake.dropLink()
        second(60)
        assertEquals(Shutdown.Done, viewModel.state.value.shutdown)
        assertEquals(ConnectionState.Disconnected, viewModel.state.value.connection)
        assertEquals(1, fake.connectAttempts)
        assertEquals(1, shutdownRequests)

        // Close.
        viewModel.onAction(StatusAction.Disconnect)
        runCurrent()
        assertNull(viewModel.state.value.shutdown)
    }

    @Test
    fun `an error answer means not confirmed, and the next countdown clears the notice`() = runTest(dispatcher) {
        fake.scriptedErrors["system.shutdown"] = ArrayDeque(listOf("failed"))
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(5)

        assertNull(viewModel.state.value.shutdown)
        assertTrue(viewModel.state.value.shutdownNotConfirmed)
        assertTrue(viewModel.state.value.isLive)

        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        assertFalse(viewModel.state.value.shutdownNotConfirmed)
        assertEquals(Shutdown.Countdown(5), viewModel.state.value.shutdown)
    }

    @Test
    fun `no answer means not confirmed, and the scanner stays connected`() = runTest(dispatcher) {
        fake.silentCommands += "system.shutdown"
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(5)
        assertEquals(Shutdown.Sending, viewModel.state.value.shutdown)

        advanceTimeBy(5_100)
        runCurrent()
        assertNull(viewModel.state.value.shutdown)
        assertTrue(viewModel.state.value.shutdownNotConfirmed)
        assertTrue(viewModel.state.value.isLive)
        assertEquals(1, shutdownRequests)
    }

    @Test
    fun `a link lost before the answer stays reported until the scanner is connected again`() = runTest(dispatcher) {
        fake.silentCommands += "system.shutdown"
        val (viewModel, _) = viewModel()
        viewModel.onAction(StatusAction.ShutDown)
        second(5)

        fake.dropLink()
        runCurrent()
        assertNull(viewModel.state.value.shutdown)
        assertTrue(viewModel.state.value.shutdownNotConfirmed)
        assertTrue(viewModel.state.value.connection is ConnectionState.WaitingToRetry)

        advanceTimeBy(1_100)
        runCurrent()
        assertTrue(viewModel.state.value.isLive)
        assertFalse(viewModel.state.value.shutdownNotConfirmed)
        assertEquals(1, shutdownRequests)
    }
}
