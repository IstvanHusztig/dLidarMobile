package com.dlidar.mobile.data.scanner.scans

import com.dlidar.mobile.data.protocol.command.ProtocolCommand
import com.dlidar.mobile.data.protocol.session.CallResult
import com.dlidar.mobile.data.scanner.LiveSessionSource
import com.dlidar.mobile.data.scanner.ProtocolMappers
import com.dlidar.mobile.data.scanner.ScannerRepositoryImpl
import com.dlidar.mobile.data.scanner.command.ScansDeleteCommand
import com.dlidar.mobile.data.scanner.command.ScansListCommand
import com.dlidar.mobile.data.scanner.command.ScansRenameCommand
import com.dlidar.mobile.data.scanner.command.ScansSummaryCommand
import com.dlidar.mobile.data.scanner.dto.ScanDto
import com.dlidar.mobile.domain.model.Scan
import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.port.ScannerScans
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import java.time.Instant

/**
 * [ScannerScans] over the repository's live session, with `scans.list`, `scans.rename` and
 * `scans.delete` and `scans.summary`. Each is offered only when hello listed it.
 */
class ScannerScansImpl internal constructor(private val source: LiveSessionSource) : ScannerScans {

    constructor(repository: ScannerRepositoryImpl) : this(repository.liveSessionSource)

    override suspend fun list(more: String?): Outcome<ScanPage> =
        call(ScansListCommand(more, PAGE_SIZE), ScannerSnapshot::canListScans) { page ->
            ScanPage(page.scans.map(::scan), page.more)
        }

    override suspend fun rename(name: String, newName: String): Outcome<Unit> =
        call(ScansRenameCommand(name, newName), ScannerSnapshot::canRenameScans) { }

    override suspend fun delete(name: String): Outcome<Unit> =
        call(ScansDeleteCommand(name), ScannerSnapshot::canDeleteScans) { }

    override suspend fun summary(name: String): Outcome<ScanReport> =
        call(ScansSummaryCommand(name), ScannerSnapshot::canReadScanSummary) { ProtocolMappers.scanReport(it, Instant.now()) }

    private suspend fun <T, R> call(command: ProtocolCommand<T>, offered: (ScannerSnapshot) -> Boolean, map: (T) -> R): Outcome<R> {
        val snapshot = source.snapshot.value
        if (!snapshot.compatibility.allowsRequests) return Outcome.Failed(DomainError.IncompatibleProtocol)
        val live = source.liveSession.value ?: return Outcome.Failed(DomainError.NotConnected)
        if (!offered(snapshot)) return Outcome.Failed(DomainError.NotSupported)
        return when (val answer = live.session.call(command)) {
            is CallResult.Failure -> Outcome.Failed(ProtocolMappers.error(answer.failure))
            is CallResult.Success -> Outcome.Ok(map(answer.value))
        }
    }

    private fun scan(dto: ScanDto) = Scan(
        name = dto.name,
        modified = dto.modified?.let(Instant::ofEpochSecond),
        bytes = dto.bytes,
        recording = dto.recording,
    )

    private companion object {
        /** Scans asked per request: the most the command takes, as the app reads the whole list. */
        const val PAGE_SIZE = 50
    }
}
