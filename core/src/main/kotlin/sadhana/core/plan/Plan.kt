package sadhana.core.plan

import kotlinx.serialization.Serializable
import sadhana.core.library.Library
import sadhana.core.library.SunSalutation
import sadhana.core.model.Asana
import sadhana.core.model.Focus
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Style
import kotlin.math.roundToInt

@Serializable
data class SessionParams(
    val style: Style,
    val focus: Focus,
    /** Requested holds, counting each side separately. */
    val poseCount: Int,
    val holdScale: Double,
    val restSec: Int,
    val savasanaSec: Int,
    /** Hatha only; 0 turns Sun Salutations off. */
    val sunRounds: Int = 0,
    val sunStepSec: Int = 4,
    val switchSec: Int = 5,
    val prepSec: Int = 10,
    /** 1 beginner, 2 intermediate, 3 advanced. */
    val maxLevel: Int = 2,
    val manualYinSides: Boolean = false,
    val freeSec: Int = 0,
) {
    val noMat get() = focus == Focus.NO_MAT
    val closingName get() = if (noMat) "Seated meditation" else "Savasana"
    val waitForSide get() = style == Style.YIN && manualYinSides
    val timedSwitchSec get() = if (waitForSide) 0 else switchSec
}

data class Preferences(
    val excluded: Set<String> = emptySet(),
    val favorites: Set<String> = emptySet(),
)

@Serializable
sealed interface PlanItem {
    val poseCount: Int

    @Serializable
    data class Pose(val asana: Asana, val role: Role, val holdSec: Int) : PlanItem {
        val sides get() = asana.sides
        override val poseCount get() = asana.poseCount
    }

    @Serializable
    data class Sun(val rounds: Int, val stepSec: Int) : PlanItem {
        val steps get() = rounds * SunSalutation.round.size
        override val poseCount get() = 0
    }
}

@Serializable
data class SessionPlan(
    val params: SessionParams,
    /** The focus actually used ("Surprise me" resolved to a concrete focus). */
    val focus: Focus,
    val items: List<PlanItem>,
) {
    val free get() = params.freeSec > 0

    /** Adjacent poses linked by required counterposes, including chains such as Shoulderstand, Plough, Fish. */
    fun removalGroup(index: Int): IntRange {
        fun linked(i: Int): Boolean {
            val lead = items.getOrNull(i) as? PlanItem.Pose ?: return false
            val next = items.getOrNull(i + 1) as? PlanItem.Pose ?: return false
            return next.asana.id in lead.asana.counter || Library.sourceId(lead.asana.id) in Library.preparations(next.asana.id)
        }
        var first = index
        var last = index
        while (linked(first - 1)) first--
        while (linked(last)) last++
        return first..last
    }

    val poses get() = items.filterIsInstance<PlanItem.Pose>()
    val poseCount get() = items.sumOf { it.poseCount }
    val totalSec get() = Timing.total(this)

    fun withItems(items: List<PlanItem>) =
        copy(params = params.copy(poseCount = items.sumOf { it.poseCount }), items = items)
}

object Timing {
    fun holdFor(asana: Asana, scale: Double): Int = holdFor(asana.hold, asana.holdStyle, scale)

    fun holdFor(baseSec: Int, style: Style, scale: Double): Int =
        maxOf(style.minHoldSec, (baseSec * scale / style.holdStepSec).roundToInt() * style.holdStepSec)

    fun itemSec(item: PlanItem, p: SessionParams): Int = when (item) {
        is PlanItem.Pose -> if (item.sides) item.holdSec * 2 + p.timedSwitchSec else item.holdSec
        is PlanItem.Sun -> item.steps * item.stepSec
    }

    /** Rest follows every item except the last one when there is no savasana. */
    fun restCount(items: Int, p: SessionParams) = if (p.savasanaSec > 0) items else maxOf(0, items - 1)

    fun total(plan: SessionPlan): Int {
        val p = plan.params
        if (plan.free) return p.freeSec
        return p.prepSec + plan.items.sumOf { itemSec(it, p) } + restCount(plan.items.size, p) * p.restSec + p.savasanaSec
    }

    /** Estimate seconds per hold. A pair has one switch and only one rest between it and the next item. */
    fun estimate(p: SessionParams, library: List<Asana> = Library.all): Int {
        if (p.freeSec > 0) return p.freeSec
        val pool = library.filter {
            (!p.noMat || it.position == Position.STANDING) && it.style == p.style && it.roles.isNotEmpty() &&
                it.level <= p.maxLevel && it.poseCount <= p.poseCount
        }
        val holds = pool.sumOf { it.poseCount }
        val seconds = pool.sumOf { a ->
            holdFor(a, p.holdScale) * a.poseCount + (if (a.sides) p.timedSwitchSec else 0) + p.restSec
        }
        val poses = if (holds == 0) 0.0 else seconds.toDouble() * p.poseCount / holds
        val sun = if (!p.noMat && p.style == Style.HATHA) p.sunRounds * SunSalutation.round.size * p.sunStepSec else 0
        val sunRest = if (sun > 0) p.restSec else 0
        val lastRest = if (p.savasanaSec == 0 && (holds > 0 || sun > 0)) p.restSec else 0
        return (p.prepSec + poses + sun + sunRest - lastRest + p.savasanaSec).roundToInt()
    }
}
