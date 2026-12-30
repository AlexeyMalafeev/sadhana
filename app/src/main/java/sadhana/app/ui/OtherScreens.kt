package sadhana.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import sadhana.app.data.SessionRecord
import sadhana.app.data.Store
import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.model.Asana
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Timing
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.format.FormatStyle
import java.time.format.TextStyle

private fun SessionRecord.practiceContents(): String {
    if (freePractice) return "Unguided"
    if (savasanaOnly) return if (focus == Focus.NO_MAT) "Seated meditation" else "Savasana"
    val rounds = if (sunRounds == 1) "1 Sun Salutation round" else "$sunRounds Sun Salutation rounds"
    if (poseCount == 0 && sunRounds > 0) return rounds
    val poses = if (poseCount == 1) "1 pose" else "$poseCount poses"
    return if (sunRounds > 0) "$poses and $rounds" else poses
}

private fun SessionRecord.poseLabel(index: Int, pose: Asana): String {
    val holds = poseHolds.getOrNull(index)
    return when {
        holds == 2 -> "${pose.english} · both sides"
        holds == 1 && pose.sides -> "${pose.english} · right side only"
        else -> pose.english
    }
}

@Composable
fun SummaryScreen(vm: MainViewModel, onDone: () -> Unit) {
    val rec by vm.controller.lastRecord.collectAsState()
    val r = rec
    Screen("Namaste") { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (r == null) { Button(onClick = onDone) { Text("Done") }; return@Column }
            Text(if (r.finished) "Practice complete" else "Practice ended early", style = MaterialTheme.typography.headlineSmall)
            Text("${if (r.freePractice) "Free practice" else "${r.style.label} · ${r.focus.label}"} · ${formatTime(r.durationSec)}", color = Palette.gold)
            Text(r.practiceContents(), color = Palette.textDim)
            Spacer(Modifier.height(8.dp))
            for ((index, id) in r.poseIds.withIndex()) Library[id]?.let { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PoseImage(a.id, Modifier.size(44.dp), corner = 10.dp)
                    Text(r.poseLabel(index, a), modifier = Modifier.padding(start = 12.dp))
                }
            }
            r.music?.let { MusicPieceRow(vm, it, "The music of this practice. Star it to keep it in the Listening Room", play = false) }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Done") }
        }
    }
}

@Composable
fun LibraryScreen(vm: MainViewModel, onBack: () -> Unit, onPose: (String) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var editingHoldFor by rememberSaveable { mutableStateOf<String?>(null) }
    val prefs by vm.store.prefs.collectAsState()
    val settings by vm.store.settings.collectAsState()
    Screen("Pose library", onBack = onBack) { pad ->
        val placements = settings.posePlacements
        val library = remember(placements, settings.transferHoldSec) { settings.poseLibrary() }
        val style = Style.entries.getOrNull(tab)
        val listState = key(tab) { rememberLazyListState() }
        val poses = remember(style, query, library) {
            library.filter { pose ->
                val inTab = if (style == null) Library.sourceId(pose.id) != pose.id else pose.style == style
                inTab && pose.matchesSearch(query)
            }.sortedBy { it.english }
        }
        editingHoldFor?.takeIf { it in placements }?.let { sourceId ->
            val source = Library.require(sourceId)
            TransferHoldDialog(
                source, settings.transferHoldSec[sourceId], settings.forStyle(source.style.other).holdScale,
                onClose = { editingHoldFor = null },
                onSave = { seconds ->
                    vm.setTransferHold(sourceId, seconds)
                    editingHoldFor = null
                },
            )
        }
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab, containerColor = Palette.bg) {
                Style.entries.forEachIndexed { i, s -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(s.label) }) }
                Tab(selected = style == null, onClick = { tab = Style.entries.size }, text = { Text("Transfers") })
            }
            OutlinedTextField(query, { query = it }, placeholder = { Text("Search names or body areas") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp))
            Text("Star a pose to see it more often; block it to never get it.", style = MaterialTheme.typography.bodySmall,
                color = Palette.textDim, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn(state = listState, contentPadding = PaddingValues(16.dp, 8.dp)) {
                if (poses.isEmpty()) {
                    item {
                        Text(if (style == null && query.isBlank()) "No transferred poses." else "No matching poses.",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textDim)
                    }
                }
                items(poses, key = { it.id }) { a ->
                    val sourceId = Library.sourceId(a.id)
                    val original = sourceId == a.id
                    val placement = placements[sourceId]
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onPose(a.id) }.padding(vertical = 6.dp)) {
                        PoseImage(a.id, Modifier.size(52.dp), corner = 12.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(a.english, style = MaterialTheme.typography.titleMedium,
                                color = if (sourceId in prefs.excluded) Palette.textDim else Palette.text)
                            Text(listOfNotNull(a.sanskrit, levelLabel(a.level),
                                if (sourceId in Library.optInPoses && sourceId !in settings.learnedPoses) "Opt in to include" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                            if (placement != null) {
                                val origin = if (original) a.style else a.style.other
                                val action = if (placement == PosePlacement.COPY) "Copied" else "Moved"
                                Text("$action from ${origin.label} to ${origin.other.label}",
                                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                            }
                            if (!original && a.holdStyle == a.style) {
                                val perSide = if (a.sides) " per side" else ""
                                Text("Custom hold · ${secLabel(a.hold)}$perSide at ×1.0",
                                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                            }
                        }
                        PrefButtons(vm, sourceId, prefs.favorites, prefs.excluded)
                        PosePlacementMenu(a, original, placement, onEditHold = { editingHoldFor = sourceId }) {
                            vm.placePose(sourceId, it)
                        }
                    }
                }
            }
        }
    }
}

internal fun Asana.matchesSearch(query: String) =
    query.isBlank() || english.contains(query, true) || sanskrit?.contains(query, true) == true ||
        targets.any { it.label.contains(query, true) }

@Composable
private fun PosePlacementMenu(
    pose: Asana, original: Boolean, placement: PosePlacement?, onEditHold: () -> Unit, onChange: (PosePlacement?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val otherStyle = pose.style.other.label
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "Transfer options for ${pose.english}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (placement != PosePlacement.COPY) {
                DropdownMenuItem(text = { Text("Copy to $otherStyle") }, onClick = {
                    open = false
                    onChange(PosePlacement.COPY)
                })
            }
            if (original || placement == PosePlacement.COPY) {
                DropdownMenuItem(text = { Text(if (original) "Move to $otherStyle" else "Keep only in ${pose.style.label}") }, onClick = {
                    open = false
                    onChange(PosePlacement.MOVE)
                })
            }
            if (placement != null) {
                val destination = if (original) otherStyle else pose.style.label
                DropdownMenuItem(text = { Text("Hold time in $destination") }, onClick = {
                    open = false
                    onEditHold()
                })
                DropdownMenuItem(text = { Text("Revert transfer") }, onClick = {
                    open = false
                    onChange(null)
                })
            }
        }
    }
}

@Composable
private fun TransferHoldDialog(source: Asana, customSec: Int?, scale: Double, onClose: () -> Unit, onSave: (Int?) -> Unit) {
    val destination = source.style.other
    val originalSec = Timing.holdFor(source, 1.0)
    val startSec = customSec?.takeIf { Library.isValidTransferHold(destination, it) }
        ?: Timing.holdFor(originalSec, destination, 1.0)
    var input by rememberSaveable(source.id) { mutableStateOf(startSec.toString()) }
    val seconds = input.toIntOrNull()?.takeIf { Library.isValidTransferHold(destination, it) }
    val perSide = if (source.sides) " per side" else ""
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Hold time in ${destination.label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${source.english} · original hold ${secLabel(originalSec)}$perSide at ×1.0")
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Seconds$perSide at ×1.0") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotEmpty() && seconds == null,
                    supportingText = { Text("${destination.minHoldSec}–${Library.MAX_TRANSFER_HOLD_SEC} seconds in steps of ${destination.holdStepSec}") },
                )
                if (seconds != null) {
                    val plannedSec = Timing.holdFor(seconds, destination, scale)
                    Text("At your ${destination.label} scale of ×$scale, the hold is ${secLabel(plannedSec)}$perSide.")
                }
                if (customSec != null) {
                    TextButton(onClick = { onSave(null) }) { Text("Use original timing") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { seconds?.let(onSave) }, enabled = seconds != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun PrefButtons(vm: MainViewModel, id: String, favorites: Set<String>, excluded: Set<String>) {
    IconButton(onClick = { vm.store.toggleFavorite(id) }) {
        if (id in favorites) Icon(Icons.Filled.Star, "Unstar", tint = Palette.gold) else Icon(Icons.Outlined.StarOutline, "Star", tint = Palette.textDim)
    }
    IconButton(onClick = { vm.store.toggleExcluded(id) }) {
        if (id in excluded) Icon(Icons.Filled.Block, "Unblock", tint = Palette.danger) else Icon(Icons.Outlined.Block, "Block", tint = Palette.textDim)
    }
}

fun levelLabel(level: Int) = when (level) { 1 -> "beginner"; 2 -> "intermediate"; else -> "advanced" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PoseDetailScreen(vm: MainViewModel, id: String, onBack: () -> Unit) {
    val base = Library[id] ?: return
    val prefs by vm.store.prefs.collectAsState()
    val settings by vm.store.settings.collectAsState()
    val context = LocalContext.current
    val credit = remember(id) { PoseImages.credit(context, id) }
    Screen(base.english, onBack = onBack, actions = { PrefButtons(vm, Library.sourceId(id), prefs.favorites, prefs.excluded) }) { pad ->
        val library = remember(settings.posePlacements, settings.transferHoldSec) { settings.poseLibrary() }
        val a = library.find { it.id == id } ?: base
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PoseImage(id, Modifier.fillMaxWidth().aspectRatio(4f / 3f), corner = 20.dp, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            if (credit != null) {
                // Generated images have no licence or source page; the credit is then plain text.
                Text("Image: " + listOf(credit.author, credit.license, credit.note).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim,
                    modifier = if (credit.url.isBlank()) Modifier
                    else Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(credit.url))) })
            }
            a.sanskrit?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontStyle = FontStyle.Italic, color = Palette.textDim) }
            Text(listOf(a.style.label, levelLabel(a.level), if (a.sides) "both sides" else null,
                "${secLabel(a.hold)}${if (a.sides) " per side" else ""} at ×1.0").filterNotNull().joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = Palette.gold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in a.targets) AssistChip(onClick = {}, label = { Text(t.label) })
            }
            val source = Library.sourceId(id)
            if (source != id) {
                val origin = Library.require(source).style.label
                val timing = if (a.holdStyle == a.style) "Uses a custom hold in ${a.style.label}." else "Uses the original hold time."
                Text("Personal addition from $origin. $timing")
            }
            if (source in Library.optInPoses) {
                SwitchRow("Include in practices", source in settings.learnedPoses,
                    "Enable once you have learned this pose with a teacher. Difficulty and blocks still apply.") { enabled ->
                    vm.updateSettings { it.copy(learnedPoses = if (enabled) it.learnedPoses + source else it.learnedPoses - source) }
                }
            }
            HowTo(a)
            val preparations = Library.preparations(id)
            if (preparations.isNotEmpty()) {
                Text("Prepared by " + preparations.joinToString(" or ") { Library.require(it).english },
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                if (library.none { it.style == a.style && Library.sourceId(it.id) in preparations }) {
                    Text("Add a preparation to ${a.style.label} to use this pose in a practice.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                }
            }
            if (a.counter.isNotEmpty()) {
                Text("Always followed by " + a.counter.mapNotNull { Library[it]?.english }.joinToString(" or "),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                if (library.none { it.id in a.counter }) {
                    Text("Add one of these poses to ${a.style.label} to use this pose in a practice.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(vm: MainViewModel, onBack: () -> Unit, onPose: (String) -> Unit) {
    val history by vm.store.history.collectAsState()
    var open by remember { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val fmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val today = currentPracticeDay()
    val ordered = remember(history) {
        history.sortedWith(compareByDescending<SessionRecord>(Store::dayOf).thenByDescending { it.startedAt })
    }
    if (adding) {
        AddPracticeDialog(vm.store, fmt, today, onClose = { adding = false })
    }
    Screen("History", onBack = onBack, actions = {
        TextButton(onClick = { adding = true }) {
            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
            Text("Add practice")
        }
    }) { pad ->
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 24.dp)) {
            item {
                val week = history.filter { Store.dayOf(it) in today.minusDays(6)..today }
                val streak = Store.streak(history, today)
                val days = if (streak == 1) "1 day" else "$streak days"
                val sessions = if (week.size == 1) "1 session" else "${week.size} sessions"
                Text("Streak: $days · Last 7 days: $sessions, ${week.sumOf { it.durationSec } / 60} min",
                    color = Palette.gold, modifier = Modifier.padding(vertical = 8.dp))
                if (history.isEmpty()) Text("No practices yet.", color = Palette.textDim)
            }
            itemsIndexed(ordered, key = { _, r -> r.startedAt }) { i, r ->
                val details = if (r.manualDate == null) {
                    Modifier.clickable { open = if (open == r.startedAt) null else r.startedAt }
                } else Modifier
                Column(Modifier.fillMaxWidth().then(details).padding(vertical = 10.dp)) {
                    val date = Store.dayOf(r)
                    val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, fmt.locale)
                    val focus = if (r.manualDate == null) " · ${r.focus.label}" else ""
                    Text("$weekday, ${fmt.format(date)} · ${if (r.freePractice) "Free practice" else "${r.style.label}$focus"}", style = MaterialTheme.typography.titleMedium)
                    val summary = if (r.manualDate != null) "${r.durationSec / 60} min · Logged manually" else
                        "${formatTime(r.durationSec)} · ${r.practiceContents()}${if (!r.finished) " · ended early" else ""}" +
                            (r.music?.takeIf { open != r.startedAt }?.let { recordedPieceLabel(it) }?.let { " · $it" } ?: "")
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                    if (open == r.startedAt) {
                        r.music?.let { MusicPieceRow(vm, it, "Play this music again") }
                        HistoryPoses(r, onPose)
                    }
                }
                // A break in the streak: days without practice between this one and the one before it.
                ordered.getOrNull(i + 1)?.let { older ->
                    val off = ChronoUnit.DAYS.between(Store.dayOf(older), Store.dayOf(r)) - 1
                    if (off >= 1) StreakBreak(off)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPracticeDialog(store: Store, fmt: DateTimeFormatter, today: LocalDate, onClose: () -> Unit) {
    val todayMillis = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    var dateMillis by rememberSaveable { mutableStateOf(todayMillis) }
    val date = Instant.ofEpochMilli(dateMillis).atOffset(ZoneOffset.UTC).toLocalDate()
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    var style by rememberSaveable { mutableStateOf(store.settings.value.style) }
    var duration by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }
    val minutes = duration.toIntOrNull()?.takeIf { it in 1..1440 }

    if (choosingDate) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = dateMillis,
            yearRange = 1900..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { choosingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { dateMillis = it }
                    choosingDate = false
                }, enabled = picker.selectedDateMillis != null) { Text("Use date") }
            },
            dismissButton = { TextButton(onClick = { choosingDate = false }) { Text("Cancel") } },
        ) { DatePicker(picker) }
    } else {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Log a past practice") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { choosingDate = true }) { Text("Date · ${fmt.format(date)}") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in Style.entries) {
                            FilterChip(selected = style == choice, onClick = { style = choice }, label = { Text(choice.label) })
                        }
                    }
                    OutlinedTextField(value = duration, onValueChange = { duration = it },
                        label = { Text("Duration in minutes") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = duration.isNotEmpty() && minutes == null,
                        supportingText = if (duration.isNotEmpty() && minutes == null) {
                            { Text("Enter 1 to 1440 minutes.") }
                        } else null)
                    if (error) Text("Could not save the practice. Try again.", color = Palette.danger)
                }
            },
            confirmButton = {
                TextButton(enabled = minutes != null && date <= today, onClick = {
                    if (minutes != null) {
                        try {
                            store.addManualSession(date, style, minutes)
                            onClose()
                        } catch (_: IOException) {
                            error = true
                        }
                    }
                }) { Text("Save practice") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StreakBreak(daysOff: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        HorizontalDivider(Modifier.weight(1f), color = Palette.surfaceHigh)
        Text(if (daysOff == 1L) "1 day off" else "$daysOff days off", style = MaterialTheme.typography.labelMedium,
            color = Palette.lavender, modifier = Modifier.padding(horizontal = 12.dp))
        HorizontalDivider(Modifier.weight(1f), color = Palette.surfaceHigh)
    }
}

@Composable
private fun HistoryPoses(r: SessionRecord, onPose: (String) -> Unit) {
    Column(Modifier.padding(top = 6.dp, start = 8.dp)) {
        for ((index, id) in r.poseIds.withIndex()) Library[id]?.let { a ->
            Text("•  ${r.poseLabel(index, a)}", style = MaterialTheme.typography.bodyMedium, color = Palette.textDim,
                modifier = Modifier.clickable { onPose(id) }.padding(vertical = 2.dp))
        }
    }
}
