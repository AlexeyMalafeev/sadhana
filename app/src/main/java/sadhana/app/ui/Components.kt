package sadhana.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import sadhana.core.plan.PlanItem
import sadhana.core.run.Phase
import sadhana.core.run.RunnerState
import sadhana.core.run.Side
import sadhana.core.library.Library
import sadhana.core.library.SunSalutation

/** Pose images live in assets/images/<id>.jpg; credits in assets/credits.json. */
object PoseImages {
    private val cache = LruCache<String, ImageBitmap>(24)
    private val creditsJson = Json { ignoreUnknownKeys = true }
    private var names: Set<String>? = null
    private var credits: Map<String, Credit>? = null

    @Serializable
    data class Credit(val file: String, val author: String, val license: String, val url: String, val note: String = "")

    fun has(context: Context, id: String): Boolean {
        val n = names ?: (context.assets.list("images")?.toSet() ?: emptySet()).also { names = it }
        return "$id.jpg" in n
    }

    fun credit(context: Context, id: String): Credit? {
        val c = credits ?: runCatching {
            val text = context.assets.open("credits.json").bufferedReader().use { it.readText() }
            creditsJson.decodeFromString(MapSerializer(String.serializer(), Credit.serializer()), text)
        }.getOrDefault(emptyMap()).also { credits = it }
        return c[Library.sourceId(id)]
    }

    fun allCredits(context: Context): Map<String, Credit> { credit(context, ""); return credits.orEmpty() }

    suspend fun load(context: Context, id: String): ImageBitmap? {
        cache.get(id)?.let { return it }
        if (!has(context, id)) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("images/$id.jpg").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            }.getOrNull()
        }?.also { cache.put(id, it) }
    }
}

@Composable
fun PoseImage(id: String?, modifier: Modifier = Modifier, corner: Dp = 16.dp, contentScale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, id) { value = id?.let { PoseImages.load(context, Library.sourceId(it)) } }
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(
            Brush.linearGradient(listOf(Palette.surfaceHigh, Palette.surface))
        ),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Outlined.SelfImprovement, contentDescription = null, tint = Palette.goldDim, modifier = Modifier.fillMaxSize(0.45f))
        }
    }
}

fun formatTime(sec: Int): String = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)

fun formatMinutes(sec: Int): String = when {
    sec < 60 -> "$sec s"
    else -> "${(sec + 30) / 60} min"
}

fun holdLabel(p: PlanItem.Pose) = if (p.sides) "${secLabel(p.holdSec)} × 2" else secLabel(p.holdSec)

fun secLabel(s: Int) = if (s >= 60 && s % 60 == 0) "${s / 60} min" else if (s > 90) "%d:%02d".format(s / 60, s % 60) else "$s s"

/** Title and one-line text for the current moment, used by the notification and the practice screen. */
fun describe(st: RunnerState): Pair<String, String> {
    val item = st.item
    val name = if (item == null) st.plan.params.closingName else itemName(item)
    return when (st.phase) {
        Phase.PREPARE -> "Get ready" to "First: $name"
        Phase.REST -> (if (st.plan.params.style.name == "YIN") "Rebound" else "Rest") to "Next: $name"
        Phase.HOLD -> name to when (st.side) { Side.RIGHT -> "Right side"; Side.LEFT -> "Left side"; null -> "Hold" }
        Phase.SWITCH -> "Switch sides" to name
        Phase.SUN -> SunSalutation.round[st.sunStep].name to "Sun Salutation · round ${st.sunRound + 1}"
        Phase.FREE -> "Free practice" to "Time remaining"
        Phase.SAVASANA -> st.plan.params.closingName to if (st.plan.params.noMat) "Sit comfortably" else "Rest completely"
        Phase.DONE -> "Practice complete" to "Namaste"
    }
}

private fun itemName(item: PlanItem): String = when (item) {
    is PlanItem.Pose -> item.asana.english
    is PlanItem.Sun -> "Sun Salutation"
}
