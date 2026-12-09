package com.dlidar.mobile.domain.model

/**
 * What a saved scan keeps about its recording: the scanner's `scans.summary`.
 * [summary] is null when the recording failed before it was saved; its [events] still tell why.
 */
data class ScanReport(
    val summary: RecordingSummary?,
    /** The warnings and errors raised during the recording, in the order raised. */
    val events: List<ScanEvent>,
    /** False for scans made before the scanner kept every warning; [events] then hold only blind passages, or nothing. */
    val eventsRecorded: Boolean,
    /** How many events the scanner left out at the end, to keep its answer small. */
    val leftOut: Int = 0,
)

/** One warning or error of a scan, shown with its text as it is. */
data class ScanEvent(
    /** Seconds on the recording's clock; null when raised before the first point. */
    val time: Double?,
    val isError: Boolean,
    val kind: WarningKind,
    val text: String,
    /** Only for a blind passage: how long it lasted. */
    val passage: PassageSpan? = null,
)

/** A blind passage of a saved scan. */
data class PassageSpan(
    /** Seconds on the recording's clock. */
    val since: Double,
    /** Null when the recording has no end for it (power loss). */
    val duration: Double?,
    /** True when the recording stopped during the passage. */
    val endedWithRecording: Boolean,
)
