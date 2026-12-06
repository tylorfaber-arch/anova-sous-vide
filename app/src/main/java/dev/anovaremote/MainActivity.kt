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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.util.Locale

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
        dark -> darkColorScheme()
        else -> lightColorScheme()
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
            Text("Connect your cooker", style = MaterialTheme.typography.headlineMedium)
            Text(
                "This app uses a personal access token from your Anova account. You only do this once.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "1. Open the Anova Oven app and sign in.\n" +
                    "2. Go to More → Developer → Personal Access Tokens.\n" +
                    "3. Create a token and copy it.\n" +
                    "4. Paste it below.",
                style = MaterialTheme.typography.bodyMedium,
            )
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

enum class Tab(val label: String, val icon: ImageVector) {
    Cook("Cook", Icons.Default.Home),
    Recipes("Recipes", Icons.AutoMirrored.Filled.List),
    History("History", Icons.Default.DateRange),
    Ask("Ask AI", Icons.Default.Face),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Home(onChangeToken: () -> Unit) {
    val s by Anova.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(Tab.Cook) }
    var recipe by remember { mutableStateOf<Recipe?>(null) }
    var chosen by remember { mutableStateOf<Preset?>(null) }
    var confirmStop by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val chat = remember { mutableStateListOf<ChatMsg>() }
    var importing by remember { mutableStateOf(false) }
    val incoming by Incoming.url.collectAsStateWithLifecycle()

    LaunchedEffect(s.cooking) { if (s.cooking) CookService.start(ctx) }

    fun act(success: String, block: suspend () -> String?) {
        scope.launch {
            busy = true
            val err = block()
            busy = false
            snack.showSnackbar(err ?: success)
        }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(recipe?.name ?: if (tab == Tab.Cook) (s.cookerName ?: "Sous Vide") else tab.label, maxLines = 1)
                },
                navigationIcon = {
                    if (recipe != null) {
                        IconButton(onClick = { recipe = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Use °$other") },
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
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            when (tab) {
                Tab.Cook -> CookTab(s, busy, canCook, onCook = { chosen = it }, onStop = { confirmStop = true })
                Tab.Recipes -> recipe?.let { r ->
                    RecipeDetail(
                        r, s.unit, canCook,
                        onCook = { chosen = r.asPreset() },
                        onChanged = { recipe = it },
                        onDeleted = { recipe = null },
                    )
                } ?: RecipesTab(s.unit, onOpen = { recipe = it }, onImport = ::importRecipe, onSettings = { settings = true })
                Tab.History -> HistoryTab(s.unit, canCook) { chosen = it }
                Tab.Ask -> AskTab(chat, s.unit, canCook, onCook = { chosen = it }, onSettings = { settings = true })
            }
        }
    }

    chosen?.let { p ->
        StartDialog(
            preset = p,
            unit = s.unit,
            replacing = s.cooking,
            onDismiss = { chosen = null },
            onStart = { temp, secs, name, save ->
                chosen = null
                if (save) {
                    val tempF = if (s.unit == "F") temp else temp * 9 / 5 + 32
                    Store.savePreset(Preset(name, fmtLength(secs / 60), tempF, secs / 60))
                }
                act("Cook started: $name") {
                    Store.setPending(name)
                    Anova.startCook(temp, s.unit, secs)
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
                    androidx.compose.material3.CircularProgressIndicator(Modifier.padding(end = 16.dp))
                    Text("Reading the page and finding the temperature and time.")
                }
            },
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop cooking?") },
            text = { Text("The cooker will stop heating the water.") },
            confirmButton = {
                Button(
                    onClick = { confirmStop = false; act("Stopped") { Anova.stopCook() } },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Stop") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep cooking") } },
        )
    }
}

@Composable
fun StartDialog(
    preset: Preset,
    unit: String,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onStart: (temp: Double, seconds: Int, name: String, save: Boolean) -> Unit,
) {
    val start = if (unit == "F") preset.tempF else fToC(preset.tempF)
    var name by remember { mutableStateOf(preset.name) }
    var temp by remember { mutableStateOf(String.format(Locale.US, "%.1f", start).removeSuffix(".0")) }
    var hours by remember { mutableStateOf((preset.minutes / 60).toString()) }
    var mins by remember { mutableStateOf((preset.minutes % 60).toString()) }
    var save by remember { mutableStateOf(false) }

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
                OutlinedTextField(
                    value = temp,
                    onValueChange = { temp = it },
                    label = { Text("Temperature (°$unit)") },
                    isError = !tempOk,
                    supportingText = { if (!tempOk) Text("Between ${lo.toInt()} and ${hi.toInt()}°$unit") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = hours, onValueChange = { hours = it }, label = { Text("Hours") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = mins, onValueChange = { mins = it }, label = { Text("Minutes") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
                    )
                }
                if (preset.id.isBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = save, onCheckedChange = { save = it })
                        Text("Save to My presets")
                    }
                }
                Text(
                    "The timer starts once the water reaches temperature.",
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
                onClick = { onStart(t!!, h!! * 3600 + m!! * 60, name.trim(), save) },
                enabled = tempOk && timeOk && nameOk,
            ) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
