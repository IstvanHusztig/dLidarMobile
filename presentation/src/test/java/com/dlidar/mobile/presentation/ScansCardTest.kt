package com.dlidar.mobile.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.PassageSpan
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScanEvent
import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.presentation.status.DeleteStep
import com.dlidar.mobile.presentation.status.RenameUi
import com.dlidar.mobile.presentation.status.SCAN_LIST_TAG
import com.dlidar.mobile.presentation.status.ScanAction
import com.dlidar.mobile.presentation.status.ScanReportUi
import com.dlidar.mobile.presentation.status.ScanRow
import com.dlidar.mobile.presentation.status.ScansUi
import com.dlidar.mobile.presentation.status.StatusAction
import com.dlidar.mobile.presentation.status.StatusScreen
import com.dlidar.mobile.presentation.status.StatusUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class ScansCardTest {

    @get:Rule
    val compose = createComposeRule()

    private fun row(name: String, recording: Boolean = false, usable: Boolean = !recording) =
        ScanRow(name, Instant.EPOCH, 2_000_000, recording, canRename = usable, canDelete = usable)

    private val list = ScansUi(supported = true, hasScans = true, items = listOf(row("c-scan-3", recording = true), row("b-scan-2"), row("a-scan-1")))

    private fun state(scans: ScansUi?) = StatusUiState(
        scannerName = "dLidar",
        connection = ConnectionState.Connected,
        isLive = true,
        status = ScannerStatus(RecordingState.Idle, 0, 0, true, "/media/usb/scans"),
        showShutdown = true,
        canShutDown = true,
        scans = scans,
    )

    /** The tab and the card are both called Scans; the tab is the selectable one. */
    private val scansTab = hasText("Scans") and isSelectable()
    private val scansTitle = hasText("Scans") and !isSelectable()

    private fun openScansTab() = compose.onNode(scansTab).performClick()

    @Test
    fun `the scans are listed on the Scans tab, newest on top, with rename and delete`() {
        val actions = mutableListOf<StatusAction>()
        compose.setContent { StatusScreen(state(list), onAction = { actions += it }) }
        openScansTab()

        val tops = listOf(scansTitle, hasText("c-scan-3"), hasText("b-scan-2"), hasText("a-scan-1"))
            .map { compose.onNode(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("recording  ", substring = true).assertExists()

        // The scan being recorded is shown, but cannot be touched.
        compose.onNodeWithContentDescription("Rename c-scan-3").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Delete c-scan-3").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Rename b-scan-2").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Delete a-scan-1").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Refresh the scans").performClick()
        assertEquals(listOf(ScanAction.StartRename("b-scan-2"), ScanAction.Delete("a-scan-1"), ScanAction.Refresh), actions.toList())
    }

    @Test
    fun `the card says what it cannot show`() {
        var scans by mutableStateOf<ScansUi?>(ScansUi(supported = false))
        compose.setContent { StatusScreen(state(scans), onAction = {}) }
        openScansTab()
        compose.onNodeWithText("This scanner cannot list scans.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh the scans").assertDoesNotExist()

        scans = ScansUi(supported = true, loading = true)
        compose.onNodeWithText("Reading the scans…").assertIsDisplayed()

        scans = ScansUi(supported = true)
        compose.onNodeWithText("No scans yet.").assertIsDisplayed()

        scans = list.copy(readFailed = true, deleteNotConfirmed = "b-scan-2")
        compose.onNodeWithText("The scans could not be read.").assertIsDisplayed()
        compose.onNodeWithText("The delete of b-scan-2 was not confirmed. The scan may still be there.").assertIsDisplayed()
        compose.onNodeWithText("a-scan-1").assertIsDisplayed()

        scans = null
        compose.onNode(scansTitle).assertDoesNotExist()
        compose.onNodeWithText("The scans are shown while the scanner is connected.").assertIsDisplayed()
    }

    @Test
    fun `the card has a search field`() {
        val actions = mutableListOf<StatusAction>()
        var scans by mutableStateOf(list)
        compose.setContent { StatusScreen(state(scans), onAction = { actions += it }) }
        openScansTab()

        // Three scans fit: the list is only as tall as they are.
        val area = compose.onNodeWithTag(SCAN_LIST_TAG).fetchSemanticsNode().boundsInRoot.height
        val first = compose.onNodeWithText("c-scan-3").fetchSemanticsNode().boundsInRoot.height
        assertTrue(area < first * 4)
        // In the header, beside the title.
        val title = compose.onNode(scansTitle).fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot
        assertTrue(search.left > title.right && search.top < title.bottom && search.bottom > title.top)
        compose.onNodeWithContentDescription("Search").performTextReplacement("barn")
        assertEquals(listOf<StatusAction>(ScanAction.QueryChanged("barn")), actions.toList())

        scans = list.copy(query = "barn", items = emptyList())
        compose.onNodeWithText("No scan matches.").assertIsDisplayed()
        compose.onNodeWithText("No scans yet.").assertDoesNotExist()
    }

    private val many = ScansUi(
        supported = true,
        hasScans = true,
        items = (25 downTo 1).map { row("x-scan-%02d".format(it)) },
    )

    @Test
    fun `the list is at most six rows tall, and a swipe scrolls it`() {
        compose.setContent { StatusScreen(state(many), onAction = {}) }
        openScansTab()

        compose.onNodeWithText("x-scan-25").assertIsDisplayed()
        compose.onNodeWithText("x-scan-01").assertIsNotDisplayed()
        // Six rows: the area is about six times the first row, with its dividers; no scrollbar.
        val area = compose.onNodeWithTag(SCAN_LIST_TAG).fetchSemanticsNode().boundsInRoot.height
        val first = compose.onNodeWithText("x-scan-25").fetchSemanticsNode().boundsInRoot.height
        assertTrue(area > first * 5 && area < first * 7)
        compose.onNodeWithText("x-scan-19").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Scroll the scans").assertDoesNotExist()

        // A swipe over the list scrolls it, and back.
        compose.onNodeWithText("x-scan-23").performTouchInput { swipeUp() }
        compose.onNodeWithText("x-scan-25").assertIsNotDisplayed()
        compose.onNodeWithTag(SCAN_LIST_TAG).performTouchInput { swipeDown() }
        compose.onNodeWithText("x-scan-25").assertIsDisplayed()
    }

    @Test
    fun `a tap on a row selects it, and the selected row says so`() {
        val actions = mutableListOf<StatusAction>()
        val selected = list.copy(selected = "c-scan-3", items = list.items.map { it.copy(selected = it.name == "c-scan-3") })
        compose.setContent { StatusScreen(state(selected), onAction = { actions += it }) }
        openScansTab()

        // The row merges its texts, so it is found by its name.
        compose.onNode(isSelected() and hasText("c-scan-3")).assertExists()
        compose.onNode(isSelectable() and hasText("b-scan-2")).assertIsNotSelected().performClick()
        assertEquals(listOf<StatusAction>(ScanAction.Select("b-scan-2")), actions.toList())
    }

    @Test
    fun `the rename card holds the name, says what is wrong and sends the actions`() {
        val actions = mutableListOf<StatusAction>()
        var scans by mutableStateOf(list.copy(rename = RenameUi("b-scan-2", "b-scan-2", ScanNameProblem.Same)))
        compose.setContent { StatusScreen(state(scans), onAction = { actions += it }) }

        compose.onNodeWithText("Rename the scan").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Name").performTextReplacement("a/b")
        assertEquals(listOf<StatusAction>(ScanAction.RenameTextChanged("a/b")), actions.toList())

        scans = list.copy(rename = RenameUi("b-scan-2", "a/b", ScanNameProblem.BadCharacters))
        compose.onNodeWithText("The name cannot contain a slash (/) and cannot start with a dot.").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsNotEnabled()

        scans = list.copy(rename = RenameUi("b-scan-2", "c-scan-3", ScanNameProblem.Exists))
        compose.onNodeWithText("A scan with this name exists.").assertIsDisplayed()

        scans = list.copy(rename = RenameUi("b-scan-2", "barn", null, failed = true))
        compose.onNodeWithText("The scan was not renamed.").assertIsDisplayed()

        scans = list.copy(rename = RenameUi("b-scan-2", "barn", null))
        actions.clear()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf(ScanAction.ConfirmRename, ScanAction.CancelRename), actions.toList())
    }

    @Test
    fun `the delete countdown names the scan, shows the seconds and cancel, and the screen under it takes nothing`() {
        val actions = mutableListOf<StatusAction>()
        var scans by mutableStateOf(list)
        compose.setContent { StatusScreen(state(scans), onAction = { actions += it }) }
        openScansTab()
        // The other tabs, and another scan's Delete.
        val covered = listOf("Device", "Diagnostics")
        val places = covered.map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.center } +
            compose.onNodeWithContentDescription("Delete b-scan-2").fetchSemanticsNode().boundsInRoot.center

        scans = list.copy(delete = DeleteStep.Countdown("a-scan-1", 4))
        compose.onNodeWithText("Deleting this scan in").assertIsDisplayed()
        compose.onNodeWithText("a-scan-1").assertIsDisplayed()
        compose.onNodeWithText("4 s").assertIsDisplayed()
        places.forEach { place -> compose.onRoot().performTouchInput { click(place) } }
        assertTrue(actions.isEmpty())
        covered.forEach { compose.onNodeWithText(it).assertDoesNotExist() }

        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf<StatusAction>(ScanAction.CancelDelete), actions.toList())

        scans = list.copy(delete = DeleteStep.Sending("a-scan-1"))
        compose.onNodeWithText("Deleting…").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    private fun withReport(report: ScanReportUi) =
        state(list.copy(selected = "b-scan-2", newest = "c-scan-3", report = report))

    private fun recorded(events: List<ScanEvent>, eventsRecorded: Boolean = true, leftOut: Int = 0, decision: String? = "sensor stamps accepted") =
        ScanReportUi.Shown(
            ScanReport(
                summary = decision?.let { RecordingSummary("sensor", it, 6934, 6934, 3, Instant.EPOCH) },
                events = events,
                eventsRecorded = eventsRecorded,
                leftOut = leftOut,
            ),
        )

    @Test
    fun `the summary lists the scan's timed warnings, errors and blind passages, without technical counts`() {
        val report = recorded(
            listOf(
                ScanEvent(40.0, false, WarningKind.StorageSlow, "The USB drive is slow."),
                ScanEvent(72.0, false, WarningKind.BlindPassage, "WARNING: blind passage", PassageSpan(72.0, 18.0, endedWithRecording = false)),
                ScanEvent(95.0, true, WarningKind.SensorFault, "ERROR: the sensor reports a fault"),
                ScanEvent(120.0, false, WarningKind.BlindPassage, "WARNING: blind passage", PassageSpan(120.0, null, endedWithRecording = false)),
            ),
            leftOut = 40,
        )
        compose.setContent { StatusScreen(withReport(report), onAction = {}) }
        openScansTab()

        compose.onNodeWithText("Summary: b-scan-2").assertIsDisplayed()
        compose.onNodeWithText("sensor stamps accepted").assertExists()
        compose.onNodeWithText("0:40").assertExists()
        compose.onNodeWithText("The USB drive is slow.").assertExists()
        compose.onNodeWithText("1:12–1:30").assertExists()
        compose.onNodeWithText("Error: ERROR: the sensor reports a fault").assertExists()
        compose.onNodeWithText("from 2:00, end unknown").assertExists()
        compose.onAllNodesWithText("Blind passage").assertCountEquals(2)
        compose.onNodeWithText("40 more warnings or errors were raised.").assertExists()
        // Only for debugging: the IMU mode, its counts and lost samples stay in the scanner's log.
        compose.onNodeWithText("6934", substring = true).assertDoesNotExist()
        compose.onNodeWithText("IMU", substring = true).assertDoesNotExist()
        compose.onNodeWithText("No warnings or errors during this recording.").assertDoesNotExist()
    }

    @Test
    fun `a clean scan says so, an older scan says its warnings are not known`() {
        var report by mutableStateOf(recorded(emptyList()))
        compose.setContent { StatusScreen(withReport(report), onAction = {}) }
        openScansTab()
        compose.onNodeWithText("No warnings or errors during this recording.").assertExists()

        report = recorded(emptyList(), eventsRecorded = false, decision = null)
        compose.onNodeWithText("The scanner reports no summary for this scan.").assertExists()
        compose.onNodeWithText("This scan was made before the scanner kept its warnings and errors, so they are not known.").assertExists()
        compose.onNodeWithText("No warnings or errors during this recording.").assertDoesNotExist()
    }

    @Test
    fun `reading, being recorded and a failed read each say so, and a failed read can be retried`() {
        val actions = mutableListOf<StatusAction>()
        var report by mutableStateOf<ScanReportUi>(ScanReportUi.Reading)
        compose.setContent { StatusScreen(withReport(report), onAction = { actions += it }) }
        openScansTab()
        compose.onNodeWithText("Reading this scan's summary…").assertExists()

        report = ScanReportUi.BeingRecorded
        compose.onNodeWithText("This scan is being recorded; its summary comes when it is saved.").assertExists()

        report = ScanReportUi.Failed
        compose.onNodeWithText("The summary could not be read.").assertExists()
        compose.onNodeWithText("Read again").performClick()
        assertEquals(listOf<StatusAction>(ScanAction.RetrySummary), actions.toList())
    }
}
