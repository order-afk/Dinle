package app.dinle.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PLAN Phase 5: shows `assets/licenses.md` (the app's GPL notice, dependency licenses, the OpenRAIL-M notice and
 * the per-voice dataset licenses). A tiny renderer: `#` lines are headings, `- ` lines are bullets.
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
            TopAppBar(title = { Text("Licenses") }, navigationIcon = { TextButton(onClick = onBack) { Text("Back") } })
        },
    ) { padding ->
        SelectionContainer(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                items(lines) { line -> MarkdownLine(line) }
            }
        }
    }
}

@Composable
private fun MarkdownLine(line: String) {
    when {
        line.startsWith("## ") -> Text(
            line.removePrefix("## "),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        line.startsWith("# ") -> Text(
            line.removePrefix("# "),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        line.startsWith("- ") -> Text("•  " + line.removePrefix("- "), Modifier.padding(start = 8.dp, bottom = 4.dp))
        else -> Text(line, Modifier.padding(bottom = 8.dp))
    }
}

private const val ASSET = "licenses.md"
