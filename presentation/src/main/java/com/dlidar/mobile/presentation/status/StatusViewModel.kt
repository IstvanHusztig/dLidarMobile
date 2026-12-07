package com.dlidar.mobile.presentation.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.RecordingCommandResult
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.domain.usecase.ConnectScanner
import com.dlidar.mobile.domain.usecase.DisconnectScanner
import com.dlidar.mobile.domain.usecase.DismissWarning
import com.dlidar.mobile.domain.usecase.ObserveScanner
import com.dlidar.mobile.domain.usecase.ReadScannerWifi
import com.dlidar.mobile.domain.usecase.RefreshStatus
import com.dlidar.mobile.domain.usecase.ShutDownScanner
import com.dlidar.mobile.domain.usecase.StartRecording
import com.dlidar.mobile.domain.usecase.StopRecording
import com.dlidar.mobile.presentation.status.StatusUiState.CommandFailure
import com.dlidar.mobile.presentation.status.StatusUiState.RecordingCommand
import com.dlidar.mobile.presentation.status.StatusUiState.Shutdown
import com.dlidar.mobile.presentation.status.StatusUiState.WifiRead
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** App choice: how long a shutdown or a scan's delete can be cancelled before it is sent. */
internal const val COUNTDOWN_SECONDS = 5

class StatusViewModel(
    private val observeScanner: ObserveScanner,
    private val refreshStatus: RefreshStatus,
    private val connectScanner: ConnectScanner,
    private val disconnectScanner: DisconnectScanner,
    private val dismissWarning: DismissWarning,
    private val startRecording: StartRecording,
    private val stopRecording: StopRecording,
    private val readScannerWifi: ReadScannerWifi,
    private val shutDownScanner: ShutDownScanner,
    scanUseCases: ScanUseCases,
) : ViewModel() {

    private val refreshError = MutableStateFlow<DomainError?>(null)
    /** A start or stop is waiting for its answer; both buttons are off meanwhile. */
    private val sending = MutableStateFlow(false)
    private val commandFailure = MutableStateFlow<CommandFailure?>(null)
    private val wifi = MutableStateFlow<WifiRead>(WifiRead.Reading)
    private var wifiRead: Job? = null
    /** Counts connection changes, so a command's failure from an older connection is dropped. */
    @Volatile private var connectionEpoch = 0
    private val shutdown = MutableStateFlow<Shutdown?>(null)
    private val shutdownNotConfirmed = MutableStateFlow(false)
    /** The countdown and the request after it. */
    private var shutdownJob: Job? = null
    private val scans = ScansController(viewModelScope, observeScanner, scanUseCases, shutdownActive = { shutdown.value != null })

    val state: StateFlow<StatusUiState> = combine(
        observeScanner(),
        refreshError,
        combine(sending, commandFailure, ::Pair),
        wifi,
        combine(shutdown, shutdownNotConfirmed, scans.ui, ::Triple),
    ) { snapshot, error, (busy, failure), wifiRead, (shutdownStep, notConfirmed, scansUi) ->
        StatusUiState.from(snapshot, error, busy, failure, wifiRead, shutdownStep, notConfirmed).copy(scans = scansUi)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StatusUiState.from(observeScanner().value))

    init {
        // A failed refresh says nothing about a new connection.
        observeScanner().map { it.connection }.distinctUntilChanged().drop(1)
            .onEach { connection ->
                connectionEpoch++
                refreshError.value = null
                commandFailure.value = null
                // Not on every change: a link lost before the answer is itself the failure.
                if (connection == ConnectionState.Connected) shutdownNotConfirmed.value = false
            }
            .launchIn(viewModelScope)
        // A countdown ends without sending when the link goes.
        observeScanner().map { StatusUiState.from(it).canShutDown }.distinctUntilChanged()
            .onEach { possible -> if (!possible) cancelCountdown() }
            .launchIn(viewModelScope)
        // A failed start or stop is old news once the recording state moves (busy, then idle).
        observeScanner().map { it.status?.state }.distinctUntilChanged().drop(1)
            .onEach { commandFailure.value = null }
            .launchIn(viewModelScope)
        // The Wi-Fi row is read once the scanner takes the Wi-Fi commands, and dropped when the link goes.
        observeScanner().map { StatusUiState.from(it).showWifiSetup }.distinctUntilChanged()
            .onEach { offered -> if (offered) readWifi() else { wifiRead?.cancel(); wifi.value = WifiRead.Reading } }
            .launchIn(viewModelScope)
    }

    fun onAction(action: StatusAction) {
        when (action) {
            StatusAction.Shown -> if (state.value.showWifiSetup) readWifi()
            StatusAction.Refresh -> {
                viewModelScope.launch { refreshError.value = (refreshStatus() as? Outcome.Failed)?.error }
                if (state.value.showWifiSetup) readWifi()
            }
            StatusAction.Retry -> observeScanner().value.target?.let(connectScanner::invoke)
            StatusAction.Disconnect -> {
                // Also how the screen is left after a shutdown; the next visit starts clean.
                shutdownJob?.cancel()
                shutdown.value = null
                shutdownNotConfirmed.value = false
                scans.reset()
                disconnectScanner()
            }
            is StatusAction.DismissWarning -> dismissWarning(action.warningId)
            StatusAction.StartRecording -> send(RecordingCommand.Start) { startRecording() }
            StatusAction.StopRecording -> send(RecordingCommand.Stop) { stopRecording() }
            StatusAction.ShutDown -> startShutdown()
            StatusAction.CancelShutdown -> cancelCountdown()
            is ScanAction -> scans.onAction(action)
        }
    }

    /**
     * Counts down, then sends the shutdown once. Until the countdown ends nothing is sent and
     * [cancelCountdown] stops it; after that the request runs to its answer.
     */
    private fun startShutdown() {
        if (shutdown.value != null || scans.busy || !StatusUiState.from(observeScanner().value).canShutDown) return
        shutdownNotConfirmed.value = false
        shutdown.value = Shutdown.Countdown(COUNTDOWN_SECONDS)
        shutdownJob = viewModelScope.launch {
            for (left in COUNTDOWN_SECONDS - 1 downTo 0) {
                delay(1.seconds)
                if (left > 0) shutdown.value = Shutdown.Countdown(left)
            }
            shutdown.value = Shutdown.Sending
            when (shutDownScanner()) {
                is Outcome.Ok -> shutdown.value = Shutdown.Done
                is Outcome.Failed -> {
                    shutdownNotConfirmed.value = true
                    shutdown.value = null
                }
            }
        }
    }

    /** Only a countdown can be cancelled; a request already sent runs to its answer. */
    private fun cancelCountdown() {
        if (shutdown.value !is Shutdown.Countdown) return
        shutdownJob?.cancel()
        shutdown.value = null
    }

    /** The newest read wins; the last value stays shown meanwhile. */
    private fun readWifi() {
        wifiRead?.cancel()
        wifiRead = viewModelScope.launch {
            wifi.value = when (val outcome = readScannerWifi()) {
                is Outcome.Ok -> WifiRead.Read(outcome.value)
                is Outcome.Failed -> WifiRead.Failed
            }
        }
    }

    /**
     * Sends one command at a time. A not-accepted answer needs nothing (the scanner was already
     * there). After an accepted one the buttons stay off until the state event, which follows
     * the answer, so Start does not flash back on in between.
     */
    private fun send(command: RecordingCommand, call: suspend () -> Outcome<RecordingCommandResult>) {
        if (!sending.compareAndSet(expect = false, update = true)) return
        commandFailure.value = null
        val epoch = connectionEpoch
        val stateBefore = observeScanner().value.status?.state
        viewModelScope.launch {
            try {
                when (val outcome = call()) {
                    is Outcome.Failed -> if (epoch == connectionEpoch) commandFailure.value = CommandFailure(command, outcome.error)
                    is Outcome.Ok -> if (outcome.value.accepted) {
                        withTimeoutOrNull(STATE_WAIT) {
                            observeScanner().first { it.status?.state != stateBefore || it.connection != ConnectionState.Connected }
                        }
                    }
                }
            } finally {
                sending.value = false
            }
        }
    }

    private companion object {
        /** App choice: how long the buttons wait for the state event after an accepted command. */
        val STATE_WAIT = 5.seconds
    }
}
