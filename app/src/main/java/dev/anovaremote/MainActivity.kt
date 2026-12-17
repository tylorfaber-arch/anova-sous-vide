package dev.anovaremote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A recipe link shared into the app, waiting for the Home screen to import it. */
object Incoming {
    val url = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookService.ensureChannels(this)
        if (savedInstanceState == null) handleShare(intent)
        setContent { AppTheme { App() } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEND) return
        Importer.urlIn(intent.getStringExtra(android.content.Intent.EXTRA_TEXT))?.let { Incoming.url.value = it }
    }

    override fun onStart() {
        super.onStart()
        Anova.uiVisible = true
        Prefs.token(this)?.let { Anova.connect(it) }
    }

    override fun onStop() {
        super.onStop()
        Anova.uiVisible = false
        if (!isChangingConfigurations && !CookService.running) Anova.disconnect()
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(
            primary = Color(0xFF66D9C8),
            onPrimary = Color(0xFF003730),
            primaryContainer = Color(0xFF005046),
            onPrimaryContainer = Color(0xFF84F6E4),
            secondary = Color(0xFFFFB68B),
            secondaryContainer = Color(0xFF53331D),
        )
        else -> lightColorScheme(
            primary = Color(0xFF0F6B5E),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFC9F2EA),
            onPrimaryContainer = Color(0xFF00201B),
            secondary = Color(0xFF8B4A1E),
            secondaryContainer = Color(0xFFFFDBC7),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var token by remember { mutableStateOf(Prefs.token(ctx)) }
    AskForNotifications()
    UpdatePrompt()
    if (token == null) {
        SetupScreen { new ->
            Prefs.setToken(ctx, new)
            token = new
            Anova.connect(new)
        }
    } else {
        Home(onChangeToken = {
            Anova.disconnect()
            Prefs.setToken(ctx, null)
            token = null
        })
    }
}

@Composable
fun AskForNotifications() {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

// ------------------------------------------------------------------------------------ setup

@Composable
fun SetupScreen(onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val valid = text.trim().startsWith("anova-") && text.trim().length > 20
    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Connect your cooker", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "This app uses a personal access token from your Anova account. You only do this once.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "1. Open the Anova Oven app and sign in.\n" +
                        "2. Go to More → Developer → Personal Access Tokens.\n" +
                        "3. Create a token and copy it.\n" +
                        "4. Paste it below.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Token (starts with anova-)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { clipboard.getText()?.text?.let { text = it.trim() } }) { Text("Paste") }
                Button(onClick = { onSave(text.trim()) }, enabled = valid) { Text("Connect") }
            }
            Text(
                "The token is stored only on this phone and is sent only to Anova.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------------------------ home

enum class Tab(val label: String, val iconRes: Int) {
    Cook("Cook", R.drawable.ic_tab_cook),
    Recipes("Recipes", R.drawable.ic_tab_recipes),
    History("History", R.drawable.ic_tab_history),
    Ask("Ask AI", R.drawable.ic_tab_ai),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Home(onChangeToken: () -> Unit) {
    val s by Anova.state.collectAsStateWithLifecycle()
    val chat by Store.chat.collectAsStateWithLifecycle()
    val history by Store.history.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(Tab.Cook) }
    var recipe by remember { mutableStateOf<Recipe?>(null) }
    var chosen by remember { mutableStateOf<Preset?>(null) }
    var adjusting by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var confirmClearChat by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val incoming by Incoming.url.collectAsStateWithLifecycle()

    LaunchedEffect(s.cooking) {
        if (s.cooking) CookService.start(ctx)
        while (s.cooking) {
            delay(1000)
            now = System.currentTimeMillis()
        }
        now = System.currentTimeMillis()
    }

    fun act(success: String, block: suspend () -> String?) {
        scope.launch {
            busy = true
            val err = block()
            busy = false
            snack.showSnackbar(err ?: success)
        }
    }

    fun showMsg(msg: String) {
        scope.launch { snack.showSnackbar(msg) }
    }

    fun importRecipe(url: String) {
        Store.findBySource(url)?.let { tab = Tab.Recipes; recipe = it; return }
        scope.launch {
            importing = true
            Importer.import(url)
                .onSuccess { r ->
                    val saved = Store.saveRecipe(r)
                    tab = Tab.Recipes; recipe = saved; settings = false
                    if (saved.tempF == null) snack.showSnackbar("Imported. Couldn't find the temperature; tap Edit to set it.")
                }
                .onFailure { snack.showSnackbar(it.message ?: "Couldn't import that recipe") }
            importing = false
        }
    }

    LaunchedEffect(incoming) {
        incoming?.let { Incoming.url.value = null; importRecipe(it) }
    }

    if (settings) {
        SettingsScreen(onBack = { settings = false }, onChangeToken = onChangeToken)
        return
    }

    BackHandler(enabled = recipe != null) { recipe = null }
    BackHandler(enabled = recipe == null && tab != Tab.Cook) { tab = Tab.Cook }

    val other = if (s.unit == "F") "C" else "F"
    val canCook = s.hasCooker && !busy
    val activeCookName = history.firstOrNull { it.endedAt == null }?.name?.takeIf { s.cooking }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = recipe?.name ?: if (tab == Tab.Cook) (s.cookerName ?: "Sous Vide") else tab.label
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (tab == Tab.Cook && s.hasCooker) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.size(8.dp).clip(CircleShape).background(
                                    if (s.online && s.conn == Conn.Connected) Color(0xFF2E7D32)
                                    else MaterialTheme.colorScheme.outline
                                )
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (recipe != null) {
                        IconButton(onClick = { recipe = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
                actions = {
                    if (tab == Tab.Ask && chat.isNotEmpty()) {
                        TextButton(onClick = { confirmClearChat = true }) { Text("Clear") }
                    }
                    TextButton(
                        onClick = { act("Switched to °$other") { Anova.setUnit(other) } },
                        enabled = s.hasCooker && !busy,
                    ) { Text("°${s.unit}") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Switch to °$other") },
                            enabled = s.hasCooker,
                            onClick = { menu = false; act("Switched to °$other") { Anova.setUnit(other) } },
                        )
                        DropdownMenuItem(text = { Text("Settings") }, onClick = { menu = false; settings = true })
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t; recipe = null },
                        icon = { Icon(painterResource(t.iconRes), null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            if (s.cooking && tab != Tab.Cook) {
                MiniCookBar(s, now, activeCookName) { tab = Tab.Cook; recipe = null }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.Cook -> CookTab(
                        s = s,
                        now = now,
                        busy = busy,
                        canCook = canCook,
                        onCook = { chosen = it },
                        onAdjust = { adjusting = true },
                        onQuickExtend = { addMin ->
                            val curTempC = s.setpointC ?: return@CookTab
                            val targetInUnit = cToUnit(curTempC, s.unit)
                            val baseSec = if (s.timerStartedAtMs != null && !s.timerDone(now)) {
                                s.remainingSec(now) ?: 0
                            } else if (s.timerDone(now)) {
                                0
                            } else {
                                s.timerInitialSec
                            }
                            val newSec = (baseSec + addMin * 60).coerceIn(60, 5940 * 60)
                            act("Added ${fmtLength(addMin)}") {
                                Store.adjustOpenCook(curTempC, newSec)
                                Anova.startCook(targetInUnit, s.unit, newSec)
                            }
                        },
                        onStop = { confirmStop = true },
                        onChangeToken = onChangeToken,
                    )
                    Tab.Recipes -> recipe?.let { r ->
                        RecipeDetail(
                            r, s.unit, canCook,
                            onCook = { chosen = r.asPreset() },
                            onChanged = { recipe = it },
                            onDeleted = { recipe = null },
                        )
                    } ?: RecipesTab(s.unit, onOpen = { recipe = it }, onImport = ::importRecipe, onSettings = { settings = true })
                    Tab.History -> HistoryTab(
                        unit = s.unit,
                        canCook = canCook,
                        onCook = { chosen = it },
                        onSavedPreset = { showMsg("Saved \"${it.name}\" to My presets") },
                    )
                    Tab.Ask -> AskTab(s, canCook, onCook = { chosen = it }, onSettings = { settings = true })
                }
            }
        }
    }

    chosen?.let { p ->
        StartDialog(
            preset = p,
            unit = s.unit,
            replacing = s.cooking,
            onDismiss = { chosen = null },
            onStart = { temp, secs, name, save, note, autoStop ->
                chosen = null
                if (save) {
                    val tempF = if (s.unit == "F") temp else temp * 9 / 5 + 32
                    val noteText = note.ifBlank { fmtLength(secs / 60) }
                    Store.savePreset(Preset(name, noteText, tempF, secs / 60, id = p.id))
                }
                Store.setAutoStop(autoStop)
                act("Cook started: $name") {
                    Store.setPending(name)
                    Anova.startCook(temp, s.unit, secs)
                }
            },
        )
    }

    if (adjusting && s.cooking && s.setpointC != null) {
        val remMin = if (s.timerStartedAtMs != null && !s.timerDone(now)) {
            ceil((s.remainingSec(now) ?: 60) / 60.0).toInt().coerceAtLeast(1)
        } else if (s.timerDone(now)) {
            15
        } else {
            (s.timerInitialSec / 60).coerceAtLeast(1)
        }
        val curAutoStop by Store.autoStop.collectAsStateWithLifecycle()
        AdjustCookDialog(
            currentTempC = s.setpointC!!,
            currentMinutes = remMin,
            timerRunning = s.timerStartedAtMs != null && !s.timerDone(now),
            currentAutoStop = curAutoStop,
            unit = s.unit,
            onDismiss = { adjusting = false },
            onApply = { newTemp, newSecs, newAutoStop, cookChanged ->
                adjusting = false
                Store.setAutoStop(newAutoStop)
                if (cookChanged) {
                    val newTempC = if (s.unit == "C") newTemp else fToC(newTemp)
                    act("Updated cook to ${String.format(Locale.US, "%.1f", newTemp).removeSuffix(".0")}°${s.unit} · ${fmtLength(newSecs / 60)}") {
                        Store.adjustOpenCook(newTempC, newSecs)
                        Anova.startCook(newTemp, s.unit, newSecs)
                    }
                } else {
                    showMsg(if (newAutoStop) "Cooker will stop when timer ends" else "Cooker will hold temp when timer ends")
                }
            },
        )
    }

    if (importing) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Importing recipe…") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 16.dp))
                    Text("Reading the page and finding the temperature and time.")
                }
            },
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop cooking?") },
            text = { Text("The cooker will stop heating and circulating the water.") },
            confirmButton = {
                Button(
                    onClick = { confirmStop = false; act("Stopped") { Anova.stopCook() } },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Stop") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep cooking") } },
        )
    }

    if (confirmClearChat) {
        AlertDialog(
            onDismissRequest = { confirmClearChat = false },
            title = { Text("Clear AI chat?") },
            text = { Text("This removes your current conversation history.") },
            confirmButton = {
                TextButton(onClick = { Store.clearChat(); confirmClearChat = false }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClearChat = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun MiniCookBar(s: CookerState, now: Long, dishName: String?, onClick: () -> Unit) {
    val palette = phasePalette(s, now)
    Surface(
        color = palette.container,
        contentColor = palette.onContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(palette.accent))
            Column(Modifier.weight(1f)) {
                Text(
                    dishName?.takeIf { it != "Sous vide cook" } ?: palette.badge,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${fmtTemp(s.waterC, s.unit)} · ${statusLine(s, now)}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("Cook →", style = MaterialTheme.typography.labelMedium, color = palette.accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ------------------------------------------------------------------------------------ dialogs & steppers

private val QUICK_MINUTES = listOf(30, 45, 60, 90, 120, 180, 240, 720, 1440)

@Composable
fun TempAndTimeControls(
    unit: String,
    temp: String,
    onTemp: (String) -> Unit,
    hours: String,
    onHours: (String) -> Unit,
    mins: String,
    onMins: (String) -> Unit,
    tempOk: Boolean,
    timeOk: Boolean,
    lo: Double,
    hi: Double,
    quickLabel: String = "Quick duration",
) {
    val step = if (unit == "F") 1.0 else 0.5
    fun nudgeTemp(delta: Double) {
        val base = temp.toDoubleOrNull() ?: if (unit == "F") 135.0 else 57.0
        val next = ((base + delta) * 2).roundToInt() / 2.0
        val clamped = next.coerceIn(lo, hi)
        onTemp(String.format(Locale.US, "%.1f", clamped).removeSuffix(".0"))
    }
    val curTotal = (hours.ifBlank { "0" }.toIntOrNull() ?: 0) * 60 + (mins.ifBlank { "0" }.toIntOrNull() ?: 0)
    fun setTotalMinutes(total: Int) {
        val c = total.coerceIn(5, 5940)
        onHours((c / 60).toString())
        onMins((c % 60).toString())
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { nudgeTemp(-step) },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(48.dp),
            ) { Text("−", style = MaterialTheme.typography.titleLarge) }
            OutlinedTextField(
                value = temp,
                onValueChange = onTemp,
                label = { Text("Temp (°$unit)") },
                isError = !tempOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { nudgeTemp(step) },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(48.dp),
            ) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
        if (!tempOk) {
            Text(
                "Between ${lo.toInt()} and ${hi.toInt()}°$unit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Text(quickLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QUICK_MINUTES.forEach { qm ->
                FilterChip(
                    selected = curTotal == qm,
                    onClick = { setTotalMinutes(qm) },
                    label = { Text(fmtLength(qm)) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { setTotalMinutes((curTotal - 15).coerceAtLeast(5)) },
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text("-15m") }
            OutlinedTextField(
                value = hours, onValueChange = onHours, label = { Text("Hr") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = mins, onValueChange = onMins, label = { Text("Min") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { setTotalMinutes(curTotal + 15) },
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text("+15m") }
        }
    }
}

@Composable
fun StartDialog(
    preset: Preset,
    unit: String,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onStart: (temp: Double, seconds: Int, name: String, save: Boolean, note: String, autoStop: Boolean) -> Unit,
) {
    val start = if (unit == "F") preset.tempF else fToC(preset.tempF)
    var name by remember { mutableStateOf(preset.name) }
    var note by remember { mutableStateOf(preset.note) }
    var temp by remember { mutableStateOf(String.format(Locale.US, "%.1f", start).removeSuffix(".0")) }
    var hours by remember { mutableStateOf((preset.minutes / 60).toString()) }
    var mins by remember { mutableStateOf((preset.minutes % 60).toString()) }
    var save by remember { mutableStateOf(false) }
    var autoStop by remember { mutableStateOf(Store.defaultAutoStop) }

    val (lo, hi) = if (unit == "F") 77.0 to 197.0 else 25.0 to 92.0
    val t = temp.toDoubleOrNull()
    val h = hours.ifBlank { "0" }.toIntOrNull()
    val m = mins.ifBlank { "0" }.toIntOrNull()
    val tempOk = t != null && t in lo..hi
    val timeOk = h != null && m != null && h in 0..99 && m in 0..59 && h * 60 + m > 0
    val nameOk = name.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start a cook") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") },
                    singleLine = true, isError = !nameOk, modifier = Modifier.fillMaxWidth(),
                )
                TempAndTimeControls(
                    unit = unit, temp = temp, onTemp = { temp = it },
                    hours = hours, onHours = { hours = it }, mins = mins, onMins = { mins = it },
                    tempOk = tempOk, timeOk = timeOk, lo = lo, hi = hi,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { autoStop = !autoStop },
                ) {
                    Checkbox(checked = autoStop, onCheckedChange = { autoStop = it })
                    Column {
                        Text("Stop cooker when timer finishes", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Turns off heat instead of holding temperature",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { save = !save },
                ) {
                    Checkbox(checked = save, onCheckedChange = { save = it })
                    Text(if (preset.id.isBlank()) "Save to My presets" else "Update saved preset")
                }
                if (save) {
                    OutlinedTextField(
                        value = note, onValueChange = { note = it },
                        label = { Text("Preset note (optional)") },
                        placeholder = { Text("e.g. Medium-rare, 1.5\" thick") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "The timer starts automatically once the water reaches temperature.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (replacing) {
                    Text(
                        "This replaces the cook that's running now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStart(t!!, h!! * 3600 + m!! * 60, name.trim(), save, note.trim(), autoStop) },
                enabled = tempOk && timeOk && nameOk,
            ) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AdjustCookDialog(
    currentTempC: Double,
    currentMinutes: Int,
    timerRunning: Boolean,
    currentAutoStop: Boolean,
    unit: String,
    onDismiss: () -> Unit,
    onApply: (temp: Double, seconds: Int, autoStop: Boolean, cookChanged: Boolean) -> Unit,
) {
    val start = cToUnit(currentTempC, unit)
    val initialTempStr = remember(start) { String.format(Locale.US, "%.1f", start).removeSuffix(".0") }
    var temp by remember { mutableStateOf(initialTempStr) }
    var hours by remember { mutableStateOf((currentMinutes / 60).toString()) }
    var mins by remember { mutableStateOf((currentMinutes % 60).toString()) }
    var autoStop by remember { mutableStateOf(currentAutoStop) }

    val (lo, hi) = if (unit == "F") 77.0 to 197.0 else 25.0 to 92.0
    val t = temp.toDoubleOrNull()
    val h = hours.ifBlank { "0" }.toIntOrNull()
    val m = mins.ifBlank { "0" }.toIntOrNull()
    val tempOk = t != null && t in lo..hi
    val timeOk = h != null && m != null && h in 0..99 && m in 0..59 && h * 60 + m > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust running cook") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TempAndTimeControls(
                    unit = unit, temp = temp, onTemp = { temp = it },
                    hours = hours, onHours = { hours = it }, mins = mins, onMins = { mins = it },
                    tempOk = tempOk, timeOk = timeOk, lo = lo, hi = hi,
                    quickLabel = if (timerRunning) "Remaining time" else "Cook timer",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { autoStop = !autoStop },
                ) {
                    Checkbox(checked = autoStop, onCheckedChange = { autoStop = it })
                    Column {
                        Text("Stop cooker when timer finishes", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Turns off heat instead of holding temperature",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (timerRunning) "Updates target temperature and remaining countdown without stopping the bath."
                    else "Updates target temperature and timer in place.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val newTotalMin = h!! * 60 + m!!
                    val cookChanged = temp.trim() != initialTempStr || newTotalMin != currentMinutes
                    onApply(t!!, newTotalMin * 60, autoStop, cookChanged)
                },
                enabled = tempOk && timeOk,
            ) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
