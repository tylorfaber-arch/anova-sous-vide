package dev.anovaremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** A recipe found by web search, not imported yet. */
data class FoundRecipe(val title: String, val site: String, val url: String, val tempF: Double?, val time: String)

/**
 * Turns a recipe web page into a [Recipe]. Most recipe sites embed schema.org Recipe data (JSON-LD), which is read
 * directly; pages without it fall back to Gemini, if a key is set. The sous vide temperature and time are then
 * pulled out of the recipe text.
 */
object Importer {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    private val http = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    /** First http(s) link in shared text, e.g. "Check this out https://… via Chrome". */
    fun urlIn(text: String?): String? =
        text?.let { Regex("""https?://[^\s<>"']+""").find(it)?.value?.trimEnd('.', ',', ')', ']') }

    suspend fun import(url: String): Result<Recipe> = withContext(Dispatchers.IO) {
        runCatching {
            val (finalUrl, html) = fetch(url)
            val site = siteOf(finalUrl)
            val data = findRecipeJson(html)
            var base = data?.let { fromJsonLd(it, finalUrl, site) }
            // Some sites (Anova's own, for one) leave the steps out of the recipe data; read them off the page.
            if (base != null && base.steps.isEmpty()) base = base.copy(steps = stepsFromPage(html))
            if (base != null && base.steps.isEmpty() && Gemini.available) {
                val g = runCatching { fromPageText(html, finalUrl, site) }.getOrNull()
                if (g != null) base = base.copy(steps = g.steps, tempF = g.tempF, minutes = g.minutes, timeRange = g.timeRange)
            }
            if (base == null) {
                base = if (Gemini.available) fromPageText(html, finalUrl, site)
                else error("That page has no recipe data the app can read. Add a Gemini key in Settings and it can try anyway.")
            }
            if (base.ingredients.isEmpty() && base.steps.isEmpty()) error("Couldn't find a recipe on that page.")
            val filled = if (base.tempF != null && base.minutes != null) base else withCook(base)
            // Last resort for the time: the page's own listed cook time.
            if (filled.minutes == null) {
                isoMinutes(data?.optString("cookTime"))?.let { return@runCatching filled.copy(minutes = it, timeRange = fmtLength(it)) }
            }
            filled
        }
    }

    private fun isoMinutes(s: String?): Int? {
        val m = Regex("""^P(?:\d+D)?T?(?:(\d+)H)?(?:(\d+)M)?""").find(s ?: return null) ?: return null
        val v = (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        return v.takeIf { it in 1..5940 }
    }

    private val stepsHeading = Regex(
        """<h[1-6][^>]*>[^<]*(?:<[^>]+>[^<]*)*?(directions|instructions|method|preparation|steps)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** The list under a "Directions"/"Instructions"/"Method" heading, for pages whose recipe data has no steps. */
    private fun stepsFromPage(html: String): List<String> {
        for (h in stepsHeading.findAll(html)) {
            val from = h.range.last
            val listStart = Regex("""<(ol|ul)\b""", RegexOption.IGNORE_CASE).find(html, from) ?: continue
            if (listStart.range.first - from > 3000) continue
            val tag = listStart.groupValues[1]
            val end = html.indexOf("</$tag>", listStart.range.first, ignoreCase = true).takeIf { it > 0 } ?: continue
            val items = Regex("""<li\b[^>]*>(.*?)</li>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(html.substring(listStart.range.first, end))
                .map { text(it.groupValues[1].replace(Regex("""<[^>]+>"""), " ")) }
                .filter { it.length > 20 }
                .toList()
            if (items.size >= 2) return items
        }
        return emptyList()
    }

    private fun fetch(url: String): Pair<String, String> {
        val req = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error(
                if (res.code == 403 || res.code == 401) "That site blocks apps from reading its recipes (error ${res.code})."
                else "Couldn't open that page (error ${res.code})."
            )
            return res.request.url.toString() to (res.body?.string() ?: "")
        }
    }

    fun siteOf(url: String) = runCatching { URI(url).host.removePrefix("www.").removePrefix("m.") }.getOrDefault("")

    // ---------------------------------------------------------------- schema.org JSON-LD

    private val ldScript = Regex(
        """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private fun findRecipeJson(html: String): JSONObject? {
        for (m in ldScript.findAll(html)) {
            val raw = m.groupValues[1].trim().removePrefix("<!--").removeSuffix("-->").trim()
            val parsed = runCatching { if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw) }.getOrNull() ?: continue
            search(parsed)?.let { return it }
        }
        return null
    }

    private fun isRecipe(o: JSONObject): Boolean = when (val t = o.opt("@type")) {
        is String -> t.equals("Recipe", true)
        is JSONArray -> (0 until t.length()).any { t.optString(it).equals("Recipe", true) }
        else -> false
    }

    private fun search(node: Any?): JSONObject? = when (node) {
        is JSONObject -> if (isRecipe(node)) node else {
            var found: JSONObject? = null
            for (k in listOf("@graph", "mainEntity", "mainEntityOfPage", "itemListElement")) {
                found = search(node.opt(k)); if (found != null) break
            }
            found
        }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { search(node.opt(it)) }
        else -> null
    }

    private fun fromJsonLd(o: JSONObject, url: String, site: String): Recipe {
        val name = text(o.optString("name")).ifBlank { "Imported recipe" }
        val ingredients = strings(o.opt("recipeIngredient") ?: o.opt("ingredients")).map(::text).filter { it.isNotBlank() }
        val steps = instructions(o.opt("recipeInstructions")).map(::text).filter { it.isNotBlank() }
        val summary = text(o.optString("description"))
        return Recipe(
            name = name, category = guessCategory("$name ${ingredients.joinToString(" ")}"),
            tempF = null, minutes = null, timeRange = "", summary = summary,
            ingredients = ingredients, steps = steps,
            sourceUrl = url, site = site, imageUrl = image(o.opt("image")),
        )
    }

    private fun strings(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).mapNotNull { v.opt(it) as? String }
        is String -> v.split('\n')
        else -> emptyList()
    }

    private fun instructions(v: Any?): List<String> = when (v) {
        is String -> v.split(Regex("""\n+|(?<=\.)\s{2,}""")).map { it.trim() }
        is JSONArray -> (0 until v.length()).flatMap { instructions(v.opt(it)) }
        is JSONObject -> {
            val items = v.opt("itemListElement")
            when {
                items != null -> {
                    val header = v.optString("name").takeIf { it.isNotBlank() && v.optString("@type") == "HowToSection" }
                    listOfNotNull(header?.let { "$it:" }) + instructions(items)
                }
                else -> listOf(v.optString("text").ifBlank { v.optString("name") })
            }
        }
        else -> emptyList()
    }

    private fun image(v: Any?): String? = when (v) {
        is String -> v
        is JSONArray -> (0 until v.length()).firstNotNullOfOrNull { image(v.opt(it)) }
        is JSONObject -> v.optString("url").ifBlank { null } ?: v.optString("contentUrl").ifBlank { null }
        else -> null
    }?.takeIf { it.startsWith("http") }

    /** Decodes HTML entities/tags and tidies whitespace. */
    private fun text(s: String): String =
        Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace(' ', ' ')
            .replace(Regex("""\s+"""), " ").trim()

    fun guessCategory(t: String): String {
        val s = t.lowercase()
        fun has(vararg w: String) = w.any { Regex("""\b$it""").containsMatchIn(s) }
        return when {
            has("crème brûlée", "creme brulee", "cheesecake", "custard", "dessert", "pudding", "ice cream", "flan") -> "Desserts"
            has("salmon", "fish", "shrimp", "prawn", "lobster", "cod", "halibut", "tuna", "scallop", "octopus", "seafood", "trout") -> "Seafood"
            has("chicken", "turkey", "duck", "poultry", "hen") -> "Poultry"
            has("pork", "bacon", "ham", "carnitas", "porchetta", "baby back", "spare rib") -> "Pork"
            has("steak", "beef", "ribeye", "rib eye", "sirloin", "brisket", "chuck", "filet", "tenderloin", "short rib", "tri-tip", "burger", "roast", "lamb", "venison") -> "Beef"
            has("egg") -> "Eggs"
            has("carrot", "potato", "vegetable", "asparagus", "corn", "beet", "squash", "broccoli") -> "Vegetables"
            else -> "Other"
        }
    }

    // ---------------------------------------------------------------- pages without recipe data

    private fun pageText(html: String) = html
        .replace(Regex("""<(script|style|noscript|svg|header|footer|nav)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("""<(br|p|li|h\d|div)[^>]*>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""<[^>]+>"""), " ")
        .let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() }
        .replace(Regex("""[ \t]+"""), " ").replace(Regex("""\n\s*\n+"""), "\n").trim()
        .take(40_000)

    private suspend fun fromPageText(html: String, url: String, site: String): Recipe {
        val answer = Gemini.prompt(
            """
            Extract the recipe from this web page text. Copy the ingredient list and steps faithfully; don't invent anything.
            Reply with only JSON:
            {"name":"","description":"","ingredients":[""],"steps":[""],"tempF":number or null,"minutes":whole number or null,"timeRange":""}
            tempF and minutes are the sous vide water-bath temperature and the cook time to set; timeRange is how the recipe states it, like "1–4 h".
            If there is no recipe, reply {"name":""}.

            PAGE:
            ${pageText(html)}
            """.trimIndent(),
            json = true,
        )
        val o = JSONObject(Gemini.jsonIn(answer, array = false) ?: error("Couldn't read a recipe from that page."))
        val name = o.optString("name")
        if (name.isBlank()) error("Couldn't find a recipe on that page.")
        val ing = strings(o.optJSONArray("ingredients"))
        val steps = strings(o.optJSONArray("steps"))
        val tempF = if (o.isNull("tempF")) null else o.optDouble("tempF").takeIf { it in 77.0..197.0 }
        val minutes = if (o.isNull("minutes")) null else o.optInt("minutes").takeIf { it in 1..5940 }
        return Recipe(
            name, guessCategory("$name ${ing.joinToString(" ")}"), tempF, minutes,
            o.optString("timeRange").ifBlank { minutes?.let { fmtLength(it) } ?: "" },
            o.optString("description"), ing, steps, url, site, null,
        )
    }

    // ---------------------------------------------------------------- temperature and time

    /** Fills tempF/minutes/timeRange, using Gemini when available and text patterns otherwise. */
    private suspend fun withCook(r: Recipe): Recipe {
        val all = (listOf(r.name, r.summary) + r.steps).joinToString("\n")
        if (Gemini.available) {
            runCatching {
                val answer = Gemini.prompt(
                    """
                    From this sous vide recipe, give the water-bath temperature and the cook time to set on the cooker.
                    Reply with only JSON: {"tempF":number or null,"minutes":whole number or null,"timeRange":"as stated, e.g. 1–4 h"}
                    If the recipe gives a choice of doneness, use the one it recommends. Use the middle of a time range for minutes.

                    ${r.name}
                    ${r.summary}
                    ${r.steps.joinToString("\n")}
                    """.trimIndent(),
                    json = true,
                )
                val o = JSONObject(Gemini.jsonIn(answer, array = false)!!)
                val t = if (o.isNull("tempF")) null else o.optDouble("tempF").takeIf { it in 77.0..197.0 }
                val m = if (o.isNull("minutes")) null else o.optInt("minutes").takeIf { it in 1..5940 }
                if (t != null || m != null) {
                    return r.copy(
                        tempF = t, minutes = m,
                        timeRange = o.optString("timeRange").ifBlank { m?.let { fmtLength(it) } ?: "" },
                    )
                }
            }
        }
        val (t, m, range) = cookFromText(all)
        return r.copy(tempF = t, minutes = m, timeRange = range)
    }

    private val tempRe = Regex("""(\d{2,3}(?:\.\d)?)\s*(?:°|º|˚|degrees?)?\s*([FC])(?:ahrenheit|elsius)?\b""", RegexOption.IGNORE_CASE)
    private val notTheBath = Regex("""\b(sear|rest|chill|refrigerat|marinat|brine|ice bath|oven|broil|grill|pan|skillet|fry|thaw|defrost)""", RegexOption.IGNORE_CASE)
    private val timeRe = Regex(
        """(\d+(?:\.\d+)?)\s*(?:(?:to|-|–|—|or)\s*(\d+(?:\.\d+)?)\s*)?(hours?|hrs?|minutes?|mins?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val sousVideWords = Regex("""sous.?vide|water bath|precision cooker|circulator|anova|immersion""", RegexOption.IGNORE_CASE)

    /** Pattern-based fallback: prefers numbers in sentences that mention the water bath. */
    fun cookFromText(text: String): Triple<Double?, Int?, String> {
        val sentences = text.split(Regex("""(?<=[.!?])\s+|\n"""))
        val ordered = sentences.filter { sousVideWords.containsMatchIn(it) } + sentences
        fun tempIn(s: String) = tempRe.findAll(s).map {
            val v = it.groupValues[1].toDouble()
            if (it.groupValues[2].equals("C", true)) v * 9 / 5 + 32 else v
        }.firstOrNull { it in 100.0..197.0 }
        val sentence = ordered.firstOrNull { tempIn(it) != null }
        val tempF = sentence?.let { tempIn(it) }?.let { (it * 2).roundToInt() / 2.0 }
        val timeMatch = (listOfNotNull(sentence) + ordered.filterNot { notTheBath.containsMatchIn(it) }).firstNotNullOfOrNull { s ->
            timeRe.findAll(s).firstOrNull { m ->
                val hi = (m.groupValues[2].ifBlank { m.groupValues[1] }).toDouble()
                val mins = if (m.groupValues[3].startsWith("h", true)) hi * 60 else hi
                mins >= 20
            }
        }
        val minutes = timeMatch?.let { m ->
            val lo = m.groupValues[1].toDouble()
            val hi = m.groupValues[2].ifBlank { m.groupValues[1] }.toDouble()
            val f = if (m.groupValues[3].startsWith("h", true)) 60 else 1
            (((lo + hi) / 2) * f).roundToInt().coerceIn(1, 5940)
        }
        return Triple(tempF, minutes, timeMatch?.value?.trim() ?: "")
    }

    // ---------------------------------------------------------------- web search

    /** Asks Gemini (with Google Search) for real recipes, then keeps only links that actually open. */
    suspend fun findOnline(query: String): Result<List<FoundRecipe>> = runCatching {
        val answer = Gemini.prompt(
            """
            Search the web for real sous vide recipes matching: "$query".
            Pick up to 8 recipes from reputable cooking sites or well-known food blogs (for example Serious Eats,
            ChefSteps, Anova, America's Test Kitchen, Food & Wine, Bon Appétit, NYT Cooking, Food52, Simply Recipes).
            Only include pages you actually found in the search results, each with its exact, full URL to the recipe page.
            Reply with only a JSON array, no other text:
            [{"title":"","site":"","url":"","tempF":number or null,"time":"e.g. 1–4 h"}]
            """.trimIndent(),
            search = true,
        )
        val arr = JSONArray(Gemini.jsonIn(answer, array = true) ?: error("Search didn't return any recipes. Try other words."))
        val found = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            FoundRecipe(
                o.optString("title").ifBlank { "Recipe" }, o.optString("site").ifBlank { siteOf(url) }, url,
                if (o.isNull("tempF")) null else o.optDouble("tempF").takeIf { it in 77.0..197.0 },
                o.optString("time"),
            )
        }.distinctBy { it.url }
        val live = coroutineScope { found.map { async(Dispatchers.IO) { it.takeIf { r -> opens(r.url) } } }.awaitAll() }.filterNotNull()
        if (live.isEmpty()) error("Couldn't find working recipe links for that. Try other words.")
        live
    }

    private fun opens(url: String): Boolean = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Range", "bytes=0-2047").build()
        http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build().newCall(req).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    // ---------------------------------------------------------------- images

    private val images = LruCache<String, Bitmap>(32)
    @Volatile private var diskDir: File? = null

    fun init(ctx: Context) {
        diskDir = File(ctx.cacheDir, "recipe_imgs").apply { mkdirs() }
    }

    private fun diskFile(url: String): File? {
        val dir = diskDir ?: return null
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, "$hash.jpg")
    }

    fun loadBitmap(url: String): Bitmap? {
        images.get(url)?.let { return it }
        val cached = diskFile(url)
        if (cached != null && cached.exists() && cached.length() > 0) {
            BitmapFactory.decodeFile(cached.absolutePath)?.let {
                cached.setLastModified(System.currentTimeMillis())
                images.put(url, it)
                return it
            }
        }
        val bytes = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute()
            .use { if (it.isSuccessful) it.body?.bytes() else null } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1200) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        if (bmp != null) {
            images.put(url, bmp)
            runCatching {
                if (cached != null) {
                    FileOutputStream(cached).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    val files = diskDir?.listFiles()
                    if (files != null && files.size > 80) {
                        files.sortedBy { it.lastModified() }.take(files.size - 80).forEach { it.delete() }
                    }
                }
            }
        }
        return bmp
    }
}
