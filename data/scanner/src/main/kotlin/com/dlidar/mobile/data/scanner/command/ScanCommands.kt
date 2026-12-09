package com.dlidar.mobile.data.scanner.command

import com.dlidar.mobile.data.protocol.command.ProtocolCommand
import com.dlidar.mobile.data.scanner.dto.ScanListDto
import com.dlidar.mobile.data.scanner.dto.ScanSummaryDto
import com.dlidar.mobile.data.scanner.dto.ScannerJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The scanner's contract: open question 39.

/**
 * `scans.list {before, limit}`: one page of the scan folders, newest first. [before] is the
 * cursor from an earlier answer's `more`; without it the page starts at the newest scan.
 */
internal class ScansListCommand(private val before: String?, private val limit: Int) : ProtocolCommand<ScanListDto> {
    init {
        require(limit in 1..50) { "limit must be 1 to 50" }
    }

    override val name = NAME

    override fun args(): JsonObject = buildJsonObject {
        before?.let { put("before", it) }
        put("limit", limit)
    }

    override fun decode(result: JsonObject): ScanListDto = ScannerJson.decodeFromJsonElement(ScanListDto.serializer(), result)

    companion object {
        const val NAME = "scans.list"
    }
}

/** `scans.rename {name, new_name}`: any `ok:true` means renamed. */
internal class ScansRenameCommand(private val scan: String, private val newName: String) : ProtocolCommand<Unit> {
    override val name = NAME

    override fun args(): JsonObject = buildJsonObject {
        put("name", scan)
        put("new_name", newName)
    }

    override fun decode(result: JsonObject) = Unit

    companion object {
        const val NAME = "scans.rename"
    }
}

/** `scans.delete {name}`: answered once the folder is gone; any `ok:true` means deleted. */
internal class ScansDeleteCommand(private val scan: String) : ProtocolCommand<Unit> {
    override val name = NAME

    override fun args(): JsonObject = buildJsonObject { put("name", scan) }

    override fun decode(result: JsonObject) = Unit

    companion object {
        const val NAME = "scans.delete"
    }
}

/** `scans.summary {name}`: what the scan kept about its recording (dLidar's change scans-summary). */
internal class ScansSummaryCommand(private val scan: String) : ProtocolCommand<ScanSummaryDto> {
    override val name = NAME

    override fun args(): JsonObject = buildJsonObject { put("name", scan) }

    override fun decode(result: JsonObject): ScanSummaryDto = ScannerJson.decodeFromJsonElement(ScanSummaryDto.serializer(), result)

    companion object {
        const val NAME = "scans.summary"
    }
}
