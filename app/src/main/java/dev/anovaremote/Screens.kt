package dev.anovaremote

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==================================================================================== Cook tab

@Composable
fun CookTab(s: CookerState, busy: Boolean, canCook: Boolean, onCook: (Preset) -> Unit, onStop: () -> Unit) {
    val saved by Store.presets.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var deleting by remember { mutableStateOf<Preset?>(null) }
    LaunchedEffect(Unit) {
        while (true) { delay(1000); now = System.currentTimeMillis() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            StatusCard(s, now, busy, onStop = onStop, onRetry = { Anova.retry() })
        }
        if (saved.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("My presets") }
            items(saved, key = { it.id }) { p ->
                PresetCard(p, s.unit, canCook, onDelete = { deleting = p }) { onCook(p) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(if (s.cooking) "Start something else" else "Quick start")
        }
        items(PRESETS) { p -> PresetCard(p, s.unit, canCook) { onCook(p) } }
        item { CustomCard(canCook) { onCook(Preset("Custom cook", "", 135.0, 60)) } }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${p.name}\"?") },
            confirmButton = { TextButton(onClick = { Store.deletePreset(p.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun StatusCard(s: CookerState, now: Long, busy: Boolean, onStop: () -> Unit, onRetry: () -> Unit) {
    val open by Store.history.collectAsStateWithLifecycle()
    val name = open.firstOrNull { it.endedAt == null }?.name?.takeIf { s.cooking }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                statusLine(s, now),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (name != null) Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                fmtTemp(s.waterC, s.unit),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Water temperature",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (s.cooking) {
                Spacer(Modifier.height(4.dp))
                Text("Target ${fmtTemp(s.setpointC, s.unit, 0)}", style = MaterialTheme.typography.titleMedium)
                if (s.timerStartedAtMs == null && s.timerInitialSec > 0) {
                    Text(
                        "Timer: ${fmtLength(s.timerInitialSec / 60)} (starts at temperature)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (s.lowWater) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text("  Water is low. Top up the pot.", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            if (s.conn == Conn.Failed && !s.tokenRejected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.error ?: "Connection lost",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("Retry now") }
                }
            }
            if (s.cooking) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onStop,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text("Stop cooking", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
fun PresetCard(p: Preset, unit: String, enabled: Boolean, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    Card(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Box {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 24.dp))
                if (p.note.isNotBlank()) {
                    Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "${fmtTemp(fToC(p.tempF), unit, 0)} · ${fmtLength(p.minutes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.Close, "Delete preset", Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun CustomCard(enabled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(Icons.Default.Add, null)
            Text("Custom", style = MaterialTheme.typography.titleMedium)
            Text("Pick your own", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ==================================================================================== Recipes tab

@Composable
fun RecipesTab(unit: String, onOpen: (Recipe) -> Unit) {
    var cat by remember { mutableStateOf("All") }
    val list = if (cat == "All") RECIPES else RECIPES.filter { it.category == cat }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CATEGORIES.forEach { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(list, key = { it.name }) { r ->
                Card(onClick = { onOpen(r) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            r.summary, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        )
                        Text(
                            "${fmtTemp(fToC(r.tempF), unit, 0)} · ${r.timeRange} · ${r.category}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecipeDetail(r: Recipe, unit: String, canCook: Boolean, onCook: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = {}, label = { Text(fmtTemp(fToC(r.tempF), unit, 0)) })
            AssistChip(onClick = {}, label = { Text(r.timeRange) })
            AssistChip(onClick = {}, label = { Text(r.category) })
        }
        Text(r.summary, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onCook, enabled = canCook, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Cook this: ${fmtTemp(fToC(r.tempF), unit, 0)} for ${fmtLength(r.minutes)}")
        }
        SectionTitle("Ingredients")
        r.ingredients.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
        SectionTitle("Steps")
        r.steps.forEachIndexed { i, step ->
            Row {
                Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 24.dp))
                Text(step, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ==================================================================================== History tab

private val dateFmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)

@Composable
fun HistoryTab(unit: String, canCook: Boolean, onCook: (Preset) -> Unit) {
    val history by Store.history.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CookEntry?>(null) }
    if (history.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No cooks yet", style = MaterialTheme.typography.titleMedium)
            Text(
                "Cooks you start from this app show up here so you can rate them and repeat the good ones.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(history, key = { it.id }) { e ->
            Card(onClick = { editing = e }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (e.rating > 0) Stars(e.rating, size = 16)
                    }
                    Text(dateFmt.format(Date(e.startedAt)), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val ran = e.endedAt?.let { "ran ${fmtLength(((it - e.startedAt) / 60_000).toInt())}" } ?: "in progress"
                    Text("${fmtTemp(e.tempC, unit, 0)} · $ran", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                }
            }
        }
    }
    editing?.let { e ->
        var rating by remember(e.id) { mutableStateOf(e.rating) }
        var note by remember(e.id) { mutableStateOf(e.note) }
        var confirmDelete by remember(e.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(e.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${fmtTemp(e.tempC, unit, 0)} · timer ${fmtLength(e.timerSec / 60)}")
                    Text("How did it turn out?", style = MaterialTheme.typography.labelLarge)
                    Stars(rating, size = 32) { rating = if (rating == it) 0 else it }
                    OutlinedTextField(
                        value = note, onValueChange = { note = it }, label = { Text("Notes") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                editing = null
                                onCook(Preset(e.name, "", cToUnit(e.tempC, "F"), (e.timerSec / 60).coerceAtLeast(1)))
                            },
                            enabled = canCook,
                        ) { Text("Cook again") }
                        OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { Store.updateEntry(e.copy(rating = rating, note = note.trim())); editing = null }) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete this cook from history?") },
                confirmButton = {
                    TextButton(onClick = { Store.deleteEntry(e.id); confirmDelete = false; editing = null }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
fun Stars(rating: Int, size: Int, onPick: ((Int) -> Unit)? = null) {
    Row {
        for (i in 1..5) {
            val on = i <= rating
            Icon(
                Icons.Default.Star, "$i stars",
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(size.dp).let { m -> if (onPick != null) m.clickable { onPick(i) } else m },
            )
        }
    }
}

// ==================================================================================== Ask AI tab

@Composable
fun AskTab(
    chat: SnapshotStateList<ChatMsg>,
    unit: String,
    canCook: Boolean,
    onCook: (Preset) -> Unit,
    onSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var thinking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var photoMenu by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { photo = Gemini.loadImage(ctx, it) }
    }
    val snap = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        bmp?.let { photo = Gemini.compress(it) }
    }

    if (Store.geminiKey.isBlank()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ask a sous vide expert", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Ask anything (\"how long for a 2-inch pork chop?\") or snap a photo of your food and get " +
                    "the right temperature and time, with a button to start it.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "This uses Google's Gemini. You need a free API key from Google AI Studio. " +
                    "Your Gemini app subscription doesn't include one, but the free key is enough for this.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onSettings) { Text("Add API key") }
        }
        return
    }

    LaunchedEffect(chat.size, thinking) {
        val count = chat.size + if (thinking) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    fun send() {
        val msg = ChatMsg(true, input.trim(), photo)
        if (msg.text.isBlank() && msg.image == null) return
        chat.add(msg)
        input = ""; photo = null; error = null; thinking = true
        scope.launch {
            Gemini.ask(Store.geminiKey, Store.geminiModel, chat.toList())
                .onSuccess { chat.add(it) }
                .onFailure { error = it.message ?: "Something went wrong" }
            thinking = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chat.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Try asking:", style = MaterialTheme.typography.titleSmall)
                        listOf(
                            "How long for a 2-inch thick pork chop?",
                            "Can I cook a steak straight from frozen?",
                            "What's the best temp for chicken thighs?",
                        ).forEach { q -> AssistChip(onClick = { input = q }, label = { Text(q) }) }
                        Text("Or tap + to send a photo of your food.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            itemsIndexed(chat) { _, m -> Bubble(m, unit, canCook, onCook) }
            if (thinking) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        HorizontalDivider()
        photo?.let { bytes ->
            val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            if (bmp != null) {
                Row(Modifier.padding(start = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(bmp, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)))
                    TextButton(onClick = { photo = null }) { Text("Remove photo") }
                }
            }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconButton(onClick = { photoMenu = true }, enabled = !thinking) { Icon(Icons.Default.AddCircle, "Add photo") }
                DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }) {
                    DropdownMenuItem(text = { Text("Take photo") }, onClick = { photoMenu = false; snap.launch(null) })
                    DropdownMenuItem(text = { Text("Choose photo") }, onClick = {
                        photoMenu = false
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                }
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Ask about a cook…") },
                modifier = Modifier.weight(1f).heightIn(max = 140.dp),
            )
            IconButton(onClick = { send() }, enabled = !thinking && (input.isNotBlank() || photo != null)) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send")
            }
        }
    }
}

@Composable
fun Bubble(m: ChatMsg, unit: String, canCook: Boolean, onCook: (Preset) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (m.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                m.image?.let { bytes ->
                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                    if (bmp != null) {
                        Image(bmp, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp)))
                    }
                }
                if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodyMedium)
                m.cook?.let { c ->
                    Button(onClick = { onCook(c) }, enabled = canCook) {
                        Text("Start: ${fmtTemp(fToC(c.tempF), unit, 0)} · ${fmtLength(c.minutes)}")
                    }
                }
            }
        }
    }
}

// ==================================================================================== Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onChangeToken: () -> Unit) {
    val uri = LocalUriHandler.current
    var key by remember { mutableStateOf(Store.geminiKey) }
    var model by remember { mutableStateOf(Store.geminiModel) }
    var saved by remember { mutableStateOf(false) }
    var confirmToken by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("AI assistant (Gemini)")
            Text(
                "1. Open Google AI Studio and sign in with your Google account.\n" +
                    "2. Tap \"Create API key\" and copy it.\n" +
                    "3. Paste it here. The free tier is plenty for cooking questions.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { uri.openUri("https://aistudio.google.com/apikey") }) { Text("Open Google AI Studio") }
            OutlinedTextField(
                value = key, onValueChange = { key = it; saved = false }, label = { Text("Gemini API key") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model, onValueChange = { model = it; saved = false }, label = { Text("Model") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Default: ${Store.DEFAULT_MODEL}") },
            )
            Button(onClick = { Store.geminiKey = key; Store.geminiModel = model; saved = true }) {
                Text(if (saved) "Saved" else "Save")
            }
            Text(
                "The key is stored only on this phone and sent only to Google.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle("Anova")
            OutlinedButton(onClick = { confirmToken = true }) { Text("Change Anova token") }
        }
    }
    if (confirmToken) {
        AlertDialog(
            onDismissRequest = { confirmToken = false },
            title = { Text("Change Anova token?") },
            text = { Text("You'll need to paste a new token to reconnect.") },
            confirmButton = { TextButton(onClick = { confirmToken = false; onBack(); onChangeToken() }) { Text("Change") } },
            dismissButton = { TextButton(onClick = { confirmToken = false }) { Text("Cancel") } },
        )
    }
}
