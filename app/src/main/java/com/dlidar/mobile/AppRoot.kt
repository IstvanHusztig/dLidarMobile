package com.dlidar.mobile

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.Discovery
import com.dlidar.mobile.domain.model.ScannerCandidate
import com.dlidar.mobile.domain.model.WifiScan
import com.dlidar.mobile.infra.ble.BlePermissions
import com.dlidar.mobile.infra.wifi.WifiPermissions
import com.dlidar.mobile.presentation.connect.ConnectAction
import com.dlidar.mobile.presentation.connect.ConnectScreen
import com.dlidar.mobile.presentation.connect.ConnectViewModel
import com.dlidar.mobile.presentation.log.LogScreen
import com.dlidar.mobile.presentation.log.LogViewModel
import com.dlidar.mobile.presentation.status.DeleteStep
import com.dlidar.mobile.presentation.status.ScanAction
import com.dlidar.mobile.presentation.status.StatusAction
import com.dlidar.mobile.presentation.status.StatusScreen
import com.dlidar.mobile.presentation.status.StatusUiState
import com.dlidar.mobile.presentation.status.StatusViewModel
import com.dlidar.mobile.presentation.wifi.WifiSetupAction
import com.dlidar.mobile.presentation.wifi.WifiSetupScreen
import com.dlidar.mobile.presentation.wifi.WifiSetupViewModel

private sealed interface Screen {
    data object Connect : Screen
    data object Status : Screen
    data object Wifi : Screen
    data class LinkTest(val candidate: ScannerCandidate) : Screen
}

/** The link test is not restored after recreation; its connection is gone by then. */
private val ScreenSaver = Saver<Screen, String>(
    save = {
        when (it) {
            Screen.Status -> "status"
            Screen.Wifi -> "wifi"
            else -> "connect"
        }
    },
    restore = {
        when (it) {
            "status" -> Screen.Status
            "wifi" -> Screen.Wifi
            else -> Screen.Connect
        }
    },
)

/** Navigation and the Android-only work the screens cannot do: permissions and system settings. */
@Composable
fun AppRoot(container: AppContainer, darkTheme: Boolean, onToggleTheme: () -> Unit) {
    val snapshot by container.observeScanner().collectAsStateWithLifecycle()
    // The connection outlives the Activity, so after recreation the app returns to the status
    // screen instead of starting a new search (which could tear the live link down).
    var screen by rememberSaveable(stateSaver = ScreenSaver) {
        mutableStateOf(if (snapshot.connection != ConnectionState.Disconnected) Screen.Status else Screen.Connect)
    }
    // After process death the saved screen may be Status while no scanner is selected.
    val shown = if ((screen == Screen.Status || screen == Screen.Wifi) && snapshot.target == null) Screen.Connect else screen

    when (val current = shown) {
        Screen.Connect -> ConnectRoute(
            container = container,
            onConnected = { screen = Screen.Status },
            onLinkTest = if (DebugTools.linkTestAvailable) ({ candidate -> screen = Screen.LinkTest(candidate) }) else null,
        )
        Screen.Status -> {
            BackHandler {
                container.disconnectScanner()
                screen = Screen.Connect
            }
            StatusRoute(
                container,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onDisconnected = { screen = Screen.Connect },
                onWifiSetup = { screen = Screen.Wifi },
            )
        }
        Screen.Wifi -> {
            BackHandler { screen = Screen.Status }
            WifiRoute(container, onBack = { screen = Screen.Status })
        }
        is Screen.LinkTest -> {
            BackHandler { screen = Screen.Connect }
            DebugTools.LinkTest(container, current.candidate, onBack = { screen = Screen.Connect })
        }
    }
}

@Composable
private fun ConnectRoute(container: AppContainer, onConnected: () -> Unit, onLinkTest: ((ScannerCandidate) -> Unit)?) {
    val viewModel = viewModel { ConnectViewModel(container.findScanners, container.connectScanner) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val rescan = { viewModel.onAction(ConnectAction.StartScan) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { rescan() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { rescan() }

    // After a disconnect the scanner is offered for reconnecting; a search only starts when the
    // user asks, so the scanner is not chased right after the user let it go.
    LaunchedEffect(Unit) { viewModel.onAction(ConnectAction.Opened(container.observeScanner().value.target)) }

    ConnectScreen(
        state = state,
        onAction = { action ->
            viewModel.onAction(action)
            if (action is ConnectAction.Select) onConnected()
        },
        onFixProblem = { problem ->
            when (problem) {
                Discovery.Problem.PermissionMissing -> permissions.launch(BlePermissions.required.toTypedArray())
                Discovery.Problem.BluetoothOff ->
                    if (BlePermissions.canConnect(context)) settings.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    else permissions.launch(BlePermissions.required.toTypedArray())
                Discovery.Problem.LocationOff -> settings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                Discovery.Problem.ScanFailed -> rescan()
            }
        },
        onLinkTest = onLinkTest?.let { open ->
            { candidate: ScannerCandidate ->
                viewModel.onAction(ConnectAction.StopScan)
                open(candidate)
            }
        },
    )
}

@Composable
private fun StatusRoute(
    container: AppContainer,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onDisconnected: () -> Unit,
    onWifiSetup: () -> Unit,
) {
    val viewModel = viewModel {
        StatusViewModel(
            container.observeScanner,
            container.refreshStatus,
            container.connectScanner,
            container.disconnectScanner,
            container.dismissWarning,
            container.startRecording,
            container.stopRecording,
            container.readScannerWifi,
            container.shutDownScanner,
            container.scanUseCases,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Also after the Wi-Fi setup, which may have changed the scanner's network.
    LaunchedEffect(Unit) { viewModel.onAction(StatusAction.Shown) }

    val onAction = { action: StatusAction ->
        viewModel.onAction(action)
        if (action is StatusAction.Disconnect) onDisconnected()
    }
    // While a shutdown is shown, Back belongs to it: it cancels the countdown, does nothing while
    // the request is on its way, and closes the screen after the scanner accepted. Composed after
    // AppRoot's handler, so this one wins while it is enabled.
    BackHandler(enabled = state.shutdown != null) {
        when (state.shutdown) {
            is StatusUiState.Shutdown.Countdown -> onAction(StatusAction.CancelShutdown)
            StatusUiState.Shutdown.Done -> onAction(StatusAction.Disconnect)
            StatusUiState.Shutdown.Sending, null -> Unit
        }
    }
    // The same for a scan's delete: Back cancels the countdown and does nothing once it is sent.
    val delete = state.scans?.delete
    BackHandler(enabled = delete != null) {
        if (delete is DeleteStep.Countdown) onAction(ScanAction.CancelDelete)
    }
    // Back closes the rename; while it is being sent the action does nothing.
    BackHandler(enabled = state.scans?.rename != null) { onAction(ScanAction.CancelRename) }

    StatusScreen(
        state,
        diagnosticsTab = { LogRoute(container) },
        onWifiSetup = onWifiSetup,
        darkTheme = darkTheme,
        onToggleTheme = onToggleTheme,
        onAction = onAction,
    )
}

@Composable
private fun LogRoute(container: AppContainer) {
    val viewModel = viewModel { LogViewModel(container.observeScanner, container.readScannerLog) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LogScreen(
        state = state,
        onAction = viewModel::onAction,
        onShare = {
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "dLidar log")
                .putExtra(Intent.EXTRA_TEXT, viewModel.exportText())
            context.startActivity(Intent.createChooser(send, null))
        },
        traffic = if (DebugTools.trafficLogAvailable) ({ DebugTools.TrafficLogTab() }) else null,
    )
}

@Composable
private fun WifiRoute(container: AppContainer, onBack: () -> Unit) {
    val viewModel = viewModel { WifiSetupViewModel(container.scanWifiNetworks, container.joinWifi, container.readScannerWifi) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val rescan = { viewModel.onAction(WifiSetupAction.Scan) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { rescan() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { rescan() }

    LaunchedEffect(Unit) { viewModel.onAction(WifiSetupAction.Opened) }

    WifiSetupScreen(
        state = state,
        onAction = viewModel::onAction,
        onFixProblem = { problem ->
            when (problem) {
                WifiScan.Problem.PermissionMissing -> permissions.launch(WifiPermissions.required.toTypedArray())
                WifiScan.Problem.LocationOff -> settings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                WifiScan.Problem.WifiOff -> settings.launch(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS),
                )
                WifiScan.Problem.ScanFailed -> rescan()
            }
        },
        onBack = onBack,
    )
}
