package com.dlidar.mobile.data.scanner

import com.dlidar.mobile.data.protocol.codec.ErrorCode
import com.dlidar.mobile.data.protocol.session.CallFailure
import com.dlidar.mobile.data.scanner.dto.InfoDto
import com.dlidar.mobile.data.scanner.dto.PassageDto
import com.dlidar.mobile.data.scanner.dto.RecordingCommandDto
import com.dlidar.mobile.data.scanner.dto.ScanSummaryDto
import com.dlidar.mobile.data.scanner.dto.SensorDto
import com.dlidar.mobile.data.scanner.dto.StateEventDto
import com.dlidar.mobile.data.scanner.dto.StatusDto
import com.dlidar.mobile.data.scanner.dto.SummaryDto
import com.dlidar.mobile.data.scanner.dto.SystemDto
import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.DeviceInfo
import com.dlidar.mobile.domain.model.PassageSpan
import com.dlidar.mobile.domain.model.RecordingCommandResult
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScanEvent
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SensorType
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.domain.result.DomainError
import java.time.Instant

/** Wire DTOs to domain types. Unknown enum values become the generic `Unknown(raw)`. */
internal object ProtocolMappers {

    fun recordingState(raw: String): RecordingState = when (raw) {
        "idle" -> RecordingState.Idle
        "preparing" -> RecordingState.Preparing
        "recording" -> RecordingState.Recording
        "finalizing" -> RecordingState.Finalizing
        "error" -> RecordingState.Error
        else -> RecordingState.Unknown(raw)
    }

    fun sensor(raw: String): SensorType = when (raw) {
        "unitree_l2" -> SensorType.UnitreeL2
        "livox_mid360s" -> SensorType.LivoxMid360s
        else -> SensorType.Unknown(raw)
    }

    fun warningKind(raw: String): WarningKind = when (raw) {
        "lens_dirty" -> WarningKind.LensDirty
        "storage_failed" -> WarningKind.StorageFailed
        "storage_slow" -> WarningKind.StorageSlow
        "storage_low_space" -> WarningKind.StorageLowSpace
        "sensor_failed" -> WarningKind.SensorFailed
        "sensor_silent" -> WarningKind.SensorSilent
        "recording_failed" -> WarningKind.RecordingFailed
        "sensor_fault" -> WarningKind.SensorFault
        "sensor_warning" -> WarningKind.SensorWarning
        "blind_passage" -> WarningKind.BlindPassage
        else -> WarningKind.Unknown(raw)
    }

    fun status(dto: StatusDto) = ScannerStatus(recordingState(dto.state), dto.chunks, dto.points, dto.lastOk, dto.location)

    fun status(dto: StateEventDto) = ScannerStatus(recordingState(dto.state), dto.chunks, dto.points, dto.lastOk, dto.location)

    fun system(dto: SystemDto) = SystemHealth(dto.cpuTempC, dto.fanPercent, dto.fanRpm, dto.fanStopped)

    fun sensorStatus(dto: SensorDto) = SensorStatus(
        connected = dto.connected,
        state = dto.state?.takeIf { it.isNotBlank() },
        fault = dto.fault,
        warning = dto.warning,
        text = dto.text?.takeIf { it.isNotBlank() },
        cause = dto.cause?.takeIf { it.isNotBlank() },
        coreTempC = dto.text?.let { CORE_TEMP.find(it) }?.groupValues?.get(1)?.toDoubleOrNull(),
    )

    /** The core temperature inside the sensor's status line: "Mid-360S state idle, core 38.10 C; …". */
    private val CORE_TEMP = Regex("""\bcore (-?\d+(?:\.\d+)?) C\b""")

    fun blindPassage(dto: PassageDto) =BlindPassage(since = dto.since ?: dto.t, decidedAt = dto.decidedT)

    fun info(dto: InfoDto) = DeviceInfo(dto.version, sensor(dto.sensor), dto.sensorModel, dto.recordingFormat, dto.protocol, dto.hostname?.takeIf { it.isNotBlank() })

    fun recordingCommand(dto: RecordingCommandDto) = RecordingCommandResult(dto.accepted, recordingState(dto.state))

    fun summary(dto: SummaryDto, receivedAt: Instant) =
        RecordingSummary(dto.imuMode, dto.decision, dto.imuIn, dto.imuOut, dto.lostSamples, receivedAt)

    fun scanReport(dto: ScanSummaryDto, receivedAt: Instant) = ScanReport(
        summary = dto.summary?.let { summary(it, receivedAt) },
        events = dto.events.map { event ->
            ScanEvent(
                time = event.t,
                isError = event.level == "error",
                kind = warningKind(event.kind),
                text = event.text,
                passage = event.passage?.let { PassageSpan(it.since ?: it.t, it.duration, it.note == "recording_end") },
            )
        },
        eventsRecorded = dto.eventsRecorded,
        leftOut = dto.truncated?.coerceAtLeast(0) ?: 0,
    )

    fun error(failure: CallFailure): DomainError = when (failure) {
        is CallFailure.Remote -> when (failure.error.code) {
            ErrorCode.Busy -> DomainError.Busy
            ErrorCode.TooLarge -> DomainError.RequestTooLarge
            else -> DomainError.Remote(failure.error.code.wire, failure.error.message)
        }
        CallFailure.Timeout -> DomainError.Timeout
        CallFailure.LinkLost -> DomainError.LinkLost
        CallFailure.NotConnected -> DomainError.NotConnected
        is CallFailure.TooLarge -> DomainError.RequestTooLarge
        is CallFailure.WriteFailed -> DomainError.LinkLost
        is CallFailure.BadResult -> DomainError.InvalidResponse
    }
}
