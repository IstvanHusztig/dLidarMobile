package com.dlidar.mobile.domain.usecase

import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.Discovery
import com.dlidar.mobile.domain.model.LogCursor
import com.dlidar.mobile.domain.model.LogPage
import com.dlidar.mobile.domain.model.LogThreshold
import com.dlidar.mobile.domain.model.NetworkListMerger
import com.dlidar.mobile.domain.model.RecordingCommandResult
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.ScannerSnapshot
import com.dlidar.mobile.domain.model.ScannerWifiStatus
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.Warning
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.domain.model.WifiCredentials
import com.dlidar.mobile.domain.model.WifiJoinResult
import com.dlidar.mobile.domain.model.WifiNetwork
import com.dlidar.mobile.domain.model.WifiPassword
import com.dlidar.mobile.domain.model.WifiScan
import com.dlidar.mobile.domain.port.ScannerFinder
import com.dlidar.mobile.domain.port.ScannerLog
import com.dlidar.mobile.domain.port.ScannerPower
import com.dlidar.mobile.domain.port.ScannerRepository
import com.dlidar.mobile.domain.port.ScannerWifi
import com.dlidar.mobile.domain.port.WifiNetworkScanner
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

// One class per use case. They are thin today; rules that belong to a use case go here, not
// into the ViewModels or the repository.

class FindScanners(private val finder: ScannerFinder) {
    operator fun invoke(): Flow<Discovery> = finder.find()
}

class ConnectScanner(private val repository: ScannerRepository) {
    operator fun invoke(candidate: ScannerCandidate) = repository.connect(candidate)
}

class DisconnectScanner(private val repository: ScannerRepository) {
    operator fun invoke() = repository.disconnect()
}

class ObserveScanner(private val repository: ScannerRepository) {
    operator fun invoke(): StateFlow<ScannerSnapshot> = repository.snapshot
}

/**
 * Each blind passage that starts while this is collected, once. A passage already open when
 * collection starts is not new, nor one reported again after a reconnect (same start).
 */
class WatchNewBlindPassages(private val repository: ScannerRepository) {
    operator fun invoke(): Flow<BlindPassage> = flow {
        var last = repository.snapshot.value.blindPassage?.since
        repository.snapshot.collect { snapshot ->
            val passage = snapshot.blindPassage
            if (passage != null && passage.since != last) emit(passage)
            last = passage?.since
        }
    }
}

/**
 * Each sensor fault once: a fault warning whose text the app did not hold a moment before. The
 * scanner sends each new fault once; a status read or a reconnect repeats one already held.
 */
class WatchNewSensorFaults(private val repository: ScannerRepository) {
    operator fun invoke(): Flow<Warning> = flow {
        var held = faults(repository.snapshot.value.warnings)
        repository.snapshot.collect { snapshot ->
            val now = faults(snapshot.warnings)
            snapshot.warnings.filter { it.kind == WarningKind.SensorFault && it.text !in held }.forEach { emit(it) }
            held = now
        }
    }

    private fun faults(warnings: List<Warning>) = warnings.filter { it.kind == WarningKind.SensorFault }.map { it.text }.toSet()
}

/**
 * Each time the Pi's temperature or its fan becomes critical ([SystemHealth]), once: it sends
 * again only after that value was back to normal. One already critical when collection starts is
 * not new; a reconnect keeps the last reading, so it does not repeat one either.
 */
class WatchSystemCritical(private val repository: ScannerRepository) {
    operator fun invoke(): Flow<SystemHealth> = flow {
        var hot = repository.snapshot.value.system?.temperatureCritical == true
        var fan = repository.snapshot.value.system?.fanCritical == true
        repository.snapshot.collect { snapshot ->
            val system = snapshot.system
            val nowHot = system?.temperatureCritical == true
            val nowFan = system?.fanCritical == true
            if (system != null && ((nowHot && !hot) || (nowFan && !fan))) emit(system)
            hot = nowHot
            fan = nowFan
        }
    }
}

class RefreshStatus(private val repository: ScannerRepository) {
    suspend operator fun invoke(): Outcome<Unit> = repository.refreshStatus()
}

class StartRecording(private val repository: ScannerRepository) {
    suspend operator fun invoke(): Outcome<RecordingCommandResult> = repository.startRecording()
}

class StopRecording(private val repository: ScannerRepository) {
    suspend operator fun invoke(): Outcome<RecordingCommandResult> = repository.stopRecording()
}

/** The phone's networks, merged for display ([NetworkListMerger]). */
class ScanWifiNetworks(private val scanner: WifiNetworkScanner) {
    suspend operator fun invoke(): WifiScan = when (val scan = scanner.scan()) {
        is WifiScan.Networks -> scan.copy(networks = NetworkListMerger.merge(scan.networks))
        is WifiScan.Failed -> scan
    }
}

/** Joins a network after checking the scanner's rules, so a bad request is never sent. */
class JoinWifi(private val wifi: ScannerWifi) {
    suspend operator fun invoke(network: WifiNetwork, password: WifiPassword?): Outcome<WifiJoinResult> {
        val chars = password?.toCharArray()
        val problem = try {
            WifiCredentials.problem(network.ssid, network.security, chars)
        } finally {
            chars?.fill('\u0000')
        }
        if (problem != null) {
            password?.clear()
            return Outcome.Failed(DomainError.InvalidInput(problem.name))
        }
        return wifi.join(network.ssid, network.security, password.takeIf { network.security.needsPassword })
    }
}

class ReadScannerWifi(private val wifi: ScannerWifi) {
    suspend operator fun invoke(): Outcome<ScannerWifiStatus> = wifi.status()
}

class ReadScannerLog(private val log: ScannerLog) {
    suspend operator fun invoke(older: LogCursor?, threshold: LogThreshold): Outcome<LogPage> = log.read(older, threshold)
}

/**
 * Shuts the scanner down. Once it accepted, the connection is closed, so the app does not chase
 * a scanner that is powering off. After a failure the connection stays as it is.
 */
class ShutDownScanner(private val power: ScannerPower, private val repository: ScannerRepository) {
    suspend operator fun invoke(): Outcome<Unit> {
        val outcome = power.shutDown()
        if (outcome is Outcome.Ok) repository.disconnect()
        return outcome
    }
}

class DismissWarning(private val repository: ScannerRepository) {
    operator fun invoke(warningId: Long) = repository.dismissWarning(warningId)
}
