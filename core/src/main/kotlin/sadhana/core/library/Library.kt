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
    val loadedInversions = setOf("headstand", "shoulderstand", "plough", "y_snail")

    /** Source IDs also apply when a pose has been copied into the other style. */
    fun preparations(id: String): Set<String> = when (sourceId(id)) {
        "bow" -> setOf("cobra", "locust")
        "wheel" -> setOf("bridge")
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

    fun withPlacements(placements: Map<String, PosePlacement>): List<Asana> = if (placements.isEmpty()) all else
        all.flatMap { pose ->
            when (placements[pose.id]) {
                PosePlacement.COPY -> listOf(pose, transfers.getValue(transferId(pose.id, pose.style.other)))
                PosePlacement.MOVE -> listOf(transfers.getValue(transferId(pose.id, pose.style.other)))
                null -> listOf(pose)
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
