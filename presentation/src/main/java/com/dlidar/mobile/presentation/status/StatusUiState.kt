package com.dlidar.mobile.presentation.status

import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.Compatibility
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.DeviceInfo
import com.dlidar.mobile.domain.model.RecordingControl
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.ScannerWifiStatus
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.Warning
import com.dlidar.mobile.domain.result.DomainError

data class StatusUiState(
    val scannerName: String? = null,
    /** The scanner's Bluetooth address. */
    val scannerAddress: String? = null,
    val connection: ConnectionState = ConnectionState.Disconnected,
    val updateAppRequired: Boolean = false,
    val updateScannerRequired: Boolean = false,
    /** Connected, but the scanner answers no request (for example, its test service runs). */
    val notAnswering: Boolean = false,
    /** Values are live only while connected; otherwise they are the last known ones. */
    val isLive: Boolean = false,
    val canRetry: Boolean = false,
    val status: ScannerStatus? = null,
    val freeBytes: Long? = null,
    val info: DeviceInfo? = null,
    val warnings: List<Warning> = emptyList(),
    val summary: RecordingSummary? = null,
    /** The open blind passage, shown as a banner in the Recording card. */
    val blindPassage: BlindPassage? = null,
    /** The Pi's temperature and fan, shown in the Scanner card. */
    val system: SystemHealth? = null,
    /** The sensor's own status, shown in the Scanner card. */
    val sensor: SensorStatus? = null,
    val refreshError: DomainError? = null,
    /** Start and Stop are shown: live, and the scanner takes the commands. */
    val showRecordingControls: Boolean = false,
    val canStart: Boolean = false,
    val canStop: Boolean = false,
    /** The last recording is still being saved; Start waits for idle. */
    val saving: Boolean = false,
    val commandFailure: CommandFailure? = null,
    /** The Wi-Fi setup entry is shown: live, and the scanner takes the Wi-Fi commands. */
    val showWifiSetup: Boolean = false,
    /** The scanner's Wi-Fi for the Wi-Fi row; null while it is being read. */
    val scannerWifi: ScannerWifiStatus? = null,
    val wifiReadFailed: Boolean = false,
    /** Shut down is shown: live, and the scanner answered hello. */
    val showShutdown: Boolean = false,
    /**
     * Shut down can be pressed: shown, and the scanner takes the command. Otherwise the button
     * is shown switched off. A recording does not block it: the scanner saves it first.
     */
    val canShutDown: Boolean = false,
    /** A shutdown is on its way; the screen is grayed out meanwhile. */
    val shutdown: Shutdown? = null,
    /** The last shutdown got an error, no answer, or lost the link: the scanner may still be on. */
    val shutdownNotConfirmed: Boolean = false,
    /** The Scans card; null while it is not shown. */
    val scans: ScansUi? = null,
) {
    /** A start or stop the scanner refused, or that got no answer. */
    data class CommandFailure(val command: RecordingCommand, val error: DomainError)

    enum class RecordingCommand { Start, Stop }

    /** The steps of a shutdown, from the press to the scanner's answer. */
    sealed interface Shutdown {
        /** Nothing is sent yet; the user can still cancel. */
        data class Countdown(val secondsLeft: Int) : Shutdown
        data object Sending : Shutdown
        /** The scanner accepted and is powering off; the connection is closed. */
        data object Done : Shutdown
    }

    /** The last wifi.status read for the Wi-Fi row. */
    sealed interface WifiRead {
        data object Reading : WifiRead
        data class Read(val status: ScannerWifiStatus) : WifiRead
        data object Failed : WifiRead
    }

    companion object {
        fun from(
            snapshot: ScannerSnapshot,
            refreshError: DomainError? = null,
            sending: Boolean = false,
            commandFailure: CommandFailure? = null,
            wifi: WifiRead = WifiRead.Reading,
            shutdown: Shutdown? = null,
            shutdownNotConfirmed: Boolean = false,
        ): StatusUiState {
            val live = snapshot.connection == ConnectionState.Connected
            val controls = live && snapshot.compatibility.allowsRequests && snapshot.canControlRecording
            val recordingState = snapshot.status?.state
            val wifiSetup = live && snapshot.compatibility.allowsRequests && snapshot.canSetUpWifi
            // Only once hello is answered: before that nobody knows what the scanner takes.
            val shutdownShown = live && snapshot.compatibility == Compatibility.Compatible
            return StatusUiState(
                scannerName = snapshot.target?.name,
                scannerAddress = snapshot.target?.id,
                connection = snapshot.connection,
                updateAppRequired = snapshot.compatibility is Compatibility.UpdateAppRequired,
                updateScannerRequired = snapshot.compatibility is Compatibility.UpdateScannerRequired,
                notAnswering = snapshot.compatibility == Compatibility.NotAnswering && live,
                isLive = live,
                canRetry = snapshot.connection is ConnectionState.Refused ||
                    snapshot.connection is ConnectionState.Failed ||
                    snapshot.connection == ConnectionState.Disconnected,
                status = snapshot.status,
                freeBytes = snapshot.freeBytes,
                info = snapshot.info,
                warnings = snapshot.warnings,
                summary = snapshot.lastSummary,
                blindPassage = snapshot.blindPassage,
                system = snapshot.system,
                sensor = snapshot.sensor,
                refreshError = refreshError,
                showRecordingControls = controls,
                canStart = controls && !sending && recordingState != null && RecordingControl.canStart(recordingState),
                canStop = controls && !sending && recordingState != null && RecordingControl.canStop(recordingState),
                saving = controls && recordingState == RecordingState.Finalizing,
                commandFailure = commandFailure.takeIf { controls },
                showWifiSetup = wifiSetup,
                scannerWifi = (wifi as? WifiRead.Read)?.status.takeIf { wifiSetup },
                wifiReadFailed = wifiSetup && wifi == WifiRead.Failed,
                showShutdown = shutdownShown,
                canShutDown = shutdownShown && snapshot.canShutDown,
                // Both outlive the connection: an accepted shutdown closes it, a lost link can be the failure.
                shutdown = shutdown,
                shutdownNotConfirmed = shutdownNotConfirmed,
            )
        }
    }
}

sealed interface StatusAction {
    /** The screen is shown again, for example back from the Wi-Fi setup; the Wi-Fi row is read again. */
    data object Shown : StatusAction
    data object Refresh : StatusAction
    data object Retry : StatusAction
    data object Disconnect : StatusAction
    data class DismissWarning(val warningId: Long) : StatusAction
    data object StartRecording : StatusAction
    data object StopRecording : StatusAction
    /** Starts the countdown; nothing is sent before it ends. */
    data object ShutDown : StatusAction
    data object CancelShutdown : StatusAction
}
