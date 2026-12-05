package dev.anovaremote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookService.ensureChannels(this)
        setContent { AppTheme { App() } }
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
    val t = token
    if (t == null) {
        SetupScreen { new ->
            Prefs.setToken(ctx, new)
            token = new
            Anova.connect(new)
        }
    } else {
        MainScreen(onChangeToken = {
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

// ------------------------------------------------------------------------------------ main

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(onChangeToken: () -> Unit) {
    val s by Anova.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var chosen by remember { mutableStateOf<Preset?>(null) }
    var confirmStop by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) { delay(1000); now = System.currentTimeMillis() }
    }
    LaunchedEffect(s.cooking) { if (s.cooking) CookService.start(ctx) }

    fun act(success: String, block: suspend () -> String?) {
        scope.launch {
            busy = true
            val err = block()
            busy = false
            snack.showSnackbar(err ?: success)
        }
    }

    val other = if (s.unit == "F") "C" else "F"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.cookerName ?: "Sous Vide") },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Use °$other") },
                            enabled = s.hasCooker,
                            onClick = { menu = false; act("Switched to °$other") { Anova.setUnit(other) } },
                        )
                        DropdownMenuItem(
                            text = { Text("Change token") },
                            onClick = { menu = false; onChangeToken() },
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 8.dp,
                bottom = pad.calculateBottomPadding() + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                StatusCard(s, now, busy, onStop = { confirmStop = true }, onRetry = { Anova.retry() })
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (s.cooking) "Start something else" else "Start a cook",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(PRESETS) { p -> PresetCard(p, s.unit, enabled = s.hasCooker && !busy) { chosen = p } }
            item {
                CustomCard(enabled = s.hasCooker && !busy) { chosen = Preset("Custom cook", "", 135.0, 60) }
            }
        }
    }

    chosen?.let { p ->
        StartDialog(
            preset = p,
            unit = s.unit,
            replacing = s.cooking,
            onDismiss = { chosen = null },
            onStart = { temp, secs ->
                chosen = null
                act("Cook started") { Anova.startCook(temp, s.unit, secs) }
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
fun StatusCard(s: CookerState, now: Long, busy: Boolean, onStop: () -> Unit, onRetry: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                statusLine(s, now),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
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
                        "Timer: ${fmtLength(s.timerInitialSec / 60)}",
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
                        Text(
                            "  Water is low. Top up the pot.",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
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
fun PresetCard(p: Preset, unit: String, enabled: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium)
            Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(
                "${fmtTemp(fToC(p.tempF), unit, 0)} · ${fmtLength(p.minutes)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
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

@Composable
fun StartDialog(
    preset: Preset,
    unit: String,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onStart: (Double, Int) -> Unit,
) {
    val start = if (unit == "F") preset.tempF else fToC(preset.tempF)
    var temp by remember { mutableStateOf(String.format(Locale.US, "%.1f", start).removeSuffix(".0")) }
    var hours by remember { mutableStateOf((preset.minutes / 60).toString()) }
    var mins by remember { mutableStateOf((preset.minutes % 60).toString()) }

    val (lo, hi) = if (unit == "F") 77.0 to 197.0 else 25.0 to 92.0
    val t = temp.toDoubleOrNull()
    val h = hours.ifBlank { "0" }.toIntOrNull()
    val m = mins.ifBlank { "0" }.toIntOrNull()
    val tempOk = t != null && t in lo..hi
    val timeOk = h != null && m != null && h in 0..99 && m in 0..59 && h * 60 + m > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (preset.note.isBlank()) preset.name else "${preset.name} · ${preset.note}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            Button(onClick = { onStart(t!!, h!! * 3600 + m!! * 60) }, enabled = tempOk && timeOk) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
