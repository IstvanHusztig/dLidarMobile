package com.dlidar.mobile.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.Compatibility
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.DeviceInfo
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.ScannerWifiStatus
import com.dlidar.mobile.domain.model.WifiState
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SensorType
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.Warning
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.presentation.status.ScanRow
import com.dlidar.mobile.presentation.status.ScansUi
import com.dlidar.mobile.presentation.status.StatusAction
import com.dlidar.mobile.presentation.status.StatusScreen
import com.dlidar.mobile.presentation.status.StatusUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class StatusScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val live = StatusUiState(
        scannerName = "dLidar",
        connection = ConnectionState.Connected,
        isLive = true,
        status = ScannerStatus(RecordingState.Recording, 12, 2_400_000, true, "/media/usb/scans"),
        freeBytes = null,
        info = DeviceInfo("1.2.3", SensorType.LivoxMid360s, "MID-360S", 3, 1, hostname = "dlidar-pi"),
        warnings = listOf(Warning(7, WarningKind.Unknown("lens_fogged"), "The lens is fogged up.", Instant.EPOCH)),
        summary = RecordingSummary("fused", "keep", 100, 99, 1, Instant.EPOCH),
        system = SystemHealth(47.9, 29, 3180),
    )

    @Test
    fun `the Scanner box shows the temperature and fan, and says when they are critical`() {
        var state by mutableStateOf(live)
        compose.setContent { StatusScreen(state, onAction = {}) }
        compose.onNodeWithText("47.9 °C").assertExists()
        compose.onNodeWithText("29 % · 3180 rpm").assertExists()

        state = state.copy(system = SystemHealth(81.0, 98, 0, fanStopped = true))
        compose.onNodeWithText("81.0 °C, too hot").assertExists()
        compose.onNodeWithText("98 % · 0 rpm, not turning").assertExists()

        // Not live: the last reading stays, still saying why, without blinking.
        state = state.copy(isLive = false)
        compose.onNodeWithText("81.0 °C, too hot").assertExists()
    }

    @Test
    fun `the sensor's core temperature shows only when the sensor reports a status, its text does not`() {
        var state by mutableStateOf(live)
        compose.setContent { StatusScreen(state, onAction = {}) }
        compose.onNodeWithText("Sensor temperature").assertDoesNotExist()

        state = state.copy(sensor = SensorStatus(false, null, false, false, null, "is the sensor's Ethernet cable plugged in?"))
        compose.onNodeWithText("Not connected").assertExists()
        compose.onNodeWithText("is the sensor's Ethernet cable plugged in?").assertDoesNotExist()

        state = state.copy(sensor = SensorStatus(true, "sampling", false, false, "Mid-360S state sampling, core 41.20 C", null, coreTempC = 41.2))
        compose.onNodeWithText("41.2 °C").assertExists()
        compose.onNodeWithText("Mid-360S state sampling, core 41.20 C").assertDoesNotExist()
    }

    @Test
    fun `an open blind passage shows a banner in the Recording card, and chunks are not shown`() {
        var state by mutableStateOf(live.copy(blindPassage = BlindPassage(since = 72.4, decidedAt = 75.0)))
        compose.setContent { StatusScreen(state, onAction = {}) }

        compose.onNodeWithText("Blind passage since 1:12", substring = true).assertExists()
        compose.onNodeWithText("Chunks").assertDoesNotExist()

        state = state.copy(blindPassage = null)
        compose.onNodeWithText("Blind passage", substring = true).assertDoesNotExist()
    }

    @Test
    fun `the Device tab shows state, counts, free space, warning text and the scanner, Scans the summary`() {
        val wifi = ScannerWifiStatus(WifiState.Connected, "Home", "10.0.0.5", null)
        compose.setContent { StatusScreen(live.copy(scannerAddress = "AA:BB", showWifiSetup = true, scannerWifi = wifi), onAction = {}) }

        compose.onNodeWithContentDescription("Connected").assertIsDisplayed()
        compose.onNodeWithText("/media/usb/scans").assertExists()
        compose.onNodeWithText("Unknown").assertExists()
        compose.onNodeWithText("The lens is fogged up.").assertExists()
        // The scanner's box is on the Device tab too.
        compose.onNodeWithText("AA:BB").assertExists()
        compose.onNodeWithText("Livox Mid-360S").assertExists()
        compose.onNodeWithText("10.0.0.5").assertExists()
        compose.onNodeWithText("dlidar-pi").assertExists()
        compose.onNodeWithText("1.2.3").assertDoesNotExist()

        compose.onNodeWithText("Scans").performClick()
        compose.onNodeWithText("keep").assertExists()
        compose.onNodeWithText("/media/usb/scans").assertDoesNotExist()
    }

    @Test
    fun `refresh sits on the Device tab only`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(live, onAction = { actions += it }) }
        compose.onNodeWithContentDescription("Refresh").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.Refresh), actions)

        compose.onNodeWithText("Diagnostics").performClick()
        compose.onNodeWithContentDescription("Refresh").assertDoesNotExist()
    }

    @Test
    fun `the theme button names the theme it switches to`() {
        var toggled = 0
        var dark by mutableStateOf(true)
        compose.setContent { StatusScreen(live, darkTheme = dark, onToggleTheme = { toggled++ }, onAction = {}) }

        compose.onNodeWithContentDescription("Switch to the light theme").performClick()
        assertEquals(1, toggled)
        dark = false
        compose.onNodeWithContentDescription("Switch to the dark theme").assertExists()
    }

    @Test
    fun `an unknown recording state is shown generically`() {
        compose.setContent { StatusScreen(live.copy(status = live.status!!.copy(state = RecordingState.Unknown("calibrating"))), onAction = {}) }
        compose.onNodeWithText("Unknown (calibrating)").assertExists()
    }

    @Test
    fun `update the app is shown when the scanner is newer`() {
        compose.setContent { StatusScreen(live.copy(updateAppRequired = true), onAction = {}) }
        compose.onNodeWithText("Please update the app.", substring = true).assertExists()
        compose.onNodeWithContentDescription("Refresh").assertDoesNotExist()
    }

    @Test
    fun `update the scanner is shown when the scanner is older`() {
        compose.setContent { StatusScreen(live.copy(updateScannerRequired = true), onAction = {}) }
        compose.onNodeWithText("The scanner speaks an older protocol version than this app. Please update the scanner.").assertExists()
    }

    @Test
    fun `a scanner that does not answer is explained`() {
        compose.setContent { StatusScreen(live.copy(notAnswering = true), onAction = {}) }
        compose.onNodeWithText("does not answer", substring = true).assertExists()
        compose.onNodeWithContentDescription("Refresh").assertDoesNotExist()
    }

    @Test
    fun `a failed pairing says what to do and offers retry`() {
        val failed = live.copy(
            connection = ConnectionState.Failed(ConnectionState.Failed.Reason.NotPaired),
            isLive = false,
            canRetry = true,
        )
        compose.setContent { StatusScreen(failed, onAction = {}) }
        compose.onNodeWithText("pairing window", substring = true).assertExists()
        compose.onNodeWithText("Retry").assertExists()
    }

    @Test
    fun `the summary shows the decision, not the IMU details`() {
        compose.setContent { StatusScreen(live, onAction = {}) }
        compose.onNodeWithText("Scans").performClick()
        compose.onNodeWithText("keep").assertExists()
        compose.onNodeWithText("IMU", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Lost samples").assertDoesNotExist()
    }

    private fun withScans(selected: String, recording: Boolean = false) = live.copy(
        scans = ScansUi(
            supported = true,
            hasScans = true,
            selected = selected,
            newest = "b-scan-2",
            selectedRecording = recording,
            items = listOf("b-scan-2", "a-scan-1").map {
                ScanRow(it, Instant.EPOCH, 1, recording && it == selected, canRename = true, canDelete = true, selected = it == selected)
            },
        ),
    )

    @Test
    fun `the summary follows the selected scan`() {
        var state by mutableStateOf(withScans("b-scan-2"))
        compose.setContent { StatusScreen(state, onAction = {}) }
        compose.onNodeWithText("Scans").performClick()
        compose.onNodeWithText("Summary: b-scan-2").assertExists()
        compose.onNodeWithText("keep").assertExists()

        // An older scan: the card stays, names it and says why it has no summary.
        state = withScans("a-scan-1")
        compose.onNodeWithText("Summary: a-scan-1").assertExists()
        compose.onNodeWithText("only show the summary of its last recording", substring = true).assertExists()
        compose.onNodeWithText("keep").assertDoesNotExist()

        state = withScans("b-scan-2", recording = true)
        compose.onNodeWithText("being recorded", substring = true).assertExists()

        state = withScans("b-scan-2").copy(summary = null)
        compose.onNodeWithText("reports no summary", substring = true).assertExists()
    }

    @Test
    fun `another phone connected offers retry`() {
        val actions = mutableListOf<StatusAction>()
        val refused = live.copy(
            connection = ConnectionState.Refused(ConnectionState.Refused.Reason.AnotherPhoneConnected),
            isLive = false,
            canRetry = true,
        )
        compose.setContent { StatusScreen(refused, onAction = { actions += it }) }

        compose.onNodeWithText("Last known values; not live.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.Retry), actions)
    }

    @Test
    fun `dismissing a warning sends its id`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(live, onAction = { actions += it }) }
        compose.onNodeWithText("Dismiss").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.DismissWarning(7)), actions)
    }

    @Test
    fun `the Diagnostics tab shows the log the app offers, or a note`() {
        var offered by mutableStateOf(false)
        compose.setContent { StatusScreen(live, diagnosticsTab = if (offered) ({ Text("traffic entries") }) else null, onAction = {}) }
        compose.onNodeWithText("Diagnostics").performClick()
        compose.onNodeWithText("Scanner logs come in a later version.").assertExists()

        offered = true
        compose.onNodeWithText("traffic entries").assertExists()
    }

    @Test
    fun `the Wi-Fi row shows the scanner's network and opens the setup`() {
        var opened = 0
        val wifi = ScannerWifiStatus(WifiState.Connected, "Home", "10.0.0.5", null)
        compose.setContent { StatusScreen(live.copy(showWifiSetup = true, scannerWifi = wifi), onWifiSetup = { opened++ }, onAction = {}) }
        compose.onNodeWithText("Home").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `no Wi-Fi row when the scanner does not take the Wi-Fi commands`() {
        compose.setContent { StatusScreen(live, onAction = {}) }
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
    }

    @Test
    fun `the connection dot retries when retry is offered`() {
        val actions = mutableListOf<StatusAction>()
        val dropped = live.copy(connection = ConnectionState.Disconnected, isLive = false, canRetry = true)
        compose.setContent { StatusScreen(dropped, onAction = { actions += it }) }
        compose.onNodeWithContentDescription("Disconnected").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.Retry), actions)
    }

    @Test
    fun `start and stop are shown when offered and send their actions`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(live.copy(showRecordingControls = true, canStop = true), onAction = { actions += it }) }

        compose.onNodeWithText("Start recording").assertIsNotEnabled()
        compose.onNodeWithText("Stop recording").assertIsEnabled().performClick()
        assertEquals(listOf<StatusAction>(StatusAction.StopRecording), actions)
    }

    @Test
    fun `no recording buttons when not offered`() {
        compose.setContent { StatusScreen(live, onAction = {}) }
        compose.onNodeWithText("Start recording").assertDoesNotExist()
    }

    @Test
    fun `saving and busy are explained`() {
        val failure = StatusUiState.CommandFailure(StatusUiState.RecordingCommand.Start, DomainError.Busy)
        compose.setContent { StatusScreen(live.copy(showRecordingControls = true, saving = true, commandFailure = failure), onAction = {}) }
        compose.onNodeWithText("The last recording is being saved", substring = true).assertExists()
        compose.onNodeWithText("Try again when the state is Idle.", substring = true).assertExists()
    }

    @Test
    fun `the Wi-Fi read shows only while the scanner takes the Wi-Fi commands`() {
        val snapshot = ScannerSnapshot(
            connection = ConnectionState.Connected,
            compatibility = Compatibility.Compatible,
            canSetUpWifi = true,
        )
        val read = StatusUiState.WifiRead.Read(ScannerWifiStatus(WifiState.Connected, "Home", "10.0.0.5", null))
        assertEquals("Home", StatusUiState.from(snapshot, wifi = read).scannerWifi?.ssid)
        assertTrue(StatusUiState.from(snapshot, wifi = StatusUiState.WifiRead.Failed).wifiReadFailed)

        val noWifi = snapshot.copy(canSetUpWifi = false)
        assertEquals(null, StatusUiState.from(noWifi, wifi = read).scannerWifi)
        assertFalse(StatusUiState.from(noWifi, wifi = StatusUiState.WifiRead.Failed).wifiReadFailed)
    }

    @Test
    fun `a failed Wi-Fi read shows Unknown`() {
        compose.setContent { StatusScreen(live.copy(status = null, showWifiSetup = true, wifiReadFailed = true), onAction = {}) }
        // The Wi-Fi row merges its texts; the scanner box below has Unknowns of its own.
        compose.onNode(hasText("Wi-Fi") and hasText("Unknown")).assertExists()
    }

    @Test
    fun `controls follow the snapshot`() {
        val snapshot = ScannerSnapshot(
            connection = ConnectionState.Connected,
            compatibility = Compatibility.Compatible,
            canControlRecording = true,
            status = ScannerStatus(RecordingState.Idle, 0, 0, true, ""),
        )
        StatusUiState.from(snapshot).let {
            assertTrue(it.showRecordingControls)
            assertTrue(it.canStart)
            assertFalse(it.canStop)
        }
        assertFalse(StatusUiState.from(snapshot, sending = true).canStart)
        assertFalse(StatusUiState.from(snapshot.copy(status = null)).canStart)
        assertFalse(StatusUiState.from(snapshot.copy(connection = ConnectionState.Disconnected)).showRecordingControls)
        assertFalse(StatusUiState.from(snapshot.copy(compatibility = Compatibility.UpdateAppRequired(2))).showRecordingControls)
    }

    // --- Shutdown --------------------------------------------------------------------------

    private val idle = live.copy(status = ScannerStatus(RecordingState.Idle, 0, 0, true, "/media/usb/scans"))

    @Test
    fun `shut down sits on the Device tab when offered and sends its action`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(idle.copy(showShutdown = true, canShutDown = true), onAction = { actions += it }) }

        compose.onNodeWithText("Diagnostics").performClick()
        compose.onNodeWithText("Shutdown").assertDoesNotExist()
        compose.onNodeWithText("Device").performClick()
        compose.onNodeWithText("Shutdown").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(listOf<StatusAction>(StatusAction.ShutDown), actions)
    }

    @Test
    fun `no shut down button when it is not shown`() {
        compose.setContent { StatusScreen(idle, onAction = {}) }
        compose.onNodeWithText("Shutdown").assertDoesNotExist()
    }

    @Test
    fun `shut down is shown switched off when it cannot be used`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(live.copy(showShutdown = true, canShutDown = false), onAction = { actions += it }) }

        compose.onNodeWithText("Shutdown").assertIsDisplayed().assertIsNotEnabled().performClick()
        assertTrue(actions.isEmpty())
    }

    @Test
    fun `shut down and disconnect sit side by side at the end of the Device tab`() {
        compose.setContent { StatusScreen(live.copy(showShutdown = true, canShutDown = true), onAction = {}) }
        val disconnect = compose.onNodeWithText("Disconnect").fetchSemanticsNode().boundsInRoot
        val shutDown = compose.onNodeWithText("Shutdown").fetchSemanticsNode().boundsInRoot
        val freeSpace = compose.onNodeWithText("Free space").fetchSemanticsNode().boundsInRoot

        assertTrue(disconnect.left >= shutDown.right)
        assertEquals(shutDown.top, disconnect.top, 0.5f)
        assertTrue(shutDown.top > freeSpace.bottom)
    }

    @Test
    fun `a shutdown that was not confirmed is explained`() {
        // Not live: the notice outlasts a lost link.
        compose.setContent { StatusScreen(idle.copy(isLive = false, shutdownNotConfirmed = true), onAction = {}) }
        compose.onNodeWithText("The shutdown was not confirmed. The scanner may still be on.").assertIsDisplayed()
    }

    @Test
    fun `the countdown shows the seconds and cancel, and the screen under it takes nothing`() {
        val actions = mutableListOf<StatusAction>()
        val offered = idle.copy(showShutdown = true, canShutDown = true, showRecordingControls = true, canStart = true)
        var state by mutableStateOf(offered)
        compose.setContent { StatusScreen(state, onAction = { actions += it }) }
        // The tab last: it replaces the Device tab's content.
        val covered = listOf("Disconnect", "Start recording", "Shutdown", "Diagnostics")
        val places = covered.map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.center }
        fun tapAll() = places.forEach { place -> compose.onRoot().performTouchInput { click(place) } }

        // The taps do reach the screen while nothing covers it.
        tapAll()
        assertEquals(
            listOf(StatusAction.Disconnect, StatusAction.StartRecording, StatusAction.ShutDown),
            actions.toList(),
        )
        compose.onNodeWithText("Start recording").assertDoesNotExist()
        compose.onNodeWithText("Device").performClick()
        actions.clear()

        state = offered.copy(shutdown = StatusUiState.Shutdown.Countdown(3))
        compose.onNodeWithText("Shutting down in").assertIsDisplayed()
        compose.onNodeWithText("3 s").assertIsDisplayed()
        tapAll()
        assertTrue(actions.isEmpty())
        covered.forEach { compose.onNodeWithText(it).assertDoesNotExist() }

        state = offered.copy(shutdown = StatusUiState.Shutdown.Countdown(2))
        compose.onNodeWithText("2 s").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.CancelShutdown), actions)

        // The tab did not change under the overlay.
        state = offered
        compose.onNodeWithText("Start recording").assertIsDisplayed()
    }

    @Test
    fun `a shutdown being sent offers no button, an accepted one offers close`() {
        val actions = mutableListOf<StatusAction>()
        var state by mutableStateOf(idle.copy(showShutdown = true, canShutDown = true, shutdown = StatusUiState.Shutdown.Sending))
        compose.setContent { StatusScreen(state, onAction = { actions += it }) }

        compose.onNodeWithText("Shutting down…").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Close").assertDoesNotExist()

        // The connection is closed by then.
        state = idle.copy(connection = ConnectionState.Disconnected, isLive = false, canRetry = true, shutdown = StatusUiState.Shutdown.Done)
        compose.onNodeWithText("The scanner is shutting down.").assertIsDisplayed()
        compose.onNodeWithText("the Pi's green light has stopped flashing", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        assertEquals(listOf<StatusAction>(StatusAction.Disconnect), actions)
    }
}
