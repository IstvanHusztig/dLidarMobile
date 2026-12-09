package com.dlidar.mobile.presentation

import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.scanner.ScannerRepositoryImpl
import com.dlidar.mobile.data.scanner.power.ScannerPowerImpl
import com.dlidar.mobile.data.scanner.scans.ScannerScansImpl
import com.dlidar.mobile.data.scanner.wifi.ScannerWifiImpl
import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.usecase.ConnectScanner
import com.dlidar.mobile.domain.usecase.DeleteScan
import com.dlidar.mobile.domain.usecase.DisconnectScanner
import com.dlidar.mobile.domain.usecase.DismissWarning
import com.dlidar.mobile.domain.usecase.ListScans
import com.dlidar.mobile.domain.usecase.ObserveScanner
import com.dlidar.mobile.domain.usecase.ReadScannerWifi
import com.dlidar.mobile.domain.usecase.RefreshStatus
import com.dlidar.mobile.domain.usecase.ReadScanSummary
import com.dlidar.mobile.domain.usecase.RenameScan
import com.dlidar.mobile.domain.usecase.ShutDownScanner
import com.dlidar.mobile.domain.usecase.StartRecording
import com.dlidar.mobile.domain.usecase.StopRecording
import com.dlidar.mobile.presentation.status.DeleteStep
import com.dlidar.mobile.presentation.status.ScanAction
import com.dlidar.mobile.presentation.status.ScanReportUi
import com.dlidar.mobile.presentation.status.ScanUseCases
import com.dlidar.mobile.presentation.status.ScansUi
import com.dlidar.mobile.presentation.status.StatusAction
import com.dlidar.mobile.presentation.status.StatusUiState.Shutdown
import com.dlidar.mobile.presentation.status.StatusViewModel
import com.dlidar.mobile.testing.FakeScan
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

/** The Scans card's logic through the status ViewModel, on the real stack against the fake scanner. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScansViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val fake = FakeScanner().apply {
        scans += FakeScan("c-scan-3")
        scans += FakeScan("b-scan-2")
        scans += FakeScan("a-scan-1")
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        assertEquals(emptyList<String>(), fake.violations)
    }

    private fun TestScope.viewModel(): StatusViewModel = viewModelAndRepository().first

    private fun TestScope.viewModelAndRepository(): Pair<StatusViewModel, ScannerRepositoryImpl> {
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

    private fun TestScope.second(times: Int = 1) = repeat(times) {
        advanceTimeBy(1_000)
        runCurrent()
    }

    private fun sent(cmd: String) = fake.requests.count { it["cmd"].toString() == "\"$cmd\"" }

    private val StatusViewModel.scans: ScansUi get() = state.value.scans!!
    private val StatusViewModel.names: List<String> get() = scans.items.map { it.name }

    @Test
    fun `the list is read on connect, newest first, and every scan can be renamed and deleted`() = runTest(dispatcher) {
        val viewModel = viewModel()

        assertTrue(viewModel.scans.supported)
        assertEquals(listOf("c-scan-3", "b-scan-2", "a-scan-1"), viewModel.names)
        assertTrue(viewModel.scans.items.all { it.canRename && it.canDelete })
        assertFalse(viewModel.scans.loading)
        assertEquals(1, sent("scans.list"))
    }

    @Test
    fun `an older scanner shows the card without a list, and nothing is sent`() = runTest(dispatcher) {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.SHUTDOWN_COMMANDS)
        val viewModel = viewModel()

        assertFalse(viewModel.scans.supported)
        viewModel.onAction(ScanAction.Refresh)
        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        second(6)
        assertEquals(0, sent("scans.list") + sent("scans.delete"))
        assertNull(viewModel.scans.delete)
    }

    @Test
    fun `a scanner that only lists shows rename and delete switched off`() = runTest(dispatcher) {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.SHUTDOWN_COMMANDS + "scans.list")
        val viewModel = viewModel()

        assertEquals(3, viewModel.names.size)
        assertTrue(viewModel.scans.items.none { it.canRename || it.canDelete })
    }

    @Test
    fun `no card while the link is down`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.dropLink()
        runCurrent()

        assertNull(viewModel.state.value.scans)
    }

    @Test
    fun `the whole list is read, however many answers it takes`() = runTest(dispatcher) {
        fake.scansPerAnswer = 2
        val viewModel = viewModel()

        assertEquals(listOf("c-scan-3", "b-scan-2", "a-scan-1"), viewModel.names)
        assertEquals(2, sent("scans.list"))
        assertFalse(viewModel.scans.loading)
    }

    @Test
    fun `all scans are in one list`() = runTest(dispatcher) {
        fake.scans.clear()
        for (number in 25 downTo 1) fake.scans += FakeScan("x-scan-%02d".format(number))
        val viewModel = viewModel()

        assertEquals((25 downTo 1).map { "x-scan-%02d".format(it) }, viewModel.names)
    }

    private val StatusViewModel.selected: List<String> get() = scans.items.filter { it.selected }.map { it.name }

    @Test
    fun `the newest scan is selected until the user selects another`() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(listOf("c-scan-3"), viewModel.selected)

        viewModel.onAction(ScanAction.Select("a-scan-1"))
        runCurrent()
        assertEquals(listOf("a-scan-1"), viewModel.selected)
        assertEquals("a-scan-1", viewModel.scans.selected)

        // A name that is not listed changes nothing.
        viewModel.onAction(ScanAction.Select("nothing"))
        runCurrent()
        assertEquals("a-scan-1", viewModel.scans.selected)
    }

    @Test
    fun `a search hides the selection without changing it`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Select("a-scan-1"))
        viewModel.onAction(ScanAction.QueryChanged("b-"))
        runCurrent()
        assertTrue(viewModel.selected.isEmpty())
        assertEquals("a-scan-1", viewModel.scans.selected)

        viewModel.onAction(ScanAction.QueryChanged(""))
        runCurrent()
        assertEquals(listOf("a-scan-1"), viewModel.selected)
    }

    @Test
    fun `a renamed selection stays selected, a deleted one falls back to the newest`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Select("a-scan-1"))
        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        viewModel.onAction(ScanAction.RenameTextChanged(" barn north "))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        assertEquals(listOf("barn north"), viewModel.selected)

        viewModel.onAction(ScanAction.Delete("barn north"))
        second(6)
        assertFalse("barn north" in viewModel.names)
        assertEquals(listOf(viewModel.names.first()), viewModel.selected)
    }

    private fun StatusViewModel.decision(): String? =
        ((scans.report as? ScanReportUi.Shown)?.report?.summary?.decision)

    @Test
    fun `the selected scan's summary is read once per connection`() = runTest(dispatcher) {
        fake.scanSummaries["b-scan-2"] = FakeScanner.emptyScanSummary("host aligned")
        val viewModel = viewModel()
        assertEquals("sensor stamps accepted", viewModel.decision())

        viewModel.onAction(ScanAction.Select("b-scan-2"))
        runCurrent()
        assertEquals("host aligned", viewModel.decision())

        // Back to a scan read before: nothing is sent.
        viewModel.onAction(ScanAction.Select("c-scan-3"))
        runCurrent()
        assertEquals("sensor stamps accepted", viewModel.decision())
        assertEquals(listOf("c-scan-3", "b-scan-2"), fake.summaryRequests)
    }

    @Test
    fun `a scanner without scans summary shows the last recording, and nothing is sent for a selection`() = runTest(dispatcher) {
        fake.hello = FakeScanner.defaultHello(commands = FakeScanner.SCANS_COMMANDS)
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Select("a-scan-1"))
        runCurrent()

        assertEquals(ScanReportUi.LastRecording, viewModel.scans.report)
        assertEquals(0, sent("scans.summary"))
    }

    @Test
    fun `the scan being recorded gets its summary once it is saved`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.changeStatus(FakeStatus(state = "preparing"))
        fake.changeStatus(FakeStatus(state = "recording"))
        runCurrent()
        val recording = viewModel.scans.items.first().name
        assertEquals(recording, viewModel.scans.selected)
        assertEquals(ScanReportUi.BeingRecorded, viewModel.scans.report)
        assertFalse(recording in fake.summaryRequests)

        fake.changeStatus(FakeStatus(state = "finalizing"))
        fake.changeStatus(FakeStatus(state = "idle"))
        runCurrent()
        assertTrue(viewModel.scans.report is ScanReportUi.Shown)
        assertEquals(1, fake.summaryRequests.count { it == recording })
    }

    @Test
    fun `a scan the scanner is still saving is read again once the recording state moves`() = runTest(dispatcher) {
        fake.scriptedErrors["scans.summary"] = ArrayDeque(listOf("busy"))
        val viewModel = viewModel()
        assertEquals(ScanReportUi.BeingRecorded, viewModel.scans.report)

        // The save ends (here in error, which adds no scan): the summary is read again.
        fake.changeStatus(FakeStatus(state = "error"))
        runCurrent()
        assertEquals("sensor stamps accepted", viewModel.decision())
        assertEquals(2, sent("scans.summary"))
    }

    @Test
    fun `a failed summary read says so, and read again reads it`() = runTest(dispatcher) {
        fake.scriptedErrors["scans.summary"] = ArrayDeque(listOf("failed"))
        val viewModel = viewModel()
        assertEquals(ScanReportUi.Failed, viewModel.scans.report)

        viewModel.onAction(ScanAction.RetrySummary)
        runCurrent()
        assertEquals("sensor stamps accepted", viewModel.decision())
    }

    @Test
    fun `a renamed scan's summary is read under its new name`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.StartRename("c-scan-3"))
        viewModel.onAction(ScanAction.RenameTextChanged("barn"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()

        assertEquals("barn", viewModel.scans.selected)
        assertEquals(listOf("c-scan-3", "barn"), fake.summaryRequests)
        assertTrue(viewModel.scans.report is ScanReportUi.Shown)
    }

    @Test
    fun `the search filters by name, whatever the case`() = runTest(dispatcher) {
        fake.scans.clear()
        for (number in 25 downTo 1) fake.scans += FakeScan("x-scan-%02d".format(number))
        fake.scans.add(0, FakeScan("Barn north"))
        val viewModel = viewModel()

        viewModel.onAction(ScanAction.QueryChanged(" barn "))
        runCurrent()
        assertEquals(listOf("Barn north"), viewModel.names)
        assertTrue(viewModel.scans.hasScans)

        viewModel.onAction(ScanAction.QueryChanged("scan-1"))
        runCurrent()
        assertEquals((19 downTo 10).map { "x-scan-%02d".format(it) }, viewModel.names)

        viewModel.onAction(ScanAction.QueryChanged("nothing like it"))
        runCurrent()
        assertTrue(viewModel.names.isEmpty())
        assertTrue(viewModel.scans.hasScans)

        // The search stays while the list is read again.
        viewModel.onAction(ScanAction.QueryChanged("barn"))
        viewModel.onAction(ScanAction.Refresh)
        runCurrent()
        assertEquals("barn", viewModel.scans.query)
        assertEquals(listOf("Barn north"), viewModel.names)
    }

    @Test
    fun `a recording adds its scan, which is blocked until it is saved`() = runTest(dispatcher) {
        val viewModel = viewModel()

        fake.changeStatus(FakeStatus(state = "preparing"))
        fake.changeStatus(FakeStatus(state = "recording"))
        runCurrent()
        val newest = viewModel.scans.items.first()
        assertTrue(newest.recording)
        assertFalse(newest.canRename || newest.canDelete)
        assertTrue(viewModel.scans.items.drop(1).all { it.canRename && it.canDelete })

        fake.changeStatus(FakeStatus(state = "finalizing"))
        fake.changeStatus(FakeStatus(state = "idle"))
        runCurrent()
        assertEquals(4, viewModel.names.size)
        assertTrue(viewModel.scans.items.first().canDelete)
    }

    @Test
    fun `a failed read keeps the list and says so, refresh reads again`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.scriptedErrors["scans.list"] = ArrayDeque(listOf("failed"))

        viewModel.onAction(ScanAction.Refresh)
        runCurrent()
        assertTrue(viewModel.scans.readFailed)
        assertEquals(3, viewModel.names.size)

        fake.scans.removeAt(0)
        viewModel.onAction(ScanAction.Refresh)
        runCurrent()
        assertFalse(viewModel.scans.readFailed)
        assertEquals(listOf("b-scan-2", "a-scan-1"), viewModel.names)
    }

    @Test
    fun `rename checks the name, sends once and shows the new name`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        runCurrent()
        assertEquals("a-scan-1", viewModel.scans.rename?.text)
        assertEquals(ScanNameProblem.Same, viewModel.scans.rename?.problem)

        viewModel.onAction(ScanAction.RenameTextChanged("a/b"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        assertEquals(ScanNameProblem.BadCharacters, viewModel.scans.rename?.problem)
        viewModel.onAction(ScanAction.RenameTextChanged("c-scan-3"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        assertEquals(ScanNameProblem.Exists, viewModel.scans.rename?.problem)
        assertEquals(0, sent("scans.rename"))

        viewModel.onAction(ScanAction.RenameTextChanged("barn north"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        assertNull(viewModel.scans.rename)
        assertEquals(1, sent("scans.rename"))
        assertEquals(listOf("c-scan-3", "b-scan-2", "barn north"), viewModel.names)
    }

    @Test
    fun `a refused rename keeps the card open with what was typed`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.scriptedErrors["scans.rename"] = ArrayDeque(listOf("bad_request"))

        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        viewModel.onAction(ScanAction.RenameTextChanged("barn"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        viewModel.scans.rename!!.let {
            assertEquals("barn", it.text)
            assertTrue(it.failed)
            assertFalse(it.sending)
        }

        viewModel.onAction(ScanAction.CancelRename)
        runCurrent()
        assertNull(viewModel.scans.rename)
        assertEquals("a-scan-1", viewModel.names.last())
    }

    @Test
    fun `delete counts down from 5, then sends one request and the scan is gone`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        runCurrent()
        assertEquals(DeleteStep.Countdown("b-scan-2", 5), viewModel.scans.delete)
        for (left in 4 downTo 1) {
            second()
            assertEquals(DeleteStep.Countdown("b-scan-2", left), viewModel.scans.delete)
            assertEquals(0, sent("scans.delete"))
        }
        second()
        assertNull(viewModel.scans.delete)
        assertNull(viewModel.scans.deleteNotConfirmed)
        assertEquals(1, sent("scans.delete"))
        assertEquals(listOf("c-scan-3", "a-scan-1"), viewModel.names)
        assertEquals(listOf("c-scan-3", "a-scan-1"), fake.scans.map { it.name })
    }

    @Test
    fun `cancel stops the countdown and nothing is sent, a new delete starts from 5`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        second(3)

        viewModel.onAction(ScanAction.CancelDelete)
        second(5)
        assertNull(viewModel.scans.delete)
        assertEquals(0, sent("scans.delete"))
        assertEquals(3, viewModel.names.size)

        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        runCurrent()
        assertEquals(DeleteStep.Countdown("a-scan-1", 5), viewModel.scans.delete)
    }

    @Test
    fun `a dropped link ends the countdown, also after the reconnect`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        second(2)

        fake.dropLink()
        runCurrent()
        assertNull(viewModel.state.value.scans?.delete)
        second(10)
        assertTrue(viewModel.state.value.isLive)
        assertNull(viewModel.scans.delete)
        assertEquals(0, sent("scans.delete"))
    }

    @Test
    fun `a delete that is not confirmed is named, and the list is read again`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.scriptedErrors["scans.delete"] = ArrayDeque(listOf("failed"))
        val reads = sent("scans.list")

        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        second(5)
        assertNull(viewModel.scans.delete)
        assertEquals("b-scan-2", viewModel.scans.deleteNotConfirmed)
        assertEquals(3, viewModel.names.size)
        assertEquals(reads + 1, sent("scans.list"))

        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        runCurrent()
        assertNull(viewModel.scans.deleteNotConfirmed)
    }

    @Test
    fun `one action at a time, also with shutdown`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        runCurrent()
        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        assertEquals(DeleteStep.Countdown("b-scan-2", 5), viewModel.scans.delete)
        assertNull(viewModel.scans.rename)
        assertNull(viewModel.state.value.shutdown)
        viewModel.onAction(ScanAction.CancelDelete)

        viewModel.onAction(StatusAction.ShutDown)
        runCurrent()
        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        runCurrent()
        assertEquals(Shutdown.Countdown(5), viewModel.state.value.shutdown)
        assertNull(viewModel.scans.delete)
        assertNull(viewModel.scans.rename)
    }

    @Test
    fun `a recording that starts does not stop a delete countdown for another scan`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Delete("a-scan-1"))
        second(2)

        fake.changeStatus(FakeStatus(state = "preparing"))
        runCurrent()
        assertEquals(DeleteStep.Countdown("a-scan-1", 3), viewModel.scans.delete)
        second(3)
        assertEquals(1, sent("scans.delete"))
        assertFalse("a-scan-1" in viewModel.names)
    }

    @Test
    fun `disconnect clears the card's state for the next visit`() = runTest(dispatcher) {
        val (viewModel, repository) = viewModelAndRepository()
        viewModel.onAction(ScanAction.QueryChanged("a-scan"))
        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        runCurrent()
        assertEquals("a-scan-1", viewModel.scans.rename?.name)

        viewModel.onAction(StatusAction.Disconnect)
        runCurrent()
        assertNull(viewModel.state.value.scans)

        repository.connect(ScannerCandidate("AA:BB", "dLidar", -50))
        runCurrent()
        assertEquals("", viewModel.scans.query)
        assertNull(viewModel.scans.rename)
        assertEquals(3, viewModel.names.size)
    }

    @Test
    fun `disconnect during a countdown sends no delete`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onAction(ScanAction.Delete("b-scan-2"))
        second(2)

        viewModel.onAction(StatusAction.Disconnect)
        second(6)
        assertNull(viewModel.state.value.scans)
        assertEquals(0, sent("scans.delete"))
    }

    @Test
    fun `a rename that got no clear answer reads the list again`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fake.scriptedErrors["scans.rename"] = ArrayDeque(listOf("failed"))
        val reads = sent("scans.list")

        viewModel.onAction(ScanAction.StartRename("a-scan-1"))
        viewModel.onAction(ScanAction.RenameTextChanged("barn"))
        viewModel.onAction(ScanAction.ConfirmRename)
        runCurrent()
        assertTrue(viewModel.scans.rename!!.failed)
        assertEquals(reads + 1, sent("scans.list"))
    }
}
