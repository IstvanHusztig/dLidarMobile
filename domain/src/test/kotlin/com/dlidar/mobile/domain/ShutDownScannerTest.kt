package com.dlidar.mobile.domain

import com.dlidar.mobile.domain.model.RecordingCommandResult
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.port.ScannerPower
import com.dlidar.mobile.domain.port.ScannerRepository
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.domain.usecase.ShutDownScanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ShutDownScannerTest {

    private class CountingRepository : ScannerRepository {
        var disconnects = 0
        override val snapshot = MutableStateFlow(ScannerSnapshot())
        override fun connect(candidate: ScannerCandidate) = Unit
        override fun disconnect() {
            disconnects++
        }
        override suspend fun refreshStatus(): Outcome<Unit> = Outcome.Ok(Unit)
        override suspend fun startRecording(): Outcome<RecordingCommandResult> = Outcome.Failed(DomainError.NotConnected)
        override suspend fun stopRecording(): Outcome<RecordingCommandResult> = Outcome.Failed(DomainError.NotConnected)
        override fun dismissWarning(warningId: Long) = Unit
    }

    private fun power(outcome: Outcome<Unit>) = object : ScannerPower {
        override suspend fun shutDown(): Outcome<Unit> = outcome
    }

    @Test
    fun `an accepted shutdown closes the connection once`() = runTest {
        val repository = CountingRepository()

        assertEquals(Outcome.Ok(Unit), ShutDownScanner(power(Outcome.Ok(Unit)), repository)())
        assertEquals(1, repository.disconnects)
    }

    @Test
    fun `a failed shutdown leaves the connection as it is`() = runTest {
        for (error in listOf(DomainError.Timeout, DomainError.LinkLost, DomainError.NotSupported)) {
            val repository = CountingRepository()

            assertEquals(Outcome.Failed(error), ShutDownScanner(power(Outcome.Failed(error)), repository)())
            assertEquals(0, repository.disconnects)
        }
    }
}
