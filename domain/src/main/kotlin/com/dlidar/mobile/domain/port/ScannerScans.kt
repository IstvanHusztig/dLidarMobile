package com.dlidar.mobile.domain.port

import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.result.Outcome

/** The scans stored on the scanner. */
interface ScannerScans {
    /** Reads the newest scans, or the page after [more] from an earlier page. */
    suspend fun list(more: String? = null): Outcome<ScanPage>

    suspend fun rename(name: String, newName: String): Outcome<Unit>

    /** Deletes the scan for good. Ok means the folder is gone. */
    suspend fun delete(name: String): Outcome<Unit>

    /** What the scan kept about its recording. Busy while it is being recorded or saved. */
    suspend fun summary(name: String): Outcome<ScanReport>
}
