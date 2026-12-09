package dev.anovaremote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class Conn { Off, Connecting, Connected, Failed }

/** Everything the UI and the notification need to know about the cooker. Temperatures are Celsius. */
data class CookerState(
    val conn: Conn = Conn.Off,
    val error: String? = null,
    val tokenRejected: Boolean = false,
    val listReceived: Boolean = false,
    val cookerName: String? = null,
    val online: Boolean = false,
    val mode: String? = null,
    val unit: String = "F",
    val waterC: Double? = null,
    val setpointC: Double? = null,
    val heatStartC: Double? = null,
    val timerMode: String? = null,
    val timerInitialSec: Int = 0,
    val timerStartedAtMs: Long? = null,
    val lowWaterWarning: Boolean = false,
    val lowWaterEmpty: Boolean = false,
    val firmware: String? = null,
) {
    val hasCooker get() = cookerName != null
    val cooking get() = mode == "cook"
    val atTemp get() = waterC != null && setpointC != null && waterC >= setpointC - 0.5
    val lowWater get() = lowWaterWarning || lowWaterEmpty

    fun remainingSec(nowMs: Long = System.currentTimeMillis()): Int? {
        val start = timerStartedAtMs ?: return null
        return (timerInitialSec - ((nowMs - start) / 1000).toInt()).coerceAtLeast(0)
    }

    fun finishAtMs(): Long? {
        val start = timerStartedAtMs ?: return null
        return if (timerInitialSec > 0) start + timerInitialSec * 1000L else null
    }

    fun overtimeSec(nowMs: Long = System.currentTimeMillis()): Int? {
        val end = finishAtMs() ?: return null
        return if (nowMs >= end) ((nowMs - end) / 1000).toInt() else null
    }

    fun heatProgress(): Float? {
        if (!cooking || waterC == null || setpointC == null) return null
        if (atTemp) return 1f
        val base = (heatStartC ?: (setpointC - 20.0)).coerceAtMost(setpointC - 2.0)
        return ((waterC - base) / (setpointC - base)).toFloat().coerceIn(0.04f, 0.99f)
    }

    fun timerProgress(nowMs: Long = System.currentTimeMillis()): Float? {
        if (timerStartedAtMs == null || timerInitialSec <= 0) return null
        val rem = remainingSec(nowMs) ?: return null
        return (1f - rem.toFloat() / timerInitialSec.toFloat()).coerceIn(0f, 1f)
    }

    fun timerDone(nowMs: Long = System.currentTimeMillis()) =
        timerMode == "completed" || (timerStartedAtMs != null && timerInitialSec > 0 && remainingSec(nowMs) == 0)
}

/**
 * One WebSocket to Anova's cloud (wss://devices.anovaculinary.io), shared by the screen and the
 * background service. Reconnects with backoff while someone wants it connected.
 */
object Anova {
    private val http = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(CookerState())
    val state: StateFlow<CookerState> = _state

    @Volatile var uiVisible = false

    private var ws: WebSocket? = null
    private var token: String? = null
    private var wanted = false
    private var retryJob: Job? = null
    private var backoffMs = 2_000L

    @Volatile private var cookerId: String? = null
    @Volatile private var cookerType: String? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()

    @Synchronized
    fun connect(newToken: String) {
        if (token != newToken) {
            ws?.cancel(); ws = null
            cookerId = null; cookerType = null
            _state.value = CookerState()
        }
        token = newToken
        wanted = true
        if (ws == null) open()
    }

    @Synchronized
    fun disconnect() {
        wanted = false
        retryJob?.cancel(); retryJob = null
        ws?.close(1000, null); ws = null
        _state.update { it.copy(conn = Conn.Off) }
    }

    @Synchronized
    fun retry() {
        backoffMs = 2_000
        if (wanted && ws == null) open()
    }

    @Synchronized
    private fun open() {
        val t = token ?: return
        retryJob?.cancel(); retryJob = null
        _state.update { it.copy(conn = Conn.Connecting, error = null) }
        val url = HttpUrl.Builder().scheme("https").host("devices.anovaculinary.io")
            .addQueryParameter("token", t)
            .addQueryParameter("supportedAccessories", "APC")
            .build()
        ws = http.newWebSocket(Request.Builder().url(url).build(), Listener())
    }

    @Synchronized private fun isCurrent(w: WebSocket) = w === ws

    @Synchronized
    private fun dropped(w: WebSocket, why: String, rejected: Boolean) {
        if (w !== ws) return
        ws = null
        pending.values.forEach {
            it.complete(JSONObject().put("status", "error").put("message", "Connection to Anova was lost"))
        }
        pending.clear()
        _state.update { it.copy(conn = Conn.Failed, error = why, tokenRejected = rejected) }
        if (wanted && !rejected) {
            val wait = backoffMs
            backoffMs = (backoffMs * 2).coerceAtMost(60_000)
            retryJob = scope.launch {
                delay(wait)
                synchronized(this@Anova) { if (wanted && ws == null) open() }
            }
        }
    }

    private class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!isCurrent(webSocket)) return
            backoffMs = 2_000
            _state.update { it.copy(conn = Conn.Connected, error = null, tokenRejected = false) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (isCurrent(webSocket)) handle(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            dropped(webSocket, "Connection closed ($code)", false)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val rejected = response?.code == 401 || response?.code == 403
            val why = if (rejected) "Anova rejected the token" else (t.message ?: t.javaClass.simpleName)
            dropped(webSocket, why, rejected)
        }
    }

    // ---------------------------------------------------------------- incoming

    private fun handle(text: String) {
        val j = runCatching { JSONObject(text) }.getOrNull() ?: return
        val p = j.opt("payload")
        when (j.optString("command")) {
            "EVENT_APC_WIFI_LIST" -> {
                val c = (p as? JSONArray)?.optJSONObject(0)
                cookerId = c?.optString("cookerId")
                cookerType = c?.optString("type")
                _state.update {
                    it.copy(listReceived = true, cookerName = c?.optString("name")?.ifBlank { "Anova cooker" })
                }
            }
            "EVENT_APC_STATE" -> {
                val pj = p as? JSONObject ?: return
                if (cookerId != null && pj.optString("cookerId") != cookerId) return
                val st = pj.optJSONObject("state") ?: return
                _state.update { parseState(it, st) }
            }
            "RESPONSE" -> pending.remove(j.optString("requestId"))
                ?.complete(p as? JSONObject ?: JSONObject().put("status", "ok"))
        }
    }

    private fun parseState(old: CookerState, st: JSONObject): CookerState {
        val sys = st.optJSONObject("systemInfo")
        val s = st.optJSONObject("state")
        val nodes = st.optJSONObject("nodes")
        val sensor = nodes?.optJSONObject("waterTemperatureSensor")
        val timer = nodes?.optJSONObject("timer")
        val low = nodes?.optJSONObject("lowWater")
        val mode = s?.optString("mode")
        val water = sensor?.optJSONObject("current")?.doubleOrNull("celsius")
        val setpoint = sensor?.optJSONObject("setpoint")?.doubleOrNull("celsius")
        val heatStart = when {
            mode != "cook" -> null
            old.heatStartC != null && old.setpointC == setpoint -> old.heatStartC
            else -> water ?: old.heatStartC
        }
        return old.copy(
            online = sys?.optBoolean("online", true) ?: true,
            firmware = sys?.optString("firmwareVersion"),
            mode = mode,
            unit = s?.optString("temperatureUnit")?.takeIf { it == "C" || it == "F" } ?: old.unit,
            waterC = water,
            setpointC = setpoint,
            heatStartC = heatStart,
            timerMode = timer?.optString("mode"),
            timerInitialSec = timer?.optInt("initial", 0) ?: 0,
            timerStartedAtMs = timer?.let { startedAt(it) },
            lowWaterWarning = low?.optBoolean("warning") ?: false,
            lowWaterEmpty = low?.optBoolean("empty") ?: false,
        )
    }

    private fun JSONObject.doubleOrNull(k: String): Double? =
        if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    private fun startedAt(t: JSONObject): Long? {
        for (k in listOf("startedAtTimestamp", "startedAt", "startTimestamp")) {
            val v = t.optString(k, "")
            if (v.isNotBlank()) runCatching { return Instant.parse(v).toEpochMilli() }
        }
        return null
    }

    // ---------------------------------------------------------------- commands
    // Each returns null on success, or a message to show.

    suspend fun startCook(temp: Double, unit: String, seconds: Int) = send(
        "CMD_APC_START",
        JSONObject().put("targetTemperature", temp).put("unit", unit).put("timer", seconds),
    )

    suspend fun stopCook() = send("CMD_APC_STOP", JSONObject())

    suspend fun setUnit(unit: String) = send("CMD_APC_SET_TEMPERATURE_UNIT", JSONObject().put("unit", unit))

    private suspend fun send(cmd: String, payload: JSONObject): String? {
        val socket = synchronized(this) { ws } ?: return "Not connected to Anova"
        val id = cookerId ?: return "No cooker found on this account"
        payload.put("cookerId", id).put("type", cookerType)
        val rid = UUID.randomUUID().toString()
        val reply = CompletableDeferred<JSONObject>()
        pending[rid] = reply
        val msg = JSONObject().put("command", cmd).put("requestId", rid).put("payload", payload)
        if (!socket.send(msg.toString())) {
            pending.remove(rid)
            return "Couldn't send: the connection dropped"
        }
        val res = withTimeoutOrNull(10_000) { reply.await() }
        pending.remove(rid)
        return when {
            res == null -> "The cooker didn't answer"
            res.optString("status") == "ok" -> null
            else -> res.optString("message").ifBlank { res.toString() }
        }
    }
}
