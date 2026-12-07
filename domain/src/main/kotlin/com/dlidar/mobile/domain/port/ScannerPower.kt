package com.dlidar.mobile.domain.port

import com.dlidar.mobile.domain.result.Outcome

/** The scanner's power. */
interface ScannerPower {
    /**
     * Asks the scanner to shut down. Ok means it accepted: it saves a recording that is still
     * running and powers off shortly after. A failure means the scanner may still be on.
     */
    suspend fun shutDown(): Outcome<Unit>
}
