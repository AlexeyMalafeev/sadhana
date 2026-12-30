package sadhana.core.model

import kotlinx.serialization.Serializable

enum class Style(val label: String, val minHoldSec: Int, val holdStepSec: Int) {
    HATHA("Hatha", 10, 5), YIN("Yin", 30, 15);

    val maxPoses get() = if (this == HATHA) 24 else 10
    val other get() = if (this == HATHA) YIN else HATHA
}

enum class Position { STANDING, ALL_FOURS, KNEELING, PRONE, SEATED, SUPINE, INVERTED }

enum class Target(val label: String) {
    HIPS("outer hips"),
    GROIN("inner thighs"),
    HIP_FLEXORS("hip flexors"),
    HAMSTRINGS("hamstrings"),
    QUADS("quadriceps"),
    GLUTES("glutes"),
    CALVES("calves & ankles"),
    FEET("feet"),
    LOWER_BACK("lower back"),
    UPPER_BACK("upper back"),
    SPINE("spine"),
    SIDE_BODY("side body"),
    CHEST("chest"),
    SHOULDERS("shoulders"),
    ARMS("arms & wrists"),
    CORE("core"),
    LEGS("leg strength"),
    BALANCE("balance"),
    NECK("neck"),
}

/**
 * The place a pose can take in a practice. A Hatha practice runs through the Hatha roles in
 * declaration order, a Yin practice through the Yin roles (see [sadhana.core.plan.Templates]).
 */
enum class Role(val label: String, val style: Style) {
    WARMUP("Warm-up", Style.HATHA),
    STANDING("Standing", Style.HATHA),
    BALANCE("Balance", Style.HATHA),
    CORE("Core", Style.HATHA),
    BACKBEND("Backbend", Style.HATHA),
    SEATED("Seated", Style.HATHA),
    TWIST("Twist", Style.HATHA),
    INVERSION("Inversion", Style.HATHA),
    COOLDOWN("Cool-down", Style.HATHA),

    YIN_OPENING("Opening", Style.YIN),
    YIN_HIPS("Hips & legs", Style.YIN),
    YIN_BACKBEND("Backbend", Style.YIN),
    YIN_FORWARD("Forward fold", Style.YIN),
    YIN_UPPER("Upper body", Style.YIN),
    YIN_TWIST("Twist", Style.YIN),
    YIN_CLOSING("Closing", Style.YIN),
}

/** What the person chooses to emphasise in a session. */
enum class Focus(val label: String, val styles: Set<Style>, val targets: Set<Target>) {
    BALANCED("Full body", setOf(Style.HATHA, Style.YIN), emptySet()),
    HIPS("Hips", setOf(Style.HATHA, Style.YIN), setOf(Target.HIPS, Target.GROIN, Target.HIP_FLEXORS, Target.GLUTES)),
    SPINE("Spine & back", setOf(Style.HATHA, Style.YIN), setOf(Target.SPINE, Target.LOWER_BACK, Target.UPPER_BACK, Target.SIDE_BODY)),
    HAMSTRINGS("Hamstrings & forward folds", setOf(Style.HATHA, Style.YIN), setOf(Target.HAMSTRINGS, Target.CALVES, Target.LOWER_BACK)),
    SHOULDERS("Shoulders & chest", setOf(Style.HATHA, Style.YIN), setOf(Target.SHOULDERS, Target.CHEST, Target.UPPER_BACK, Target.NECK, Target.ARMS)),
    LEGS("Legs & strength", setOf(Style.HATHA), setOf(Target.LEGS, Target.QUADS, Target.GLUTES, Target.CALVES)),
    BALANCE_CORE("Balance & core", setOf(Style.HATHA), setOf(Target.BALANCE, Target.CORE)),
    DIGESTION("Digestion", setOf(Style.YIN), emptySet()),
    GENTLE("Gentle", setOf(Style.HATHA, Style.YIN), emptySet()),
    NO_MAT("No Mat", setOf(Style.HATHA), emptySet()),
    SURPRISE("Surprise me", setOf(Style.HATHA, Style.YIN), emptySet());

    companion object {
        fun forStyle(style: Style) = entries.filter { style in it.styles }
    }
}

@Serializable
data class Asana(
    val id: String,
    val english: String,
    val sanskrit: String?,
    val style: Style,
    val roles: Set<Role>,
    val position: Position,
    /** Most important first. */
    val targets: List<Target>,
    /** 1 beginner, 2 intermediate, 3 advanced. */
    val level: Int,
    /** True when the pose is held once on each side (right side first). */
    val sides: Boolean,
    /** Hold time per side, in seconds, at hold scale 1.0. */
    val hold: Int,
    /** Position inside its role block: lower comes first. Keeps transitions natural. */
    val order: Int,
    val description: String,
    val cues: List<String>,
    val caution: String? = null,
    /** If not empty, this pose must be followed directly by one of these poses (its counterpose). */
    val counter: List<String> = emptyList(),
    /** Moved with the breath rather than held still (e.g. Cat-Cow). */
    val dynamic: Boolean = false,
    val props: String? = null,
    /** What the voice says, when the English name reads badly aloud. */
    val spoken: String? = null,
    val holdStyle: Style = style,
) {
    /** One count per timed hold, with both sides kept together in the plan. */
    val poseCount get() = if (sides) 2 else 1
    val spokenName get() = spoken ?: english
}
