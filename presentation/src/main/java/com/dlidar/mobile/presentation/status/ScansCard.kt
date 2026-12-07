package com.dlidar.mobile.presentation.status

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dlidar.mobile.domain.model.ScanName
import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.presentation.R
import com.dlidar.mobile.presentation.format.Formatters
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SCAN_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** The scan folders on the scanner, newest first, each with Rename and Delete. */
@Composable
internal fun ScansCard(scans: ScansUi, onAction: (StatusAction) -> Unit) {
    InfoCard(
        stringResource(R.string.section_scans),
        action = if (scans.supported) ({ RefreshButton(stringResource(R.string.action_refresh_scans)) { onAction(ScanAction.Refresh) } }) else null,
        center = if (scans.hasScans) ({ SearchField(scans.query) { onAction(ScanAction.QueryChanged(it)) } }) else null,
    ) {
        when {
            !scans.supported -> Text(stringResource(R.string.scans_not_supported), style = MaterialTheme.typography.bodyMedium)
            !scans.hasScans && scans.loading -> Text(stringResource(R.string.scans_loading), style = MaterialTheme.typography.bodyMedium)
            !scans.hasScans && !scans.readFailed -> Text(stringResource(R.string.scans_none), style = MaterialTheme.typography.bodyMedium)
        }
        if (scans.hasScans && scans.items.isEmpty()) {
            Text(stringResource(R.string.scans_no_match), style = MaterialTheme.typography.bodyMedium)
        }
        if (scans.readFailed) {
            Text(stringResource(R.string.scans_read_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        scans.deleteNotConfirmed?.let { name ->
            Text(
                stringResource(R.string.scan_delete_not_confirmed, name),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        scans.items.forEachIndexed { index, scan ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ScanLine(scan, onAction)
        }
        if (scans.pageCount > 1) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { onAction(ScanAction.PreviousPage) }, enabled = scans.page > 0) {
                    Text(stringResource(R.string.action_previous_page))
                }
                Text(stringResource(R.string.scans_page, scans.page + 1, scans.pageCount), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { onAction(ScanAction.NextPage) }, enabled = scans.page < scans.pageCount - 1) {
                    Text(stringResource(R.string.action_next_page))
                }
            }
        }
    }
}

/** A slim one-line field for the card's header: no label above it and no space around it. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val description = stringResource(R.string.scans_search)
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        decorationBox = { field ->
            Box(
                Modifier
                    .height(36.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                field()
            }
        },
    )
}

@Composable
private fun ScanLine(scan: ScanRow, onAction: (StatusAction) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(scan.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            val details = listOfNotNull(
                stringResource(R.string.scan_recording).takeIf { scan.recording },
                scan.modified?.let { SCAN_TIME.format(it.atZone(ZoneId.systemDefault())) },
                scan.bytes?.let(Formatters::bytes),
            )
            if (details.isNotEmpty()) {
                Text(details.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = { onAction(ScanAction.StartRename(scan.name)) }, enabled = scan.canRename) {
            Icon(
                painterResource(R.drawable.ic_edit),
                contentDescription = stringResource(R.string.action_rename_scan, scan.name),
                modifier = Modifier.size(24.dp),
            )
        }
        IconButton(onClick = { onAction(ScanAction.Delete(scan.name)) }, enabled = scan.canDelete) {
            Icon(
                painterResource(R.drawable.ic_delete),
                contentDescription = stringResource(R.string.action_delete_scan, scan.name),
                // Unspecified keeps the button's own colour, which is dimmed while disabled.
                tint = if (scan.canDelete) MaterialTheme.colorScheme.error else androidx.compose.material3.LocalContentColor.current,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
internal fun RenameOverlay(rename: RenameUi, onAction: (StatusAction) -> Unit) {
    val problem = when {
        rename.failed -> stringResource(R.string.scan_rename_failed)
        else -> when (rename.problem) {
            null, ScanNameProblem.Same -> null
            ScanNameProblem.Empty -> stringResource(R.string.scan_name_empty)
            ScanNameProblem.TooLong -> stringResource(R.string.scan_name_too_long, ScanName.MAX_BYTES)
            ScanNameProblem.BadCharacters -> stringResource(R.string.scan_name_bad_characters)
            ScanNameProblem.Exists -> stringResource(R.string.scan_name_exists)
        }
    }
    // On the overlay, not in a dialog window: the screen under it is grayed out as for a delete.
    OverlayCard(announce = false) {
        Text(stringResource(R.string.scan_rename_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = rename.text,
            onValueChange = { onAction(ScanAction.RenameTextChanged(it)) },
            singleLine = true,
            enabled = !rename.sending,
            isError = problem != null,
            label = { Text(stringResource(R.string.scan_name_label)) },
            supportingText = problem?.let { { Text(it) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { onAction(ScanAction.CancelRename) }, enabled = !rename.sending) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(onClick = { onAction(ScanAction.ConfirmRename) }, enabled = rename.problem == null && !rename.sending) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

/** What the grayed-out screen shows while a scan is deleted: the seconds left with Cancel, then "being deleted". */
@Composable
internal fun DeleteOverlay(delete: DeleteStep, onAction: (StatusAction) -> Unit) {
    OverlayCard {
        when (delete) {
            is DeleteStep.Countdown -> {
                Text(stringResource(R.string.scan_delete_countdown), style = MaterialTheme.typography.titleMedium)
                Text(delete.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.shutdown_seconds, delete.secondsLeft),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Button(onClick = { onAction(ScanAction.CancelDelete) }) { Text(stringResource(R.string.action_cancel)) }
            }
            is DeleteStep.Sending -> {
                Text(stringResource(R.string.scan_deleting), style = MaterialTheme.typography.titleMedium)
                Text(delete.name, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}
