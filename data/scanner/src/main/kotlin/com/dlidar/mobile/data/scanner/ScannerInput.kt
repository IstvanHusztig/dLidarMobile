package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.Compatibility
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.DeviceInfo
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.Warning

/** Everything that changes the snapshot. Inputs carry their own time, so the reducer stays pure. */
internal sealed interface ScannerInput {
    data class TargetSelected(val candidate: ScannerCandidate) : ScannerInput
    data class ConnectionChanged(val state: ConnectionState) : ScannerInput
    data class CompatibilityResolved(val compatibility: Compatibility) : ScannerInput
    /** What this connection's scanner offers beyond the basics, from hello's command list. */
    data class FeaturesKnown(
        val recordingControl: Boolean,
        val wifiSetup: Boolean,
        val log: Boolean,
        val shutdown: Boolean,
        val scansList: Boolean = false,
        val scansRename: Boolean = false,
        val scansDelete: Boolean = false,
        val scansSummary: Boolean = false,
    ) : ScannerInput
    /**
     * The answer to status.get. [warnings] is the scanner's whole list (already without the ones
     * the user dismissed), or null when the answer had none; [summary] is null when it had none.
     */
    data class StatusLoaded(
        val status: ScannerStatus,
        val freeBytes: Long?,
        val warnings: List<Warning>? = null,
        val summary: RecordingSummary? = null,
        /** The open blind passage, or null when none is open (or the scanner does not report them). */
        val blindPassage: BlindPassage? = null,
        /** The Pi's temperature and fan; null before the first reading (or from an older scanner). */
        val system: SystemHealth? = null,
        /** The sensor's own status; null before the first report (or from an older scanner). */
        val sensor: SensorStatus? = null,
    ) : ScannerInput
    data class SystemReported(val system: SystemHealth) : ScannerInput
    data class SensorReported(val sensor: SensorStatus) : ScannerInput
    data class InfoLoaded(val info: DeviceInfo) : ScannerInput
    data class StateChanged(val status: ScannerStatus) : ScannerInput
    data class ProgressReported(val chunks: Long, val points: Long) : ScannerInput
    data class WarningRaised(val warning: Warning) : ScannerInput
    data class BlindPassageStarted(val passage: BlindPassage) : ScannerInput
    data object BlindPassageEnded : ScannerInput
    data class SummaryReceived(val summary: RecordingSummary) : ScannerInput
    data class WarningDismissed(val warningId: Long) : ScannerInput
}
