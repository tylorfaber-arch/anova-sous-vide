package dev.anovaremote

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class SousVideApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}

/** A finished or running cook, for the History tab. */
data class CookEntry(
    val id: String,
    val name: String,
    val tempC: Double,
    val timerSec: Int,
    val startedAt: Long,
    val endedAt: Long? = null,
    val rating: Int = 0,
    val note: String = "",
)

/** Small app-wide store: saved presets, cook history, and settings, kept in SharedPreferences as JSON. */
object Store {
    private lateinit var sp: SharedPreferences

    private val _presets = MutableStateFlow<List<Preset>>(emptyList())
    val presets: StateFlow<List<Preset>> = _presets

    private val _history = MutableStateFlow<List<CookEntry>>(emptyList())
    val history: StateFlow<List<CookEntry>> = _history

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        sp = ctx.applicationContext.getSharedPreferences("store", Context.MODE_PRIVATE)
        _presets.value = runCatching { parsePresets(JSONArray(sp.getString("presets", "[]"))) }.getOrDefault(emptyList())
        _history.value = runCatching { parseHistory(JSONArray(sp.getString("history", "[]"))) }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- settings

    var geminiKey: String
        get() = sp.getString("gemini_key", "") ?: ""
        set(v) = sp.edit().putString("gemini_key", v.trim()).apply()

    var geminiModel: String
        get() = sp.getString("gemini_model", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("gemini_model", v.trim()).apply()

    const val DEFAULT_MODEL = "gemini-3.8-flash"

    // ---------------------------------------------------------------- presets

    fun savePreset(p: Preset) {
        val withId = if (p.id.isBlank()) p.copy(id = UUID.randomUUID().toString()) else p
        _presets.value = _presets.value.filter { it.id != withId.id } + withId
        sp.edit().putString("presets", presetsJson(_presets.value).toString()).apply()
    }

    fun deletePreset(id: String) {
        _presets.value = _presets.value.filter { it.id != id }
        sp.edit().putString("presets", presetsJson(_presets.value).toString()).apply()
    }

    private fun presetsJson(l: List<Preset>) = JSONArray().apply {
        l.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name).put("note", it.note)
                .put("tempF", it.tempF).put("minutes", it.minutes))
        }
    }

    private fun parsePresets(a: JSONArray) = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Preset(o.getString("name"), o.optString("note"), o.getDouble("tempF"), o.getInt("minutes"), o.getString("id"))
    }

    // ---------------------------------------------------------------- history

    /** Name for the next cook the service sees start, set by whoever started it in this app. */
    fun setPending(name: String) {
        sp.edit().putString("pending_name", name).putLong("pending_at", System.currentTimeMillis()).apply()
    }

    fun takePending(): Pair<String, Long>? {
        val n = sp.getString("pending_name", null) ?: return null
        val at = sp.getLong("pending_at", 0)
        sp.edit().remove("pending_name").remove("pending_at").apply()
        return n to at
    }

    val openEntry: CookEntry? get() = _history.value.firstOrNull { it.endedAt == null }

    fun openCook(name: String, tempC: Double, timerSec: Int, at: Long) {
        closeCook(at)
        val e = CookEntry(UUID.randomUUID().toString(), name, tempC, timerSec, at)
        writeHistory(listOf(e) + _history.value)
    }

    fun closeCook(at: Long = System.currentTimeMillis()) {
        if (openEntry == null) return
        writeHistory(_history.value.map { if (it.endedAt == null) it.copy(endedAt = at) else it })
    }

    fun updateEntry(e: CookEntry) = writeHistory(_history.value.map { if (it.id == e.id) e else it })

    fun deleteEntry(id: String) = writeHistory(_history.value.filter { it.id != id })

    private fun writeHistory(l: List<CookEntry>) {
        val trimmed = l.take(500)
        _history.value = trimmed
        val a = JSONArray()
        trimmed.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("tempC", it.tempC)
                .put("timerSec", it.timerSec).put("startedAt", it.startedAt)
                .put("endedAt", it.endedAt ?: JSONObject.NULL).put("rating", it.rating).put("note", it.note))
        }
        sp.edit().putString("history", a.toString()).apply()
    }

    private fun parseHistory(a: JSONArray) = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        CookEntry(
            o.getString("id"), o.getString("name"), o.getDouble("tempC"), o.optInt("timerSec"),
            o.getLong("startedAt"), if (o.isNull("endedAt")) null else o.getLong("endedAt"),
            o.optInt("rating"), o.optString("note"),
        )
    }
}
