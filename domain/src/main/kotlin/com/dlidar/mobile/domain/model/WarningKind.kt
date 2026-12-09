package com.dlidar.mobile.domain.model

/** Kind of a scanner warning. Values this app does not know map to [Unknown]. */
sealed interface WarningKind {
    data object LensDirty : WarningKind
    data object StorageFailed : WarningKind
    data object StorageSlow : WarningKind
    data object StorageLowSpace : WarningKind
    data object SensorFailed : WarningKind
    data object SensorSilent : WarningKind
    data object RecordingFailed : WarningKind
    /** The sensor reports a fault of its own (an error or fatal code). */
    data object SensorFault : WarningKind
    /** The sensor reports a warning of its own, such as a dirty window. */
    data object SensorWarning : WarningKind
    /** Only in a scan's events: the start of a blind passage. */
    data object BlindPassage : WarningKind
    data class Unknown(val raw: String) : WarningKind
}
