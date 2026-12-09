package com.dlidar.mobile

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.dlidar.mobile.domain.usecase.WatchNewBlindPassages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Vibrates once for each new blind passage, on any screen, for as long as [scope] lives. The
 * banner on the status screen says what it is.
 */
internal class BlindPassageVibration(context: Context, private val watch: WatchNewBlindPassages) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    fun start(scope: CoroutineScope) {
        val vibrator = vibrator?.takeIf { it.hasVibrator() } ?: return
        scope.launch {
            watch().collect {
                // A refused vibration is skipped; the next passage tries again.
                runCatching { vibrator.vibrate(VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE)) }
            }
        }
    }

    private companion object {
        /** App choice: long enough to feel through a pocket. */
        const val VIBRATION_MS = 600L
    }
}
