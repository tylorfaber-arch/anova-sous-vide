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
        Importer.init(this)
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

/** Small app-wide store: saved presets, cook history, chat, and settings, kept in SharedPreferences as JSON. */
object Store {
    private lateinit var sp: SharedPreferences

    private val _presets = MutableStateFlow<List<Preset>>(emptyList())
    val presets: StateFlow<List<Preset>> = _presets

    private val _history = MutableStateFlow<List<CookEntry>>(emptyList())
    val history: StateFlow<List<CookEntry>> = _history

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    /** Recipes imported from the web, newest first. */
    val myRecipes: StateFlow<List<Recipe>> = _recipes

    private val _chat = MutableStateFlow<List<ChatMsg>>(emptyList())
    val chat: StateFlow<List<ChatMsg>> = _chat

    private val _autoStop = MutableStateFlow(false)
    /** Whether the currently running cook should shut off the cooker when the timer finishes. */
    val autoStop: StateFlow<Boolean> = _autoStop

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        sp = ctx.applicationContext.getSharedPreferences("store", Context.MODE_PRIVATE)
        _presets.value = runCatching { parsePresets(JSONArray(sp.getString("presets", "[]"))) }.getOrDefault(emptyList())
        _history.value = runCatching { parseHistory(JSONArray(sp.getString("history", "[]"))) }.getOrDefault(emptyList())
        _recipes.value = runCatching { parseRecipes(JSONArray(sp.getString("recipes", "[]"))) }.getOrDefault(emptyList())
        _chat.value = runCatching { parseChat(JSONArray(sp.getString("chat", "[]"))) }.getOrDefault(emptyList())
        _autoStop.value = sp.getBoolean("auto_stop_current", false)
    }

    // ---------------------------------------------------------------- imported recipes

    fun saveRecipe(r: Recipe): Recipe {
        val withId = if (r.id.isBlank()) r.copy(id = UUID.randomUUID().toString()) else r
        val rest = _recipes.value.filter { it.id != withId.id }
        _recipes.value = if (rest.size == _recipes.value.size) listOf(withId) + rest
        else _recipes.value.map { if (it.id == withId.id) withId else it }
        writeRecipes()
        return withId
    }

    fun deleteRecipe(id: String) {
        _recipes.value = _recipes.value.filter { it.id != id }
        writeRecipes()
    }

    fun findBySource(url: String) = _recipes.value.firstOrNull { it.sourceUrl == url }

    private fun writeRecipes() {
        val a = JSONArray()
        _recipes.value.forEach { r ->
            a.put(JSONObject().put("id", r.id).put("name", r.name).put("category", r.category)
                .put("tempF", r.tempF ?: JSONObject.NULL).put("minutes", r.minutes ?: JSONObject.NULL)
                .put("timeRange", r.timeRange).put("summary", r.summary)
                .put("ingredients", JSONArray(r.ingredients)).put("steps", JSONArray(r.steps))
                .put("sourceUrl", r.sourceUrl ?: JSONObject.NULL).put("site", r.site ?: JSONObject.NULL)
                .put("imageUrl", r.imageUrl ?: JSONObject.NULL))
        }
        sp.edit().putString("recipes", a.toString()).apply()
    }

    private fun parseRecipes(a: JSONArray) = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        fun strs(k: String) = o.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { i -> arr.getString(i) } } ?: emptyList()
        fun str(k: String) = if (o.isNull(k)) null else o.optString(k).ifBlank { null }
        Recipe(
            name = o.getString("name"), category = o.optString("category", "Other"),
            tempF = if (o.isNull("tempF")) null else o.getDouble("tempF"),
            minutes = if (o.isNull("minutes")) null else o.getInt("minutes"),
            timeRange = o.optString("timeRange"), summary = o.optString("summary"),
            ingredients = strs("ingredients"), steps = strs("steps"),
            sourceUrl = str("sourceUrl"), site = str("site"), imageUrl = str("imageUrl"), id = o.getString("id"),
        )
    }

    // ---------------------------------------------------------------- settings

    var geminiKey: String
        get() = sp.getString("gemini_key", "") ?: ""
        set(v) = sp.edit().putString("gemini_key", v.trim()).apply()

    var geminiModel: String
        get() = sp.getString("gemini_model", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("gemini_model", v.trim()).apply()

    var defaultAutoStop: Boolean
        get() = sp.getBoolean("default_auto_stop", false)
        set(v) = sp.edit().putBoolean("default_auto_stop", v).apply()

    fun setAutoStop(enabled: Boolean) {
        _autoStop.value = enabled
        sp.edit().putBoolean("auto_stop_current", enabled).apply()
    }

    const val DEFAULT_MODEL = "gemini-3.8-flash"

    // ---------------------------------------------------------------- presets

    fun savePreset(p: Preset) {
        val withId = if (p.id.isBlank()) p.copy(id = UUID.randomUUID().toString()) else p
        val exists = _presets.value.any { it.id == withId.id }
        _presets.value = if (exists) _presets.value.map { if (it.id == withId.id) withId else it }
        else _presets.value + withId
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

    fun adjustOpenCook(tempC: Double, timerSec: Int) {
        val open = openEntry ?: return
        updateEntry(open.copy(tempC = tempC, timerSec = timerSec))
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

    // ---------------------------------------------------------------- chat

    fun addChat(msg: ChatMsg) {
        _chat.value = (_chat.value + msg).takeLast(40)
        writeChat()
    }

    fun clearChat() {
        _chat.value = emptyList()
        sp.edit().remove("chat").apply()
    }

    private fun writeChat() {
        val a = JSONArray()
        _chat.value.takeLast(30).forEach { m ->
            val o = JSONObject().put("fromUser", m.fromUser).put("text", m.text)
            m.cook?.let { c ->
                o.put("cook", JSONObject().put("name", c.name).put("note", c.note)
                    .put("tempF", c.tempF).put("minutes", c.minutes))
            }
            a.put(o)
        }
        sp.edit().putString("chat", a.toString()).apply()
    }

    private fun parseChat(a: JSONArray) = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val text = o.optString("text")
        val cook = o.optJSONObject("cook")?.let { c ->
            Preset(c.getString("name"), c.optString("note", "Suggested by Gemini"), c.getDouble("tempF"), c.getInt("minutes"))
        }
        if (text.isBlank() && cook == null) null else ChatMsg(o.optBoolean("fromUser"), text, null, cook)
    }
}
