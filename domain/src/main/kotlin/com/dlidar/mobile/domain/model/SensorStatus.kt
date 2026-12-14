package com.dlidar.mobile.domain.model

/**
 * What the sensor itself is doing, from the sensor event and status.get: the device can be idle
 * while the sensor is unplugged or in error. A sensor that reports no status (the Unitree L2) never
 * sends one.
 */
data class SensorStatus(
    /** The scanner gets the sensor's status reports; false: unplugged, off or unreachable. */
    val connected: Boolean,
    /** The sensor's own work state as it names it ("idle", "sampling", …); null when unknown. */
    val state: String?,
    /** The sensor reports a fault: it will not record properly. */
    val fault: Boolean,
    /** The sensor reports a warning code worth showing. */
    val warning: Boolean,
    /** The whole status in one readable line, to show as it is; null when not connected. */
    val text: String?,
    /** When not connected, why, to show as it is. */
    val cause: String?,
    /** The sensor's core temperature in °C, when it reports one. */
    val coreTempC: Double? = null,
)
