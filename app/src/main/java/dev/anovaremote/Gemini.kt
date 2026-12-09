package dev.anovaremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max

data class ChatMsg(val fromUser: Boolean, val text: String, val image: ByteArray? = null, val cook: Preset? = null)

/** Calls the Gemini API (generativelanguage.googleapis.com) with a key from Google AI Studio. */
object Gemini {
    // Thinking models can take a while before the first byte, so the 10 s OkHttp default read timeout is far too short.
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    val available get() = Store.geminiKey.isNotBlank()

    private val SYSTEM = """
        You are a friendly sous vide cooking assistant inside an app that controls an Anova Precision Cooker Mini.
        The user already knows the basics of sous vide (bagging, water bath, searing); don't explain them unless asked.
        Give clear, practical answers. Keep them short: a few sentences or a short list. No markdown headings.
        Always give temperatures in Fahrenheit (Celsius in parentheses) and times as a range.
        Follow food-safety guidance: mention pasteurization when poultry, pork or long low-temperature cooks are involved,
        and never suggest holding food below 130°F for more than about 4 hours.
        If the user sends a photo, identify the food (cut, thickness if visible) and suggest how to sous vide it.
        Whenever you recommend one specific cook, end your reply with a final line in exactly this form and nothing after it:
        COOK {"name":"<short dish name>","tempF":<number>,"minutes":<whole number>}
        Use the time you'd actually set on the timer (e.g. the middle of the range). Only include one COOK line.
    """.trimIndent()

    private val cookLine = Regex("""\n?\s*COOK\s*(\{[^\n]*\})\s*$""")

    // ---------------------------------------------------------------- low level

    /** Sends a generateContent request and returns the answer text (thoughts excluded). Throws readable errors. */
    suspend fun generate(body: JSONObject): String = withContext(Dispatchers.IO) {
        val key = Store.geminiKey
        val model = Store.geminiModel
        if (key.isBlank()) error("Add a Gemini API key in Settings first.")
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent")
            .header("x-goog-api-key", key.trim())
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val msg = j?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    error(when (res.code) {
                        400, 403 -> msg ?: "The API key was rejected"
                        404 -> "Model \"$model\" wasn't found. Check the model name in Settings."
                        429 -> "Free-tier limit reached. Try again in a minute."
                        else -> msg ?: "Gemini error ${res.code}"
                    })
                }
                val parts = j?.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                val text = buildString {
                    if (parts != null) for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        if (!p.optBoolean("thought")) append(p.optString("text"))
                    }
                }.trim()
                if (text.isBlank()) error("Gemini returned an empty answer. Try again.")
                text
            }
        } catch (e: java.io.InterruptedIOException) {
            error("Gemini took too long to answer. Try again, or try a faster model like gemini-3.5-flash-lite in Settings.")
        } catch (e: java.net.UnknownHostException) {
            error("No internet connection.")
        }
    }

    private fun userText(text: String) = JSONObject().put("role", "user")
        .put("parts", JSONArray().put(JSONObject().put("text", text)))

    /** One-shot prompt; with json=true the model must answer with JSON only. */
    suspend fun prompt(text: String, json: Boolean = false, search: Boolean = false): String {
        val body = JSONObject().put("contents", JSONArray().put(userText(text)))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        return generate(body)
    }

    // ---------------------------------------------------------------- chat

    /** Sends the conversation; returns the assistant's reply, with any COOK suggestion parsed out. */
    suspend fun ask(history: List<ChatMsg>, cooker: CookerState? = null): Result<ChatMsg> = runCatching {
        val contents = JSONArray()
        history.forEach { m ->
            val parts = JSONArray()
            m.image?.let {
                parts.put(JSONObject().put("inlineData", JSONObject()
                    .put("mimeType", "image/jpeg")
                    .put("data", Base64.encodeToString(it, Base64.NO_WRAP))))
            }
            val text = if (m.fromUser) m.text.ifBlank { "What is this and how should I sous vide it?" }
            else m.text + (m.cook?.let { "\nCOOK {\"name\":\"${it.name}\",\"tempF\":${it.tempF},\"minutes\":${it.minutes}}" } ?: "")
            parts.put(JSONObject().put("text", text))
            contents.put(JSONObject().put("role", if (m.fromUser) "user" else "model").put("parts", parts))
        }
        val sys = buildString {
            append(SYSTEM)
            if (cooker != null) {
                append("\nUser's preferred temperature unit: °${cooker.unit}.")
                if (cooker.cooking) {
                    val dish = Store.openEntry?.name ?: "Sous vide cook"
                    append(" Currently running on the cooker: \"$dish\", water ${fmtTemp(cooker.waterC, cooker.unit)}, ")
                    append("target ${fmtTemp(cooker.setpointC, cooker.unit, 0)}, status: ${statusLine(cooker)}.")
                } else if (cooker.hasCooker) {
                    append(" Cooker is connected and idle (water ${fmtTemp(cooker.waterC, cooker.unit)}).")
                }
            }
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            .put("contents", contents)
        parse(generate(body))
    }

    private fun parse(text: String): ChatMsg {
        val m = cookLine.find(text) ?: return ChatMsg(false, clean(text))
        val cook = runCatching {
            val o = JSONObject(m.groupValues[1])
            Preset(o.getString("name"), "Suggested by Gemini", o.getDouble("tempF"), o.getInt("minutes"))
        }.getOrNull()?.takeIf { it.tempF in 77.0..197.0 && it.minutes in 1..5940 }
        return ChatMsg(false, clean(text.removeRange(m.range)), cook = cook)
    }

    /** Plain-text display: drop markdown emphasis and turn list markers into bullets. */
    fun clean(t: String) = t
        .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        .replace(Regex("""(?m)^\s*[*-]\s+"""), "• ")
        .replace(Regex("""(?m)^#+\s*"""), "")
        .trim()

    /** Pulls the first JSON object or array out of a model answer (tolerates ```json fences and chatter). */
    fun jsonIn(text: String, array: Boolean): String? {
        val open = if (array) '[' else '{'
        val close = if (array) ']' else '}'
        val a = text.indexOf(open)
        val b = text.lastIndexOf(close)
        return if (a >= 0 && b > a) text.substring(a, b + 1) else null
    }

    // ---------------------------------------------------------------- photos

    /** Loads a picked photo, shrinks it to at most 1024px, and returns JPEG bytes. */
    fun loadImage(ctx: Context, uri: Uri): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        compress(bmp)
    }.getOrNull()

    fun compress(bmp: Bitmap): ByteArray {
        val scale = 1024f / max(bmp.width, bmp.height)
        val b = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
}
