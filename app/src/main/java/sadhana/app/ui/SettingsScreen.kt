package sadhana.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import kotlinx.coroutines.launch
import sadhana.app.SadhanaApp
import sadhana.app.data.Backup
import java.time.LocalDate
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicPreset
import sadhana.core.library.Library
import sadhana.core.run.Chime
import sadhana.core.run.SpokenNames

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onAbout: () -> Unit) {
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
                SwitchRow("Spoken cues", s.voiceOn, "Announces the next pose, sides and savasana") { v -> vm.updateSettings { it.copy(voiceOn = v) } }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.previewChime(Chime.START) }) { Text("Start") }
                    OutlinedButton(onClick = { vm.previewChime(Chime.SWITCH) }) { Text("Switch") }
                    OutlinedButton(onClick = { vm.previewChime(Chime.END) }) { Text("End") }
                }
            }

            Section("Music") {
                SwitchRow("Music during practice", s.musicOn, "You can also toggle it during a practice; turn it off to play your own music") { v ->
                    vm.updateSettings { it.copy(musicOn = v) }
                }
                for (p in MusicPreset.entries) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(musicPreset = p) } }) {
                        RadioButton(s.musicPreset == p, { vm.updateSettings { it.copy(musicPreset = p) } })
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = MaterialTheme.typography.bodyLarge)
                            Text(p.description, style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                        }
                        if (p != MusicPreset.SHUFFLE) IconButton(onClick = { vm.previewMusic(if (vm.previewing == p) null else p) }) {
                            Icon(if (vm.previewing == p) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Preview ${p.label}")
                        }
                    }
                }
                Text("Nature sounds under the music", style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Ambience.entries.forEachIndexed { i, a ->
                        SegmentedButton(s.ambience == a, { vm.setAmbience(a) }, SegmentedButtonDefaults.itemShape(i, Ambience.entries.size), icon = {}) {
                            Text(a.label, maxLines = 1)
                        }
                    }
                }
                Text("Play a preview above to hear them together.", style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                StepSlider("Music volume", (s.musicVolume * 10).toInt(), 1..10, valueText = "${(s.musicVolume * 100).toInt()}%") { v ->
                    vm.updateSettings { it.copy(musicVolume = v / 10f) }
                    vm.setPreviewVolume(v / 10f)
                }
                Text("All music is synthesised live on the phone and never repeats exactly.", style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
            }

            Section("Timing") {
                StepSlider("Get ready", s.prepSec, 0..30, step = 5, valueText = "${s.prepSec} s") { v -> vm.updateSettings { it.copy(prepSec = v) } }
                StepSlider("Changing sides", s.switchSec, 0..15, valueText = "${s.switchSec} s") { v -> vm.updateSettings { it.copy(switchSec = v) } }
                StepSlider("Sun Salutation pace", s.sunStepSec, 2..8, valueText = "${s.sunStepSec} s per movement") { v -> vm.updateSettings { it.copy(sunStepSec = v) } }
            }

            Section("Poses") {
                Text("Hardest poses to include", style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(1 to "Beginner", 2 to "Intermediate", 3 to "Advanced").forEachIndexed { i, (lv, label) ->
                        SegmentedButton(s.maxLevel == lv, { vm.updateSettings { it.copy(maxLevel = lv) } },
                            SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
                Text("Advanced adds Headstand and Wheel. Block or star individual poses in the library.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
            }

            Section("Display") {
                SwitchRow("Keep screen on during practice", s.keepScreenOn, "The practice also keeps running with the screen off") { v ->
                    vm.updateSettings { it.copy(keepScreenOn = v) }
                }
            }

            Section("Backup") {
                Text("Saves your practice history, settings, stars and blocks to a file you choose, for example in Downloads or Google Drive. " +
                    "Restore it after reinstalling the app or on a new phone.", style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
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

private const val METHOD = """Hatha practices follow the arc described by Mark Stephens and B.K.S. Iyengar: centring and warm-up, standing poses, balances, core work, backbends, seated forward bends and hip openers, twists to neutralise the spine, inversions, a cool-down and Savasana. A short practice keeps the most important parts; a longer one spreads extra poses across the blocks at random. Strong backbends are followed by a counterpose (Child's Pose), Shoulderstand by Fish (optionally via Plough). Bilateral poses are held on the right side first, then the left, for equal time.

Yin practices follow Paul Grilley and Bernie Clark: a gentle opening, then hip and leg poses (the main target area), spinal extension and flexion, an upper-body pose if you choose that focus, a twist and a passive closing pose. Each pose is held still for minutes; the rest between poses is the "rebound". Deep backbends such as Seal and Saddle are followed by Child's Pose.

Your chosen focus tilts both the blocks and the poses chosen within them. Poses from your last three practices are much less likely to come up again, which keeps every day different. Starred poses come up more often; blocked ones never do."""

private val SOURCES = listOf(
    "B.K.S. Iyengar, Light on Yoga (1966)",
    "Swami Satyananda Saraswati, Asana Pranayama Mudra Bandha, Bihar School of Yoga (1969; 4th ed. 2008)",
    "Mark Stephens, Yoga Sequencing: Designing Transformative Yoga Classes (2012)",
    "Leslie Kaminoff & Amy Matthews, Yoga Anatomy (2nd ed. 2012)",
    "Paul Grilley, Yin Yoga: Principles and Practice (2002; 10th anniversary ed. 2012)",
    "Bernie Clark, The Complete Guide to Yin Yoga (2nd ed. 2019)",
    "Sarah Powers, Insight Yoga (2008)",
)
