package com.dlidar.mobile.domain.model

/**
 * Everything the app knows about the selected scanner. Values stay after the link drops so the
 * UI can show the last known state; [connection] tells whether they are live.
 */
data class ScannerSnapshot(
    val target: ScannerCandidate? = null,
    val connection: ConnectionState = ConnectionState.Disconnected,
    val compatibility: Compatibility = Compatibility.Unknown,
    /** True when this connection's hello listed recording.start and recording.stop. */
    val canControlRecording: Boolean = false,
    /** True when this connection's hello listed wifi.connect and wifi.status. */
    val canSetUpWifi: Boolean = false,
    /** True when this connection's hello listed log.get. */
    val canReadLog: Boolean = false,
    /** True when this connection's hello listed system.shutdown. */
    val canShutDown: Boolean = false,
    /** True when this connection's hello listed scans.list. */
    val canListScans: Boolean = false,
    /** True when this connection's hello listed scans.rename. */
    val canRenameScans: Boolean = false,
    /** True when this connection's hello listed scans.delete. */
    val canDeleteScans: Boolean = false,
    /** True when this connection's hello listed scans.summary. */
    val canReadScanSummary: Boolean = false,
    val status: ScannerStatus? = null,
    /** Free storage in bytes; null when the scanner does not know it or has not said yet. */
    val freeBytes: Long? = null,
    val info: DeviceInfo? = null,
    val warnings: List<Warning> = emptyList(),
    val lastSummary: RecordingSummary? = null,
    /** The open blind passage; null when there is none (or the scanner does not report them). */
    val blindPassage: BlindPassage? = null,
    /** The Pi's temperature and fan; null before the first reading (or from an older scanner). */
    val system: SystemHealth? = null,
    /** The sensor's own status; null before the first report (or from a sensor or scanner without it). */
    val sensor: SensorStatus? = null,
)
