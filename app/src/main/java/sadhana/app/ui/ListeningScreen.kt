package sadhana.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sadhana.app.data.MusicPiece
import sadhana.app.data.SavedMusic
import sadhana.core.audio.Ambience
import sadhana.core.audio.ChoirArrangement
import sadhana.core.audio.MehfilArrangement
import sadhana.core.audio.MehfilVersion
import sadhana.core.audio.Ground
import sadhana.core.audio.MixVoice
import sadhana.core.audio.MusicPreset
import sadhana.core.audio.replayScaleName
import sadhana.core.run.Phase

private val TIMERS = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 h")

/**
 * Every music preset played live, endlessly, and the one place to choose the music: what is
 * chosen here plays when the app opens and in practices. During a practice it changes the
 * practice's music instead.
 */
@Composable
fun ListeningScreen(vm: MainViewModel, onBack: () -> Unit) {
    val s by vm.store.settings.collectAsState()
    val room by vm.listening.state.collectAsState()
    val practice by vm.controller.state.collectAsState()
    val practiceMusic by vm.controller.music.collectAsState()
    val practiceMusicOn by vm.controller.musicOn.collectAsState()
    val saved by vm.store.savedMusic.collectAsState()
    var savedExpanded by remember { mutableStateOf(false) }
    val inPractice = practice != null && practice?.phase != Phase.DONE && practiceMusic != null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(room != null) { while (room != null) { now = System.currentTimeMillis(); delay(1000) } }
    // The notification is what lets the music be stopped with the screen off, so ask once.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val choose = { p: MusicPreset ->
        if (!inPractice && room == null && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.chooseMusic(p)
    }
    // What plays now, if anything.
    val playing: MusicPreset? = if (inPractice) practiceMusic?.preset?.takeIf { practiceMusicOn } else room?.preset
    val shown = (if (inPractice) practiceMusic?.preset else room?.preset) ?: s.music
    // The piece that could be kept or is being played again.
    val piece = if (inPractice) practiceMusic?.piece else room?.piece
    val replay = if (inPractice) practiceMusic?.replay == true else room?.replay == true
    val savedFmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val status = when {
        inPractice -> if (practiceMusicOn) "Playing in your practice" else "Muted in your practice"
        room == null -> "Tap play, or choose music below"
        else -> {
            val elapsed = "Playing · " + clock((now - room!!.startedAt) / 1000)
            room!!.endsAt?.let { "$elapsed · stops in ${clock(((it - now) / 1000).coerceAtLeast(0))}" } ?: elapsed
        }
    }

    Screen("Sadhana Listening Room", onBack = onBack) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.surface), shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            if (replay) Text("PLAYING AGAIN", style = MaterialTheme.typography.labelMedium, color = Palette.lavender)
                            else if (s.music == MusicPreset.SHUFFLE && shown != MusicPreset.SHUFFLE)
                                Text("SHUFFLE", style = MaterialTheme.typography.labelMedium, color = Palette.lavender)
                            Text(piece?.let { pieceLabel(it) } ?: shown.title(s.choirArrangement, s.mehfilArrangement), style = MaterialTheme.typography.headlineSmall)
                            val scale = if (inPractice) practiceMusic?.scaleLabel else room?.scaleLabel
                            if (scale != null)
                                Text(scale, style = MaterialTheme.typography.bodyMedium, color = Palette.textDim)
                            val nature = if (inPractice) practiceMusic?.ambience else room?.ambience
                            if (playing != null && nature != null && nature != Ambience.NONE)
                                Text(nature.label, style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                            Spacer(Modifier.padding(top = 6.dp))
                            Text(status, style = MaterialTheme.typography.bodyMedium, color = Palette.gold)
                        }
                        if (piece != null) KeepButton(vm, piece, saved) else Spacer(Modifier.width(12.dp))
                        FilledIconButton(
                            onClick = {
                                when {
                                    inPractice -> vm.controller.setMusicOn(!practiceMusicOn)
                                    room != null -> vm.listening.stop()
                                    else -> choose(s.music)
                                }
                            },
                            modifier = Modifier.size(64.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Palette.gold, contentColor = Palette.bg),
                        ) {
                            Icon(if (playing != null) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                if (playing != null) "Stop" else "Play", Modifier.size(32.dp))
                        }
                    }
                }
            }
            item {
                Section("Nature sounds", help = "Shuffle picks a nature sound each time a piece starts. Tap Shuffle again to change just the nature sound.") {
                    // Keep each choice wide enough for its label.
                    Ambience.entries.chunked(3).forEach { row ->
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            row.forEachIndexed { i, a ->
                                SegmentedButton(s.nature == a, { vm.setNature(a) },
                                    SegmentedButtonDefaults.itemShape(i, row.size), icon = {}) { Text(a.label, maxLines = 1) }
                            }
                        }
                    }
                }
            }
            item {
                Section("Volume") {
                    StepSlider("Nature sounds", (s.natureVolume * 10).toInt(), 0..10, valueText = "${(s.natureVolume * 100).toInt()}%") { v ->
                        vm.setNatureVolume(v / 10f)
                    }
                    StepSlider("Music", (s.musicVolume * 10).toInt(), 0..10, valueText = "${(s.musicVolume * 100).toInt()}%") { v ->
                        vm.setMusicVolume(v / 10f)
                    }
                    if (practice?.plan?.free != true) StepSlider("Voice", (s.voiceVolume * 10).toInt(), 0..10, valueText = "${(s.voiceVolume * 100).toInt()}%") { v ->
                        vm.updateSettings { it.copy(voiceVolume = v / 10f) }
                        if (v == 0) vm.controller.speaker.stop()
                    }
                }
            }
            if (saved.isNotEmpty()) {
                item(key = "saved-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .semantics { stateDescription = if (savedExpanded) "Expanded" else "Collapsed" }
                            .clickable(role = Role.Button) { savedExpanded = !savedExpanded }
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("SAVED", style = MaterialTheme.typography.labelMedium, color = Palette.gold)
                        Icon(if (savedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null, tint = Palette.gold)
                    }
                }
            }
            if (savedExpanded) {
                items(saved, key = { it.piece.toString() }) { m ->
                    MusicPieceRow(vm, m.piece, "Saved " + savedFmt.format(Instant.ofEpochMilli(m.savedAt).atZone(ZoneId.systemDefault())))
                }
            }
            item {
                Text("MUSIC", style = MaterialTheme.typography.labelMedium, color = Palette.gold,
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp))
            }
            if (s.music == MusicPreset.CUSTOM) item {
                Section("Custom mix", help = "Both None leaves only nature sounds.") {
                    LayerPicker("Ground", s.mixGround, Ground.entries, { it.label }) { vm.setMix(it, s.mixVoice) }
                    LayerPicker("Voice", s.mixVoice, MixVoice.entries, { it.label }) { vm.setMix(s.mixGround, it) }
                }
            }
            items(listOf(MusicPreset.SHUFFLE, MusicPreset.CUSTOM) + MusicPreset.playable) { p ->
                val chosen = s.music == p
                val sounding = playing == p
                val skipped = p.name in s.shuffleSkip
                // Tapping Choir or Mehfil again always starts a new piece.
                Column(Modifier.fillMaxWidth().clickable { if (!(chosen && sounding) || replay || p == MusicPreset.ENSEMBLE || p == MusicPreset.MEHFIL) choose(p) }
                    .padding(vertical = 4.dp, horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(when { sounding -> Icons.Filled.GraphicEq; p == MusicPreset.SHUFFLE -> Icons.Filled.Shuffle; else -> Icons.Filled.PlayArrow }, null,
                            tint = if (chosen || sounding) Palette.gold else Palette.textDim, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(p.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (chosen) Palette.gold else Palette.text)
                        HelpButton(p.label, if (p == MusicPreset.SHUFFLE) "A different preset each time; tap again for another. The mark beside a preset leaves it out"
                            else p.description)
                        if (p == MusicPreset.SHUFFLE || p == MusicPreset.CUSTOM) Spacer(Modifier.size(48.dp))
                        else IconButton(onClick = { vm.setShuffleSkip(p, !skipped) }) {
                            Icon(Icons.Filled.Shuffle, if (skipped) "Include in Shuffle" else "Leave out of Shuffle",
                                tint = if (skipped) Palette.textDim.copy(alpha = 0.3f) else Palette.lavender, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (p == MusicPreset.MEHFIL && (chosen || sounding)) {
                        piece?.mehfilOrNull()?.takeIf { sounding }?.let {
                            Text("Playing · ${it.label}", color = Palette.gold, style = MaterialTheme.typography.bodyMedium)
                        }
                        LayerPicker("Arrangement", s.mehfilArrangement, listOf(null) + MehfilArrangement.entries,
                            { it?.label ?: "Shuffle arrangements" }) { arrangement ->
                            vm.store.update { it.copy(mehfilArrangement = arrangement) }
                            choose(p)
                        }
                        SwitchRow("Percussion", piece?.takeIf { shown == p }?.tabla ?: s.mehfilPercussion,
                            "Tabla, cajón and shaker. Changing this restarts the piece.") { vm.setMehfilPercussion(it) }
                        Text("Tap Mehfil again for a new piece.", color = Palette.textDim, style = MaterialTheme.typography.bodySmall)
                    }
                    if (p == MusicPreset.ENSEMBLE && (chosen || sounding)) {
                        piece?.arrangementOrNull()?.takeIf { sounding }?.let {
                            Text("Playing · ${it.label}", color = Palette.gold, style = MaterialTheme.typography.bodyMedium)
                        }
                        LayerPicker("Arrangement", s.choirArrangement, listOf(null) + ChoirArrangement.entries,
                            { it?.label ?: "Shuffle arrangements" }) { arrangement ->
                            vm.store.update { it.copy(choirArrangement = arrangement) }
                            choose(p)
                        }
                        Text("Tap Choir again for a new piece.", color = Palette.textDim, style = MaterialTheme.typography.bodySmall)
                    }
                    if (skipped) Text("Left out of Shuffle", modifier = Modifier.padding(start = 38.dp),
                        style = MaterialTheme.typography.bodySmall, color = Palette.lavender)
                }
            }
            item {
                SwitchRow("Shuffle also tries new combinations", s.shuffleMixes,
                    "Adds random ground and voice pairs to Shuffle") { v -> vm.updateSettings { it.copy(shuffleMixes = v) } }
            }
            item {
                Section("Music lab", help = "Changing a switch restarts the music in the same key. Saved pieces remember their own settings.") {
                    SwitchRow("Ebb and flow", if (shown == MusicPreset.MAJESTIC) piece?.dynamics ?: s.dynamics else s.dynamics,
                        "The music thins and fills. In a practice it follows you: sparse at the start, fullest in the standing poses, " +
                            "bare in savasana, at rest before the closing bowls. In Free practice it builds towards the middle and settles at the end. Here it rises and falls over several minutes. " +
                            "Off: Mehfil follows its own rise and fall") { vm.setDynamics(it) }
                    SwitchRow(if (shown in MusicPreset.withTabla) "Tabla" else "Tabla for Bansuri and Night",
                        if (shown in MusicPreset.withTabla) piece?.tabla ?: s.tabla else s.tabla,
                        "Soft Indian hand drums for Bansuri and Night. After a minute Bansuri shares a six-beat rhythm with the drums. " +
                            "With Ebb and flow they follow the practice. They always rest in savasana. Changing this also sets the default for new pieces.") { vm.setTabla(it) }
                    SwitchRow("Melodies with memory",
                        if (shown == MusicPreset.MAJESTIC && piece?.revisedInstrument == true) piece.memory else s.melodies,
                        "In Majestic, a clarinet plays over the horns and strings. Turn this off for horns and strings alone. " +
                            "Earlier pieces with a frame drum keep their original sound.\n\n" +
                            "In Bansuri and Custom mix, the flute follows the raga’s ascent and descent. " +
                            "Phrases return in different forms as the range opens up. Turn this off for a freer flute melody.") { vm.setMelodies(it) }
                    SwitchRow("Raga by time of day", s.ragaByTime,
                        "The starting hour guides the choice of raga for Bansuri, Tanpura, Shruti box and bells, Santoor and Custom mix. " +
                            "Mehfil uses a major scale in the morning and evening and a minor scale in the afternoon and at night. " +
                            "Turn this off to ignore the time of day.") { vm.setRagaByTime(it) }
                    SwitchRow("Pure tuning", s.pureTuning,
                        "Notes tuned to the drone by simple ratios, as in Indian music, instead of the piano's even steps. " +
                            "For Deep drone, Tanpura, Bansuri, Mehfil, Shruti box and bells, both Singing bowls presets, Choir, Santoor, Loops and Custom mix.") { vm.setPureTuning(it) }
                }
            }
            if (!inPractice) item {
                Section("Stop after", help = "The music fades out over the last half minute.") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TIMERS.forEachIndexed { i, (min, label) ->
                            SegmentedButton(s.listenTimerMin == min, { vm.listening.setTimer(min) },
                                SegmentedButtonDefaults.itemShape(i, TIMERS.size), icon = {}) { Text(label, maxLines = 1) }
                        }
                    }
                }
            }
            item {
                Section("When to play") {
                    SwitchRow("When the app opens", s.musicOnOpen, "Starts the music chosen here") { v -> vm.updateSettings { it.copy(musicOnOpen = v) } }
                    SwitchRow("During practice", s.musicOn, "Mute it any time in a practice; turn it off to play your own music") { v ->
                        vm.updateSettings { it.copy(musicOn = v) }
                    }
                }
            }
            item {
                Text("Your phone makes the music as it plays. A new piece can vary in key, melody and rhythm. " +
                    "Tap the star to keep a piece in Saved. With Ebb and flow on, a replay follows the current practice or the Listening Room’s own rise and fall. " +
                    "You can also replay practice music from History.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
            }
        }
    }
}

private fun clock(sec: Long): String = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)

/** Null if a removed preset or mix layer prevents replay. */
private fun pieceLabel(piece: MusicPiece, scale: String? = null): String? {
    val preset = piece.presetOrNull() ?: return null
    return buildList {
        add(preset.title(piece.arrangementOrNull(), piece.mehfilOrNull(), piece.versionOrNull() ?: MehfilVersion.ORIGINAL))
        if (preset == MusicPreset.CUSTOM) {
            val options = piece.options()
            add("${options.ground.label} + ${options.voice.label}")
        }
        scale?.let { add(it) }
        piece.dayPartOrNull()?.let { add(if (piece.versionOrNull() == MehfilVersion.COURTYARD) it.label else "${it.label} raga") }
        if (preset == MusicPreset.MAJESTIC) {
            add(when {
                !piece.revisedInstrument -> "frame drum"
                piece.memory -> "clarinet"
                else -> "horns and strings"
            })
        } else if (piece.memory) add("with memory")
        if (piece.pureTuning) add("pure tuning")
        if (piece.tabla && preset != MusicPreset.SHRUTI_BELLS) add(if (piece.versionOrNull() == MehfilVersion.COURTYARD) "percussion" else "tabla")
        if (piece.dynamics) add("ebb and flow")
    }.joinToString(" · ")
}

/** Resolve only visible recordings, off the UI thread, using their saved replay options. */
@Composable
fun recordedPieceLabel(piece: MusicPiece): String? {
    val preset = piece.presetOrNull() ?: return null
    return key(piece) {
        val scale by produceState<String?>(null) {
            value = withContext(Dispatchers.Default) { preset.replayScaleName(piece.seed, piece.options()) }
        }
        pieceLabel(piece, scale)
    }
}

/** The star that keeps a piece of music, or lets it go. */
@Composable
fun KeepButton(vm: MainViewModel, piece: MusicPiece, saved: List<SavedMusic>) {
    val key = piece.playbackKey
    val kept = saved.any { it.piece.playbackKey == key }
    IconButton(onClick = { vm.store.toggleSavedMusic(piece) }) {
        if (kept) Icon(Icons.Filled.Star, "Remove from Saved", tint = Palette.gold)
        else Icon(Icons.Outlined.StarOutline, "Keep this music", tint = Palette.textDim)
    }
}

/**
 * One piece of music that can be played again and kept: in the Saved list, History and the
 * summary. Shows nothing if the piece's preset no longer exists. [play] false leaves only the star.
 */
@Composable
fun MusicPieceRow(vm: MainViewModel, piece: MusicPiece, detail: String, play: Boolean = true) {
    val label = recordedPieceLabel(piece) ?: return
    val saved by vm.store.savedMusic.collectAsState()
    val room by vm.listening.state.collectAsState()
    val practiceMusic by vm.controller.music.collectAsState()
    val practiceMusicOn by vm.controller.musicOn.collectAsState()
    val key = piece.playbackKey
    val sounding = room?.piece?.playbackKey == key || (practiceMusic?.piece?.playbackKey == key && practiceMusicOn)
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().then(if (play) Modifier.clickable { vm.playAgain(piece) } else Modifier).padding(vertical = 4.dp, horizontal = 4.dp)) {
        Icon(when { sounding -> Icons.Filled.GraphicEq; play -> Icons.Filled.PlayArrow; else -> Icons.Outlined.MusicNote }, null,
            tint = if (sounding) Palette.gold else Palette.textDim, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = if (sounding) Palette.gold else Palette.text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
        }
        KeepButton(vm, piece, saved)
    }
}

/** "Choir · rain", for the practice screen and Settings. */
fun musicLabel(preset: MusicPreset, nature: Ambience, scale: String? = null, arrangement: ChoirArrangement? = null, mehfil: MehfilArrangement? = null, version: MehfilVersion = MehfilVersion.COURTYARD): String =
    listOfNotNull(preset.title(arrangement, mehfil, version), scale, nature.label.lowercase().takeIf { nature != Ambience.NONE }).joinToString(" · ")

@Composable
private fun <T> LayerPicker(title: String, selected: T, choices: List<T>, label: (T) -> String, choose: (T) -> Unit) {
    var expanded by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$title: ${label(selected)}")
        }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(label(choice)) },
                    onClick = { expanded = false; choose(choice) })
            }
        }
    }
}
