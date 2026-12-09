package com.dlidar.mobile.presentation.status

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** App choice: the list area is never taller than this many rows; more scroll inside it. */
internal const val SCAN_LIST_ROWS = 6

/** On the list area, the part of the card that scrolls. */
internal const val SCAN_LIST_TAG = "scanList"

/** A row's height until the first one is measured: one touch target. */
private val ROW_ESTIMATE = 48.dp

/**
 * The scans in an area as tall as its rows, at most [SCAN_LIST_ROWS]. When there are more, a
 * swipe over the list scrolls it; at the list's end the swipe goes on to the screen. A change of
 * [scrollKey] (the search) scrolls back to the top.
 */
@Composable
internal fun ScanList(items: List<ScanRow>, scrollKey: Any, row: @Composable (ScanRow) -> Unit) {
    val state = rememberScrollState()
    LaunchedEffect(scrollKey) { state.scrollTo(0) }
    // The first row's measured height, so the cap follows the font size.
    var rowPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val divider = 1.dp
    // A scroll area inside the scrolling screen needs a bound even before the first row is measured.
    val rowHeight = with(density) { if (rowPx == 0) ROW_ESTIMATE else rowPx.toDp() }
    val cap = rowHeight * SCAN_LIST_ROWS + divider * (SCAN_LIST_ROWS - 1)
    Box(Modifier.fillMaxWidth().heightIn(max = cap).testTag(SCAN_LIST_TAG)) {
        Column(Modifier.fillMaxWidth().verticalScroll(state)) {
            items.forEachIndexed { index, scan ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = divider)
                Box(if (index == 0) Modifier.onSizeChanged { rowPx = it.height } else Modifier) { row(scan) }
            }
        }
    }
}
