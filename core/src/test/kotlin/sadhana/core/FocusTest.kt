package sadhana.core

import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.model.Focus
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Style
import sadhana.core.model.Target
import sadhana.core.plan.FocusRules
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.Preferences
import sadhana.core.plan.SessionParams
import sadhana.core.plan.SessionPlan
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FocusTest {
    @Test
    fun relevanceDistinguishesMovementFromIncidentalTargets() {
        fun check(focus: Focus, weight: Double, vararg ids: String) {
            for (id in ids) assertEquals(weight, FocusRules.weight(Library.require(id), focus), "$focus $id")
        }
        check(Focus.HIPS, 6.0, "pigeon", "fire_log", "low_lunge", "y_butterfly", "y_dragon")
        check(Focus.HIPS, 3.0, "supine_twist")
        check(Focus.HIPS, 1.0, "chair", "boat", "locust")
        check(Focus.SPINE, 6.0, "cat_cow", "cobra", "y_sphinx", "y_banana", "y_reclining_twist")
        check(Focus.SPINE, 1.0, "chair")
        check(Focus.HAMSTRINGS, 6.0, "half_split", "seated_forward_bend", "y_caterpillar", "y_dragonfly")
        check(Focus.HAMSTRINGS, 3.0, "easy_forward_fold", "childs_pose", "y_childs_pose", "y_butterfly")
        check(Focus.HAMSTRINGS, 1.0, "hero", "sphinx", "cobra", "y_sphinx", "y_ankle_stretch", "y_crocodile")
        check(Focus.SHOULDERS, 6.0, "puppy", "thread_needle", "cow_face", "y_melting_heart", "y_supported_fish", "y_eagle_arms")
        check(Focus.SHOULDERS, 1.0, "crow", "lion", "y_dangling", "y_snail")
        check(Focus.LEGS, 6.0, "chair", "goddess", "warrior_1", "warrior_2", "warrior_3", "high_lunge", "bridge")
        check(Focus.LEGS, 3.0, "tree", "half_moon", "side_angle", "locust")
        check(Focus.LEGS, 1.0, "hero", "pigeon", "knees_to_chest", "standing_forward_bend")
        check(Focus.BALANCE_CORE, 6.0, "tree", "boat", "crow")
        check(Focus.BALANCE_CORE, 3.0, "mountain")
        check(Focus.BALANCE_CORE, 1.0, "pyramid")
        check(Focus.DIGESTION, 6.0, "y_reclining_twist", "y_sphinx")
        check(Focus.DIGESTION, 3.0, "y_twisted_roots", "y_cat_tail")
        check(Focus.DIGESTION, 1.0, "y_banana", "y_half_butterfly_side_bend")
    }

    @Test
    fun aMatchMustFitAlongsideItsStarterAndBothSides() {
        val p = SessionParams(Style.HATHA, Focus.HAMSTRINGS, 3, 1.0, 15, 300)
        val g = Generator(library = listOf("hero", "half_split", "easy_pose").map(Library::require))
        assertEquals(listOf("easy_pose", "half_split"), g.generate(p).poses.map { it.asana.id })

        val pair = Generator(library = listOf("seated_forward_bend", "tree").map(Library::require))
        assertEquals(listOf("tree"), pair.generate(p.copy(poseCount = 2)).poses.map { it.asana.id })
        assertEquals(listOf("tree", "seated_forward_bend"), pair.generate(p).poses.map { it.asana.id })
    }

    @Test
    fun aDirectMatchCanComeFromAnotherBlockOrATransfer() {
        val p = SessionParams(Style.YIN, Focus.SHOULDERS, 1, 1.0, 15, 300)
        val ids = setOf("cow_face", "upward_salute")
        val library = Library.withPlacements(ids.associateWith { PosePlacement.COPY })
            .filter { Library.sourceId(it.id) in ids || it.id == "y_butterfly" }
        val g = Generator(Preferences(favorites = setOf("y_butterfly")), recent = listOf(setOf("y_from_upward_salute")),
            library = library)
        val plan = g.generate(p)
        assertEquals("y_from_upward_salute", plan.poses.single().asana.id)
        val blocked = Generator(Preferences(excluded = ids), library = library).generate(p)
        assertEquals("y_butterfly", blocked.poses.single().asana.id)
        val extended = assertNotNull(g.addPose(blocked))
        assertTrue(extended.poses.any { Library.sourceId(it.asana.id) in ids })
    }

    @Test
    fun spineVariesDirectionWhenBothTwistsAndSideBendsFit() {
        val movements = FocusRules.Movement.entries.toSet()
        for (style in Style.entries) {
            val p = SessionParams(style, Focus.SPINE, 10, 1.0, 15, 300)
            val varied = (0 until 100).count { seed ->
                val poses = Generator(random = Random(seed)).generate(p).poses
                poses.mapNotNull { FocusRules.movement(it.asana) }.toSet() == movements
            }
            assertTrue(varied >= 90, "$style had all four movements in $varied of 100 practices")
        }
    }

    private fun plans(
        style: Style, focus: Focus, excluded: Set<String> = emptySet(), holds: Int = if (style == Style.HATHA) 10 else 5,
    ): List<SessionPlan> {
        val params = SessionParams(style, focus, holds, 1.0, 15, 300)
        return List(200) { seed -> Generator(Preferences(excluded), random = Random(seed)).generate(params) }
    }

    private fun List<SessionPlan>.share(matches: (PlanItem.Pose) -> Boolean): Double =
        sumOf { plan -> plan.poses.filter(matches).sumOf { it.poseCount } }.toDouble() / sumOf { it.poseCount }

    @Test
    fun focusesIncreaseTheShareOfRelevantHoldsOverFullBody() {
        for (style in Style.entries) {
            val full = plans(style, Focus.BALANCED)
            fun compare(focus: Focus, matches: (PlanItem.Pose) -> Boolean) {
                val baseline = full.share(matches)
                val actual = plans(style, focus).share(matches)
                assertTrue(actual > baseline + 0.05, "$style/$focus share $actual vs Full body $baseline")
            }
            fun targets(focus: Focus, vararg areas: Target) =
                compare(focus) { pose -> pose.asana.targets.take(2).any { it in areas } }

            targets(Focus.HIPS, Target.HIPS, Target.GROIN, Target.HIP_FLEXORS)
            targets(Focus.SPINE, Target.SPINE, Target.LOWER_BACK, Target.UPPER_BACK)
            targets(Focus.HAMSTRINGS, Target.HAMSTRINGS)
            targets(Focus.SHOULDERS, Target.SHOULDERS, Target.CHEST)
            if (style == Style.HATHA) {
                targets(Focus.BALANCE_CORE, Target.BALANCE, Target.CORE)
                val active = setOf("chair", "warrior_1", "warrior_2", "warrior_3",
                    "high_lunge", "bridge", "goddess", "revolved_chair")
                compare(Focus.LEGS) { it.asana.id in active }
                compare(Focus.GENTLE) { it.asana.position == Position.SUPINE }
            } else {
                val twists = setOf("y_reclining_twist", "y_twisted_roots", "y_cat_tail")
                compare(Focus.DIGESTION) { it.asana.id in twists }
                val resting = setOf("y_childs_pose", "y_crocodile", "y_reclining_butterfly",
                    "y_supported_bridge", "y_supported_fish", "y_legs_up_wall")
                compare(Focus.GENTLE) { it.asana.id in resting }
            }
        }
    }

    @Test
    fun focusedHathaWarmUpsCanFollowTheQuietOpener() {
        for ((focus, id) in mapOf(Focus.HIPS to "low_lunge", Focus.HAMSTRINGS to "half_split", Focus.SHOULDERS to "puppy")) {
            val sample = plans(Style.HATHA, focus)
            assertTrue(sample.any { plan ->
                plan.poses.filter { it.role == Role.WARMUP }.drop(1).any { it.asana.id == id }
            }, id)
            assertTrue(sample.none { it.poses.first().asana.id == id }, id)
        }
    }

    @Test
    fun shortFullBodyPracticesVaryTheBlocks() {
        fun check(style: Style, vararg roles: Role) {
            val full = plans(style, Focus.BALANCED)
            for (role in roles) {
                assertTrue(full.count { p -> p.poses.any { it.role == role } } > full.size / 10, role.name)
            }
        }
        check(Style.HATHA, Role.BALANCE, Role.CORE)
        check(Style.YIN, Role.YIN_TWIST, Role.YIN_UPPER)
    }

    @Test
    fun earlierBlocksLeaveRoomForVariedEndings() {
        val yin = plans(Style.YIN, Focus.BALANCED, holds = 10)
        assertTrue(yin.count { plan -> plan.poses.any { it.role == Role.YIN_CLOSING } } > yin.size / 3)
        val gentle = plans(Style.HATHA, Focus.GENTLE, holds = 12)
        assertTrue(gentle.count { plan -> plan.poses.none { it.asana.id == "legs_up_wall" } } > gentle.size / 5)
    }

    @Test
    fun hamstringsGetsAnEarlySecondChanceToPickAFold() {
        for ((style, block) in mapOf(Style.HATHA to Role.SEATED, Style.YIN to Role.YIN_FORWARD)) {
            val sample = plans(style, Focus.HAMSTRINGS)
            val twice = sample.count { plan -> plan.poses.count { it.role == block } >= 2 }
            assertTrue(twice > sample.size * 0.9, "$style had $twice practices with two $block choices")
        }
    }

    @Test
    fun yinShouldersCanChooseTwoUpperBodyPosesWithinThreeGroups() {
        val sample = plans(Style.YIN, Focus.SHOULDERS)
        assertTrue(sample.any { p -> p.poses.size == 3 && p.poses.count { it.role == Role.YIN_UPPER } == 2 })
    }

    @Test
    fun digestionStillFavoursTwistsWhenRecliningTwistIsBlocked() {
        val sample = plans(Style.YIN, Focus.DIGESTION, excluded = setOf("y_reclining_twist"))
        val twists = sample.share { it.asana.id == "y_twisted_roots" || it.asana.id == "y_cat_tail" }
        val bends = sample.share { it.asana.id == "y_banana" || it.asana.id == "y_half_butterfly_side_bend" }
        assertTrue(twists > bends * 1.5, "Twists $twists vs side bends $bends")
    }

    @Test
    fun surpriseCoversEveryFocusExceptItselfAndNoMat() {
        for (style in Style.entries) {
            val expected = Focus.forStyle(style).toSet() - Focus.SURPRISE - Focus.NO_MAT
            assertEquals(expected, plans(style, Focus.SURPRISE).map { it.focus }.toSet())
        }
    }

    @Test
    fun noMatStartsWithAnEasyStandingPose() {
        val openers = setOf("mountain", "upward_salute", "standing_side_bend")
        assertTrue(plans(Style.HATHA, Focus.NO_MAT).all { it.poses.first().asana.id in openers })
    }
}
