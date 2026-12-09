package com.dlidar.mobile.presentation.status

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dlidar.mobile.presentation.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** App choice: the list area is never taller than this many rows. */
internal const val SCAN_LIST_ROWS = 5

internal const val SCAN_LIST_TAG = "scanList"
internal const val SCAN_SLIDER_TAG = "scanSlider"

private val SLIDER_TOUCH_WIDTH = 48.dp
private val SLIDER_DRAWN_WIDTH = 6.dp
private val THUMB_MIN_HEIGHT = 48.dp
/** A row's height until the first one is measured: one touch target. */
private val ROW_ESTIMATE = 48.dp

/**
 * The scans in an area at most [SCAN_LIST_ROWS] rows tall, with a slider at its right edge. A
 * swipe or the slider moves the list; at the list's end a swipe goes on to the screen. A change
 * of [scrollKey] (the search) scrolls back to the top.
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
    // As tall as its rows, at most SCAN_LIST_ROWS; more scroll inside it.
    Box(Modifier.fillMaxWidth().heightIn(max = cap)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(state)
                .padding(end = SLIDER_TOUCH_WIDTH)
                .testTag(SCAN_LIST_TAG),
        ) {
            items.forEachIndexed { index, scan ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = divider)
                Box(if (index == 0) Modifier.onSizeChanged { rowPx = it.height } else Modifier) { row(scan) }
            }
        }
        // As tall as the visible list, whatever it holds.
        Slider(state, Modifier.align(Alignment.TopEnd).height(with(density) { state.viewportSize.toDp() }))
    }
}

/** A thumb on a track; its size shows the visible part, its place where it is. */
@Composable
private fun Slider(state: ScrollState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var trackPx by remember { mutableIntStateOf(0) }
    val viewport = state.viewportSize.coerceAtLeast(1)
    val content = viewport + state.maxValue
    val minThumb = with(density) { THUMB_MIN_HEIGHT.roundToPx() }
    val thumbPx = (trackPx.toLong() * viewport / content).toInt().coerceIn(minOf(minThumb, trackPx), trackPx.coerceAtLeast(1))
    val travel = (trackPx - thumbPx).coerceAtLeast(1)
    val thumbTop = (travel.toLong() * state.value / state.maxValue.coerceAtLeast(1)).toInt()
    val description = stringResource(R.string.scans_slider)
    Box(
        modifier
            .width(SLIDER_TOUCH_WIDTH)
            .onSizeChanged { trackPx = it.height }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    state.dispatchRawDelta(delta * state.maxValue / travel)
                },
            )
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(state.value.toFloat(), 0f..state.maxValue.toFloat())
                setProgress { target ->
                    scope.launch { state.scrollTo(target.roundToInt()) }
                    true
                }
            }
            .testTag(SCAN_SLIDER_TAG),
    ) {
        // The track, then the thumb, drawn narrower than the touch area.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, thumbTop) }
                .width(SLIDER_DRAWN_WIDTH)
                .height(with(density) { thumbPx.toDp() })
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(SLIDER_DRAWN_WIDTH / 2)),
        )
    }
}
