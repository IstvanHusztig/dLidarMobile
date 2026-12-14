package com.dlidar.mobile

import android.content.Context
import com.dlidar.mobile.data.protocol.session.DefaultProtocolSessionFactory
import com.dlidar.mobile.data.protocol.transport.ByteTransport
import com.dlidar.mobile.data.scanner.ReconnectPolicy
import com.dlidar.mobile.data.scanner.ScannerRepositoryImpl
import com.dlidar.mobile.data.scanner.log.ScannerLogImpl
import com.dlidar.mobile.data.scanner.power.ScannerPowerImpl
import com.dlidar.mobile.data.scanner.scans.ScannerScansImpl
import com.dlidar.mobile.data.scanner.wifi.ScannerWifiImpl
import com.dlidar.mobile.domain.port.Clock
import com.dlidar.mobile.domain.usecase.ConnectScanner
import com.dlidar.mobile.domain.usecase.DeleteScan
import com.dlidar.mobile.domain.usecase.DisconnectScanner
import com.dlidar.mobile.domain.usecase.DismissWarning
import com.dlidar.mobile.domain.usecase.FindScanners
import com.dlidar.mobile.domain.usecase.JoinWifi
import com.dlidar.mobile.domain.usecase.ListScans
import com.dlidar.mobile.domain.usecase.ObserveScanner
import com.dlidar.mobile.domain.usecase.ReadScanSummary
import com.dlidar.mobile.domain.usecase.ReadScannerLog
import com.dlidar.mobile.domain.usecase.ReadScannerWifi
import com.dlidar.mobile.domain.usecase.RefreshStatus
import com.dlidar.mobile.domain.usecase.RenameScan
import com.dlidar.mobile.domain.usecase.ScanWifiNetworks
import com.dlidar.mobile.domain.usecase.ShutDownScanner
import com.dlidar.mobile.domain.usecase.StartRecording
import com.dlidar.mobile.domain.usecase.StopRecording
import com.dlidar.mobile.domain.usecase.WatchNewBlindPassages
import com.dlidar.mobile.domain.usecase.WatchNewSensorFaults
import com.dlidar.mobile.domain.usecase.WatchSystemCritical
import com.dlidar.mobile.infra.ble.AndroidBleTransport
import com.dlidar.mobile.infra.ble.BleScannerFinder
import com.dlidar.mobile.infra.wifi.AndroidWifiNetworkScanner
import com.dlidar.mobile.presentation.status.ScanUseCases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.merge
import java.time.Instant

/** Composition root: the only place that creates concrete classes and joins them to their ports. */
class AppContainer(context: Context) {

    /** Lives as long as the process; the scanner connection belongs to it, not to a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val logger = AndroidLogger(debugEnabled = BuildConfig.DEBUG)

    val transport: ByteTransport = AndroidBleTransport.create(context, appScope, logger)

    private val repository = ScannerRepositoryImpl(
        transport = transport,
        sessionFactory = DefaultProtocolSessionFactory(logger = logger, traffic = DebugTools.traffic),
        scope = appScope,
        clock = Clock { Instant.now() },
        reconnectPolicy = ReconnectPolicy(),
        logger = logger,
    )

    val findScanners = FindScanners(BleScannerFinder(context))
    val connectScanner = ConnectScanner(repository)
    val disconnectScanner = DisconnectScanner(repository)
    val observeScanner = ObserveScanner(repository)
    val refreshStatus = RefreshStatus(repository)
    val dismissWarning = DismissWarning(repository)
    val startRecording = StartRecording(repository)
    val stopRecording = StopRecording(repository)

    private val scannerWifi = ScannerWifiImpl(repository, logger)
    val scanWifiNetworks = ScanWifiNetworks(AndroidWifiNetworkScanner(context))
    val joinWifi = JoinWifi(scannerWifi)
    val readScannerWifi = ReadScannerWifi(scannerWifi)

    val readScannerLog = ReadScannerLog(ScannerLogImpl(repository, logger))

    val shutDownScanner = ShutDownScanner(ScannerPowerImpl(repository), repository)
    val scanUseCases = ScannerScansImpl(repository).let { ScanUseCases(ListScans(it), RenameScan(it), DeleteScan(it), ReadScanSummary(it)) }

    val themeSetting = ThemeSetting(context)

    init {
        AlertVibration(context).start(appScope, merge(WatchNewBlindPassages(repository)(), WatchNewSensorFaults(repository)(), WatchSystemCritical(repository)()))
        DebugTools.start(this)
    }
}
