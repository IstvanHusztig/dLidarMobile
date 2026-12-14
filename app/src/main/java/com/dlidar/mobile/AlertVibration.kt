package com.dlidar.mobile

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Vibrates once for each alert, on any screen, for as long as the scope lives: a new blind
 * passage, a new sensor fault, or the Pi's temperature or fan turning critical. The status screen
 * says what it is.
 */
internal class AlertVibration(context: Context) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    fun start(scope: CoroutineScope, alerts: Flow<Any>) {
        val vibrator = vibrator?.takeIf { it.hasVibrator() } ?: return
        scope.launch {
            alerts.collect {
                // A refused vibration is skipped; the next alert tries again.
                runCatching { vibrator.vibrate(VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE)) }
            }
        }
    }

    private companion object {
        /** App choice: long enough to feel through a pocket. */
        const val VIBRATION_MS = 600L
    }
}
