package dev.anovaremote

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val EDITABLE_CATEGORIES = CATEGORIES.filter { it != "All" && it != "Mine" }

@Composable
fun NetImage(url: String, category: String, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) { runCatching { Importer.loadBitmap(url)?.asImageBitmap() }.getOrNull() }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bmp
        if (loaded != null) {
            Image(loaded, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                category.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// ==================================================================================== Recipes tab

@Composable
fun RecipesTab(unit: String, onOpen: (Recipe) -> Unit, onImport: (String) -> Unit, onSettings: () -> Unit) {
    val mine by Store.myRecipes.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var cat by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<FoundRecipe>?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var showImport by remember { mutableStateOf(false) }

    fun searchOnline() {
        val q = query.trim()
        if (q.isBlank() || searching) return
        searching = true; searchError = null; results = null
        scope.launch {
            Importer.findOnline(q).onSuccess { results = it }.onFailure { searchError = it.message }
            searching = false
        }
    }

    val q = query.trim().lowercase()
    val all = mine + RECIPES
    val local = all.filter { r ->
        (cat == "All" || (cat == "Mine" && r.imported) || r.category == cat) &&
            (q.isBlank() || r.name.lowercase().contains(q) || r.ingredients.any { it.lowercase().contains(q) })
    }

    Column(Modifier.fillMaxSize()) {
        // Pinned search bar & category filter chips so they never scroll out of reach
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; if (it.isBlank()) { results = null; searchError = null } },
                    placeholder = { Text("Search recipes or ingredients…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = ""; results = null; searchError = null }) {
                            Icon(Icons.Default.Close, "Clear")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (Gemini.available) searchOnline() }),
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = { showImport = true },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, "Import from link", tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CATEGORIES.forEach { c ->
                    val label = if (c == "Mine" && mine.isNotEmpty()) "Mine (${mine.size})" else c
                    FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(label) })
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (query.isNotBlank()) {
                item {
                    if (Gemini.available) {
                        OutlinedButton(onClick = { searchOnline() }, enabled = !searching, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                            Text("  Find \"${query.trim()}\" recipes online")
                        }
                    } else {
                        TextButton(onClick = onSettings) { Text("Add a Gemini key in Settings to search online") }
                    }
                }
            }
            if (searching) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Searching the web…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            searchError?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            results?.let { found ->
                item { SectionTitle("Online results") }
                items(found, key = { "web:" + it.url }) { f ->
                    Card(
                        onClick = { onImport(f.url) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(f.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(f.site, f.tempF?.let { fmtTemp(fToC(it), unit, 0) }, f.time.ifBlank { null })
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text("Tap to import", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { SectionTitle("Saved & built-in") }
            }
            if (local.isEmpty()) {
                item {
                    Text(
                        if (cat == "Mine") "No imported recipes yet. In your browser, tap Share on a recipe page and pick Sous Vide, or tap + above to paste a link."
                        else "No matching recipes locally.${if (query.isNotBlank() && Gemini.available) " Tap above to search online." else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            items(local, key = { it.key }) { r ->
                Card(
                    onClick = { onOpen(r) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (r.imageUrl != null) {
                            NetImage(
                                r.imageUrl,
                                r.category,
                                Modifier.size(96.dp).clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)),
                            )
                        }
                        Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (r.summary.isNotBlank()) {
                                Text(
                                    r.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                listOfNotNull(r.tempLabel(unit), r.timeRange.ifBlank { null }, r.site ?: r.category).joinToString(" · "),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showImport) {
        val clipboard = LocalClipboardManager.current
        var link by remember { mutableStateOf(Importer.urlIn(clipboard.getText()?.text) ?: "") }
        val url = Importer.urlIn(link)
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text("Import a recipe") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Paste a link to any recipe page.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = link, onValueChange = { link = it }, label = { Text("Recipe link") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Text(
                        "Tip: in your browser, tap Share on a recipe and pick Sous Vide.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showImport = false; onImport(url!!) }, enabled = url != null) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImport = false }) { Text("Cancel") } },
        )
    }
}

// ==================================================================================== Recipe page

@Composable
fun RecipeDetail(
    r: Recipe,
    unit: String,
    canCook: Boolean,
    onCook: () -> Unit,
    onChanged: (Recipe) -> Unit,
    onDeleted: () -> Unit,
) {
    val uri = LocalUriHandler.current
    val view = LocalView.current
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var keepAwake by rememberSaveable { mutableStateOf(false) }
    val checkedIngredients = remember(r.key) { mutableStateListOf<Int>() }
    var activeStep by remember(r.key) { mutableIntStateOf(-1) }

    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        r.imageUrl?.let {
            NetImage(it, r.category, Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(18.dp)))
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(onClick = { if (r.imported) editing = true }, label = { Text(r.tempLabel(unit)) })
            if (r.timeRange.isNotBlank()) {
                AssistChip(onClick = { if (r.imported) editing = true }, label = { Text(r.timeRange) })
            }
            AssistChip(onClick = { if (r.imported) editing = true }, label = { Text(r.category) })
            FilterChip(
                selected = keepAwake,
                onClick = { keepAwake = !keepAwake },
                leadingIcon = { Icon(painterResource(R.drawable.ic_screen_awake), null, Modifier.size(16.dp)) },
                label = { Text(if (keepAwake) "Screen stays on" else "Keep screen on") },
            )
        }
        if (r.summary.isNotBlank()) Text(r.summary, style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onCook,
            enabled = canCook,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                if (r.tempF != null && r.minutes != null) "Cook this · ${r.tempLabel(unit)} for ${fmtLength(r.minutes)}"
                else "Cook this (set temp and time)",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (r.imported) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { r.sourceUrl?.let { uri.openUri(it) } }) { Text("View on ${r.site ?: "site"}") }
                TextButton(onClick = { editing = true }) { Text("Edit") }
                TextButton(onClick = { deleting = true }) { Text("Delete") }
            }
        }
        if (r.ingredients.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                SectionTitle("Ingredients")
                if (checkedIngredients.isNotEmpty()) {
                    TextButton(onClick = { checkedIngredients.clear() }) { Text("Reset (${checkedIngredients.size})") }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                r.ingredients.forEachIndexed { idx, item ->
                    val done = idx in checkedIngredients
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (done) checkedIngredients.remove(idx) else checkedIngredients.add(idx)
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (done) {
                                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            item,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        if (r.steps.isNotEmpty()) {
            SectionTitle("Steps")
            Text(
                "Tap a step to mark your place.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            var n = 0
            r.steps.forEachIndexed { idx, step ->
                if (step.endsWith(":") && step.length < 60) {
                    Text(
                        step.removeSuffix(":"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    n++
                    val selected = activeStep == idx
                    Surface(
                        onClick = { activeStep = if (selected) -1 else idx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp)) {
                            Text(
                                "$n.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 26.dp),
                            )
                            Text(step, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        if (r.imported) {
            Text(
                "Imported from ${r.site}. All credit to the original author.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (editing) EditCookDialog(r, unit, onDismiss = { editing = false }) { updated ->
        editing = false
        onChanged(Store.saveRecipe(updated))
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete \"${r.name}\"?") },
            text = { Text("It's removed from My recipes. The original page isn't affected.") },
            confirmButton = { TextButton(onClick = { Store.deleteRecipe(r.id); deleting = false; onDeleted() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

/** Fix an imported recipe's name, category, temperature, and time. */
@Composable
fun EditCookDialog(r: Recipe, unit: String, onDismiss: () -> Unit, onSave: (Recipe) -> Unit) {
    val startTemp = r.tempF?.let { if (unit == "F") it else fToC(it) }
    var name by remember { mutableStateOf(r.name) }
    var category by remember { mutableStateOf(r.category.takeIf { it in EDITABLE_CATEGORIES } ?: "Other") }
    var temp by remember { mutableStateOf(startTemp?.let { String.format(Locale.US, "%.1f", it).removeSuffix(".0") } ?: "135") }
    var hours by remember { mutableStateOf(r.minutes?.let { (it / 60).toString() } ?: "1") }
    var mins by remember { mutableStateOf(r.minutes?.let { (it % 60).toString() } ?: "0") }
    val (lo, hi) = if (unit == "F") 77.0 to 197.0 else 25.0 to 92.0
    val t = temp.toDoubleOrNull()
    val h = hours.ifBlank { "0" }.toIntOrNull()
    val m = mins.ifBlank { "0" }.toIntOrNull()
    val tempOk = t != null && t in lo..hi
    val timeOk = h != null && m != null && h in 0..99 && m in 0..59 && h * 60 + m > 0
    val ok = name.isNotBlank() && tempOk && timeOk
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit recipe") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EDITABLE_CATEGORIES.forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                    }
                }
                TempAndTimeControls(
                    unit = unit, temp = temp, onTemp = { temp = it },
                    hours = hours, onHours = { hours = it }, mins = mins, onMins = { mins = it },
                    tempOk = tempOk, timeOk = timeOk, lo = lo, hi = hi,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val tempF = if (unit == "F") t!! else t!! * 9 / 5 + 32
                val total = h!! * 60 + m!!
                val range = if (r.minutes == total && r.timeRange.isNotBlank()) r.timeRange else fmtLength(total)
                onSave(r.copy(name = name.trim(), category = category, tempF = tempF, minutes = total, timeRange = range))
            }, enabled = ok) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
