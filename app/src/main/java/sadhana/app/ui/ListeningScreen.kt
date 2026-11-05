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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicPreset

private val TIMERS = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 h")

/** Every music preset played live, endlessly, outside a practice. */
@Composable
fun ListeningScreen(vm: MainViewModel, onBack: () -> Unit) {
    val s by vm.store.settings.collectAsState()
    val playing by vm.listening.state.collectAsState()
    val practice by vm.controller.state.collectAsState()
    val blocked = practice != null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(playing != null) { while (playing != null) { now = System.currentTimeMillis(); delay(1000) } }
    // The notification is what lets the music be stopped with the screen off, so ask once.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val play = { p: MusicPreset ->
        if (playing == null && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.listening.play(p)
    }
    val current = playing?.preset ?: s.listenPreset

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
                            Text(current.label, style = MaterialTheme.typography.headlineSmall)
                            Text(current.description, style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                            Spacer(Modifier.padding(top = 6.dp))
                            Text(statusLine(playing, now, blocked), style = MaterialTheme.typography.bodyMedium, color = Palette.gold)
                        }
                        Spacer(Modifier.width(12.dp))
                        FilledIconButton(
                            onClick = { if (playing != null) vm.listening.stop() else play(current) },
                            enabled = !blocked,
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
                Section("Nature sounds") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Ambience.entries.forEachIndexed { i, a ->
                            SegmentedButton(s.listenAmbience == a, { vm.listening.setAmbience(a) },
                                SegmentedButtonDefaults.itemShape(i, Ambience.entries.size), icon = {}) { Text(a.label, maxLines = 1) }
                        }
                    }
                }
            }
            item {
                Section("Stop after") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TIMERS.forEachIndexed { i, (min, label) ->
                            SegmentedButton(s.listenTimerMin == min, { vm.listening.setTimer(min) },
                                SegmentedButtonDefaults.itemShape(i, TIMERS.size), icon = {}) { Text(label, maxLines = 1) }
                        }
                    }
                    Text("The music fades out over the last half minute.", style = MaterialTheme.typography.bodySmall, color = Palette.textDim)
                }
            }
            item {
                Section("Volume") {
                    StepSlider("Volume", (s.listenVolume * 10).toInt(), 1..10, valueText = "${(s.listenVolume * 100).toInt()}%") { v ->
                        vm.listening.setVolume(v / 10f)
                    }
                }
            }
            item {
                Text("MUSIC", style = MaterialTheme.typography.labelMedium, color = Palette.gold,
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp))
            }
            items(MusicPreset.playable) { p ->
                val on = playing?.preset == p
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !blocked) { if (!on) play(p) }.padding(vertical = 10.dp, horizontal = 4.dp)) {
                    Icon(if (on) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow, null,
                        tint = if (on) Palette.gold else Palette.textDim, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.label, style = MaterialTheme.typography.bodyLarge, color = if (on) Palette.gold else Palette.text)
                        Text(p.description, style = MaterialTheme.typography.bodySmall, color = Palette.textDim,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                Text("Everything is synthesised live on the phone and never repeats: each time a preset starts, its key and details are new.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textDim, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
            }
        }
    }
}

private fun statusLine(st: sadhana.app.listen.ListeningPlayer.State?, now: Long, blocked: Boolean): String = when {
    blocked -> "Unavailable during a practice"
    st == null -> "Tap play, or choose music below"
    else -> {
        val elapsed = "Playing · " + clock((now - st.startedAt) / 1000)
        st.endsAt?.let { "$elapsed · stops in ${clock(((it - now) / 1000).coerceAtLeast(0))}" } ?: elapsed
    }
}

private fun clock(sec: Long): String = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
