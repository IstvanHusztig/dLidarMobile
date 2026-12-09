package com.dlidar.mobile.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.dlidar.mobile.presentation.status.SCAN_SLIDER_TAG
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.presentation.status.DeleteStep
import com.dlidar.mobile.presentation.status.RenameUi
import com.dlidar.mobile.presentation.status.ScanAction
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

        // Three scans fit: the list is only as tall as they are, and the slider is still there.
        val area = compose.onNodeWithTag(SCAN_SLIDER_TAG).fetchSemanticsNode().boundsInRoot.height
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
    fun `the list is at most five rows tall, and a swipe or the slider moves it`() {
        compose.setContent { StatusScreen(state(many), onAction = {}) }
        openScansTab()

        compose.onNodeWithText("x-scan-25").assertIsDisplayed()
        compose.onNodeWithText("x-scan-01").assertIsNotDisplayed()
        // Five rows: the area is about five times the first row, with its dividers.
        val area = compose.onNodeWithTag(SCAN_SLIDER_TAG).fetchSemanticsNode().boundsInRoot.height
        val first = compose.onNodeWithText("x-scan-25").fetchSemanticsNode().boundsInRoot.height
        assertTrue(area > first * 4 && area < first * 6)
        compose.onNodeWithText("x-scan-20").assertIsNotDisplayed()

        // A swipe over the list moves it.
        compose.onNodeWithText("x-scan-23").performTouchInput { swipeUp() }
        compose.onNodeWithText("x-scan-25").assertIsNotDisplayed()
        compose.onNodeWithTag(SCAN_SLIDER_TAG).performTouchInput { swipeUp() }
        compose.onNodeWithText("x-scan-25").assertIsDisplayed()

        // Dragging the thumb to the bottom shows the oldest scans.
        compose.onNodeWithTag(SCAN_SLIDER_TAG).performTouchInput {
            down(Offset(centerX, 1f))
            moveTo(Offset(centerX, height * 3f))
            up()
        }
        compose.onNodeWithText("x-scan-01").assertIsDisplayed()
        compose.onNodeWithText("x-scan-25").assertIsNotDisplayed()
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
}
