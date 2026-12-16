package sadhana.core.library

import kotlinx.serialization.Serializable
import sadhana.core.model.Asana
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Role.BACKBEND
import sadhana.core.model.Role.BALANCE
import sadhana.core.model.Role.COOLDOWN
import sadhana.core.model.Role.CORE
import sadhana.core.model.Role.INVERSION
import sadhana.core.model.Role.SEATED
import sadhana.core.model.Role.STANDING
import sadhana.core.model.Role.TWIST
import sadhana.core.model.Role.WARMUP
import sadhana.core.model.Role.YIN_BACKBEND
import sadhana.core.model.Role.YIN_CLOSING
import sadhana.core.model.Role.YIN_FORWARD
import sadhana.core.model.Role.YIN_HIPS
import sadhana.core.model.Role.YIN_OPENING
import sadhana.core.model.Role.YIN_TWIST
import sadhana.core.model.Role.YIN_UPPER
import sadhana.core.model.Style
import sadhana.core.model.Target

@Serializable
enum class PosePlacement { COPY, MOVE }

object Library {
    const val MAX_TRANSFER_HOLD_SEC = 600
    val optInPoses = setOf(
        "headstand", "shoulderstand", "plough", "y_snail", "supported_inversion",
        "overhead_dancer", "shoulder_press", "rooster", "bound_revolved_side_angle", "noose",
        "one_legged_wheel", "king_pigeon", "kneeling_pigeon",
    )

    /** Source IDs also apply when a pose has been copied into the other style. */
    fun preparations(id: String): Set<String> = when (sourceId(id)) {
        "bow" -> setOf("cobra", "locust")
        "wheel", "one_legged_wheel" -> setOf("bridge")
        "king_pigeon" -> setOf("pigeon")
        "kneeling_pigeon" -> setOf("low_lunge")
        else -> emptySet()
    }

    val all: List<Asana> = HATHA_POSES + YIN_POSES
    private val originals = all.associateBy { it.id }
    private val transfers = all.associate { original ->
        val style = original.style.other
        val pose = original.copy(
            id = transferId(original.id, style),
            style = style,
            roles = original.roles.mapTo(mutableSetOf()) { destinationRole(it, original) },
            counter = original.counter.map { transferId(it, style) },
        )
        pose.id to pose
    }
    private val sources = all.associate { transferId(it.id, it.style.other) to it.id }

    // Both IDs stay resolvable even after a library edit, because history stores pose IDs.
    operator fun get(id: String): Asana? = originals[id] ?: transfers[id]
    fun require(id: String): Asana = get(id) ?: error("Unknown pose $id")
    fun sourceId(id: String): String = sources[id] ?: id
    fun forStyle(style: Style) = all.filter { it.style == style }

    fun isValidTransferHold(style: Style, seconds: Int): Boolean =
        seconds in style.minHoldSec..MAX_TRANSFER_HOLD_SEC && seconds % style.holdStepSec == 0

    fun withPlacements(placements: Map<String, PosePlacement>, transferHoldSec: Map<String, Int> = emptyMap()): List<Asana> =
        if (placements.isEmpty()) all else all.flatMap { pose ->
            val placement = placements[pose.id] ?: return@flatMap listOf(pose)
            val destination = pose.style.other
            val transfer = transfers.getValue(transferId(pose.id, destination))
            val seconds = transferHoldSec[pose.id]?.takeIf { isValidTransferHold(destination, it) }
            val placed = if (seconds == null) transfer else transfer.copy(hold = seconds, holdStyle = destination)
            when (placement) {
                PosePlacement.COPY -> listOf(pose, placed)
                PosePlacement.MOVE -> listOf(placed)
            }
        }

    private fun transferId(id: String, style: Style) = if (style == Style.YIN) "y_from_$id" else "h_from_$id"

    private fun destinationRole(role: Role, pose: Asana): Role = when (role) {
        WARMUP -> YIN_OPENING
        COOLDOWN -> YIN_CLOSING
        BACKBEND -> YIN_BACKBEND
        TWIST -> YIN_TWIST
        STANDING, BALANCE -> YIN_HIPS
        CORE, INVERSION -> YIN_UPPER
        SEATED -> if (Target.HAMSTRINGS in pose.targets) YIN_FORWARD else YIN_HIPS
        YIN_OPENING -> WARMUP
        YIN_CLOSING -> COOLDOWN
        YIN_BACKBEND -> BACKBEND
        YIN_TWIST -> TWIST
        YIN_UPPER -> WARMUP
        YIN_HIPS, YIN_FORWARD -> if (pose.position == Position.STANDING) STANDING else SEATED
    }
}
