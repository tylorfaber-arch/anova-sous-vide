package dev.anovaremote

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhasePalette(
    val accent: Color,
    val container: Color,
    val onContainer: Color,
    val badge: String,
)

@Composable
fun phasePalette(s: CookerState, now: Long): PhasePalette {
    val dark = isSystemInDarkTheme()
    val cs = MaterialTheme.colorScheme
    return when {
        s.tokenRejected || s.lowWater -> PhasePalette(cs.error, cs.errorContainer, cs.onErrorContainer, "ATTENTION")
        s.cooking && s.timerDone(now) -> if (dark) {
            PhasePalette(Color(0xFF75E096), Color(0xFF133A21), Color(0xFFC8F5D4), "DONE · HOLDING")
        } else {
            PhasePalette(Color(0xFF1B7A3D), Color(0xFFDDF5E4), Color(0xFF0A381A), "DONE · HOLDING")
        }
        s.cooking && (s.atTemp || s.timerStartedAtMs != null) -> if (dark) {
            PhasePalette(Color(0xFF5CE0CE), Color(0xFF0D3B35), Color(0xFFBDF7EE), "COOKING")
        } else {
            PhasePalette(Color(0xFF0B7265), Color(0xFFD5F3EE), Color(0xFF002B25), "COOKING")
        }
        s.cooking -> if (dark) {
            PhasePalette(Color(0xFFFFB469), Color(0xFF472305), Color(0xFFFFDCC0), "HEATING")
        } else {
            PhasePalette(Color(0xFFC85A00), Color(0xFFFFEAD6), Color(0xFF3E1800), "HEATING")
        }
        s.hasCooker && s.online && s.conn == Conn.Connected ->
            PhasePalette(cs.primary, cs.surfaceContainerHigh, cs.onSurface, "READY")
        else ->
            PhasePalette(cs.outline, cs.surfaceContainer, cs.onSurfaceVariant, if (s.hasCooker && !s.online) "OFFLINE" else "CONNECTING")
    }
}

// ==================================================================================== Cook tab

@Composable
fun CookTab(
    s: CookerState,
    now: Long,
    busy: Boolean,
    canCook: Boolean,
    onCook: (Preset) -> Unit,
    onAdjust: () -> Unit,
    onQuickExtend: (Int) -> Unit,
    onStop: () -> Unit,
    onChangeToken: () -> Unit,
) {
    val saved by Store.presets.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<Preset?>(null) }
    var editingPreset by remember { mutableStateOf<Preset?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            StatusCard(
                s = s,
                now = now,
                busy = busy,
                onAdjust = onAdjust,
                onQuickExtend = onQuickExtend,
                onStop = onStop,
                onRetry = { Anova.retry() },
                onChangeToken = onChangeToken,
            )
        }
        if (saved.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("My presets") }
            items(saved, key = { it.id }) { p ->
                PresetCard(
                    p = p,
                    unit = s.unit,
                    enabled = canCook,
                    onEdit = { editingPreset = p },
                    onDelete = { deleting = p },
                ) { onCook(p) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(if (s.cooking) "Start something else" else "Quick start")
        }
        items(PRESETS) { p -> PresetCard(p, s.unit, canCook) { onCook(p) } }
        item { CustomCard(canCook) { onCook(Preset("Custom cook", "", 135.0, 60)) } }
    }

    editingPreset?.let { p ->
        EditPresetDialog(p, s.unit, onDismiss = { editingPreset = null }) { updated ->
            Store.savePreset(updated)
            editingPreset = null
        }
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
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
fun StatusCard(
    s: CookerState,
    now: Long,
    busy: Boolean,
    onAdjust: () -> Unit,
    onQuickExtend: (Int) -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onChangeToken: () -> Unit,
) {
    val open by Store.history.collectAsStateWithLifecycle()
    val autoStop by Store.autoStop.collectAsStateWithLifecycle()
    val dishName = open.firstOrNull { it.endedAt == null }?.name?.takeIf { s.cooking }
    val palette = phasePalette(s, now)
    val tnum = MaterialTheme.typography.displayMedium.copy(
        fontSize = 44.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (s.cooking) palette.container.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        border = if (s.cooking) BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.35f)) else null,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Top badge & active dish
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    color = palette.accent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(palette.accent))
                        Text(
                            palette.badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent,
                        )
                    }
                }
                if (dishName != null) {
                    Text(
                        dishName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }

            // Main temperature + visual progress ring
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(fmtTemp(s.waterC, s.unit), style = tnum)
                    Text(
                        if (s.cooking) statusLine(s, now) else "Water · ${statusLine(s, now)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (s.cooking) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (s.cooking) FontWeight.Medium else FontWeight.Normal,
                    )
                }

                if (s.cooking) {
                    val ringProgress = when {
                        s.timerDone(now) -> 1f
                        s.timerStartedAtMs != null -> s.timerProgress(now) ?: 0f
                        else -> s.heatProgress() ?: 0.1f
                    }
                    val centerTop = when {
                        s.timerDone(now) -> {
                            val overMin = (s.overtimeSec(now) ?: 0) / 60
                            if (overMin >= 1) "+${overMin}m" else "Done"
                        }
                        s.timerStartedAtMs != null -> fmtClock(s.remainingSec(now) ?: 0)
                        else -> "${(ringProgress * 100).toInt()}%"
                    }
                    val centerSub = when {
                        s.timerDone(now) -> "holding"
                        s.timerStartedAtMs != null -> "left"
                        else -> "heated"
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(start = 12.dp).size(88.dp).clip(CircleShape)
                            .clickable(enabled = !busy, onClick = onAdjust),
                    ) {
                        CircularProgressIndicator(
                            progress = { ringProgress },
                            modifier = Modifier.fillMaxSize(),
                            color = palette.accent,
                            trackColor = palette.accent.copy(alpha = 0.16f),
                            strokeWidth = 7.dp,
                            strokeCap = StrokeCap.Round,
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                centerTop,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                centerSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Target & finish time summary
            if (s.cooking) {
                val finishMs = s.finishAtMs()?.takeIf { !s.timerDone(now) }
                val subInfo = when {
                    finishMs != null -> "Target ${fmtTemp(s.setpointC, s.unit, 0)} · Done around ${fmtFinishTime(finishMs)}"
                    s.timerDone(now) -> "Holding bath at ${fmtTemp(s.setpointC, s.unit, 0)} until you're ready"
                    s.timerInitialSec > 0 -> "Target ${fmtTemp(s.setpointC, s.unit, 0)} · ${fmtLength(s.timerInitialSec / 60)} timer starts at temp"
                    else -> "Target ${fmtTemp(s.setpointC, s.unit, 0)}"
                }
                Text(
                    subInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Alerts & errors
            if (s.lowWater) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text("  Water is low. Top up the pot.", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            if (s.tokenRejected) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Anova rejected this token.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onChangeToken) { Text("Update token") }
                    }
                }
            } else if (s.conn == Conn.Failed) {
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

            // Active cook controls: Auto-stop toggle, Adjust, +15 min, Stop
            if (s.cooking) {
                if (!s.timerDone(now)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { Store.setAutoStop(!autoStop) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Stop cooker when timer ends", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (autoStop) "Turns off heat automatically (needs phone online)"
                                else "Holds temperature after timer ends",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = autoStop, onCheckedChange = { Store.setAutoStop(it) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = onAdjust,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(painterResource(R.drawable.ic_tune), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Adjust")
                    }
                    FilledTonalButton(
                        onClick = { onQuickExtend(15) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("15 min")
                    }
                }
                Button(
                    onClick = onStop,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) { Text("Stop cooking", style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
}

@Composable
fun PresetCard(
    p: Preset,
    unit: String,
    enabled: Boolean,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(
                    start = 16.dp,
                    top = 14.dp,
                    bottom = 14.dp,
                    end = if (onDelete != null || onEdit != null) 44.dp else 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.note.isNotBlank()) {
                    Text(
                        p.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${fmtTemp(fToC(p.tempF), unit, 0)} · ${fmtLength(p.minutes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (onEdit != null || onDelete != null) {
                Column(Modifier.align(Alignment.TopEnd)) {
                    if (onDelete != null) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, "Delete preset", Modifier.size(16.dp))
                        }
                    }
                    if (onEdit != null) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                            Icon(painterResource(R.drawable.ic_edit), "Edit preset", Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditPresetDialog(p: Preset, unit: String, onDismiss: () -> Unit, onSave: (Preset) -> Unit) {
    val start = if (unit == "F") p.tempF else fToC(p.tempF)
    var name by remember { mutableStateOf(p.name) }
    var note by remember { mutableStateOf(p.note) }
    var temp by remember { mutableStateOf(String.format(Locale.US, "%.1f", start).removeSuffix(".0")) }
    var hours by remember { mutableStateOf((p.minutes / 60).toString()) }
    var mins by remember { mutableStateOf((p.minutes % 60).toString()) }

    val (lo, hi) = if (unit == "F") 77.0 to 197.0 else 25.0 to 92.0
    val t = temp.toDoubleOrNull()
    val h = hours.ifBlank { "0" }.toIntOrNull()
    val m = mins.ifBlank { "0" }.toIntOrNull()
    val tempOk = t != null && t in lo..hi
    val timeOk = h != null && m != null && h in 0..99 && m in 0..59 && h * 60 + m > 0
    val nameOk = name.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit preset") },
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
                    value = note, onValueChange = { note = it }, label = { Text("Note (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                TempAndTimeControls(
                    unit = unit, temp = temp, onTemp = { temp = it },
                    hours = hours, onHours = { hours = it }, mins = mins, onMins = { mins = it },
                    tempOk = tempOk, timeOk = timeOk, lo = lo, hi = hi,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tempF = if (unit == "F") t!! else t!! * 9 / 5 + 32
                    val totalMin = h!! * 60 + m!!
                    onSave(p.copy(name = name.trim(), note = note.trim(), tempF = tempF, minutes = totalMin))
                },
                enabled = tempOk && timeOk && nameOk,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun CustomCard(enabled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Default.Add, null)
            Text("Custom", style = MaterialTheme.typography.titleMedium)
            Text("Pick temp & time", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ==================================================================================== History tab

private val dateFmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)

@Composable
fun HistoryTab(
    unit: String,
    canCook: Boolean,
    onCook: (Preset) -> Unit,
    onSavedPreset: (Preset) -> Unit,
) {
    val history by Store.history.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CookEntry?>(null) }
    if (history.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("No cooks yet", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Cooks you run show up here so you can rename, rate, and save your favorites as presets.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(history, key = { it.id }) { e ->
            Card(onClick = { editing = e }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (e.rating > 0) Stars(e.rating, size = 16)
                    }
                    Text(
                        dateFmt.format(Date(e.startedAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val ran = e.endedAt?.let { "ran ${fmtLength(((it - e.startedAt) / 60_000).toInt().coerceAtLeast(1))}" } ?: "in progress"
                    Text(
                        "${fmtTemp(e.tempC, unit, 0)} · $ran",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                }
            }
        }
    }
    editing?.let { e ->
        var name by remember(e.id) { mutableStateOf(e.name) }
        var rating by remember(e.id) { mutableStateOf(e.rating) }
        var note by remember(e.id) { mutableStateOf(e.note) }
        var confirmDelete by remember(e.id) { mutableStateOf(false) }
        val mins = (e.timerSec / 60).coerceAtLeast(60)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Cook details") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "${fmtTemp(e.tempC, unit, 0)} · timer ${fmtLength((e.timerSec / 60).coerceAtLeast(1))}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Dish name") },
                        singleLine = true,
                        isError = name.isBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("How did it turn out?", style = MaterialTheme.typography.labelLarge)
                    Stars(rating, size = 32) { rating = if (rating == it) 0 else it }
                    OutlinedTextField(
                        value = note, onValueChange = { note = it }, label = { Text("Notes") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val cleanName = name.trim().ifBlank { e.name }
                                Store.updateEntry(e.copy(name = cleanName, rating = rating, note = note.trim()))
                                editing = null
                                onCook(Preset(cleanName, note.trim(), cToUnit(e.tempC, "F"), (e.timerSec / 60).coerceAtLeast(1)))
                            },
                            enabled = canCook,
                        ) { Text("Cook again") }
                        OutlinedButton(
                            onClick = {
                                val cleanName = name.trim().ifBlank { e.name }
                                val p = Preset(
                                    name = cleanName,
                                    note = note.trim().ifBlank { fmtLength(mins) },
                                    tempF = cToUnit(e.tempC, "F"),
                                    minutes = (e.timerSec / 60).takeIf { it > 0 } ?: 60,
                                )
                                Store.savePreset(p)
                                Store.updateEntry(e.copy(name = cleanName, rating = rating, note = note.trim()))
                                editing = null
                                onSavedPreset(p)
                            },
                        ) { Text("Save preset") }
                    }
                    TextButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete from history") }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        Store.updateEntry(e.copy(name = name.trim().ifBlank { e.name }, rating = rating, note = note.trim()))
                        editing = null
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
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
    cooker: CookerState,
    canCook: Boolean,
    onCook: (Preset) -> Unit,
    onSettings: () -> Unit,
) {
    val chat by Store.chat.collectAsStateWithLifecycle()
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

    fun send(promptText: String = input) {
        val msg = ChatMsg(true, promptText.trim(), photo)
        if (msg.text.isBlank() && msg.image == null) return
        val historyForCall = chat + msg
        Store.addChat(msg)
        if (promptText == input) input = ""
        photo = null; error = null; thinking = true
        scope.launch {
            Gemini.ask(historyForCall, cooker)
                .onSuccess { Store.addChat(it) }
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
                        val suggestions = buildList {
                            if (cooker.cooking) {
                                add("How should I sear and finish what I'm cooking now?")
                                add("How long can this hold safely at temperature?")
                            }
                            add("How long for a 2-inch thick pork chop?")
                            add("Can I cook a steak straight from frozen?")
                            add("What's the best temp for chicken thighs?")
                        }
                        suggestions.forEach { q ->
                            AssistChip(onClick = { input = q }, label = { Text(q) })
                        }
                        Text(
                            "Or tap + to send a photo of your food.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            itemsIndexed(chat) { _, m -> Bubble(m, cooker.unit, canCook, onCook) }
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
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider()
        photo?.let { bytes ->
            val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            if (bmp != null) {
                Row(Modifier.padding(start = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        bmp, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                    )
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
                shape = RoundedCornerShape(20.dp),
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
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (m.fromUser) 18.dp else 4.dp,
                bottomEnd = if (m.fromUser) 4.dp else 18.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                m.image?.let { bytes ->
                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                    if (bmp != null) {
                        Image(
                            bmp, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp)),
                        )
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
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val s by Anova.state.collectAsStateWithLifecycle()
    var key by remember { mutableStateOf(Store.geminiKey) }
    var model by remember { mutableStateOf(Store.geminiModel) }
    var saved by remember { mutableStateOf(false) }
    var confirmToken by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var defaultAutoStop by remember { mutableStateOf(Store.defaultAutoStop) }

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

            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            SectionTitle("Anova cooker")
            if (s.cookerName != null) {
                Text(
                    "${s.cookerName}${s.firmware?.takeIf { it.isNotBlank() }?.let { " · Firmware $it" } ?: ""}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        defaultAutoStop = !defaultAutoStop
                        Store.defaultAutoStop = defaultAutoStop
                        if (!s.cooking) Store.setAutoStop(defaultAutoStop)
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Stop cooker when timer ends by default", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Shuts off heat instead of holding temperature. Requires your phone to stay connected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = defaultAutoStop,
                    onCheckedChange = {
                        defaultAutoStop = it
                        Store.defaultAutoStop = it
                        if (!s.cooking) Store.setAutoStop(it)
                    },
                )
            }
            OutlinedButton(onClick = { confirmToken = true }) { Text("Change Anova token") }

            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            SectionTitle("App updates")
            Text(
                "Sous Vide v${Updater.currentVersion(ctx)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    checkingUpdate = true
                    updateStatus = null
                    scope.launch {
                        val rel = Updater.check(ctx)
                        checkingUpdate = false
                        if (rel != null) {
                            UpdateState.available.value = rel
                        } else {
                            updateStatus = "You're on the latest version."
                        }
                    }
                },
                enabled = !checkingUpdate,
            ) {
                Text(if (checkingUpdate) "Checking GitHub…" else "Check for updates")
            }
            updateStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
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
