package sadhana.core.plan

import sadhana.core.library.Library
import sadhana.core.model.Asana
import sadhana.core.model.Focus
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Target.*

/** A body area alone cannot tell a strength exercise from a stretch. Keep the library tags for search and swaps. */
internal object FocusRules {
    const val PRIMARY = 6.0
    private const val SECONDARY = 3.0
    private const val ORDINARY = 1.0

    private val hipAreas = setOf(HIPS, GROIN, HIP_FLEXORS)
    private val backAreas = setOf(SPINE, LOWER_BACK, UPPER_BACK, SIDE_BODY)
    private val legStrength = setOf("chair", "revolved_chair", "goddess", "warrior_1", "warrior_2",
        "warrior_3", "high_lunge", "bridge")
    private val supportingLegWork = setOf("tree", "half_moon", "eagle", "side_angle", "reverse_warrior",
        "revolved_side_angle", "bound_revolved_side_angle", "locust", "one_legged_wheel")
    private val folds = setOf("standing_forward_bend", "wide_forward_bend", "pyramid", "half_split",
        "head_to_knee", "seated_forward_bend", "wide_angle_forward_bend", "easy_forward_fold", "hare",
        "childs_pose", "y_childs_pose", "y_butterfly", "y_half_butterfly", "y_dragonfly", "y_caterpillar",
        "y_half_monkey", "y_dangling", "y_shoelace", "y_square")

    enum class Movement { FORWARD, BACKWARD, ROTATION, SIDE }

    fun movement(a: Asana): Movement? {
        // A transfer can change the block without changing the movement.
        val id = Library.sourceId(a.id)
        val roles = (Library[id] ?: a).roles
        return when {
            a.targets.first() == SIDE_BODY -> Movement.SIDE
            Role.TWIST in roles || Role.YIN_TWIST in roles || (a.targets.first() == SPINE && Role.STANDING in roles) ||
                id == "revolved_triangle" || id == "thread_needle" || id == "y_thread_needle" -> Movement.ROTATION
            Role.BACKBEND in roles || Role.YIN_BACKBEND in roles -> Movement.BACKWARD
            id in folds || id == "y_snail" || id == "plough" -> Movement.FORWARD
            else -> null
        }
    }

    fun weight(a: Asana, focus: Focus): Double {
        val id = Library.sourceId(a.id)
        val first = a.targets.first()
        val second = a.targets.getOrNull(1)
        return when (focus) {
            Focus.HIPS -> when {
                id == "boat" || id == "raised_legs" -> ORDINARY
                first in hipAreas -> PRIMARY
                second in hipAreas || id == "supine_twist" || id == "y_reclining_twist" -> SECONDARY
                else -> ORDINARY
            }
            Focus.SPINE -> when {
                first in backAreas || movement(a) == Movement.ROTATION -> PRIMARY
                second in backAreas || movement(a) == Movement.BACKWARD || id in folds -> SECONDARY
                else -> ORDINARY
            }
            Focus.HAMSTRINGS -> when {
                id == "legs_up_wall" || id == "y_legs_up_wall" -> SECONDARY
                first == HAMSTRINGS || (second == HAMSTRINGS && id in folds) || id == "extended_hand_to_toe" -> PRIMARY
                second == HAMSTRINGS || id in folds || id == "y_half_butterfly_side_bend" -> SECONDARY
                else -> ORDINARY
            }
            Focus.SHOULDERS -> when (id) {
                "cow_face", "eagle", "overhead_dancer" -> PRIMARY
                "dolphin", "cobra", "bridge", "dancer", "easy_twist", "king_pigeon", "reclining_bound_angle",
                "y_reclining_twist", "downward_dog" -> SECONDARY
                "headstand", "supported_inversion", "shoulderstand" -> ORDINARY
                else -> when {
                    first == SHOULDERS || first == CHEST -> PRIMARY
                    second == SHOULDERS || second == CHEST -> SECONDARY
                    else -> ORDINARY
                }
            }
            Focus.LEGS -> when (id) {
                in legStrength -> PRIMARY
                in supportingLegWork -> SECONDARY
                else -> ORDINARY
            }
            Focus.BALANCE_CORE -> when {
                id == "mountain" -> SECONDARY
                first == BALANCE || first == CORE || second == BALANCE || second == CORE -> PRIMARY
                else -> ORDINARY
            }
            Focus.DIGESTION -> when {
                id in Templates.digestionPoses -> PRIMARY
                movement(a) == Movement.ROTATION -> SECONDARY
                else -> ORDINARY
            }
            Focus.GENTLE -> {
                val standing = if (a.position == Position.STANDING) 0.4 else 1.0
                standing * when {
                    id in legStrength || id in supportingLegWork || Role.CORE in a.roles ||
                        first == CORE || first == ARMS || id == "downward_dog" || id == "dolphin" -> 0.3
                    a.position == Position.SUPINE || id == "childs_pose" || id == "y_childs_pose" || id == "y_crocodile" -> 2.0
                    else -> ORDINARY
                }
            }
            Focus.BALANCED, Focus.NO_MAT, Focus.SURPRISE -> ORDINARY
        }
    }
}
