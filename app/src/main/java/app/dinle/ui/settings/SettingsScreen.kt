package app.dinle.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.core.tts.EngineKind
import app.dinle.data.GovernorMode
import app.dinle.ui.reader.VoiceList
import app.dinle.ui.reader.voiceLabel
import java.util.Locale

/**
 * PLAN Phase 5 settings: default engine, model and voice per engine and language, pause length, Auto-Eco,
 * follow-audio default and reading text; plus help on OEM battery settings and the licenses.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onLicenses: () -> Unit) {
    val vm: SettingsViewModel = viewModel(
        factory = viewModelFactory { initializer { SettingsViewModel(container.settingsRepository, container.modelRepository, container.playbackEngine::voiceChanged) } },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    var picking by remember { mutableStateOf<VoiceSlot?>(null) }
    var pickingVoice by remember { mutableStateOf<VoiceSlot?>(null) }
    var showBatteryHelp by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Settings") }, navigationIcon = { TextButton(onClick = onBack) { Text("Back") } })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Section("Listening")
            ListItem(
                headlineContent = { Text("Default engine") },
                supportingContent = { Text("Quality sounds best; Eco uses less battery and stays cooler.") },
                trailingContent = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(s.engine == EngineKind.QUALITY, { vm.setEngine(EngineKind.QUALITY) }, { Text("Quality") })
                        FilterChip(s.engine == EngineKind.ECO, { vm.setEngine(EngineKind.ECO) }, { Text("Eco") })
                    }
                },
            )
            SwitchRow(
                "Auto-Eco when hot",
                "If the phone overheats or Quality can't keep up, switch to Eco at the next sentence. " +
                    "It never switches back on its own.",
                s.autoEco,
                vm::setAutoEco,
            )
            SwitchRow(
                "Save battery by lowering quality",
                "Also lowers voice quality in battery saver, below 20 % battery, or when the phone is warm. " +
                    "Off: full quality unless the phone overheats or can't keep up.",
                s.governorMode == GovernorMode.ADAPTIVE,
                vm::setSaveBattery,
            )
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Pause between sentences: ${fmt("%.2f×", s.pauseScale)}")
                Slider(value = s.pauseScale, onValueChange = vm::setPauseScale, valueRange = 0.5f..2.0f, steps = 5)
            }

            Section("Voices")
            state.slots.forEach { slot ->
                ListItem(
                    headlineContent = { Text("${if (slot.kind == EngineKind.QUALITY) "Quality" else "Eco"} · ${slot.language.name}") },
                    supportingContent = {
                        val model = slot.model
                        Text(
                            when {
                                model == null -> "No voice installed for this language"
                                // Import cannot read the speaker count; the first load records it.
                                model.voiceCount == 0 -> "${model.displayName} · play once to list its voices"
                                else -> model.displayName
                            },
                        )
                    },
                    trailingContent = {
                        if ((slot.model?.voiceCount ?: 0) > 1) {
                            AssistChip(onClick = { pickingVoice = slot }, label = { Text(voiceLabel(slot.voiceId)) })
                        }
                    },
                    modifier = Modifier.clickable(enabled = slot.candidates.size > 1) { picking = slot },
                )
            }

            Section("Reading")
            SwitchRow("Follow the audio", "Scroll along with the voice when a book opens.", s.followAudio, vm::setFollowAudio)
            ListItem(
                headlineContent = { Text("Font size") },
                trailingContent = {
                    Stepper(fmt("%.0f%%", s.fontScale * 100), { vm.setFontScale(s.fontScale - 0.1f) }, { vm.setFontScale(s.fontScale + 0.1f) })
                },
            )
            ListItem(
                headlineContent = { Text("Line height") },
                trailingContent = {
                    Stepper(fmt("%.1f", s.lineHeight), { vm.setLineHeight(s.lineHeight - 0.1f) }, { vm.setLineHeight(s.lineHeight + 0.1f) })
                },
            )

            Section("Help")
            ListItem(
                headlineContent = { Text("Playback stops with the screen off") },
                supportingContent = { Text("Battery settings on some phones") },
                modifier = Modifier.clickable { showBatteryHelp = true },
            )
            ListItem(
                headlineContent = { Text("Licenses") },
                supportingContent = { Text("Dinle is free software (GPL-3.0-or-later)") },
                modifier = Modifier.clickable(onClick = onLicenses),
            )
        }
    }

    picking?.let { slot ->
        AlertDialog(
            onDismissRequest = { picking = null },
            confirmButton = { TextButton(onClick = { picking = null }) { Text("Close") } },
            title = { Text("${if (slot.kind == EngineKind.QUALITY) "Quality" else "Eco"} voice for ${slot.language.name}") },
            text = {
                Column {
                    slot.candidates.forEach { model ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { vm.setModel(slot, model); picking = null },
                        ) {
                            RadioButton(selected = model.id == slot.model?.id, onClick = { vm.setModel(slot, model); picking = null })
                            Text(model.displayName)
                        }
                    }
                }
            },
        )
    }

    pickingVoice?.let { slot ->
        AlertDialog(
            onDismissRequest = { pickingVoice = null },
            confirmButton = { TextButton(onClick = { pickingVoice = null }) { Text("Close") } },
            title = { Text("${if (slot.kind == EngineKind.QUALITY) "Quality" else "Eco"} speaker for ${slot.language.name}") },
            text = {
                VoiceList(slot.model?.voiceCount ?: 0, slot.voiceId) { vm.setVoice(slot, it); pickingVoice = null }
            },
        )
    }

    if (showBatteryHelp) {
        AlertDialog(
            onDismissRequest = { showBatteryHelp = false },
            confirmButton = { TextButton(onClick = { showBatteryHelp = false }) { Text("OK") } },
            title = { Text("Keep playing with the screen off") },
            text = { Text(BATTERY_HELP) },
        )
    }
}

/**
 * PLAN §3.3 "OEM killers": documented, not worked around. Dinle already runs as a media foreground service, which
 * stock Android leaves alone; some vendors stop it anyway unless the app is exempted by hand.
 */
private const val BATTERY_HELP =
    "Dinle plays as a media service, which Android keeps running with the screen off. Some phones stop it anyway " +
        "to save battery. If playback stops by itself:\n\n" +
        "• Xiaomi / Poco / Redmi (HyperOS, MIUI): Settings › Apps › Dinle › Battery saver › No restrictions, and turn on Autostart.\n" +
        "• Samsung (One UI): Settings › Apps › Dinle › Battery › Unrestricted; remove Dinle from Sleeping apps.\n" +
        "• Huawei / Honor: Settings › Battery › App launch › Dinle › Manage manually, all switches on.\n" +
        "• OnePlus / Oppo / Realme: Settings › Battery › Dinle › Allow background activity.\n" +
        "• Other phones: Settings › Apps › Dinle › Battery › Unrestricted (or \"Don't optimise\").\n\n" +
        "dontkillmyapp.com lists more vendors."

@Composable
private fun Section(title: String) {
    HorizontalDivider()
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onMinus) { Text("−") }
        Text(value, Modifier.padding(horizontal = 8.dp))
        OutlinedButton(onClick = onPlus) { Text("+") }
    }
}

// Locale.ROOT for machine-formatted numbers (CLAUDE.md: Turkish-I and decimal-comma safety).
private fun fmt(pattern: String, value: Float): String = String.format(Locale.ROOT, pattern, value)
