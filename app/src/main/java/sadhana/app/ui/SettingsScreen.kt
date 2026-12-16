package sadhana.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.launch
import sadhana.app.SadhanaApp
import sadhana.app.data.Backup
import sadhana.core.library.Library
import sadhana.core.run.Chime
import sadhana.core.run.SpokenInstructions
import sadhana.core.run.SpokenNames

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onAbout: () -> Unit, onListen: () -> Unit) {
    val s by vm.store.settings.collectAsState()
    val speaker = vm.controller.speaker
    val voiceName by speaker.voiceName.collectAsState()
    val context = LocalContext.current
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pending by remember { mutableStateOf<Backup?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { snackbar.showSnackbar(vm.exportBackup(uri)) }
    }
    // Any type: cloud storage often doesn't label .json files as JSON. The content is checked instead.
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            vm.readBackup(uri).onSuccess { pending = it }.onFailure { snackbar.showSnackbar(it.message ?: "Couldn't read the file.") }
        }
    }
    pending?.let { b ->
        val n = b.history.size
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Restore this backup?") },
            text = {
                Text("Saved ${b.exportedAt.take(10)}: ${if (n == 1) "1 practice" else "$n practices"}, " +
                    "${b.favorites.size} starred and ${b.excluded.size} blocked poses.\n\n" +
                    "Your settings, stars and blocks will be replaced by the backup's. Its practices are added to your " +
                    "history; practices already on this phone stay.")
            },
            confirmButton = { TextButton(onClick = { pending = null; scope.launch { snackbar.showSnackbar(vm.restoreBackup(b)) } }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }

    Screen("Settings", onBack = onBack, snackbar = snackbar) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Section("Voice") {
                PracticeVoiceControls(s.voiceOn, s.spokenInstructions, vm.controller::setVoice)
                Text("Pose names", style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val opts = listOf(SpokenNames.ENGLISH to "English", SpokenNames.SANSKRIT to "Sanskrit", SpokenNames.BOTH to "Both")
                    opts.forEachIndexed { i, (v, label) ->
                        SegmentedButton(s.spokenNames == v, { vm.updateSettings { it.copy(spokenNames = v) } },
                            SegmentedButtonDefaults.itemShape(i, opts.size)) { Text(label) }
                    }
                }
                StepSlider("Speaking speed", (s.speechRate * 10).toInt(), 6..12, valueText = "×%.1f".format(s.speechRate)) { v ->
                    vm.updateSettings { it.copy(speechRate = v / 10f) }
                }
                Text("Voice: $voiceName", style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        speaker.setRate(s.speechRate)
                        val a = Library.require("triangle")
                        speaker.say(when (s.spokenNames) {
                            SpokenNames.ENGLISH -> "Rest. Next: ${a.english}, right side first"
                            SpokenNames.SANSKRIT -> "Rest. Next: ${a.sanskrit}, right side first"
                            SpokenNames.BOTH -> "Rest. Next: ${a.sanskrit}, ${a.english}, right side first"
                        })
                    }) { Text("Test voice") }
                    OutlinedButton(onClick = {
                        runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Phone voice settings") }
                }
            }

            Section("Chimes") {
                SwitchRow("Singing-bowl chimes", s.chimesOn, "When a pose starts, ends, and at side changes") { v -> vm.updateSettings { it.copy(chimesOn = v) } }
                StepSlider("Chime volume", (s.chimeVolume * 10).toInt(), 1..10, valueText = "${(s.chimeVolume * 100).toInt()}%") { v ->
                    vm.updateSettings { it.copy(chimeVolume = v / 10f) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.previewChime(Chime.START) }) { Text("Start") }
                    OutlinedButton(onClick = { vm.previewChime(Chime.SWITCH) }) { Text("Switch") }
                    OutlinedButton(onClick = { vm.previewChime(Chime.END) }) { Text("End") }
                    OutlinedButton(onClick = { vm.previewChime(Chime.GONG) }) { Text("Gong") }
                }
                SwitchRow("Gong after savasana", s.savasanaGong, "One deep gong ends savasana, instead of three bowls") { v -> vm.updateSettings { it.copy(savasanaGong = v) } }
            }

            Section("Music", help = "Choose the music, nature sounds and volume there, for the app's start and for practices.") {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onListen).padding(vertical = 8.dp)) {
                    Icon(Icons.Outlined.Headphones, null, tint = Palette.gold)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Listening Room", style = MaterialTheme.typography.bodyLarge, color = Palette.gold)
                        Text(musicLabel(s.music, s.nature, arrangement = s.choirArrangement, mehfil = s.mehfilArrangement) + " · ${(s.musicVolume * 100).toInt()}%" +
                            (if (!s.musicOn) " · off during practice" else ""),
                            style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Palette.textDim)
                }
            }

            Section("Timing") {
                StepSlider("Get ready", s.prepSec, 0..30, step = 5, valueText = "${s.prepSec} s") { v -> vm.updateSettings { it.copy(prepSec = v) } }
                StepSlider("Changing sides", s.switchSec, 0..15, valueText = "${s.switchSec} s") { v -> vm.updateSettings { it.copy(switchSec = v) } }
                SwitchRow("Start the second Yin side when ready", s.manualYinSides,
                    "Come out slowly. Tap Resume to start the other side.") { v -> vm.updateSettings { it.copy(manualYinSides = v) } }
                StepSlider("Sun Salutation pace", s.sunStepSec, 2..8, valueText = "${s.sunStepSec} s per movement") { v -> vm.updateSettings { it.copy(sunStepSec = v) } }
            }

            Section("Poses", help = "Some poses also need individual permission. For a pose marked ‘Opt in to include’, open it in the library and turn on ‘Include in practices’ once you have learned it.") {
                Text("Hardest poses to include", style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(1 to "Beginner", 2 to "Intermediate", 3 to "Advanced").forEachIndexed { i, (lv, label) ->
                        SegmentedButton(s.maxLevel == lv, { vm.updateSettings { it.copy(maxLevel = lv) } },
                            SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
            }

            Section("Display") {
                SwitchRow("Keep screen on during practice", s.keepScreenOn, "Also keeps the summary awake for up to one minute. The practice clock and cues continue with the screen off.") { v ->
                    vm.updateSettings { it.copy(keepScreenOn = v) }
                }
            }

            Section("Backup", help = "Saves your practice history, settings, stars and blocks to a file you choose, for example in Downloads or Google Drive. " +
                    "Restore it after reinstalling the app or on a new phone.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exporter.launch("sadhana-backup-${LocalDate.now()}.json") }) { Text("Back up") }
                    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Restore") }
                }
            }

            Section("About") {
                Text("Methodology, sources and image credits", modifier = Modifier.fillMaxWidth().clickable(onClick = onAbout).padding(vertical = 8.dp),
                    color = Palette.gold)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val credits = remember { PoseImages.allCredits(context) }
    Screen("About", onBack = onBack) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("How practices are built", style = MaterialTheme.typography.titleLarge)
            Text(METHOD, style = MaterialTheme.typography.bodyMedium)
            Text("Sources", style = MaterialTheme.typography.titleLarge)
            for (src in SOURCES) Text("•  $src", style = MaterialTheme.typography.bodyMedium, color = Palette.textDim)
            Text("Music", style = MaterialTheme.typography.titleLarge)
            Text("Synthesised in real time on the phone: no recordings. The Night preset is inspired by the night theme written for the Everlasting Summer text RPG.",
                style = MaterialTheme.typography.bodyMedium)
            Text("Image credits", style = MaterialTheme.typography.titleLarge)
            if (credits.isEmpty()) Text("No images bundled.", color = Palette.textDim)
            for ((id, c) in credits.toSortedMap()) {
                val name = Library[id]?.english
                    ?: sadhana.core.library.SunSalutation.round.firstOrNull { it.image == id }?.let { "${it.name} (Sun Salutation)" }
                    ?: id.replace('_', ' ').replaceFirstChar { it.uppercase() }
                Text("$name — ${c.author}${if (c.license.isNotBlank()) ", ${c.license}" else ""}${if (c.note.isNotBlank()) " (${c.note})" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim,
                    modifier = if (c.url.isBlank()) Modifier
                    else Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url))) })
            }
        }
    }
}

private const val METHOD = """Sadhana builds short home practices using its own templates. Hatha usually opens with easier movement, moves through standing and floor work, and ends with quieter poses and an optional Savasana. Short practices use fewer blocks. Bow follows Cobra or Locust, and Wheel follows Bridge. Deep backbends have recovery poses. Enable familiar advanced variations and loaded inversions individually in the pose library.

Yin draws on Grilley and Clark. Find a sustainable sensation, settle, and come out slowly whenever you need to. Use the rest between poses to notice how you feel. Settings can pause the timer between sides until you are ready to continue.

The focus, block order and variety weights are Sadhana’s choices. Gentle favours easier poses and may include strength work. Stars favour familiar poses and blocks exclude them."""

private val SOURCES = listOf(
    "B.K.S. Iyengar, Light on Yoga (1966)",
    "Swami Satyananda Saraswati, Asana Pranayama Mudra Bandha, Bihar School of Yoga (1969; 4th ed. 2008)",
    "Mark Stephens, Yoga Sequencing: Designing Transformative Yoga Classes (2012)",
    "Leslie Kaminoff & Amy Matthews, Yoga Anatomy (2nd ed. 2012)",
    "Paul Grilley, Yin Yoga: Principles and Practice (2002; 10th anniversary ed. 2012)",
    "Bernie Clark, The Complete Guide to Yin Yoga (2nd ed. 2019)",
    "Sarah Powers, Insight Yoga (2008)",
)

@Composable
fun PracticeVoiceControls(voiceOn: Boolean, instructions: SpokenInstructions, onChange: (Boolean, SpokenInstructions) -> Unit) {
    SwitchRow("Spoken cues", voiceOn, "Announces the next pose, sides and savasana") { onChange(it, instructions) }
    Text("Spoken pose instructions", style = MaterialTheme.typography.bodyLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SpokenInstructions.entries.forEachIndexed { i, level ->
            SegmentedButton(instructions == level, { onChange(voiceOn, level) },
                SegmentedButtonDefaults.itemShape(i, SpokenInstructions.entries.size), enabled = voiceOn) {
                Text(level.label)
            }
        }
    }
    Text("Limited reads the main instructions. Full adds the detailed cues when time allows.",
        style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
}
