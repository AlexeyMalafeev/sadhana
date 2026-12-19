package sadhana.core

import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionParams
import sadhana.core.plan.Timing
import kotlin.random.Random

fun main() {
    val cases = listOf(
        SessionParams(Style.HATHA, Focus.BALANCED, 12, 1.0, 15, 300),
        SessionParams(Style.HATHA, Focus.HIPS, 10, 1.0, 15, 300, sunRounds = 2),
        SessionParams(Style.HATHA, Focus.SPINE, 8, 1.0, 15, 300, maxLevel = 3),
        SessionParams(Style.HATHA, Focus.GENTLE, 9, 1.0, 15, 300),
        SessionParams(Style.YIN, Focus.BALANCED, 5, 0.8, 30, 300),
        SessionParams(Style.YIN, Focus.HIPS, 6, 0.8, 30, 300),
        SessionParams(Style.YIN, Focus.SHOULDERS, 5, 0.8, 30, 300),
        SessionParams(Style.HATHA, Focus.NO_MAT, 10, 1.0, 15, 120),
        SessionParams(Style.YIN, Focus.DIGESTION, 6, 0.8, 30, 300),
    )
    for ((i, p) in cases.withIndex()) {
        val plan = Generator(random = Random(i * 31 + 5)).generate(p)
        println("== ${p.style} / ${plan.focus} / ${p.poseCount} poses: ${plan.totalSec / 60} min ${plan.totalSec % 60} s (estimate ${Timing.estimate(p) / 60} min)")
        for (item in plan.items) when (item) {
            is PlanItem.Pose -> println("   %-11s %-36s %s".format(item.role.label, item.asana.english, if (item.sides) "${item.holdSec}s ×2" else "${item.holdSec}s"))
            is PlanItem.Sun -> println("   %-11s Sun Salutation × ${item.rounds}".format(""))
        }
    }
}
