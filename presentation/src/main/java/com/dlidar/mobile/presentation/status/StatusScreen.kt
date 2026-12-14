package com.dlidar.mobile.presentation.status

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dlidar.mobile.domain.model.BlindPassage
import com.dlidar.mobile.domain.model.ConnectionState
import com.dlidar.mobile.domain.model.DeviceInfo
import com.dlidar.mobile.domain.model.RecordingState
import com.dlidar.mobile.domain.model.RecordingSummary
import com.dlidar.mobile.domain.model.ScanEvent
import com.dlidar.mobile.domain.model.ScannerStatus
import com.dlidar.mobile.domain.model.SensorStatus
import com.dlidar.mobile.domain.model.SensorType
import com.dlidar.mobile.domain.model.SystemHealth
import com.dlidar.mobile.domain.model.Warning
import com.dlidar.mobile.domain.model.WarningKind
import com.dlidar.mobile.domain.model.WifiState
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.presentation.R
import com.dlidar.mobile.presentation.format.Formatters
import com.dlidar.mobile.presentation.theme.DLidarColors
import com.dlidar.mobile.presentation.theme.DLidarTheme
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    state: StatusUiState,
    /** The Diagnostics tab's content; null shows a note that logs are not available yet. */
    diagnosticsTab: (@Composable () -> Unit)? = null,
    onWifiSetup: () -> Unit = {},
    darkTheme: Boolean = true,
    /** Switches between the light and the dark theme; null hides the button. */
    onToggleTheme: (() -> Unit)? = null,
    onAction: (StatusAction) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(StatusTab.Device) }
    val shutdown = state.shutdown
    val delete = state.scans?.delete
    val rename = state.scans?.rename
    Box {
        Scaffold(
            // Under the shutdown overlay the screen is not there for TalkBack either.
            modifier = if (shutdown != null || delete != null || rename != null) Modifier.clearAndSetSemantics {} else Modifier,
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // A long name gives way to the buttons; the dot stays.
                            Text(
                                state.scannerName ?: stringResource(R.string.status_title_fallback),
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            ConnectionDot(state, onAction)
                        }
                    },
                    actions = {
                        if (onToggleTheme != null) ThemeButton(darkTheme, onToggleTheme)
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                // Shown on every tab: why the values are not live, and what blocks requests.
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!state.isLive) ConnectionBanner(state, onAction)
                    if (state.shutdownNotConfirmed) Notice(stringResource(R.string.shutdown_not_confirmed), MaterialTheme.colorScheme.errorContainer)
                    if (state.updateAppRequired) Notice(stringResource(R.string.update_app), MaterialTheme.colorScheme.errorContainer)
                    if (state.updateScannerRequired) Notice(stringResource(R.string.update_scanner), MaterialTheme.colorScheme.errorContainer)
                    if (state.notAnswering) Notice(stringResource(R.string.not_answering), MaterialTheme.colorScheme.errorContainer)
                    if (state.refreshError != null) Notice(stringResource(R.string.refresh_failed), MaterialTheme.colorScheme.errorContainer)
                }
                TabBar(tab, onSelect = { tab = it })
                when (tab) {
                    StatusTab.Device -> TabList {
                        items(state.warnings, key = { it.id }) { warning -> WarningCard(warning, onAction) }
                        if (state.showWifiSetup) item { WifiRow(state, onWifiSetup) }
                        if (state.showRecordingControls) item { RecordingControls(state, onAction) }
                        item {
                            // Refreshes what this tab shows: the status and the Wi-Fi row.
                            val canRefresh = state.isLive && !state.updateAppRequired && !state.updateScannerRequired && !state.notAnswering
                            RecordingCard(state.status, state.freeBytes, state.isLive, state.blindPassage, onRefresh = { onAction(StatusAction.Refresh) }.takeIf { canRefresh })
                        }
                        item { ScannerCard(state) }
                        item { DeviceButtons(state, onAction) }
                    }
                    StatusTab.Scans -> TabList {
                        state.scans?.takeIf { state.isLive }?.let { scans -> item { ScansCard(scans, onAction) } }
                        val scans = state.scans?.takeIf { state.isLive && it.supported && it.selected != null }
                        if (scans != null || state.summary != null) item { SummaryCard(state.summary, scans, onAction) }
                        if (state.scans?.takeIf { state.isLive } == null && state.summary == null) {
                            item { Text(stringResource(R.string.scans_not_connected), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                    StatusTab.Diagnostics -> Box(Modifier.fillMaxSize()) {
                        if (diagnosticsTab != null) diagnosticsTab()
                        else Text(stringResource(R.string.log_not_available), modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
        when {
            shutdown != null -> ShutdownOverlay(shutdown, onAction)
            delete != null -> DeleteOverlay(delete, onAction)
            rename != null -> RenameOverlay(rename, onAction)
        }
    }
}

/**
 * Shut down and Disconnect, side by side at the end of the Device tab. Shut down is shown once
 * hello is answered, switched off when the scanner does not take it.
 */
@Composable
private fun DeviceButtons(state: StatusUiState, onAction: (StatusAction) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (state.showShutdown) {
            Button(
                onClick = { onAction(StatusAction.ShutDown) },
                enabled = state.canShutDown,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.action_shut_down)) }
        }
        Button(
            onClick = { onAction(StatusAction.Disconnect) },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.action_disconnect)) }
    }
}

/**
 * Grays the whole screen out, the top bar included, and takes every touch. On it: the seconds
 * left with Cancel, then "being sent" without a button, then the outcome with Close.
 */
@Composable
private fun ShutdownOverlay(shutdown: StatusUiState.Shutdown, onAction: (StatusAction) -> Unit) {
    OverlayCard {
        when (shutdown) {
            is StatusUiState.Shutdown.Countdown -> {
                Text(stringResource(R.string.shutdown_countdown), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.shutdown_seconds, shutdown.secondsLeft),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Button(onClick = { onAction(StatusAction.CancelShutdown) }) { Text(stringResource(R.string.action_cancel)) }
            }
            StatusUiState.Shutdown.Sending ->
                Text(stringResource(R.string.shutdown_sending), style = MaterialTheme.typography.titleMedium)
            StatusUiState.Shutdown.Done -> {
                Text(stringResource(R.string.shutdown_done), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.shutdown_done_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                // The connection is closed already; this leaves for the connect screen.
                Button(onClick = { onAction(StatusAction.Disconnect) }) { Text(stringResource(R.string.action_close)) }
            }
        }
    }
}

/**
 * The scrim over the whole screen, which takes every touch, with a card in its middle. [announce]
 * reads changes of the card out, as a countdown needs; not for a card the user types in.
 */
@Composable
internal fun OverlayCard(announce: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f))
            .imePadding()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Column(
                Modifier.padding(horizontal = 32.dp, vertical = 24.dp).semantics { if (announce) liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/**
 * The tabs, each as wide as its title with little space around it, so every title fits on one
 * line also with large fonts; if they still do not fit, the bar scrolls sideways.
 */
@Composable
private fun TabBar(selected: StatusTab, onSelect: (StatusTab) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StatusTab.entries.forEach { entry ->
                val active = entry == selected
                Column(
                    Modifier
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(entry) })
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(entry.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                    Box(
                        Modifier
                            .width(IntrinsicSize.Min)
                            .height(3.dp)
                            .fillMaxWidth()
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private enum class StatusTab(@StringRes val title: Int) {
    Device(R.string.tab_device),
    Scans(R.string.tab_scans),
    Diagnostics(R.string.tab_diagnostics),
}

@Composable
private fun TabList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Green while connected, amber while connecting, gray otherwise. Tapping it retries when that is offered. */
@Composable
private fun ConnectionDot(state: StatusUiState, onAction: (StatusAction) -> Unit) {
    val color = when (state.connection) {
        ConnectionState.Connected -> DLidarColors.status.connected
        is ConnectionState.Connecting, is ConnectionState.WaitingToRetry -> DLidarColors.status.connecting
        else -> MaterialTheme.colorScheme.outline
    }
    val description = connectionText(state.connection)
    Box(
        Modifier
            .padding(start = 4.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(enabled = state.canRetry, role = Role.Button) { onAction(StatusAction.Retry) }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(color))
    }
}

@Composable
private fun connectionText(connection: ConnectionState): String = when (connection) {
    ConnectionState.Disconnected -> stringResource(R.string.conn_disconnected)
    is ConnectionState.Connecting ->
        if (connection.attempt <= 1) stringResource(R.string.conn_connecting)
        else stringResource(R.string.conn_connecting_attempt, connection.attempt)
    ConnectionState.Connected -> stringResource(R.string.conn_connected)
    is ConnectionState.WaitingToRetry -> stringResource(R.string.conn_waiting, ((connection.retryInMillis + 999) / 1000).toInt())
    ConnectionState.WaitingForBluetooth -> stringResource(R.string.conn_waiting_bluetooth)
    is ConnectionState.Refused -> stringResource(R.string.conn_refused)
    is ConnectionState.Failed -> when (connection.reason) {
        ConnectionState.Failed.Reason.PermissionMissing -> stringResource(R.string.conn_failed_permission)
        ConnectionState.Failed.Reason.NotADLidar -> stringResource(R.string.conn_failed_not_dlidar)
        ConnectionState.Failed.Reason.NotPaired -> stringResource(R.string.conn_failed_not_paired)
        ConnectionState.Failed.Reason.Other -> stringResource(R.string.conn_failed_other)
    }
}

/** Shown while not connected: what is going on, and Retry when it helps. */
@Composable
private fun ConnectionBanner(state: StatusUiState, onAction: (StatusAction) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(connectionText(state.connection), style = MaterialTheme.typography.titleMedium)
            if (state.status != null) {
                Text(stringResource(R.string.values_stale), style = MaterialTheme.typography.bodySmall)
            }
            if (state.canRetry) {
                OutlinedButton(onClick = { onAction(StatusAction.Retry) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}

/** The scanner's network; tapping it opens the Wi-Fi setup. */
@Composable
private fun WifiRow(state: StatusUiState, onWifiSetup: () -> Unit) {
    val wifi = state.scannerWifi
    val value = when {
        state.wifiReadFailed -> stringResource(R.string.value_unknown)
        wifi == null -> stringResource(R.string.value_waiting)
        else -> when (val wifiState = wifi.state) {
            WifiState.Connected -> wifi.ssid ?: stringResource(R.string.wifi_row_connected)
            WifiState.Connecting -> stringResource(R.string.wifi_row_connecting)
            WifiState.Disconnected -> stringResource(R.string.wifi_row_disconnected)
            WifiState.Unavailable -> stringResource(R.string.wifi_row_unavailable)
            is WifiState.Unknown -> wifiState.raw
        }
    }
    Card(
        onClick = onWifiSetup,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wifi_row_label), style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
            Text("▾", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun RecordingControls(state: StatusUiState, onAction: (StatusAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onAction(StatusAction.StartRecording) },
                enabled = state.canStart,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.action_start)) }
            Button(
                onClick = { onAction(StatusAction.StopRecording) },
                enabled = state.canStop,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.action_stop)) }
        }
        if (state.saving) Text(stringResource(R.string.recording_saving), style = MaterialTheme.typography.bodySmall)
        state.commandFailure?.let { failure ->
            Notice(commandFailureText(failure), MaterialTheme.colorScheme.errorContainer)
        }
    }
}

@Composable
private fun commandFailureText(failure: StatusUiState.CommandFailure): String = when {
    failure.error == DomainError.Busy -> stringResource(R.string.recording_busy)
    failure.command == StatusUiState.RecordingCommand.Start -> stringResource(R.string.recording_start_failed)
    else -> stringResource(R.string.recording_stop_failed)
}

@Composable
private fun RecordingCard(
    status: ScannerStatus?,
    freeBytes: Long?,
    isLive: Boolean,
    blindPassage: BlindPassage?,
    onRefresh: (() -> Unit)?,
) {
    val waiting = stringResource(R.string.value_waiting)
    InfoCard(stringResource(R.string.section_recording), action = onRefresh?.let { { RefreshButton(onClick = it) } }) {
        // Only while live: a dropped link may have missed the end; status.get corrects it on reconnect.
        blindPassage?.takeIf { isLive }?.let { BlindPassageBanner(it) }
        Field(stringResource(R.string.label_state), status?.state?.let { recordingStateLabel(it) } ?: waiting, emphasize = isLive)
        // App choice: the points show the progress; the chunk count is not shown.
        Field(stringResource(R.string.label_points), status?.points?.let(Formatters::count) ?: waiting)
        Field(
            stringResource(R.string.label_last_ok),
            status?.lastOk?.let { stringResource(if (it) R.string.last_ok_yes else R.string.last_ok_no) } ?: waiting,
        )
        Field(stringResource(R.string.label_location), status?.location?.takeIf { it.isNotEmpty() } ?: waiting)
        Field(
            stringResource(R.string.label_free_space),
            when {
                status == null -> waiting
                freeBytes == null -> stringResource(R.string.value_unknown)
                else -> Formatters.bytes(freeBytes)
            },
        )
    }
}

/** Yellow, read aloud by TalkBack when it appears; it goes when the scanner reports the end. */
@Composable
private fun BlindPassageBanner(passage: BlindPassage) {
    val colors = DLidarColors.status
    Text(
        stringResource(R.string.blind_passage_banner, Formatters.recordingTime(passage.since)),
        color = colors.onCaution,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(MaterialTheme.shapes.small)
            .background(colors.caution)
            .padding(12.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

@Composable
private fun WarningCard(warning: Warning, onAction: (StatusAction) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // The scanner's text is complete and readable; it is shown as it is.
            Text(warning.text, modifier = Modifier.weight(1f))
            TextButton(onClick = { onAction(StatusAction.DismissWarning(warning.id)) }) {
                Text(stringResource(R.string.action_dismiss))
            }
        }
    }
}

@Composable
/**
 * The selected scan's summary. Until the scanner can give any scan's summary (open question 40)
 * only the last recording's is known: it belongs to the newest scan, and for another scan the
 * card says so instead of hiding. The IMU mode and counts are for debugging and stay in the log.
 */
private fun SummaryCard(summary: RecordingSummary?, scans: ScansUi?, onAction: (StatusAction) -> Unit) {
    val selected = scans?.selected
    val title = selected?.let { stringResource(R.string.section_summary_of, it) } ?: stringResource(R.string.section_summary)
    val report = scans?.report ?: ScanReportUi.LastRecording
    if (report != ScanReportUi.LastRecording) {
        InfoCard(title) { ScanReportContent(report, onAction) }
        return
    }
    // A scanner that cannot read one scan's summary: status.get's last one.
    InfoCard(title) {
        val line = when {
            selected == null -> null
            scans.selectedRecording -> R.string.summary_being_recorded
            selected != scans.newest -> R.string.summary_other_scan_unavailable
            summary == null -> R.string.summary_none
            else -> null
        }
        if (line != null) {
            Text(stringResource(line), style = MaterialTheme.typography.bodyMedium)
        } else if (summary != null) {
            Field(stringResource(R.string.label_decision), summary.decision)
        }
    }
}

@Composable
private fun ScanReportContent(report: ScanReportUi, onAction: (StatusAction) -> Unit) {
    val body = MaterialTheme.typography.bodyMedium
    when (report) {
        ScanReportUi.LastRecording -> Unit
        ScanReportUi.Reading -> Text(stringResource(R.string.summary_reading), style = body)
        ScanReportUi.BeingRecorded -> Text(stringResource(R.string.summary_being_recorded), style = body)
        ScanReportUi.Failed -> {
            Text(stringResource(R.string.summary_read_failed), style = body)
            TextButton(onClick = { onAction(ScanAction.RetrySummary) }) { Text(stringResource(R.string.summary_retry)) }
        }
        is ScanReportUi.Shown -> {
            val scan = report.report
            val decision = scan.summary?.decision
            if (decision != null) Field(stringResource(R.string.label_decision), decision)
            else Text(stringResource(R.string.summary_none), style = body)
            scan.events.forEach { ScanEventLine(it) }
            when {
                !scan.eventsRecorded -> Text(stringResource(R.string.summary_events_unknown), style = body)
                scan.events.isEmpty() -> Text(stringResource(R.string.summary_no_events), style = body)
            }
            if (scan.leftOut > 0) {
                Text(pluralStringResource(R.plurals.summary_left_out, scan.leftOut, scan.leftOut), style = body)
            }
        }
    }
}

/** One warning or error: its time in the recording, then its text as the scanner gave it. */
@Composable
private fun ScanEventLine(event: ScanEvent) {
    val passage = event.passage
    val duration = passage?.duration
    val time = when {
        passage == null -> event.time?.let(Formatters::recordingTime)
        duration == null -> stringResource(R.string.summary_passage_open, Formatters.recordingTime(passage.since))
        passage.endedWithRecording -> stringResource(R.string.summary_passage_to_end, Formatters.recordingTime(passage.since))
        else -> stringResource(
            R.string.summary_passage_span,
            Formatters.recordingTime(passage.since),
            Formatters.recordingTime(passage.since + duration),
        )
    }
    val text = if (passage != null) stringResource(R.string.summary_blind_passage) else event.text
    val color = if (event.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val errorLabel = stringResource(R.string.summary_error)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (time != null) Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (event.isError) "$errorLabel: $text" else text,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ScannerCard(state: StatusUiState) {
    val unknown = stringResource(R.string.value_unknown)
    val wifi = state.scannerWifi
    val ip = when {
        wifi == null -> unknown
        wifi.state != WifiState.Connected -> stringResource(R.string.wifi_row_disconnected)
        else -> wifi.ip ?: unknown
    }
    InfoCard(stringResource(R.string.section_scanner)) {
        Field(stringResource(R.string.label_scanner_address), state.scannerAddress ?: unknown)
        Field(stringResource(R.string.label_sensor), state.info?.let { sensorLabel(it.sensor) } ?: unknown)
        Field(stringResource(R.string.label_ip_address), ip)
        Field(stringResource(R.string.label_hostname), state.info?.hostname ?: unknown)
        state.sensor?.let { SensorRows(it, state.isLive) }
        SystemRows(state.system, state.isLive, unknown)
    }
}

/** Only a sensor that reports its own status has these rows (the Unitree L2 never does). */
@Composable
private fun SensorRows(sensor: SensorStatus, live: Boolean) {
    // Red only while live: a status from before the link dropped is no alarm.
    val bad = live && (!sensor.connected || sensor.fault)
    Field(
        stringResource(R.string.label_sensor_status),
        if (sensor.connected) sensor.state ?: stringResource(R.string.value_unknown) else stringResource(R.string.sensor_not_connected),
        critical = bad,
    )
    // The scanner's line (or why it has none) is complete and readable; it is shown as it is.
    (if (sensor.connected) sensor.text else sensor.cause)?.let { detail ->
        Text(
            detail,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The Pi's temperature and fan. A critical value is red and says why; it blinks only while live,
 * so a reading from before the link dropped does not keep alarming.
 */
@Composable
private fun SystemRows(system: SystemHealth?, live: Boolean, unknown: String) {
    val hot = system?.temperatureCritical == true
    val fanStopped = system?.fanCritical == true
    // One blink for both rows, so they stay in step.
    val blink = if (live && (hot || fanStopped)) rememberBlink() else null
    val temperature = system?.cpuTempC?.let { stringResource(R.string.value_temperature, it) }
    Field(
        stringResource(R.string.label_cpu_temperature),
        when {
            temperature == null -> unknown
            hot -> stringResource(R.string.value_too_hot, temperature)
            else -> temperature
        },
        critical = hot,
        blink = blink.takeIf { hot },
    )
    val fan = listOfNotNull(
        system?.fanPercent?.let { stringResource(R.string.value_fan_percent, it) },
        system?.fanRpm?.let { stringResource(R.string.value_fan_rpm, it) },
    ).joinToString(" · ").ifEmpty { null }
    Field(
        stringResource(R.string.label_fan),
        when {
            fan == null -> unknown
            fanStopped -> stringResource(R.string.value_fan_stopped, fan)
            else -> fan
        },
        critical = fanStopped,
        blink = blink.takeIf { fanStopped },
    )
}

@Composable
internal fun InfoCard(
    title: String,
    action: (@Composable () -> Unit)? = null,
    /** Fills the header between the title and [action]; needs [action]. */
    center: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (action == null) {
                SectionTitle(title)
            } else {
                // The button keeps its touch size, so this row is taller than a plain title.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (center == null) {
                        Box(Modifier.weight(1f)) { SectionTitle(title) }
                    } else {
                        SectionTitle(title)
                        Box(Modifier.weight(1f).padding(start = 12.dp)) { center() }
                    }
                    // Shifted by the button's own padding, so the icon lines up with the values below.
                    Box(Modifier.offset(x = 22.dp)) { action() }
                }
            }
            content()
        }
    }
}

/**
 * Shows the theme it switches to: a sun in the dark theme, a moon in the light one. Both are
 * symbols without an emoji form, so they look alike on every phone.
 */
@Composable
private fun ThemeButton(darkTheme: Boolean, onClick: () -> Unit) {
    val description = stringResource(if (darkTheme) R.string.action_theme_light else R.string.action_theme_dark)
    // The bulb shows the theme in use: filled is the light theme, empty the dark one.
    IconButton(onClick = onClick) {
        Icon(
            painterResource(if (darkTheme) R.drawable.ic_bulb_off else R.drawable.ic_bulb_on),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
internal fun RefreshButton(description: String? = null, onClick: () -> Unit) {
    val refresh = description ?: stringResource(R.string.action_refresh)
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = refresh }) {
        Text("⟳", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Field(
    label: String,
    value: String,
    emphasize: Boolean = false,
    /** Red and bold. */
    critical: Boolean = false,
    /** The value's alpha, read in the draw phase so a blink does not recompose the row. */
    blink: State<Float>? = null,
) {
    // The label keeps its width; a long value (a scan path) wraps on the right instead of
    // squeezing the label to one letter a line.
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.padding(end = 16.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Text(
            value,
            modifier = Modifier.weight(1f).then(if (blink != null) Modifier.graphicsLayer { alpha = blink.value } else Modifier),
            style = MaterialTheme.typography.bodyMedium,
            color = if (critical) MaterialTheme.colorScheme.error else Color.Unspecified,
            fontWeight = if (emphasize || critical) FontWeight.SemiBold else null,
            textAlign = TextAlign.End,
        )
    }
}

/** A critical value blinks; its text also says why, so the red is not the only sign. */
@Composable
private fun rememberBlink(): State<Float> =
    rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(BLINK_MS), RepeatMode.Reverse),
        label = "blinkAlpha",
    )

/** App choice: about one blink a second. */
private const val BLINK_MS = 500

@Composable
private fun Notice(text: String, color: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = color), modifier = Modifier.fillMaxWidth()) {
        Text(text, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun recordingStateLabel(state: RecordingState): String = when (state) {
    RecordingState.Idle -> stringResource(R.string.state_idle)
    RecordingState.Preparing -> stringResource(R.string.state_preparing)
    RecordingState.Recording -> stringResource(R.string.state_recording)
    RecordingState.Finalizing -> stringResource(R.string.state_finalizing)
    RecordingState.Error -> stringResource(R.string.state_error)
    is RecordingState.Unknown -> stringResource(R.string.state_unknown, state.raw)
}

@Composable
private fun sensorLabel(sensor: SensorType): String = when (sensor) {
    SensorType.UnitreeL2 -> stringResource(R.string.sensor_unitree_l2)
    SensorType.LivoxMid360s -> stringResource(R.string.sensor_livox_mid360s)
    is SensorType.Unknown -> sensor.raw
}

@Preview
@Composable
private fun StatusScreenPreview() {
    DLidarTheme {
        StatusScreen(
            state = StatusUiState(
                scannerName = "dLidar",
                connection = ConnectionState.Connected,
                isLive = true,
                showRecordingControls = true,
                canStop = true,
                status = ScannerStatus(RecordingState.Recording, 12, 2_400_000, true, "/media/usb/scans"),
                freeBytes = 63_200_000_000,
                info = DeviceInfo("1.0.0", SensorType.UnitreeL2, "L2", 3, 1),
                warnings = listOf(Warning(1, WarningKind.LensDirty, "The lens looks dirty. Clean it before the next scan.", Instant.EPOCH)),
            ),
            onAction = {},
        )
    }
}

@Preview
@Composable
private fun ShutdownCountdownDarkPreview() = ShutdownCountdownPreview(darkTheme = true)

@Preview
@Composable
private fun ShutdownCountdownLightPreview() = ShutdownCountdownPreview(darkTheme = false)

@Composable
private fun ShutdownCountdownPreview(darkTheme: Boolean) {
    DLidarTheme(dark = darkTheme) {
        StatusScreen(
            state = StatusUiState(
                scannerName = "dLidar",
                connection = ConnectionState.Connected,
                isLive = true,
                showRecordingControls = true,
                canStart = true,
                status = ScannerStatus(RecordingState.Idle, 0, 0, true, "/media/usb/scans"),
                showShutdown = true,
                canShutDown = true,
                shutdown = StatusUiState.Shutdown.Countdown(3),
            ),
            darkTheme = darkTheme,
            onAction = {},
        )
    }
}
