package com.dlidar.mobile.presentation.status

import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.domain.model.ScanReport
import java.time.Instant

/** The Scans card: the scan folders on the scanner, and a rename or delete on its way. */
data class ScansUi(
    /** The scanner takes scans.list; otherwise the card only says that it cannot list scans. */
    val supported: Boolean = false,
    /** All scans that match [query], newest first. */
    val items: List<ScanRow> = emptyList(),
    /** What the user typed into the search field; scans whose name contains it are shown. */
    val query: String = "",
    /** The scanner holds at least one scan, whatever the search shows. */
    val hasScans: Boolean = false,
    /** The selected scan's name, also when the search hides it; null while there is no scan. */
    val selected: String? = null,
    /** The newest scan's name: the last recording, whose summary status.get gives. */
    val newest: String? = null,
    /** The selected scan is being recorded or saved. */
    val selectedRecording: Boolean = false,
    /** The selected scan's summary, as far as it is read. */
    val report: ScanReportUi = ScanReportUi.LastRecording,
    val loading: Boolean = false,
    /** The last read failed; [items] are the last list that was read. */
    val readFailed: Boolean = false,
    /** The rename card on the overlay, while it is open. */
    val rename: RenameUi? = null,
    /** A delete on its way; the screen is grayed out meanwhile. */
    val delete: DeleteStep? = null,
    /** The scan whose delete got an error, no answer, or lost the link: it may still be there. */
    val deleteNotConfirmed: String? = null,
)

data class ScanRow(
    val name: String,
    val modified: Instant?,
    val bytes: Long?,
    /** The scanner is recording into this scan. */
    val recording: Boolean,
    val canRename: Boolean,
    val canDelete: Boolean,
    val selected: Boolean = false,
)

data class RenameUi(
    /** The scan's name now. */
    val name: String,
    /** What the user typed. */
    val text: String,
    /** Why [text] cannot be sent; null when it can. */
    val problem: ScanNameProblem?,
    val sending: Boolean = false,
    /** The scanner refused the last try, or did not answer. */
    val failed: Boolean = false,
)

/** The Summary card's content for the selected scan. */
sealed interface ScanReportUi {
    /** The scanner cannot read one scan's summary: the card shows status.get's last summary. */
    data object LastRecording : ScanReportUi
    data object Reading : ScanReportUi
    /** The scan is being recorded or saved; its summary comes when it is saved. */
    data object BeingRecorded : ScanReportUi
    data class Shown(val report: ScanReport) : ScanReportUi
    /** The read failed or got no answer; the card offers to read it again. */
    data object Failed : ScanReportUi
}

/** The steps of a delete, from the press to the scanner's answer. */
sealed interface DeleteStep {
    val name: String

    /** Nothing is sent yet; the user can still cancel. */
    data class Countdown(override val name: String, val secondsLeft: Int) : DeleteStep
    data class Sending(override val name: String) : DeleteStep
}

sealed interface ScanAction : StatusAction {
    data object Refresh : ScanAction
    data class QueryChanged(val text: String) : ScanAction
    data class Select(val name: String) : ScanAction
    /** Reads the selected scan's summary again after a failure. */
    data object RetrySummary : ScanAction
    data class StartRename(val name: String) : ScanAction
    data class RenameTextChanged(val text: String) : ScanAction
    data object ConfirmRename : ScanAction
    data object CancelRename : ScanAction
    /** Starts the countdown; nothing is sent before it ends. */
    data class Delete(val name: String) : ScanAction
    data object CancelDelete : ScanAction
}
