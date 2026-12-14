package com.dlidar.mobile.domain.model

/**
 * The scanner computer's (Pi 5) temperature and fan, from the system event and status.get. Any
 * value is null when the scanner cannot read it (no fan, no sensor). dLidar sends no thresholds:
 * what counts as critical is this app's rule.
 */
data class SystemHealth(
    /** CPU temperature in °C. */
    val cpuTempC: Double?,
    /** The fan's drive, 0-100 %. */
    val fanPercent: Int?,
    /** The measured fan speed. */
    val fanRpm: Int?,
    /**
     * The scanner's verdict: the fan is driven but read 0 rpm twice in a row (stuck or
     * unplugged). A single 0 rpm reading at spin-up does not set it. Null when unknown.
     */
    val fanStopped: Boolean? = null,
) {
    /** App choice: the Pi throttles from about 80 °C. */
    val temperatureCritical: Boolean get() = cpuTempC != null && cpuTempC >= CRITICAL_TEMP_C

    /** The scanner says the fan does not turn. */
    val fanCritical: Boolean get() = fanStopped == true

    companion object {
        const val CRITICAL_TEMP_C = 80.0
    }
}
