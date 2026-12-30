package sadhana.core.plan

import sadhana.core.model.Focus
import sadhana.core.model.Role
import sadhana.core.model.Role.*
import sadhana.core.model.Style
import kotlin.random.Random

/**
 * The shape of a practice. Roles run in [order]. The first slots go to the [skeleton] (most
 * important roles first, so even a short practice is complete); the rest are spread randomly by
 * [weights], with diminishing returns so no block swells. Focus tilts both.
 *
 * Hatha arc (Stephens, Iyengar): centre and warm up, standing poses, balances, core, backbends,
 * seated forward bends and hip openers, late twists, inversions, cool-down,
 * then Savasana. Yin (Clark, Grilley): a gentle opening, hip and leg poses (the main target area),
 * spinal flexion and extension, a twist, a passive closing pose, then Savasana.
 */
internal object Templates {
    /** The first Hatha warm-up pose has at most this order: seated, supine or gentle all-fours poses. */
    const val STARTER_ORDER = 2

    /**
     * Sort key inside a role block, before the pose's own order. Hatha blocks rely on the
     * hand-set order alone; Yin blocks flow standing, seated, kneeling, prone, supine so you
     * move gradually down to the floor, as Yin practices usually do.
     */
    fun flowRank(a: sadhana.core.model.Asana): Int = if (a.style == Style.HATHA) 0 else when (a.position) {
        sadhana.core.model.Position.STANDING -> 0
        sadhana.core.model.Position.SEATED -> 1
        sadhana.core.model.Position.KNEELING, sadhana.core.model.Position.ALL_FOURS -> 2
        sadhana.core.model.Position.PRONE -> 3
        sadhana.core.model.Position.INVERTED -> 4
        sadhana.core.model.Position.SUPINE -> 5
    }

    fun order(style: Style): List<Role> = Role.entries.filter { it.style == style }

    fun skeleton(style: Style, focus: Focus, random: Random): List<Role> = when (style) {
        Style.HATHA -> when (focus) {
            Focus.NO_MAT -> listOf(STANDING, STANDING, BALANCE, STANDING)
            Focus.HIPS -> listOf(SEATED, STANDING, WARMUP, COOLDOWN, WARMUP, TWIST, BACKBEND, SEATED, BALANCE)
            Focus.SPINE -> listOf(BACKBEND, TWIST, WARMUP, STANDING, SEATED, BACKBEND, COOLDOWN, BALANCE)
            Focus.HAMSTRINGS -> listOf(SEATED, STANDING, WARMUP, SEATED, WARMUP, TWIST, COOLDOWN, BACKBEND, INVERSION)
            Focus.SHOULDERS -> listOf(WARMUP, BACKBEND, WARMUP, STANDING, SEATED, TWIST, BALANCE, COOLDOWN, INVERSION)
            Focus.LEGS -> listOf(STANDING, STANDING, WARMUP, BALANCE, BACKBEND, STANDING, SEATED, TWIST, COOLDOWN)
            Focus.BALANCE_CORE -> listOf(BALANCE, CORE, STANDING, WARMUP, SEATED, TWIST, BACKBEND, BALANCE, COOLDOWN)
            Focus.GENTLE -> listOf(WARMUP, SEATED, COOLDOWN, TWIST, BACKBEND, WARMUP, COOLDOWN)
            else -> {
                val coreFirst = random.nextBoolean()
                listOf(STANDING, SEATED, WARMUP, BACKBEND, TWIST, if (coreFirst) CORE else BALANCE,
                    COOLDOWN, INVERSION, STANDING, if (coreFirst) BALANCE else CORE)
            }
        }
        Style.YIN -> when (focus) {
            Focus.HIPS -> listOf(YIN_HIPS, YIN_HIPS, YIN_TWIST, YIN_OPENING, YIN_BACKBEND, YIN_HIPS, YIN_CLOSING)
            Focus.SPINE -> listOf(YIN_BACKBEND, YIN_FORWARD, YIN_TWIST, YIN_TWIST, YIN_HIPS, YIN_OPENING, YIN_BACKBEND)
            Focus.HAMSTRINGS -> listOf(YIN_FORWARD, YIN_HIPS, YIN_FORWARD, YIN_TWIST, YIN_OPENING, YIN_BACKBEND, YIN_CLOSING)
            Focus.SHOULDERS -> listOf(YIN_UPPER, YIN_HIPS, YIN_UPPER, YIN_BACKBEND, YIN_TWIST, YIN_FORWARD, YIN_OPENING)
            Focus.DIGESTION -> listOf(YIN_TWIST, YIN_BACKBEND, YIN_OPENING, YIN_FORWARD, YIN_CLOSING, YIN_HIPS)
            Focus.GENTLE -> listOf(YIN_OPENING, YIN_HIPS, YIN_CLOSING, YIN_TWIST, YIN_FORWARD, YIN_BACKBEND)
            else -> if (random.nextBoolean()) {
                listOf(YIN_HIPS, YIN_UPPER, YIN_BACKBEND, YIN_FORWARD, YIN_OPENING, YIN_TWIST, YIN_CLOSING)
            } else {
                listOf(YIN_HIPS, YIN_TWIST, YIN_BACKBEND, YIN_FORWARD, YIN_OPENING, YIN_HIPS, YIN_CLOSING)
            }
        }
    }

    fun weights(style: Style, focus: Focus): Map<Role, Double> {
        val base = when (style) {
            Style.HATHA -> mapOf(WARMUP to 1.2, STANDING to 2.4, BALANCE to 1.0, CORE to 0.5, BACKBEND to 1.3,
                SEATED to 1.8, TWIST to 0.9, INVERSION to 0.6, COOLDOWN to 0.9)
            Style.YIN -> mapOf(YIN_OPENING to 0.8, YIN_HIPS to 2.4, YIN_FORWARD to 1.3, YIN_BACKBEND to 1.1,
                YIN_UPPER to 0.4, YIN_TWIST to 0.9, YIN_CLOSING to 0.7)
        }
        val tilt: Map<Role, Double> = when (focus) {
            Focus.HIPS -> mapOf(SEATED to 1.6, COOLDOWN to 1.4, BALANCE to 0.6, CORE to 0.3, BACKBEND to 0.8,
                YIN_HIPS to 1.8, YIN_CLOSING to 1.2)
            Focus.SPINE -> mapOf(BACKBEND to 2.0, TWIST to 2.2, SEATED to 0.8, BALANCE to 0.7, CORE to 0.6,
                YIN_BACKBEND to 1.8, YIN_FORWARD to 1.4, YIN_TWIST to 1.8, YIN_HIPS to 0.6)
            Focus.HAMSTRINGS -> mapOf(SEATED to 1.7, STANDING to 1.2, COOLDOWN to 1.2, BACKBEND to 0.7, BALANCE to 0.7,
                CORE to 0.4, YIN_FORWARD to 2.2, YIN_HIPS to 0.8)
            Focus.SHOULDERS -> mapOf(WARMUP to 1.5, BACKBEND to 1.6, BALANCE to 0.8, SEATED to 0.8,
                YIN_UPPER to 4.0, YIN_BACKBEND to 1.3, YIN_HIPS to 0.6)
            Focus.LEGS -> mapOf(STANDING to 2.2, BALANCE to 1.5, CORE to 1.2, SEATED to 0.6, COOLDOWN to 0.7)
            Focus.BALANCE_CORE -> mapOf(BALANCE to 2.6, CORE to 3.0, STANDING to 0.8, SEATED to 0.7)
            Focus.DIGESTION -> mapOf(YIN_OPENING to 1.4, YIN_BACKBEND to 1.5, YIN_TWIST to 1.8, YIN_HIPS to 0.6)
            Focus.GENTLE -> mapOf(WARMUP to 1.6, STANDING to 0.4, BALANCE to 0.3, CORE to 0.2, BACKBEND to 0.8,
                SEATED to 1.4, TWIST to 1.2, INVERSION to 0.8, COOLDOWN to 2.0,
                YIN_CLOSING to 2.0, YIN_OPENING to 1.5, YIN_BACKBEND to 0.6)
            else -> emptyMap()
        }
        return base.mapValues { (role, w) -> w * (tilt[role] ?: 1.0) }
    }

    // Poses shared with the digestion-themed Yin sequences cited in METHODOLOGY.md.
    val digestionPoses = setOf("y_childs_pose", "y_squat", "y_dangling", "y_swan", "y_butterfly",
        "y_sphinx", "y_supported_bridge", "y_reclining_twist")

    /** No block grows beyond this, however long the practice. */
    fun cap(role: Role, focus: Focus): Int = if (focus == Focus.NO_MAT) Style.HATHA.maxPoses else when (role) {
        WARMUP -> 4; STANDING -> 8; BALANCE -> 4; CORE -> 3; BACKBEND -> 4; SEATED -> 6
        TWIST -> 3; INVERSION -> 3; COOLDOWN -> 3
        YIN_OPENING -> 2; YIN_HIPS -> 5; YIN_FORWARD -> 3; YIN_BACKBEND -> 3; YIN_UPPER -> 3
        YIN_TWIST -> 2; YIN_CLOSING -> 2
    }
}
