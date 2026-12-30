package sadhana.app.ui

import android.Manifest
import android.os.Build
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import sadhana.app.data.Store
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Timing

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    vm: MainViewModel, onFree: () -> Unit, onCreate: () -> Unit, onLibrary: () -> Unit, onHistory: () -> Unit,
    onSettings: () -> Unit, onResume: () -> Unit, running: Boolean,
    onListen: () -> Unit, listening: String?,
) {
    val s by vm.store.settings.collectAsState()
    val history by vm.store.history.collectAsState()
    val st = s.forStyle(s.style)
    var free by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onFree() }
    val noMat = vm.focus == Focus.NO_MAT
    val prefs by vm.store.prefs.collectAsState()
    val limit = if (noMat) remember(s, prefs) { vm.standingLimit() } else s.style.maxPoses
    val count = minOf(limit, st.poseCount)

    Screen("Sadhana", actions = {
        IconButton(onClick = onListen) { Icon(Icons.Outlined.Headphones, "Listening Room") }
        IconButton(onClick = onLibrary) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Pose library") }
        IconButton(onClick = onHistory) { Icon(Icons.Outlined.History, "History") }
        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
    }) { pad ->
        val library = remember(s.posePlacements, s.transferHoldSec) { s.poseLibrary() }
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (running) {
                Card(onClick = onResume, colors = CardDefaults.cardColors(containerColor = Palette.secondaryContainer())) {
                    Text("A practice is in progress — tap to return", modifier = Modifier.padding(16.dp))
                }
            }
            Text(streakLine(history, currentPracticeDay()), style = MaterialTheme.typography.bodyMedium, color = Palette.textDim,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            // Music plays from the start now, so a quiet line rather than a card.
            if (listening != null) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onListen).padding(start = 4.dp, top = 2.dp, bottom = 6.dp)) {
                    Icon(Icons.Filled.GraphicEq, null, tint = Palette.goldDim, modifier = Modifier.size(18.dp))
                    Text(listening, style = MaterialTheme.typography.bodyMedium, color = Palette.goldDim, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                }
            }

            Section("Practice", help = if (free) "Choose your own poses and pace. Only the timer and music run."
                    else if (noMat) "Standing poses only. Finish with an optional seated meditation."
                    else if (s.style == Style.HATHA) "Held postures in a classic arc: warm up, standing and balancing poses, backbends, forward bends, twists, inversions, rest."
                    else "Long, passive holds of several minutes, mostly on the floor, working into the hips, spine and connective tissue.") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Style.entries.forEachIndexed { i, style ->
                        SegmentedButton(
                            selected = !free && s.style == style,
                            onClick = { free = false; vm.setStyle(style) },
                            shape = SegmentedButtonDefaults.itemShape(i, Style.entries.size + 1),
                        ) { Text(style.label) }
                    }
                    SegmentedButton(selected = free, onClick = { free = true },
                        shape = SegmentedButtonDefaults.itemShape(Style.entries.size, Style.entries.size + 1)) { Text("Free") }
                }
            }

            if (free) {
                val minutes = s.freeMinutes.coerceIn(1, 120)
                fun duration(value: Int) = vm.updateSettings { it.copy(freeMinutes = value) }
                Section("Free practice") {
                    Text("Choose your own poses. No spoken cues. The bowls ring when time is up, and the practice appears in History.")
                    StepSlider("Duration", minutes, 1..120, valueText = "$minutes min") { duration(it) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { duration(minutes - 1) }, enabled = minutes > 1) { Text("−1 min") }
                        TextButton(onClick = onListen) { Text("Listening Room") }
                        TextButton(onClick = { duration(minutes + 1) }, enabled = minutes < 120) { Text("+1 min") }
                    }
                }
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else onFree()
                }, enabled = !running, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Begin free practice") }
                return@Column
            }

            Section("Focus") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in Focus.forStyle(s.style)) {
                        FilterChip(selected = vm.focus == f, onClick = { vm.focus = f }, label = { Text(f.label) })
                    }
                }
            }

            if (noMat) Text("Standing poses only. You can meditate on a chair at the end.")
            if (vm.focus == Focus.DIGESTION) Text("Favours reclining twists, gentle backbends and folds such as Child’s Pose.")
            if (vm.focus == Focus.GENTLE) Text("Gentle favours easier poses. Some standing and strength work can still appear.")
            Section("Length") {
                if (limit == 0) Text("No standing poses available. Check your pose blocks and difficulty.")
                else StepSlider("Poses (each side counts)", count, 0..limit, valueText = "$count") { v ->
                    vm.updateSettings { it.withStyle(it.style, st.copy(poseCount = v)) }
                }
                StepSlider("Hold time", (st.holdScale * 10).toInt(), 5..20, valueText = "×%.1f".format(st.holdScale)) { v ->
                    vm.updateSettings { it.withStyle(it.style, st.copy(holdScale = v / 10.0)) }
                }
                StepSlider("Rest between poses", st.restSec, 0..60, step = 5, valueText = "${st.restSec} s") { v ->
                    vm.updateSettings { it.withStyle(it.style, st.copy(restSec = v)) }
                }
                if (noMat) {
                    val minutes = s.meditationSec / 60
                    StepSlider("Seated meditation", minutes, 0..15, valueText = if (minutes == 0) "Off" else "$minutes min") { v ->
                        vm.updateSettings { it.copy(meditationSec = v * 60) }
                    }
                } else StepSlider("Savasana", st.savasanaSec / 60, 0..15, valueText = if (st.savasanaSec == 0) "Off" else "${st.savasanaSec / 60} min") { v ->
                    vm.updateSettings { it.withStyle(it.style, st.copy(savasanaSec = v * 60)) }
                }
                if (!noMat && s.style == Style.HATHA) {
                    StepSlider("Sun Salutations", s.sunRounds, 0..6, valueText = when (s.sunRounds) { 0 -> "Off"; 1 -> "1 round"; else -> "${s.sunRounds} rounds" }) { v ->
                        vm.updateSettings { it.copy(sunRounds = v) }
                    }
                }
            }

            val params = vm.params(s).copy(poseCount = count)
            val hasPractice = params.poseCount > 0 || params.savasanaSec > 0 || params.sunRounds > 0
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                val estimate = when {
                    hasPractice -> "About ${formatMinutes(Timing.estimate(params, library))}"
                    noMat -> "Add a standing pose or seated meditation."
                    s.style == Style.HATHA -> "Add a pose, Sun Salutations or Savasana."
                    else -> "Add a pose or Savasana."
                }
                Text(estimate, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Button(onClick = onCreate, enabled = hasPractice, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Create practice", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun streakLine(history: List<sadhana.app.data.SessionRecord>, today: LocalDate): String {
    if (history.isEmpty()) return "Welcome. Create a practice to begin."
    val streak = Store.streak(history, today)
    val last = history.maxOf(Store::dayOf)
    if (last > today) return "Last practice logged for $last"
    val days = ChronoUnit.DAYS.between(last, today)
    val lastText = when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }
    return if (streak >= 2) "$streak days in a row · last practice $lastText" else "Last practice $lastText"
}

@Composable
private fun Palette.secondaryContainer() = MaterialTheme.colorScheme.secondaryContainer
