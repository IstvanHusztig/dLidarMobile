package com.dlidar.mobile.presentation.status

import com.dlidar.mobile.domain.model.Compatibility
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.Scan
import com.dlidar.mobile.domain.model.ScanName
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.domain.usecase.DeleteScan
import com.dlidar.mobile.domain.usecase.ListScans
import com.dlidar.mobile.domain.usecase.ObserveScanner
import com.dlidar.mobile.domain.usecase.ReadScanSummary
import com.dlidar.mobile.domain.usecase.RenameScan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/** The scan use cases the status screen needs, as one constructor argument. */
class ScanUseCases(val list: ListScans, val rename: RenameScan, val delete: DeleteScan, val summary: ReadScanSummary)

/**
 * The Scans card's logic, owned by [StatusViewModel]: reads the list when the scanner offers
 * it and whenever the recording state moves, renames on an overlay, and deletes after a
 * countdown that can be cancelled. One rename or delete at a time.
 */
internal class ScansController(
    private val scope: CoroutineScope,
    private val observeScanner: ObserveScanner,
    private val useCases: ScanUseCases,
    /** A shutdown is on its way; no rename or delete starts meanwhile. */
    private val shutdownActive: () -> Boolean,
) {
    private data class Data(
        val scans: List<Scan> = emptyList(),
        val query: String = "",
        /** The scan the user selected; null, or a name no longer listed, means the newest. */
        val selected: String? = null,
        val loading: Boolean = false,
        /** A read has ended, well or not; before that the card says it is reading. */
        val loaded: Boolean = false,
        val readFailed: Boolean = false,
        val rename: RenameUi? = null,
        val delete: DeleteStep? = null,
        val deleteNotConfirmed: String? = null,
        /** Summaries read on this connection; a saved scan's summary does not change. */
        val reports: Map<String, ScanReport> = emptyMap(),
        /** Scans whose summary read failed, until it is read again. */
        val reportFailed: Set<String> = emptySet(),
        /** Scans the scanner said were busy (being saved), until the recording state moves. */
        val reportBusy: Set<String> = emptySet(),
    )

    /** What decides whether the selected scan's summary is read. */
    private data class ReportKey(val name: String?, val recording: Boolean, val state: Any?)

    private val data = MutableStateFlow(Data())
    private var readJob: Job? = null
    /** The countdown and the request after it. */
    private var deleteJob: Job? = null
    private var reportJob: Job? = null

    /** Null while the card is not shown: not live, or hello not answered yet. */
    val ui: Flow<ScansUi?> = combine(observeScanner(), data, ::toUi)

    /** A rename or delete is on its way; a shutdown does not start meanwhile. */
    val busy: Boolean
        get() = data.value.delete != null || data.value.rename?.sending == true

    init {
        observeScanner().map(::canList).distinctUntilChanged()
            .onEach { offered ->
                if (offered) {
                    reload()
                } else {
                    // The link went: a countdown ends without sending, a request sent runs to its failure.
                    readJob?.cancel()
                    reportJob?.cancel()
                    cancelDelete()
                    data.update { Data(query = it.query, delete = it.delete, deleteNotConfirmed = it.deleteNotConfirmed) }
                }
            }
            .launchIn(scope)
        // A recording that starts adds a scan; one that ends frees it for rename and delete.
        // Not the first status of a connection: the list is read then anyway.
        var known = observeScanner().value.status?.state
        observeScanner().map { it.status?.state }.distinctUntilChanged()
            .onEach { state ->
                if (known != null && state != null && state != known) reload()
                known = state
            }
            .launchIn(scope)
        // The selected scan's summary is read when it is selected, saved, or the scanner can read it again.
        combine(observeScanner(), data) { snapshot, data -> reportKey(snapshot, data) }
            .distinctUntilChanged()
            .onEach { key ->
                data.update { it.copy(reportBusy = emptySet()) }
                val name = key?.name ?: return@onEach
                if (!key.recording && name !in data.value.reports) readReport(name)
            }
            .launchIn(scope)
    }

    private fun reportKey(snapshot: ScannerSnapshot, data: Data): ReportKey? {
        if (!shown(snapshot) || !snapshot.canReadScanSummary) return null
        val name = selectedName(data)
        return ReportKey(name, data.scans.any { it.name == name && it.recording }, snapshot.status?.state)
    }

    private fun readReport(name: String) {
        reportJob?.cancel()
        data.update { it.copy(reportFailed = it.reportFailed - name, reportBusy = it.reportBusy - name) }
        reportJob = scope.launch {
            val outcome = useCases.summary(name)
            data.update { current ->
                when {
                    current.scans.none { it.name == name } -> current
                    outcome is Outcome.Ok -> current.copy(reports = current.reports + (name to outcome.value))
                    (outcome as Outcome.Failed).error == DomainError.Busy -> current.copy(reportBusy = current.reportBusy + name)
                    else -> current.copy(reportFailed = current.reportFailed + name)
                }
            }
        }
    }

    fun onAction(action: ScanAction) {
        when (action) {
            ScanAction.Refresh -> {
                data.update { it.copy(deleteNotConfirmed = null) }
                reload()
            }
            // The card scrolls a new search to its top.
            is ScanAction.QueryChanged -> data.update { it.copy(query = action.text) }
            is ScanAction.Select -> data.update { current ->
                if (current.scans.any { it.name == action.name }) current.copy(selected = action.name) else current
            }
            ScanAction.RetrySummary -> selectedName(data.value)?.takeIf { it in data.value.reportFailed }?.let(::readReport)
            is ScanAction.StartRename -> if (!busy && !shutdownActive() && row(action.name)?.canRename == true) {
                data.update { it.copy(rename = RenameUi(action.name, action.name, problem(action.name, action.name))) }
            }
            is ScanAction.RenameTextChanged -> data.update { current ->
                val rename = current.rename?.takeIf { !it.sending } ?: return@update current
                current.copy(rename = rename.copy(text = action.text, problem = problem(action.text, rename.name), failed = false))
            }
            ScanAction.ConfirmRename -> rename()
            ScanAction.CancelRename -> data.update { if (it.rename?.sending == true) it else it.copy(rename = null) }
            is ScanAction.Delete -> startDelete(action.name)
            ScanAction.CancelDelete -> cancelDelete()
        }
    }

    /** The screen is left; the next visit starts clean. */
    fun reset() {
        readJob?.cancel()
        reportJob?.cancel()
        // A delete already sent runs to its answer; only a countdown is stopped.
        cancelDelete()
        data.update { Data(delete = it.delete) }
    }

    private fun canList(snapshot: ScannerSnapshot) = shown(snapshot) && snapshot.canListScans

    private fun shown(snapshot: ScannerSnapshot) =
        snapshot.connection == ConnectionState.Connected && snapshot.compatibility == Compatibility.Compatible

    private fun toUi(snapshot: ScannerSnapshot, data: Data): ScansUi? {
        if (!shown(snapshot)) {
            // A delete that was sent keeps the screen gray until its answer or failure.
            return data.delete?.let { ScansUi(delete = it) }
        }
        val idle = data.delete == null && data.rename?.sending != true
        val query = data.query.trim()
        val matching = if (query.isEmpty()) data.scans else data.scans.filter { it.name.contains(query, ignoreCase = true) }
        val selected = selectedName(data)
        return ScansUi(
            supported = snapshot.canListScans,
            query = data.query,
            hasScans = data.scans.isNotEmpty(),
            selected = selected,
            newest = data.scans.firstOrNull()?.name,
            selectedRecording = data.scans.any { it.name == selected && it.recording },
            report = report(snapshot, data, selected),
            items = matching.map { scan ->
                ScanRow(
                    name = scan.name,
                    modified = scan.modified,
                    bytes = scan.bytes,
                    recording = scan.recording,
                    canRename = snapshot.canRenameScans && !scan.recording && idle,
                    canDelete = snapshot.canDeleteScans && !scan.recording && idle,
                    selected = scan.name == selected,
                )
            },
            loading = data.loading || (snapshot.canListScans && !data.loaded),
            readFailed = data.readFailed,
            rename = data.rename,
            delete = data.delete,
            deleteNotConfirmed = data.deleteNotConfirmed,
        )
    }

    private fun report(snapshot: ScannerSnapshot, data: Data, selected: String?): ScanReportUi {
        if (!snapshot.canReadScanSummary || selected == null) return ScanReportUi.LastRecording
        val recording = data.scans.any { it.name == selected && it.recording }
        return when {
            recording || selected in data.reportBusy -> ScanReportUi.BeingRecorded
            else -> data.reports[selected]?.let(ScanReportUi::Shown)
                ?: if (selected in data.reportFailed) ScanReportUi.Failed else ScanReportUi.Reading
        }
    }

    /** The user's choice while it is listed, else the newest scan; a search does not change it. */
    private fun selectedName(data: Data): String? =
        data.selected?.takeIf { name -> data.scans.any { it.name == name } } ?: data.scans.firstOrNull()?.name

    private fun row(name: String): ScanRow? = toUi(observeScanner().value, data.value)?.items?.firstOrNull { it.name == name }

    private fun problem(text: String, current: String) =
        ScanName.check(text, current, data.value.scans.map { it.name }.filter { it != current })

    /**
     * Reads the whole list, one answer after the other, because the list and the search work
     * on all scans. The newest read wins; the last list stays shown until this one is complete.
     */
    private fun reload() {
        if (!canList(observeScanner().value)) return
        readJob?.cancel()
        data.update { it.copy(loading = true) }
        readJob = scope.launch {
            val scans = LinkedHashMap<String, Scan>()
            var more: String? = null
            repeat(MAX_REQUESTS) {
                when (val outcome = useCases.list(more)) {
                    is Outcome.Failed -> {
                        data.update { it.copy(loading = false, loaded = true, readFailed = true) }
                        return@launch
                    }
                    is Outcome.Ok -> {
                        // A scan can move a place while the answers come; show each name once.
                        outcome.value.scans.forEach { scans.putIfAbsent(it.name, it) }
                        more = outcome.value.more
                    }
                }
                if (more == null) {
                    data.update { it.copy(scans = scans.values.toList(), loading = false, loaded = true, readFailed = false) }
                    return@launch
                }
            }
            // More scans than the app reads: show what it has.
            data.update { it.copy(scans = scans.values.toList(), loading = false, loaded = true, readFailed = false) }
        }
    }

    private fun rename() {
        val rename = data.value.rename ?: return
        if (rename.sending || rename.problem != null) return
        data.update { it.copy(rename = rename.copy(sending = true, failed = false)) }
        scope.launch {
            val others = data.value.scans.map { it.name }.filter { it != rename.name }
            when (useCases.rename(rename.name, rename.text, others)) {
                is Outcome.Ok -> {
                    // A renamed selection stays selected under its new name.
                    data.update { current ->
                        val follows = selectedName(current) == rename.name
                        current.copy(
                            rename = null,
                            selected = if (follows) ScanName.normalize(rename.text) else current.selected,
                            reports = current.reports - rename.name,
                        )
                    }
                    reload()
                }
                is Outcome.Failed -> {
                    data.update { it.copy(rename = it.rename?.copy(sending = false, failed = true)) }
                    // The answer may be lost although the scan was renamed; the list shows the truth.
                    reload()
                }
            }
        }
    }

    /**
     * Counts down, then sends the delete once. Until the countdown ends nothing is sent and
     * [cancelDelete] stops it; after that the request runs to its answer.
     */
    private fun startDelete(name: String) {
        if (busy || data.value.rename != null || shutdownActive() || row(name)?.canDelete != true) return
        data.update { it.copy(delete = DeleteStep.Countdown(name, COUNTDOWN_SECONDS), deleteNotConfirmed = null) }
        deleteJob = scope.launch {
            for (left in COUNTDOWN_SECONDS - 1 downTo 0) {
                delay(1.seconds)
                if (left > 0) data.update { it.copy(delete = DeleteStep.Countdown(name, left)) }
            }
            data.update { it.copy(delete = DeleteStep.Sending(name)) }
            when (useCases.delete(name)) {
                // A deleted selection falls back to the newest scan.
                is Outcome.Ok -> data.update { current ->
                    current.copy(
                        delete = null,
                        scans = current.scans.filter { it.name != name },
                        selected = current.selected.takeIf { it != name },
                        reports = current.reports - name,
                    )
                }
                is Outcome.Failed -> data.update { it.copy(delete = null, deleteNotConfirmed = name) }
            }
            reload()
        }
    }

    /** Only a countdown can be cancelled; a request already sent runs to its answer. */
    private fun cancelDelete() {
        if (data.value.delete !is DeleteStep.Countdown) return
        deleteJob?.cancel()
        data.update { it.copy(delete = null) }
    }

    private companion object {
        /** App choice: answers read for one list, 50 scans each; the rest is not shown. */
        const val MAX_REQUESTS = 40
    }
}
