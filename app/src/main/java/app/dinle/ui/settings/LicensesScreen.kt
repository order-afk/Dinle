package app.dinle.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dinle.BuildConfig
import app.dinle.R
import app.dinle.ui.theme.CardShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PLAN Phase 5: shows `assets/licenses.md` (the app's GPL notice, dependency licenses, the OpenRAIL-M notice, the
 * per-voice dataset licenses and the font licence), in English as published (D12). A tiny renderer: `#` and `##`
 * lines are headings, `- ` lines are bullets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lines by produceState(initialValue = emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            context.assets.open(ASSET).bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licenses_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            SelectionContainer(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                    item(key = "header") { Header() }
                    items(lines) { line -> MarkdownLine(line) }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                stringResource(R.string.licenses_english_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun MarkdownLine(line: String) {
    when {
        line.startsWith("## ") -> Text(
            line.removePrefix("## "),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        line.startsWith("# ") -> Text(
            line.removePrefix("# "),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() },
        )
        line.startsWith("- ") -> Row(Modifier.padding(bottom = 6.dp)) {
            // A hanging indent: wrapped lines align with the text, not the bullet.
            Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(16.dp))
            Text(line.removePrefix("- "), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        else -> Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
    }
}

private const val ASSET = "licenses.md"
