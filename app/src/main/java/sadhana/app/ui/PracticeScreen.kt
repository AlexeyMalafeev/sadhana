package sadhana.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sadhana.core.library.SunSalutation
import sadhana.core.model.Asana
import sadhana.core.plan.PlanItem
import sadhana.core.run.Phase
import sadhana.core.run.RunnerState
import sadhana.core.run.Side

@Composable
fun PracticeScreen(vm: MainViewModel, onFinished: () -> Unit, onLeave: () -> Unit, onMusic: () -> Unit) {
    val state by vm.controller.state.collectAsState()
    val musicOn by vm.controller.musicOn.collectAsState()
    val music by vm.controller.music.collectAsState()
    val settings by vm.store.settings.collectAsState()
    var showVoice by rememberSaveable { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    var showHow by rememberSaveable { mutableStateOf(false) }

    val st = state
    LaunchedEffect(st == null, st?.phase) {
        when {
            st?.phase == Phase.DONE -> onFinished()
            st == null -> if (vm.controller.lastRecord.value != null) onFinished() else onLeave()
        }
    }
    BackHandler { confirmEnd = true }
    if (st == null) return

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("End this practice?") },
            text = { Text(if (st.plan.free) "Your practice time will be saved in History." else "The poses you've done so far are saved to your history.") },
            confirmButton = { TextButton(onClick = { confirmEnd = false; vm.controller.stop() }) { Text("End") } },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Continue") } },
        )
    }

    if (showVoice) {
        AlertDialog(
            onDismissRequest = { showVoice = false },
            title = { Text("Practice voice") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PracticeVoiceControls(settings.voiceOn, settings.spokenInstructions, vm.controller::setVoice)
                }
            },
            confirmButton = { TextButton(onClick = { showVoice = false }) { Text("Done") } },
        )
    }

    val asana = currentAsana(st)
    if (showHow && asana != null) {
        AlertDialog(
            onDismissRequest = { showHow = false },
            title = { Text("How to · ${asana.english}") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { HowTo(asana) } },
            confirmButton = { TextButton(onClick = { showHow = false }) { Text("Close") } },
        )
    }

    val plan = st.plan
    val poseNumber = plan.items.take(st.itemIndex + 1).count { it is PlanItem.Pose }
    val total = plan.totalSec * 1000f
    val elapsedFraction = if (total > 0) (1f - st.totalRemainingMs / total).coerceIn(0f, 1f) else 0f

    Column(
        Modifier.fillMaxSize().background(Palette.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            IconButton(onClick = { confirmEnd = true }) { Icon(Icons.Outlined.Close, "End practice") }
            Text(
                when {
                    plan.free -> "Free practice"
                    st.phase == Phase.SAVASANA || st.phase == Phase.DONE || st.item == null -> plan.params.closingName
                    st.item is PlanItem.Sun -> "Sun Salutation"
                    else -> "Pose ${poseNumber.coerceAtLeast(1)} of ${plan.poses.size}"
                },
                style = MaterialTheme.typography.bodyMedium, color = Palette.textDim, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            if (!plan.free) Text(formatTime(((st.totalRemainingMs + 999) / 1000).toInt()), style = MaterialTheme.typography.bodyMedium, color = Palette.textDim,
                modifier = Modifier.padding(end = 4.dp))
            if (!plan.free) IconButton(onClick = { showVoice = true }) {
                Icon(Icons.Outlined.RecordVoiceOver, "Spoken pose instructions")
            }
        }
        LinearProgressIndicator(progress = { elapsedFraction }, modifier = Modifier.fillMaxWidth().height(3.dp),
            color = Palette.goldDim, trackColor = Palette.surfaceHigh)
        Spacer(Modifier.height(16.dp))

        val imageId = imageFor(st)
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            Crossfade(imageId, label = "pose image") { id ->
                if (plan.free || (plan.params.noMat && st.item == null) || st.phase == Phase.SAVASANA || st.phase == Phase.DONE) MoonArt(Modifier.fillMaxSize())
                else PoseImage(id, Modifier.fillMaxSize(), corner = 24.dp, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            if (st.phase == Phase.REST || st.phase == Phase.PREPARE) {
                Text("NEXT", style = MaterialTheme.typography.labelMedium, color = Palette.bg,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                        .background(Palette.gold, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        Spacer(Modifier.height(16.dp))

        if (!plan.free) Text(phaseLine(st).uppercase(), style = MaterialTheme.typography.labelLarge, color = Palette.lavender)
        val (title, subtitle) = names(st)
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = Palette.textDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))

        CountdownRing(st, Modifier.size(if (plan.free) 206.dp else 150.dp))
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            if (!plan.free) IconButton(onClick = { vm.controller.replace() }, enabled = st.phase in setOf(Phase.PREPARE, Phase.REST, Phase.HOLD, Phase.SWITCH) && st.item is PlanItem.Pose,
                modifier = Modifier.size(56.dp)) {
                Icon(Icons.Outlined.Shuffle, "Swap for a similar pose", modifier = Modifier.size(28.dp))
            }
            FilledIconButton(onClick = { vm.controller.togglePause() }, modifier = Modifier.size(76.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Palette.gold)) {
                Icon(if (st.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (st.paused) "Resume" else "Pause", modifier = Modifier.size(40.dp))
            }
            if (!plan.free) IconButton(onClick = { vm.controller.skip() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Outlined.SkipNext, "Skip", modifier = Modifier.size(32.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { vm.controller.setMusicOn(!musicOn) }) {
                Icon(if (musicOn) Icons.Outlined.MusicNote else Icons.Outlined.MusicOff, if (musicOn) "Turn music off" else "Turn music on", tint = Palette.textDim)
            }
            // What plays, quietly; tapping it opens the Listening Room to change it.
            TextButton(onClick = {
                vm.controller.pause()
                onMusic()
            }, modifier = Modifier.weight(1f)) {
                Text(music?.let { if (musicOn) musicLabel(it.preset, it.ambience, it.scaleLabel, it.options.arrangement, it.options.mehfil, it.options.mehfilVersion) else "Music off" } ?: "Music",
                    color = Palette.textDim, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Outlined.Tune, if (plan.free) "Music volume" else "Music and voice volume", tint = Palette.textDim, modifier = Modifier.padding(start = 6.dp).size(18.dp))
            }
            if (asana != null) {
                TextButton(onClick = {
                    vm.controller.pause()
                    showHow = true
                }) {
                    Text("How to", color = Palette.textDim)
                    Icon(Icons.Outlined.Info, null, tint = Palette.textDim, modifier = Modifier.padding(start = 6.dp).size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun currentAsana(st: RunnerState): Asana? = (st.item as? PlanItem.Pose)?.asana?.takeIf { st.phase != Phase.SAVASANA && st.phase != Phase.DONE }

private fun imageFor(st: RunnerState): String? = when (st.phase) {
    Phase.SUN -> SunSalutation.round[st.sunStep].image
    Phase.SAVASANA, Phase.DONE -> "savasana"
    else -> when (val i = st.item) { is PlanItem.Pose -> i.asana.id; is PlanItem.Sun -> SunSalutation.round[0].image; null -> "savasana" }
}

private fun phaseLine(st: RunnerState): String = when (st.phase) {
    Phase.PREPARE -> "Get ready"
    Phase.REST -> if (st.plan.params.style.name == "YIN") "Rebound · next" else "Rest · next"
    Phase.HOLD -> when (st.side) { Side.RIGHT -> "Right side"; Side.LEFT -> "Left side"; null -> if ((st.item as? PlanItem.Pose)?.asana?.dynamic == true) "Move with the breath" else "Hold" }
    Phase.SWITCH -> if (st.plan.params.waitForSide) "Resume for the left side" else "Switch sides"
    Phase.SUN -> SunSalutation.round[st.sunStep].breath + " · round ${st.sunRound + 1}"
    Phase.FREE -> "Free practice"
    Phase.SAVASANA -> if (st.plan.params.noMat) "Sit comfortably" else "Relax completely"
    Phase.DONE -> "Namaste"
}

private fun names(st: RunnerState): Pair<String, String?> = when (st.phase) {
    Phase.SUN -> SunSalutation.round[st.sunStep].let { it.name to "${it.sanskrit} — ${it.cue}" }
    Phase.FREE -> "Time remaining" to null
    Phase.SAVASANA, Phase.DONE -> st.plan.params.closingName to if (st.plan.params.noMat) null else "Corpse pose"
    else -> when (val i = st.item) {
        is PlanItem.Pose -> i.asana.english to i.asana.sanskrit
        is PlanItem.Sun -> "Sun Salutation" to "Surya Namaskara · ${i.rounds} ${if (i.rounds == 1) "round" else "rounds"}"
        null -> st.plan.params.closingName to if (st.plan.params.noMat) null else "Corpse pose"
    }
}

@Composable
private fun CountdownRing(st: RunnerState, modifier: Modifier) {
    val fraction = if (st.phaseMs > 0) st.remainingMs.toFloat() / st.phaseMs else 0f
    val ringColor = when (st.phase) {
        Phase.HOLD, Phase.SUN, Phase.SAVASANA, Phase.FREE -> Palette.gold
        else -> Palette.lavender
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Palette.surfaceHigh, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(ringColor, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatTime(((st.remainingMs + 999) / 1000).toInt()), style = MaterialTheme.typography.displaySmall)
            if (st.paused) Text("paused", style = MaterialTheme.typography.labelMedium, color = Palette.textDim)
        }
    }
}

@Composable
fun HowTo(a: Asana) {
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(a.description, style = MaterialTheme.typography.bodyMedium)
        for (c in a.cues) Text("•  $c", style = MaterialTheme.typography.bodyMedium, color = Palette.textDim)
        a.props?.let { Text("Props: $it", style = MaterialTheme.typography.bodySmall, color = Palette.textDim) }
        a.caution?.let { Text("Caution: $it", style = MaterialTheme.typography.bodySmall, color = Palette.danger) }
    }
}

@Composable
private fun MoonArt(modifier: Modifier) {
    Box(modifier.background(Palette.surface, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // A quiet moon over still water.
            val c = Offset(size.width * 0.5f, size.height * 0.42f)
            drawCircle(Palette.gold.copy(alpha = 0.10f), radius = size.minDimension * 0.34f, center = c)
            drawCircle(Palette.gold.copy(alpha = 0.18f), radius = size.minDimension * 0.22f, center = c)
            drawCircle(Palette.gold.copy(alpha = 0.85f), radius = size.minDimension * 0.12f, center = c)
            for (k in 0 until 4) {
                val y = size.height * (0.74f + k * 0.05f)
                val w = size.width * (0.5f - k * 0.08f)
                drawLine(Color.White.copy(alpha = 0.10f - k * 0.02f), Offset(c.x - w / 2, y), Offset(c.x + w / 2, y), strokeWidth = 3f, cap = StrokeCap.Round)
            }
        }
    }
}
