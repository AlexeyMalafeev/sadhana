package sadhana.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sadhana.core.library.Library
import sadhana.core.model.Asana
import sadhana.core.model.Focus
import sadhana.core.plan.PlanItem
import sadhana.core.plan.ReplacementChoices

@Composable
fun PreviewScreen(vm: MainViewModel, onBack: () -> Unit, onPose: (String) -> Unit, onBegin: () -> Unit) {
    val plan by vm.draft.collectAsState()
    val p = plan ?: run {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs by vm.store.prefs.collectAsState()
    val settings by vm.store.settings.collectAsState()
    LaunchedEffect(prefs.excluded, settings.learnedPoses) {
        vm.refreshBlocked()?.let { snackbar.showSnackbar(it) }
    }
    var removing by remember(p) { mutableStateOf<IntRange?>(null) }
    removing?.let { group ->
        val names = group.map { (p.items[it] as PlanItem.Pose).asana.english }
        val count = group.sumOf { p.items[it].poseCount }
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove linked poses?") },
            text = { Text("${names.joinToString()} belong together in this practice. Remove all $count poses?") },
            confirmButton = { TextButton(onClick = { removing = null; vm.remove(group.first) }) { Text("Remove all") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
    var choosingIndex by remember(p) { mutableStateOf<Int?>(null) }
    choosingIndex?.let { index ->
        val item = p.items[index] as PlanItem.Pose
        val choices = remember(p, index, prefs, settings) { vm.replacementChoices(p, index) }
        ReplacementPicker(item, choices, onDismiss = { choosingIndex = null }) { replacement ->
            choosingIndex = null
            if (!vm.swap(index, replacement.id)) scope.launch { snackbar.showSnackbar("That pose is no longer available") }
        }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onBegin() }

    Screen("Your practice", onBack = onBack, snackbar = snackbar, bottomBar = {
        Row(Modifier.fillMaxWidth().background(Palette.bg).navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { vm.createPlan() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Outlined.Shuffle, null); Spacer(Modifier.width(8.dp)); Text("Shuffle all")
            }
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else onBegin()
            }, enabled = (p.items.isNotEmpty() || p.params.savasanaSec > 0) &&
                p.poses.none { Library.sourceId(it.asana.id) in prefs.excluded }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Begin") }
        }
    }) { pad ->
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 8.dp)) {
            item {
                val focus = if (p.params.focus == Focus.SURPRISE) "Surprise: ${p.focus.label}" else p.focus.label
                Text("${p.params.style.label} · $focus", style = MaterialTheme.typography.titleMedium, color = Palette.gold)
                Text("${p.poseCount} ${if (p.poseCount == 1) "pose" else "poses"} · ${formatMinutes(p.totalSec)} total",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textDim, modifier = Modifier.padding(bottom = 8.dp))
                if (p.poseCount < p.params.poseCount) {
                    Text("The available poses can’t fill the requested length. Both sides and linked poses stay together.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                }
                OutlinedButton(onClick = {
                    if (!vm.addPose()) scope.launch { snackbar.showSnackbar("No suitable pose fits") }
                }, enabled = p.poseCount < p.params.style.maxPoses) { Text("Add pose") }
            }
            fun roleOf(item: PlanItem?) = (item as? PlanItem.Pose)?.role?.label ?: "Sun Salutation"
            itemsIndexed(p.items) { i, item ->
                val role = roleOf(item)
                if (i == 0 || roleOf(p.items[i - 1]) != role) {
                    Text(role.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.lavender,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
                when (item) {
                    is PlanItem.Pose -> PoseRow(item, showBlock = item.role !in item.asana.roles && p.removalGroup(i).count() == 1,
                        onClick = { onPose(item.asana.id) },
                        onSwap = { if (!vm.swap(i)) scope.launch { snackbar.showSnackbar("No similar pose available") } },
                        onChoose = { choosingIndex = i },
                        onRemove = {
                            val group = p.removalGroup(i)
                            when {
                                group.count() == p.items.size && p.params.savasanaSec == 0 -> scope.launch { snackbar.showSnackbar("Keep at least one practice item") }
                                group.count() > 1 -> removing = group
                                else -> vm.remove(i)
                            }
                        })
                    is PlanItem.Sun -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Icon(Icons.Outlined.WbSunny, null, tint = Palette.gold, modifier = Modifier.size(56.dp).padding(12.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Sun Salutation", style = MaterialTheme.typography.titleMedium)
                            Text("${item.rounds} ${if (item.rounds == 1) "round" else "rounds"} · ${formatTime(item.steps * item.stepSec)}",
                                style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                        }
                        IconButton(onClick = { vm.remove(i) }, enabled = p.items.size > 1 || p.params.savasanaSec > 0) { Icon(Icons.Outlined.Close, "Remove") }
                    }
                }
            }
            item {
                if (p.params.savasanaSec > 0) {
                    Text(p.params.closingName.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.lavender, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    Text("${if (p.params.noMat) "Sit comfortably" else "Corpse pose"} · ${formatMinutes(p.params.savasanaSec)}", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun PoseRow(item: PlanItem.Pose, showBlock: Boolean, onClick: () -> Unit, onSwap: () -> Unit, onChoose: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        PoseImage(item.asana.id, Modifier.size(56.dp), corner = 12.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(item.asana.english, style = MaterialTheme.typography.titleMedium)
            if (showBlock) Text(item.asana.blockLabel(), style = MaterialTheme.typography.labelMedium, color = Palette.gold)
            Text(listOfNotNull(item.asana.sanskrit, holdLabel(item)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Palette.textDim, fontStyle = FontStyle.Normal)
        }
        IconButton(onClick = onSwap) { Icon(Icons.Outlined.Shuffle, "Swap for a similar pose", tint = Palette.gold) }
        IconButton(onClick = onChoose) { Icon(Icons.AutoMirrored.Outlined.ListAlt, "Choose replacement pose", tint = Palette.gold) }
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove", tint = Palette.textDim) }
    }
}

private fun Asana.blockLabel() = roles.joinToString(" · ") { it.label }.ifEmpty { "Counterpose" }

@Composable
private fun ReplacementPicker(item: PlanItem.Pose, choices: ReplacementChoices, onDismiss: () -> Unit, onPick: (Asana) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val pool = if (showAll) choices.all else choices.similar
    val visible = remember(pool, query) { pool.filter { it.matchesSearch(query.trim()) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace ${item.asana.english}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (choices.all.isEmpty()) {
                    Text("No eligible replacement for this pose.")
                    return@Column
                }
                if (choices.similar.size < choices.all.size) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(showAll, role = Role.Checkbox, onValueChange = { showAll = it }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Checkbox(checked = showAll, onCheckedChange = null)
                        Text("Show all eligible poses")
                    }
                }
                if (pool.isEmpty()) {
                    Text("No similar poses in ${item.role.label}.")
                } else {
                    OutlinedTextField(query, { query = it }, placeholder = { Text("Search poses") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (visible.isEmpty()) Text("No matching poses.")
                    key(showAll, query) {
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(visible, key = { it.id }) { choice ->
                                ReplacementRow(item, choice) { onPick(choice) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReplacementRow(item: PlanItem.Pose, choice: Asana, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PoseImage(choice.id, Modifier.size(40.dp), corner = 8.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text(choice.english, style = MaterialTheme.typography.titleSmall)
            val change = when (choice.poseCount - item.poseCount) {
                1 -> "Both sides (+1 pose)"
                -1 -> "−1 pose"
                else -> null
            }
            val block = if (item.role !in choice.roles) choice.blockLabel() else null
            Text(listOfNotNull(choice.sanskrit, block, levelLabel(choice.level), change).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
