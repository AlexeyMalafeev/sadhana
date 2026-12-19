package sadhana.core.run

import sadhana.core.model.Focus
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Style
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionPlan

/** The music comes home to the tonic this long before the practice ends, ahead of the closing bowls. */
private const val SETTLE_MS = 45_000L

/**
 * How full the music should be at this moment of a practice, from 0 to 1
 * ([sadhana.core.audio.Energy]): sparse while getting ready, fullest through the standing,
 * balance and core poses, thinner on the floor, bare in savasana and at rest on the tonic for
 * the last 45 seconds. Yin stays in the lower half throughout.
 */
fun practiceEnergy(s: RunnerState): Float {
    if (s.phase == Phase.FREE) {
        val total = s.plan.totalSec * 1000f
        val settle = minOf(SETTLE_MS.toFloat(), total * .1f)
        if (s.remainingMs <= settle) return 0f
        val progress = s.elapsedMs / (total - settle)
        return .18f + .82f * kotlin.math.sin(Math.PI * progress).toFloat()
    }
    if (s.phase == Phase.DONE || s.totalRemainingMs < SETTLE_MS) return 0f
    return when (s.phase) {
        Phase.PREPARE -> 0.2f
        Phase.SAVASANA -> 0.12f
        // A rest already eases towards what comes next.
        Phase.REST -> if (s.item == null) 0.15f else itemEnergy(s.plan, s.itemIndex) * 0.85f
        else -> itemEnergy(s.plan, s.itemIndex)
    }
}

/** The energy of item [i]. A Hatha practice has one peak at full energy: its last most demanding item. */
fun itemEnergy(plan: SessionPlan, i: Int): Float {
    val gentle = plan.focus == Focus.GENTLE
    val base = baseEnergy(plan.items[i])
    if (gentle) return base * 0.75f
    if (plan.params.style == Style.HATHA && base >= 0.75f && i == plan.items.indices.maxByOrNull { baseEnergy(plan.items[it]) + it * 1e-4f }) return 1f
    return base
}

private fun baseEnergy(item: PlanItem): Float = when (item) {
    is PlanItem.Sun -> 0.75f
    is PlanItem.Pose -> {
        val a = item.asana
        val role = when (item.role) {
            Role.WARMUP -> 0.4f
            Role.STANDING, Role.BALANCE, Role.CORE -> 0.8f
            Role.BACKBEND -> 0.7f
            Role.SEATED -> 0.5f
            Role.TWIST -> 0.45f
            Role.INVERSION -> 0.4f
            Role.COOLDOWN -> 0.25f
            Role.YIN_OPENING -> 0.25f
            Role.YIN_HIPS, Role.YIN_UPPER -> 0.4f
            Role.YIN_BACKBEND -> 0.45f
            Role.YIN_FORWARD -> 0.35f
            Role.YIN_TWIST -> 0.3f
            Role.YIN_CLOSING -> 0.2f
        }
        if (a.style == Style.YIN) role
        else (role + (if (a.position == Position.STANDING) 0.05f else if (a.position == Position.SUPINE) -0.08f else 0f) +
            (if (a.dynamic) 0.05f else 0f) + 0.03f * (a.level - 1)).coerceIn(0.15f, 0.92f)
    }
}
