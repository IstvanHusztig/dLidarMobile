package com.dlidar.mobile.domain.usecase

import com.dlidar.mobile.domain.model.ScanName
import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.port.ScannerScans
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome

class ListScans(private val scans: ScannerScans) {
    suspend operator fun invoke(more: String? = null): Outcome<ScanPage> = scans.list(more)
}

class RenameScan(private val scans: ScannerScans) {
    /**
     * [others] are the names of the other scans the user sees; a name among them is not sent.
     * The new name is sent in its normal form.
     */
    suspend operator fun invoke(name: String, newName: String, others: Collection<String>): Outcome<Unit> {
        ScanName.check(newName, name, others)?.let { return Outcome.Failed(DomainError.InvalidInput(it.name)) }
        return scans.rename(name, ScanName.normalize(newName))
    }
}

class DeleteScan(private val scans: ScannerScans) {
    suspend operator fun invoke(name: String): Outcome<Unit> = scans.delete(name)
}

class ReadScanSummary(private val scans: ScannerScans) {
    suspend operator fun invoke(name: String): Outcome<ScanReport> = scans.summary(name)
}
