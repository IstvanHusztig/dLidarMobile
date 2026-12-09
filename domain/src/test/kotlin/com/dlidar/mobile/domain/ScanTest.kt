package com.dlidar.mobile.domain

import com.dlidar.mobile.domain.model.ScanName
import com.dlidar.mobile.domain.model.ScanNameProblem
import com.dlidar.mobile.domain.model.ScanPage
import com.dlidar.mobile.domain.model.ScanReport
import com.dlidar.mobile.domain.port.ScannerScans
import com.dlidar.mobile.domain.result.DomainError
import com.dlidar.mobile.domain.result.Outcome
import com.dlidar.mobile.domain.usecase.ReadScanSummary
import com.dlidar.mobile.domain.usecase.RenameScan
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanTest {

    private fun check(candidate: String) = ScanName.check(candidate, "old", listOf("taken"))

    @Test
    fun `names that can be sent`() {
        val names = listOf(
            "barn north", "a", "scan_2026-12-07.v2", "x".repeat(255), "Old",
            // Everything Linux takes as a folder name.
            "szelek bej\u00E1rat 50m", "Scheune S\u00FCd", "\u7D0D\u5C4B", "\u0633\u0642\u064A\u0641\u0629 \u0661", "\u00FC".repeat(127),
            "a:b", "a*b", "a?b", "a\"b", "a<b>c", "a|b", "a\\b", "50% (north) #2 & more!", "\uD83D\uDE00", "a.", "-x", "~", "\$HOME",
            // Spaces at the ends are dropped, not refused.
            " lead", "trail ",
        )
        for (name in names) assertNull(name, check(name))
    }

    @Test
    fun `names that are not sent`() {
        assertEquals(ScanNameProblem.Empty, check(""))
        assertEquals(ScanNameProblem.Same, check("old"))
        assertEquals(ScanNameProblem.Empty, check("   "))
        assertEquals(ScanNameProblem.Same, check(" old "))
        assertEquals(ScanNameProblem.TooLong, check("x".repeat(256)))
        // 128 characters of two bytes each.
        assertEquals(ScanNameProblem.TooLong, check("\u00FC".repeat(128)))
        assertEquals(ScanNameProblem.Exists, check("taken"))
        val bad = listOf("a/b", "/", ".", "..", ".hidden", " .hidden", "a\nb", "a\tb", "a\u0000b", "a\u007Fb", "a\u0085b")
        for (name in bad) assertEquals(name, ScanNameProblem.BadCharacters, check(name))
    }

    @Test
    fun `the same letters typed two ways are one name`() {
        val composed = "S\u00FCd"
        val decomposed = "Su\u0308d"
        assertEquals(composed, ScanName.normalize(decomposed))
        assertEquals(ScanNameProblem.Same, ScanName.check(decomposed, composed, emptyList()))
        assertEquals(ScanNameProblem.Exists, ScanName.check(decomposed, "old", listOf(composed)))
        // A folder from elsewhere whose name is not in the normal form can be given it.
        assertNull(ScanName.check("foo", "foo ", emptyList()))
        assertNull(ScanName.check(composed, decomposed, emptyList()))
    }

    private class RecordingScans : ScannerScans {
        val renames = mutableListOf<Pair<String, String>>()
        override suspend fun list(more: String?) = Outcome.Ok(ScanPage(emptyList(), null))
        override suspend fun rename(name: String, newName: String): Outcome<Unit> {
            renames += name to newName
            return Outcome.Ok(Unit)
        }
        override suspend fun delete(name: String) = Outcome.Ok(Unit)
        override suspend fun summary(name: String) = Outcome.Ok(ScanReport(null, emptyList(), eventsRecorded = name != "old"))
    }

    @Test
    fun `read scan summary asks the port for that scan`() = runTest {
        val read = ReadScanSummary(RecordingScans())
        assertEquals(Outcome.Ok(ScanReport(null, emptyList(), eventsRecorded = false)), read("old"))
    }

    @Test
    fun `rename sends a good name and keeps a bad one back`() = runTest {
        val scans = RecordingScans()
        val rename = RenameScan(scans)

        assertEquals(Outcome.Ok(Unit), rename("old", "new", listOf("taken")))
        assertEquals(Outcome.Failed(DomainError.InvalidInput("Exists")), rename("old", "taken", listOf("taken")))
        assertEquals(Outcome.Failed(DomainError.InvalidInput("BadCharacters")), rename("old", "a/b", emptyList()))
        assertEquals(Outcome.Ok(Unit), rename("old", " Su\u0308d ", emptyList()))
        assertEquals(listOf("old" to "new", "old" to "S\u00FCd"), scans.renames)
    }
}
