package com.dlidar.mobile.domain.model

/**
 * An open blind passage: a smooth tunnel or straight corridor where no surface faces along the
 * passage, so the map may lose its position along it. Times are seconds on the recording's clock
 * (since its first point), not wall clock. [since] is when the stretch started; it identifies
 * the stretch. [decidedAt] is when the scanner decided.
 */
data class BlindPassage(val since: Double, val decidedAt: Double)
