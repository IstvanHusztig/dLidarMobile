package com.dlidar.mobile.data.scanner.command

import com.dlidar.mobile.data.protocol.command.ProtocolCommand
import kotlinx.serialization.json.JsonObject

/**
 * `system.shutdown`: the scanner answers `{"accepted":true}` at once, saves a recording that is
 * still running, and powers off at least 2 s after the answer; no `result` event follows
 * (open question 38). App choice: the result is not read, any `ok:true` counts as accepted. A
 * second request during a shutdown answers `accepted:false`, which means the same to the app.
 */
internal object SystemShutdownCommand : ProtocolCommand<Unit> {
    override val name = "system.shutdown"
    override fun args(): JsonObject? = null
    override fun decode(result: JsonObject) = Unit
}
