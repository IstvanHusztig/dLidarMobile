package com.dlidar.mobile.domain.model

import java.text.Normalizer
import java.time.Instant

/** One scan stored on the scanner: a folder in its recording directory. */
data class Scan(
    /** The folder's name; it identifies the scan in rename and delete. */
    val name: String,
    /** The Pi's clock, which can be wrong offline; null when the scanner does not say. */
    val modified: Instant? = null,
    /** The folder's size; null when the scanner does not say. */
    val bytes: Long? = null,
    /** The scanner is recording into this scan now; it cannot be renamed or deleted. */
    val recording: Boolean = false,
)

/**
 * Scans newest first. [more] reads the next page; null when the list ends. Opaque: only the
 * scanner reads it.
 */
data class ScanPage(val scans: List<Scan>, val more: String?)

/** Why a new scan name is not taken. */
enum class ScanNameProblem { Empty, Same, TooLong, BadCharacters, Exists }

/**
 * The rule a new scan name must meet before it is sent. It is the scanner's own rule (open
 * question 39); checking it here saves the user a round trip.
 *
 * Everything Linux takes as a folder name is allowed, with two exceptions: control characters,
 * and a leading dot, because the scanner does not list folders that start with one.
 */
object ScanName {
    /** The file system's limit for one name, in UTF-8. */
    const val MAX_BYTES = 255

    /**
     * The name as it is compared and sent: one Unicode form (NFC), so the same letters typed
     * two ways are one name, and without the spaces at its ends, which cannot be seen.
     */
    fun normalize(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFC).trim(' ')

    /**
     * The problem with [candidate] as the new name of [current], or null when it can be sent
     * (as [normalize] gives it).
     */
    fun check(candidate: String, current: String, others: Collection<String>): ScanNameProblem? {
        val name = normalize(candidate)
        return when {
            name.isEmpty() -> ScanNameProblem.Empty
            // Against the names as they are on the scanner, so a name that only differs in form can be fixed.
            name == current -> ScanNameProblem.Same
            name.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> ScanNameProblem.TooLong
            '/' in name || name.any(Char::isISOControl) -> ScanNameProblem.BadCharacters
            // Also "." and "..".
            name.startsWith('.') -> ScanNameProblem.BadCharacters
            name in others -> ScanNameProblem.Exists
            else -> null
        }
    }
}
