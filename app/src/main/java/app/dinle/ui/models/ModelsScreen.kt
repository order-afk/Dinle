package app.dinle.ui.models

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.BuildConfig
import app.dinle.core.tts.EngineKind
import app.dinle.data.InstalledModel
import java.util.Locale

/** Offline by construction: models come from the user's files; this link only opens the browser. */
private const val MODELS_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: ModelsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { ModelsViewModel(container.modelRepository, container.modelImporter, container.engineManager) }
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    // "*/*" too: providers rarely know a MIME type for .tar.bz2.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importArchive)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(vm::importFolder)
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Models") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !state.importing,
                        onClick = { filePicker.launch(arrayOf("application/x-bzip2", "application/zip", "*/*")) },
                    ) { Text("Import file") }
                    OutlinedButton(enabled = !state.importing, onClick = { folderPicker.launch(null) }) { Text("Import folder") }
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, MODELS_URL.toUri()))
                        } catch (_: ActivityNotFoundException) {
                            // No browser installed; nothing else to do offline.
                        }
                    }) { Text("Get models") }
                }
                if (state.importing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            if (state.models.isEmpty()) {
                item {
                    Text(
                        "No voices installed. Download a Supertonic 3 or Piper package with “Get models”, then import the " +
                            ".tar.bz2 file or its unpacked folder.",
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(state.models, key = { it.id }) { model -> ModelCard(model, onDelete = { vm.delete(model) }) }
            if (BuildConfig.DEBUG) {
                item { VoiceTestPanel(state.voiceTest, state.models, vm) }
            }
        }
    }

    state.license?.let { notice ->
        AlertDialog(
            onDismissRequest = vm::licenseShown,
            confirmButton = { TextButton(onClick = vm::licenseShown) { Text("OK") } },
            title = { Text("Licence: ${notice.modelName}") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { Text(notice.text) }
            },
        )
    }
}

@Composable
private fun ModelCard(model: InstalledModel, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.displayName, style = MaterialTheme.typography.titleSmall)
                val kind = if (model.kind == EngineKind.QUALITY) "Quality · Supertonic 3" else "Eco · Piper"
                val languages = model.languages.sortedBy { it.ordinal }.joinToString(" ") { it.tag.uppercase() }
                Text("$kind · $languages · ${formatMb(model.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                Text(model.licenseName, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

internal fun formatMb(bytes: Long): String = String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
