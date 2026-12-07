package com.dlidar.mobile.presentation.status

import com.dlidar.mobile.domain.model.ScanNameProblem
import java.time.Instant

/** The Scans card: the scan folders on the scanner, and a rename or delete on its way. */
data class ScansUi(
    /** The scanner takes scans.list; otherwise the card only says that it cannot list scans. */
    val supported: Boolean = false,
    /** The scans of the page shown, of those that match [query]. */
    val items: List<ScanRow> = emptyList(),
    /** What the user typed into the search field; scans whose name contains it are shown. */
    val query: String = "",
    /** The scanner holds at least one scan, whatever the search shows. */
    val hasScans: Boolean = false,
    /** The page shown, from 0. */
    val page: Int = 0,
    val pageCount: Int = 1,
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
    data object NextPage : ScanAction
    data object PreviousPage : ScanAction
    data class StartRename(val name: String) : ScanAction
    data class RenameTextChanged(val text: String) : ScanAction
    data object ConfirmRename : ScanAction
    data object CancelRename : ScanAction
    /** Starts the countdown; nothing is sent before it ends. */
    data class Delete(val name: String) : ScanAction
    data object CancelDelete : ScanAction
}
