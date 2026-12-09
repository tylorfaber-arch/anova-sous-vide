package dev.anovaremote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

object UpdateState {
    val available = MutableStateFlow<Updater.Release?>(null)
}

/** On launch (or when triggered from Settings), checks GitHub for a newer release and offers to install it. */
@Composable
fun UpdatePrompt() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val release by UpdateState.available.collectAsStateWithLifecycle()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsPermission by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (UpdateState.available.value == null) {
            UpdateState.available.value = Updater.check(ctx)
        }
    }

    val r = release ?: return
    fun start() {
        if (!Updater.canInstall(ctx)) { needsPermission = true; return }
        needsPermission = false; error = null; downloading = true; progress = 0f
        scope.launch {
            val err = Updater.downloadAndInstall(ctx, r) { progress = it }
            downloading = false
            if (err == null) UpdateState.available.value = null else error = err
        }
    }

    AlertDialog(
        onDismissRequest = { if (!downloading) UpdateState.available.value = null },
        title = { Text("Update available: ${r.version}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("You have ${Updater.currentVersion(ctx)}.", style = MaterialTheme.typography.bodySmall)
                if (r.notes.isNotBlank()) {
                    Text(
                        r.notes.trim(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    )
                }
                if (needsPermission) {
                    Text(
                        "First, allow Sous Vide to install updates. Turn on \"Allow from this source\", come back, and tap Update again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = { Updater.openInstallPermission(ctx) }) { Text("Open setting") }
                }
                if (downloading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { Button(onClick = { start() }, enabled = !downloading) { Text("Update") } },
        dismissButton = { TextButton(onClick = { UpdateState.available.value = null }, enabled = !downloading) { Text("Later") } },
    )
}
