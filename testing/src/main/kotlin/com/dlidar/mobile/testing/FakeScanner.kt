package com.dlidar.mobile.testing

import com.dlidar.mobile.data.protocol.framing.DecodedFrame
import com.dlidar.mobile.data.protocol.framing.FrameDecoder
import com.dlidar.mobile.data.protocol.transport.ByteConnection
import com.dlidar.mobile.data.protocol.transport.ByteTransport
import com.dlidar.mobile.data.protocol.transport.ConnectResult
import com.dlidar.mobile.data.protocol.transport.DownReason
import com.dlidar.mobile.data.protocol.transport.LinkState
import com.dlidar.mobile.data.protocol.transport.WriteResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Plays the scanner's side of the link, following protocol v1: it reassembles written pieces,
 * answers hello, status.get (with the recording's warnings and the last summary), info.get,
 * recording.start, recording.stop, wifi.connect, wifi.status, log.get, system.shutdown and the scans commands (only when hello lists them,
 * as an older scanner answers unknown_command), numbers events from 1 per connection, and splits
 * everything it sends into notifications of at most MTU-3 bytes, each message starting in a
 * fresh notification.
 *
 * It also checks the app: pieces larger than MTU-3, requests without `"v":1`, and undocumented
 * args are recorded in [violations] (and args are rejected with bad_request, as the scanner does).
 */
class FakeScanner(var mtu: Int = 247) : ByteTransport {

    private val linkState = MutableStateFlow<LinkState>(LinkState.Idle)
    override val link: StateFlow<LinkState> = linkState.asStateFlow()

    /** Every request received, in order, across connections. */
    val requests: MutableList<JsonObject> = CopyOnWriteArrayList()

    /** Protocol rules the app broke. Tests should assert this stays empty. */
    val violations: MutableList<String> = CopyOnWriteArrayList()

    /** Outcomes for the next connect attempts; when empty, connecting succeeds. */
    val connectFailures: ArrayDeque<DownReason> = ArrayDeque()

    var connectAttempts = 0
        private set

    var status = FakeStatus()

    /** The hello result; null makes hello answer unknown_command. */
    var hello: JsonObject? = defaultHello()

    var info: JsonObject = buildJsonObject {
        put("version", "1.0.0")
        put("sensor", "unitree_l2")
        put("sensor_model", "L2")
        put("recording_format", 3)
        put("protocol", 1)
    }

    /** Commands the fake receives but never answers. */
    val silentCommands: MutableSet<String> = mutableSetOf()

    /** Error codes to answer for a command before it answers normally again, one per request. */
    val scriptedErrors: MutableMap<String, ArrayDeque<String>> = mutableMapOf()

    /** False turns the fake into a plain byte peer that only records [writtenPieces]. */
    var protocolEnabled = true

    /** True answers every line like the scanner's echo test service: `echo <line>`. */
    var echoMode = false

    /**
     * True: an accepted start or stop runs through the states at once (preparing → recording,
     * finalizing → idle). False leaves it in preparing or finalizing for the test to move on.
     */
    var recordingAdvances = true

    // --- Wi-Fi ---------------------------------------------------------------------------------

    /** The outcome of the next joins: "connected" or a result error code (wrong_password, ...). */
    var wifiJoinOutcome = "connected"

    /** True: a join ends at once. False: it runs until [finishWifiJoin], as on the Pi. */
    var wifiJoinFinishes = true

    var wifiTimeoutS = 60
    var wifiIp: String? = "192.168.1.50"
    /** "unavailable" makes every join fail as the Pi does without a Wi-Fi device. */
    var wifiDevice = "present"

    var wifiState = "disconnected"
        private set
    var wifiSsid: String? = null
        private set
    /** The networks joined and saved, in order; the same SSID again replaces its entry. */
    val savedNetworks: MutableList<String> = mutableListOf()
    private var lastJoin: Pair<String, String>? = null
    private var runningJoin: RunningJoin? = null

    private class RunningJoin(val op: JsonElement, val ssid: String, val connection: Any?, val before: Pair<String, String?>)

    // --- Log -----------------------------------------------------------------------------------

    /** The service's log, oldest first; [log] adds a line. */
    val logLines: MutableList<JsonObject> = CopyOnWriteArrayList()

    var logBoot = "36276c97"

    /** At most this many lines in one answer, as when long lines fill the 16 KiB message. */
    var logLinesPerAnswer = Int.MAX_VALUE

    /** Lines one request looks at, of any level; a rare level then gives short or empty pages. */
    var logScanWindow = Int.MAX_VALUE

    /** Non-null: log.get answers `unavailable` with this message. */
    var logUnavailable: String? = null

    fun log(text: String, level: String = "info", source: String = "dlidar", t: Long = 1_793_781_326_000L + logLines.size * 1000L) {
        logLines += buildJsonObject {
            put("t", t)
            put("boot", logBoot)
            put("level", level)
            put("source", source)
            put("text", text)
        }
    }

    // --- Power ---------------------------------------------------------------------------------

    /** How many shutdowns the fake accepted. */
    var shutdownsAccepted = 0
        private set

    /** A shutdown is under way, until [restart]. */
    private var shuttingDown = false

    /** The result of an accepted system.shutdown. */
    var shutdownResult: JsonObject = buildJsonObject { put("accepted", true) }

    /** Every piece written, in order, across connections. */
    val writtenPieces: MutableList<ByteArray> = CopyOnWriteArrayList()

    private var connection: FakeConnection? = null
    private var seq = 0L
    /** The current or last recording's warnings, as status.get reports them. */
    private val recentWarnings = ArrayDeque<JsonObject>()
    private var lastSummary: JsonObject? = null
    /** The open blind passage, as status.get reports it. */
    private var openPassage: JsonObject? = null
    /** The last Pi temperature and fan reading, as status.get reports it. */
    private var lastSystem: JsonObject? = null
    /** The sensor's last status, as status.get reports it. */
    private var lastSensor: JsonObject? = null

    val commandNames: List<String> get() = requests.map { it["cmd"]!!.jsonPrimitive.content }

    override suspend fun connect(target: String): ConnectResult {
        connectAttempts++
        connection?.end()
        linkState.value = LinkState.Connecting
        connectFailures.removeFirstOrNull()?.let { reason ->
            linkState.value = LinkState.Down(reason)
            return ConnectResult.Failed(reason)
        }
        val fresh = FakeConnection(maxWritePiece = mtu - 3)
        connection = fresh
        seq = 0
        linkState.value = LinkState.Up(fresh)
        return ConnectResult.Connected(fresh)
    }

    override suspend fun disconnect() {
        if (endConnection() || linkState.value !is LinkState.Idle) linkState.value = LinkState.Down(DownReason.Closed)
    }

    /** The link drops, as when the scanner goes out of range. */
    fun dropLink(status: Int = 8) {
        endConnection()
        linkState.value = LinkState.Down(DownReason.ConnectionLost(status))
    }

    val isConnected: Boolean get() = connection != null

    // --- Scanner behaviour -------------------------------------------------------------------

    /** Changes the recording status and announces it with a state event. */
    fun changeStatus(newStatus: FakeStatus) {
        // Spec: the warning list is emptied when a recording starts.
        if (newStatus.state == "preparing" && status.state != "preparing") recentWarnings.clear()
        // Spec: the new scan's folder exists once the recording runs, not while it is prepared;
        // it is marked until the recording is saved.
        if (newStatus.state == "recording" && status.state != "recording") {
            scans.add(0, FakeScan("new-scan-${scans.size + 1}", recording = true))
        }
        if (newStatus.state == "idle") scans.replaceAll { it.copy(recording = false) }
        status = newStatus
        emitEvent("state", newStatus.toStateEvent())
    }

    fun progress(chunks: Long, points: Long) {
        status = status.copy(chunks = chunks, points = points)
        emitEvent("progress", buildJsonObject {
            put("chunks", chunks)
            put("points", points)
        })
    }

    fun warning(kind: String, text: String) {
        val warning = buildJsonObject {
            put("kind", kind)
            put("text", text)
        }
        recentWarnings += warning
        while (recentWarnings.size > MAX_STATUS_WARNINGS) recentWarnings.removeFirst()
        emitEvent("warning", warning)
    }

    /** Opens a blind passage that started at [since] (recording seconds), as dLidar announces it. */
    fun blindPassage(since: Double, decidedAt: Double = since + 3) {
        val passage = passageJson(t = since, decidedAt = decidedAt, since = since)
        openPassage = passage
        emitEvent("warning", buildJsonObject {
            put("kind", "blind_passage")
            put("text", "WARNING: blind passage along (0.98, 0.10, 0.05) since $since s")
            put("passage", passage)
        })
    }

    /** Ends the open blind passage; the stretch after it started at [recoveredAt]. */
    fun blindPassageEnd(recoveredAt: Double, note: String? = null) {
        val since = openPassage?.get("since")?.jsonPrimitive?.content?.toDouble() ?: recoveredAt
        openPassage = null
        emitEvent("warning", buildJsonObject {
            put("kind", "blind_passage_end")
            put("text", "blind passage ended after ${recoveredAt - since} s")
            put("passage", JsonObject(passageJson(t = recoveredAt, decidedAt = recoveredAt + 3, since = since) + mapOf("duration" to JsonPrimitive(recoveredAt - since))))
            if (note != null) put("note", note)
        })
    }

    private fun passageJson(t: Double, decidedAt: Double, since: Double) = buildJsonObject {
        put("t", t)
        put("decided_t", decidedAt)
        put("since", since)
        put("axis", JsonArray(listOf(JsonPrimitive(0.98), JsonPrimitive(0.10), JsonPrimitive(0.05))))
        put("reading", "l_min")
        put("value", 3.2)
        put("l_min", 3.2)
        put("ratio", 0.004)
    }

    /** A new Pi temperature and fan reading, as the system event sends it. */
    fun system(cpuTempC: Double?, fanPercent: Int?, fanRpm: Int?, fanStopped: Boolean? = null) {
        val system = buildJsonObject {
            put("cpu_temp_c", cpuTempC)
            put("fan_percent", fanPercent)
            put("fan_rpm", fanRpm)
            put("fan_stopped", fanStopped)
        }
        lastSystem = system
        emitEvent("system", system)
    }

    /** A new sensor status, as the sensor event sends it. */
    fun sensor(connected: Boolean, state: String?, fault: Boolean = false, warning: Boolean = false, text: String? = null, cause: String? = null, coreTempC: Double? = null) {
        val sensor = buildJsonObject {
            put("connected", connected)
            put("state", state)
            put("fault", fault)
            put("warning", warning)
            put("text", text)
            put("cause", cause)
            put("core_temp_c", coreTempC)
        }
        lastSensor = sensor
        emitEvent("sensor", sensor)
    }

    fun summary(imuMode: String = "fused", decision: String = "keep", imuIn: Long = 1000, imuOut: Long = 998, lostSamples: Long = 2) {
        val summary = buildJsonObject {
            put("imu_mode", imuMode)
            put("decision", decision)
            put("imu_in", imuIn)
            put("imu_out", imuOut)
            put("lost_samples", lostSamples)
        }
        lastSummary = summary
        emitEvent("summary", summary)
    }

    /**
     * Sends an event. [skip] leaves out that many seq numbers (a gap); [dropped] adds the field.
     * [extra] adds unknown top-level fields.
     */
    fun emitEvent(name: String, data: JsonObject, skip: Int = 0, dropped: Long? = null, extra: Map<String, JsonElement> = emptyMap()) {
        // Spec: with no phone connected nothing is sent or counted.
        if (connection == null) return
        seq += 1 + skip
        sendJson(buildJsonObject {
            put("event", name)
            put("seq", seq)
            if (dropped != null) put("dropped", dropped)
            put("data", data)
            extra.forEach { (key, value) -> put(key, value) }
        })
    }

    fun sendUnsolicitedError(code: String, message: String = code) {
        sendJson(buildJsonObject {
            put("id", JsonNull)
            put("ok", false)
            put("error", buildJsonObject {
                put("code", code)
                put("message", message)
            })
        })
    }

    /** Sends one raw line, split into notifications of at most MTU-3 bytes. */
    fun sendLine(line: String) {
        val current = connection ?: error("not connected")
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        for (start in bytes.indices step current.maxWritePiece) {
            current.notify(bytes.copyOfRange(start, minOf(start + current.maxWritePiece, bytes.size)))
        }
    }

    /** Sends one notification exactly as given. */
    fun notifyRaw(bytes: ByteArray) {
        (connection ?: error("not connected")).notify(bytes)
    }

    private fun sendJson(message: JsonObject) = sendLine(Json.encodeToString(JsonObject.serializer(), message))

    private fun endConnection(): Boolean {
        val current = connection ?: return false
        connection = null
        current.end()
        return true
    }

    // --- Requests ----------------------------------------------------------------------------

    private fun onRequestLine(line: String) {
        val request = try {
            Json.parseToJsonElement(line).jsonObject
        } catch (e: IllegalArgumentException) {
            violations += "request is not a JSON object: $line"
            return sendUnsolicitedError("bad_request")
        }
        requests += request
        val id = request["id"] ?: JsonNull
        val cmd = (request["cmd"] as? JsonPrimitive)?.content
        if ((request["v"] as? JsonPrimitive)?.content != "1") violations += "request without \"v\":1: $line"
        if (cmd == null) return respondError(id, "bad_request", "missing cmd")
        if (cmd in silentCommands) return
        val args = request["args"]
        val documented = DOCUMENTED_ARGS[cmd].orEmpty()
        if (args != null && (args !is JsonObject || !documented.containsAll(args.keys))) {
            violations += "undocumented args for $cmd: ${redactPsk(line)}"
            return respondError(id, "bad_request", "unknown arg")
        }
        scriptedErrors[cmd]?.removeFirstOrNull()?.let { code -> return respondError(id, code, code) }
        when (cmd) {
            "hello" -> hello?.let { respond(id, it) } ?: respondError(id, "unknown_command", "unknown command")
            "status.get" -> respond(id, statusResult())
            "info.get" -> respond(id, info)
            "wifi.connect" -> if (lists(cmd)) wifiConnect(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            "wifi.status" -> if (lists(cmd)) respond(id, wifiStatus()) else respondError(id, "unknown_command", "unknown command")
            "recording.start" -> if (lists(cmd)) recordingStart(id) else respondError(id, "unknown_command", "unknown command")
            "recording.stop" -> if (lists(cmd)) recordingStop(id) else respondError(id, "unknown_command", "unknown command")
            "log.get" -> if (lists(cmd)) logGet(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            "system.shutdown" -> if (lists(cmd)) systemShutdown(id) else respondError(id, "unknown_command", "unknown command")
            "scans.list" -> if (lists(cmd)) scansList(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            "scans.rename" -> if (lists(cmd)) scansRename(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            "scans.delete" -> if (lists(cmd)) scansDelete(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            "scans.summary" -> if (lists(cmd)) scansSummary(id, request["args"] as? JsonObject) else respondError(id, "unknown_command", "unknown command")
            else -> respondError(id, "unknown_command", "unknown command")
        }
    }

    /** Spec: wifi.connect checks its arguments, answers at once, and reports the outcome later. */
    private fun wifiConnect(id: JsonElement, args: JsonObject?) {
        val ssid = args?.text("ssid")
        val security = args?.text("security")
        val psk = args?.get("psk")
        val badRequest = when {
            ssid == null -> "wifi.connect needs \"ssid\""
            ssid.toByteArray(Charsets.UTF_8).size !in 1..32 -> "\"ssid\" must be 1 to 32 bytes"
            security == null -> "wifi.connect needs \"security\""
            security !in listOf("wpa2-psk", "wpa3-sae", "open") -> "unknown \"security\": use wpa2-psk, wpa3-sae or open"
            security == "open" && psk != null -> "\"psk\" must be left out for an open network"
            security != "open" && psk == null -> "\"psk\" is needed for a network with a password"
            psk != null && (psk !is JsonPrimitive || !psk.isString) -> "\"psk\" must be a string"
            psk != null && !validPsk((psk as JsonPrimitive).content) ->
                "\"psk\" must be 8 to 63 printable ASCII characters or 64 hexadecimal digits"
            else -> null
        }
        if (badRequest != null) {
            violations += "bad wifi.connect: $badRequest"
            return respondError(id, "bad_request", badRequest)
        }
        if (runningJoin != null) return respondError(id, "busy", "another Wi-Fi join is still running; try again when it has ended")
        runningJoin = RunningJoin(id, ssid!!, connection, wifiState to wifiSsid)
        wifiState = "connecting"
        wifiSsid = ssid
        lastJoin = ssid to "pending"
        respond(id, buildJsonObject {
            put("accepted", true)
            put("timeout_s", wifiTimeoutS)
        })
        if (wifiJoinFinishes) finishWifiJoin()
    }

    /**
     * Ends the running join with [outcome]. The result event goes only to the connection that
     * asked, and only while it is still up: after a drop it is lost, as on the Pi.
     */
    fun finishWifiJoin(outcome: String = wifiJoinOutcome) {
        val join = runningJoin ?: error("no Wi-Fi join is running")
        runningJoin = null
        val result = if (wifiDevice == "unavailable") "failed" else outcome
        if (result == "connected") {
            wifiState = "connected"
            wifiSsid = join.ssid
            savedNetworks.remove(join.ssid)
            savedNetworks += join.ssid
        } else {
            // Spec: nothing is saved, and the Pi goes back to the network it was on.
            wifiState = join.before.first
            wifiSsid = join.before.second
        }
        lastJoin = join.ssid to result
        if (connection == null || connection !== join.connection) return
        seq += 1
        sendJson(buildJsonObject {
            put("event", "result")
            put("seq", seq)
            put("op", join.op)
            if (result == "connected") {
                put("ok", true)
                put("result", buildJsonObject {
                    put("ssid", join.ssid)
                    put("ip", wifiIp)
                })
            } else {
                put("ok", false)
                put("error", buildJsonObject {
                    put("code", result)
                    put("message", if (result == "failed") "dLidar may not change the network: install systemd/50-dlidar-network.rules" else result)
                })
            }
        })
    }

    /**
     * Spec: newest first; `before` is the cursor of an earlier answer's `more`, and a cursor
     * stays valid while new lines arrive. Here a cursor is "s=<index>": the page holds lines
     * below that index.
     */
    private fun logGet(id: JsonElement, args: JsonObject?) {
        val before = args?.get("before")
        val limit = args?.get("limit")
        val level = args?.get("level")
        val start = (before as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.removePrefix("s=")?.toIntOrNull()?.takeIf { it in 0..logLines.size }
        val limitValue = (limit as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()
        val threshold = (level as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(LOG_LEVELS::indexOf)
        val badRequest = when {
            before != null && (before !is JsonPrimitive || !before.isString) -> "\"before\" must be a string"
            before != null && start == null -> "\"before\" is not a cursor from an earlier answer"
            limit != null && (limitValue == null || limitValue !in 1..200) -> "\"limit\" must be an integer from 1 to 200"
            level != null && (threshold == null || threshold < 0) -> "\"level\" must be info, warning or error"
            else -> null
        }
        if (badRequest != null) {
            violations += "bad log.get: $badRequest"
            return respondError(id, "bad_request", badRequest)
        }
        logUnavailable?.let { return respondError(id, "unavailable", it) }
        val lowest = threshold ?: 0
        val wanted = minOf(limitValue ?: 50, logLinesPerAnswer)
        var index = start ?: logLines.size
        var looked = 0
        val entries = mutableListOf<JsonObject>()
        while (index > 0 && entries.size < wanted && looked < logScanWindow) {
            index--
            looked++
            val line = logLines[index]
            // A level the fake does not know counts as info.
            val rank = LOG_LEVELS.indexOf((line["level"] as? JsonPrimitive)?.content).coerceAtLeast(0)
            if (rank >= lowest) entries += line
        }
        respond(id, buildJsonObject {
            put("entries", JsonArray(entries))
            put("more", if (index > 0) "s=$index" else null)
        })
    }

    /**
     * Spec: the answer comes at once. A preparing, running or finalizing recording is stopped and
     * saved, with its state events, and the Pi powers off after that, which a test plays with
     * [dropLink]. A second request while a shutdown is under way answers accepted:false.
     */
    private fun systemShutdown(id: JsonElement) {
        if (shuttingDown) return respond(id, buildJsonObject { put("accepted", false) })
        shuttingDown = true
        shutdownsAccepted++
        respond(id, shutdownResult)
        when (status.state) {
            "preparing" -> changeStatus(status.copy(state = "idle"))
            "recording" -> {
                changeStatus(status.copy(state = "finalizing"))
                changeStatus(status.copy(state = "idle", lastOk = true))
            }
            "finalizing" -> changeStatus(status.copy(state = "idle", lastOk = true))
        }
    }

    /** The scan folders, newest first (open question 39). */
    val scans: MutableList<FakeScan> = mutableListOf()

    /** The most scans one scans.list answer holds, whatever the request asks. */
    var scansPerAnswer = 50

    /**
     * scans.summary's answer per scan name; a listed scan without one answers [emptyScanSummary].
     * A scan that is recording answers busy.
     */
    val scanSummaries: MutableMap<String, JsonObject> = mutableMapOf()

    /** The names scans.summary was asked for, in order. */
    val summaryRequests: MutableList<String> = CopyOnWriteArrayList()

    private fun scansSummary(id: JsonElement, args: JsonObject?) {
        val name = scanArg(args, "name")
        if (name == null) {
            violations += "bad scans.summary: $args"
            return respondError(id, "bad_request", "name must be a string")
        }
        summaryRequests += name
        val scan = scans.firstOrNull { it.name == name }
        when {
            scan == null -> respondError(id, "not_found", "no such scan")
            scan.recording -> respondError(id, "busy", "this scan is being recorded")
            else -> respond(id, scanSummaries[name] ?: emptyScanSummary())
        }
    }

    private fun scanArg(args: JsonObject?, key: String): String? = (args?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun scansList(id: JsonElement, args: JsonObject?) {
        val before = args?.get("before")
        val limit = args?.get("limit")
        val start = if (before == null) 0 else scanArg(args, "before")?.removePrefix("i=")?.toIntOrNull()?.takeIf { it in 0..scans.size }
        val limitValue = (limit as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()
        if (start == null || (limit != null && (limitValue == null || limitValue !in 1..50))) {
            violations += "bad scans.list: $args"
            return respondError(id, "bad_request", "bad scans.list arguments")
        }
        val end = minOf(scans.size, start + minOf(limitValue ?: 20, scansPerAnswer))
        respond(id, buildJsonObject {
            put("scans", buildJsonArray {
                scans.subList(start, end).forEach { scan ->
                    add(buildJsonObject {
                        put("name", scan.name)
                        put("modified", scan.modified)
                        put("bytes", scan.bytes)
                        put("recording", scan.recording)
                    })
                }
            })
            put("more", if (end < scans.size) "i=$end" else null)
        })
    }

    private fun nameAllowed(name: String) = name.isNotEmpty() && '/' !in name && name != ".." && name != "."

    private fun scansRename(id: JsonElement, args: JsonObject?) {
        val name = scanArg(args, "name")
        val newName = scanArg(args, "new_name")
        if (name == null || newName == null) {
            violations += "bad scans.rename: $args"
            return respondError(id, "bad_request", "name and new_name must be strings")
        }
        val index = scans.indexOfFirst { it.name == name }
        when {
            index < 0 -> respondError(id, "not_found", "no such scan")
            !nameAllowed(newName) -> respondError(id, "bad_request", "this name is not allowed")
            scans.any { it.name == newName } -> respondError(id, "exists", "a scan with this name exists")
            scans[index].recording -> respondError(id, "busy", "this scan is being recorded")
            else -> {
                scans[index] = scans[index].copy(name = newName)
                respond(id, JsonObject(emptyMap()))
            }
        }
    }

    private fun scansDelete(id: JsonElement, args: JsonObject?) {
        val name = scanArg(args, "name")
        if (name == null) {
            violations += "bad scans.delete: $args"
            return respondError(id, "bad_request", "name must be a string")
        }
        val scan = scans.firstOrNull { it.name == name }
        when {
            scan == null -> respondError(id, "not_found", "no such scan")
            scan.recording -> respondError(id, "busy", "this scan is being recorded")
            else -> {
                scans.remove(scan)
                respond(id, JsonObject(emptyMap()))
            }
        }
    }

    /** dLidar restarts: the link drops, a running join is gone, and `last` is forgotten. */
    fun restart() {
        shuttingDown = false
        runningJoin = null
        lastJoin = null
        wifiState = "disconnected"
        wifiSsid = null
        dropLink()
    }

    private fun wifiStatus() = buildJsonObject {
        put("state", if (wifiDevice == "unavailable") "unavailable" else wifiState)
        put("ssid", wifiSsid)
        put("ip", if (wifiState == "connected") wifiIp else null)
        val last = lastJoin
        if (last == null) {
            put("last", JsonNull)
        } else {
            put("last", buildJsonObject {
                put("ssid", last.first)
                put("result", last.second)
            })
        }
    }

    private fun validPsk(psk: String): Boolean =
        (psk.length in 8..63 && psk.all { it in ' '..'~' }) ||
            (psk.length == 64 && psk.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' })

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun redactPsk(line: String) = line.replace(Regex("\"psk\":\"[^\"]*\""), "\"psk\":\"***\"")

    private fun lists(cmd: String): Boolean =
        (hello?.get("commands") as? JsonArray)?.any { (it as? JsonPrimitive)?.content == cmd } == true

    /** Spec: the answer carries the state the command saw; the state events follow. */
    private fun recordingStart(id: JsonElement) {
        val seen = status.state
        when (seen) {
            "finalizing" -> respondError(id, "busy", "the last recording is still being saved; try again when it is idle")
            "idle", "error" -> {
                respond(id, recordingAnswer(accepted = true, seen))
                changeStatus(status.copy(state = "preparing", chunks = 0, points = 0))
                if (recordingAdvances) changeStatus(status.copy(state = "recording"))
            }
            else -> respond(id, recordingAnswer(accepted = false, seen))
        }
    }

    /** Spec: from preparing the start-up is abandoned (no files); from recording it is saved. */
    private fun recordingStop(id: JsonElement) {
        val seen = status.state
        when (seen) {
            "preparing" -> {
                respond(id, recordingAnswer(accepted = true, seen))
                changeStatus(status.copy(state = "idle"))
            }
            "recording" -> {
                respond(id, recordingAnswer(accepted = true, seen))
                changeStatus(status.copy(state = "finalizing"))
                if (recordingAdvances) changeStatus(status.copy(state = "idle", lastOk = true))
            }
            else -> respond(id, recordingAnswer(accepted = false, seen))
        }
    }

    private fun recordingAnswer(accepted: Boolean, seen: String) = buildJsonObject {
        put("accepted", accepted)
        put("state", seen)
    }

    private fun statusResult() = JsonObject(
        status.toResult() + mapOf(
            "warnings" to JsonArray(recentWarnings.toList()),
            "summary" to (lastSummary ?: JsonNull),
            "blind_passage" to (openPassage ?: JsonNull),
            "system" to (lastSystem ?: JsonNull),
            "sensor" to (lastSensor ?: JsonNull),
        ),
    )

    private fun respond(id: JsonElement, result: JsonObject) = sendJson(buildJsonObject {
        put("id", id)
        put("ok", true)
        put("result", result)
    })

    private fun respondError(id: JsonElement, code: String, message: String) = sendJson(buildJsonObject {
        put("id", id)
        put("ok", false)
        put("error", buildJsonObject {
            put("code", code)
            put("message", message)
        })
    })

    private inner class FakeConnection(override val maxWritePiece: Int) : ByteConnection {
        private val channel = Channel<ByteArray>(Channel.UNLIMITED)
        /** Spec: a request is at most 4096 bytes including its newline. */
        private val decoder = FrameDecoder(maxMessageBytes = 4095)
        override val incoming: Flow<ByteArray> = channel.receiveAsFlow()

        override suspend fun write(piece: ByteArray): WriteResult {
            if (connection !== this) return WriteResult.Failed("not connected")
            writtenPieces += piece.copyOf()
            if (piece.size > maxWritePiece) violations += "piece of ${piece.size} bytes, limit $maxWritePiece"
            if (!protocolEnabled) return WriteResult.Ok
            if (echoMode) {
                decoder.feed(piece).filterIsInstance<DecodedFrame.Line>().forEach { line ->
                    runCatching { Json.parseToJsonElement(line.text).jsonObject }.getOrNull()?.let { requests += it }
                    sendLine("echo ${line.text}")
                }
                return WriteResult.Ok
            }
            for (frame in decoder.feed(piece)) {
                when (frame) {
                    is DecodedFrame.Line -> onRequestLine(frame.text)
                    else -> {
                        violations += "unreadable request: $frame"
                        sendUnsolicitedError("too_large")
                    }
                }
            }
            return WriteResult.Ok
        }

        fun notify(piece: ByteArray) {
            channel.trySend(piece)
        }

        fun end() {
            channel.close()
        }
    }

    companion object {
        /** Spec: status.get lists the 16 newest warnings. */
        const val MAX_STATUS_WARNINGS = 16

        /** The commands of a scanner from before the scan list. */
        val SHUTDOWN_COMMANDS =
            listOf("hello", "status.get", "info.get", "recording.start", "recording.stop", "wifi.connect", "wifi.status", "log.get", "system.shutdown")

        /** The commands of a scanner from before scans.summary. */
        val SCANS_COMMANDS = SHUTDOWN_COMMANDS + listOf("scans.list", "scans.rename", "scans.delete")

        val CURRENT_COMMANDS = SCANS_COMMANDS + "scans.summary"

        /** A scan with a summary and no warning or error. */
        fun emptyScanSummary(decision: String = "sensor stamps accepted"): JsonObject = scanSummary(decision)

        /** scans.summary's answer; [events] are already in the protocol's shape. */
        fun scanSummary(
            decision: String?,
            events: List<JsonObject> = emptyList(),
            eventsRecorded: Boolean = true,
            truncated: Int? = null,
        ): JsonObject = buildJsonObject {
            if (decision == null) {
                put("summary", JsonNull)
            } else {
                put(
                    "summary",
                    buildJsonObject {
                        put("imu_mode", "sensor")
                        put("decision", decision)
                        put("imu_in", 6934)
                        put("imu_out", 6934)
                        put("lost_samples", 0)
                    },
                )
            }
            put("events", JsonArray(events))
            put("events_recorded", eventsRecorded)
            truncated?.let { put("truncated", it) }
        }

        /** One event of scans.summary; [passage] only for a blind passage. */
        fun scanEvent(t: Double?, level: String, kind: String, text: String, passage: JsonObject? = null): JsonObject = buildJsonObject {
            if (t == null) put("t", JsonNull) else put("t", t)
            put("level", level)
            put("kind", kind)
            put("text", text)
            passage?.let { put("passage", it) }
        }

        /** A saved blind passage; [duration] null when the recording has no end for it. */
        fun savedPassage(since: Double, duration: Double?, note: String? = null): JsonObject = buildJsonObject {
            put("t", since)
            put("decided_t", since + 3)
            put("since", since)
            put("axis", buildJsonArray { add(JsonPrimitive(0.98)); add(JsonPrimitive(0.1)); add(JsonPrimitive(0.05)) })
            put("reading", "l_min")
            put("value", 3.25)
            put("l_min", 3.25)
            put("ratio", 0.004)
            if (duration == null) put("duration", JsonNull) else put("duration", duration)
            note?.let { put("note", it) }
        }

        /** The commands of a scanner from before system.shutdown. */
        val LOG_COMMANDS = listOf("hello", "status.get", "info.get", "recording.start", "recording.stop", "wifi.connect", "wifi.status", "log.get")

        /** The commands of a scanner from before log.get. */
        val WIFI_COMMANDS = listOf("hello", "status.get", "info.get", "recording.start", "recording.stop", "wifi.connect", "wifi.status")

        /** The commands of a scanner from before Wi-Fi setup. */
        val RECORDING_COMMANDS = listOf("hello", "status.get", "info.get", "recording.start", "recording.stop")

        /** Spec: the only documented arguments; anything else is bad_request. */
        private val DOCUMENTED_ARGS = mapOf(
            "wifi.connect" to setOf("ssid", "security", "psk"),
            "log.get" to setOf("before", "limit", "level"),
            "scans.list" to setOf("before", "limit"),
            "scans.rename" to setOf("name", "new_name"),
            "scans.delete" to setOf("name"),
            "scans.summary" to setOf("name"),
        )

        /** Spec: levels from lowest to highest. */
        private val LOG_LEVELS = listOf("info", "warning", "error")

        /** The commands of a scanner from before recording control. */
        val OLD_COMMANDS = listOf("hello", "status.get", "info.get")

        fun defaultHello(protocol: Int = 1, commands: List<String> = CURRENT_COMMANDS): JsonObject = buildJsonObject {
            put("protocol", protocol)
            put("server", "dLidar")
            put("commands", buildJsonArray { commands.forEach { add(JsonPrimitive(it)) } })
            put("events", buildJsonArray {
                listOf("state", "warning", "progress", "summary", "sensor", "system").forEach { add(JsonPrimitive(it)) }
            })
            put("limits", buildJsonObject {
                put("max_request_bytes", 4096)
                put("max_message_bytes", 16384)
            })
        }
    }
}

/** A scan folder on the fake scanner. */
data class FakeScan(val name: String, val modified: Long = 1_765_000_000, val bytes: Long = 1_000_000, val recording: Boolean = false)
