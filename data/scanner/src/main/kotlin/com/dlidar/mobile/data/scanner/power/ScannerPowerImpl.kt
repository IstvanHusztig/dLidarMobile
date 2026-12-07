package com.dlidar.mobile.data.scanner.power

import com.dlidar.mobile.data.protocol.session.CallResult
import com.dlidar.mobile.data.scanner.LiveSessionSource
import com.dlidar.mobile.data.scanner.ProtocolMappers
import com.dlidar.mobile.data.scanner.ScannerRepositoryImpl
import com.dlidar.mobile.data.scanner.command.SystemShutdownCommand
import com.dlidar.mobile.domain.port.ScannerPower
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome

/** [ScannerPower] over the repository's live session, with `system.shutdown`. */
class ScannerPowerImpl internal constructor(private val source: LiveSessionSource) : ScannerPower {

    constructor(repository: ScannerRepositoryImpl) : this(repository.liveSessionSource)

    override suspend fun shutDown(): Outcome<Unit> {
        val snapshot = source.snapshot.value
        if (!snapshot.compatibility.allowsRequests) return Outcome.Failed(DomainError.IncompatibleProtocol)
        val live = source.liveSession.value ?: return Outcome.Failed(DomainError.NotConnected)
        if (!snapshot.canShutDown) return Outcome.Failed(DomainError.NotSupported)
        return when (val answer = live.session.call(SystemShutdownCommand)) {
            is CallResult.Success -> Outcome.Ok(Unit)
            is CallResult.Failure -> Outcome.Failed(ProtocolMappers.error(answer.failure))
        }
    }
}
