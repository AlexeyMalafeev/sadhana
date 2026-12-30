package sadhana.core

import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.model.Focus
import sadhana.core.model.Role
import sadhana.core.model.Style
import sadhana.core.plan.FocusRules
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.Preferences
import sadhana.core.plan.ReplacementChoices
import sadhana.core.plan.SessionParams
import sadhana.core.plan.SessionPlan
import sadhana.core.plan.Templates
import sadhana.core.plan.Timing
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

class GeneratorTest {
    private fun params(style: Style, focus: Focus, n: Int, level: Int = 2) =
        SessionParams(style, focus, n, 1.0, 15, 300, maxLevel = level)

    @Test
    fun bothSidesFitTogetherEvenWhenTheStandingPoolIsSmall() {
        val p = params(Style.HATHA, Focus.NO_MAT, 3)
        val tree = Library.require("tree")
        val g = Generator(library = listOf(tree, Library.require("mountain")))
        assertEquals(3, g.standingCount(p))
        assertEquals(listOf("mountain"), g.generate(p.copy(poseCount = 1)).poses.map { it.asana.id })
        assertEquals(listOf("tree"), g.generate(p.copy(poseCount = 2)).poses.map { it.asana.id })
        assertEquals(listOf("mountain", "tree"), g.generate(p).poses.map { it.asana.id })

        val pairs = Generator(library = listOf(tree, Library.require("triangle")))
        assertEquals(0, pairs.generate(p.copy(poseCount = 1)).poseCount)
        assertEquals(2, pairs.generate(p).poseCount)
        assertEquals(4, pairs.generate(p.copy(poseCount = 5)).poseCount)
    }

    @Test
    fun linkedGroupsLeaveRoomForTheRemainingHolds() {
        val p = params(Style.HATHA, Focus.SPINE, 3)
        val g = Generator(library = listOf("bridge", "wheel", "knees_to_chest").map(Library::require))
        assertEquals(listOf("bridge", "wheel", "knees_to_chest"), g.generate(p.copy(maxLevel = 3)).poses.map { it.asana.id })
        val recovery = Library.require("y_reclining_twist").copy(roles = emptySet())
        val yin = Generator(library = listOf(Library.require("y_snail"), recovery), learnedPoses = setOf("y_snail"))
        val request = params(Style.YIN, Focus.BALANCED, 3)
        assertEquals(0, yin.generate(request.copy(poseCount = 2)).poseCount)
        assertEquals(listOf("y_snail", recovery.id), yin.generate(request).poses.map { it.asana.id })
    }

    @Test
    fun aLaterChainCanReuseAnEarlierPoseForRecovery() {
        val ids = setOf("fish", "plough", "shoulderstand")
        val transfers = Library.withPlacements(ids.associateWith { PosePlacement.COPY })
            .filter { it.style == Style.YIN && Library.sourceId(it.id) in ids }
        val g = Generator(library = transfers, learnedPoses = ids)
        val plan = g.generate(params(Style.YIN, Focus.SHOULDERS, 6, level = 3))
        checkPlan(plan, 6, 3)
    }

    @Test
    fun lengthEstimateIncludesOneRestPerPairAndTheTimedSwitchOnly() {
        val library = listOf(Library.require("y_dragon"))
        val g = Generator(library = library)
        for (manual in listOf(false, true)) for (closing in listOf(0, 60)) {
            val p = params(Style.YIN, Focus.HIPS, 2).copy(manualYinSides = manual, savasanaSec = closing)
            assertEquals(g.generate(p).totalSec, Timing.estimate(p, library))
        }
    }

    @Test
    fun editsCountBothSidesAndNeverExceedTheStyleLimit() {
        val p = params(Style.YIN, Focus.BALANCED, 8)
        val g = Generator(library = listOf(Library.require("y_dragon")))
        val singles = Library.forStyle(Style.YIN).filter { !it.sides && it.counter.isEmpty() }.take(10)
            .map { PlanItem.Pose(it, it.roles.first(), it.hold) }
        val eight = SessionPlan(p, p.focus, singles.take(8))
        val ten = assertNotNull(g.addPose(eight))
        assertEquals(10, ten.poseCount)
        assertEquals(10, ten.params.poseCount)
        assertEquals(null, g.addPose(eight.withItems(singles.take(9))))
        assertEquals(null, g.replace(eight.withItems(singles), 0, "y_dragon"))
        val nine = assertNotNull(g.replace(eight, 0, "y_dragon"))
        assertEquals(9, nine.poseCount)
        assertEquals(9, nine.params.poseCount)
        assertEquals(null, g.replace(eight, 0)) // Random swaps preserve the count.
        val restored = assertNotNull(Generator().replace(nine, 0, singles.first().asana.id))
        assertEquals(eight, restored)
    }

    @Test
    fun additionsKeepExistingGroupsAndSunInPlace() {
        for (style in Style.entries) for (focus in Focus.forStyle(style)) for (seed in 0..19) {
            val gen = Generator(random = Random(seed))
            var plan = gen.generate(params(style, focus, 5).copy(sunRounds = 1))
            repeat(2) {
                val extended = assertNotNull(gen.addPose(plan))
                val inserted = (extended.poses - plan.poses.toSet()).single()
                val n = plan.poseCount + if (inserted.sides) 2 else 1
                checkPlan(extended, n, 2)
                assertEquals(plan.focus, extended.focus)
                assertEquals(plan.items, extended.items.filter { it in plan.items })
                assertEquals(n, extended.params.poseCount)
                if (focus == Focus.NO_MAT) {
                    assertTrue(extended.items.all { it is PlanItem.Pose })
                    assertTrue(gen.replacements(extended, 0).all { it.position == sadhana.core.model.Position.STANDING })
                } else if (style == Style.HATHA) {
                    assertTrue(extended.items[extended.poses.count { it.role == Role.WARMUP }] is PlanItem.Sun)
                }
                plan = extended
            }
        }
    }

    @Test
    fun addingRespectsBlocksAndThePreviewLimit() {
        val p = params(Style.YIN, Focus.BALANCED, 0)
        val start = Generator().generate(p)
        val blocked = Preferences(excluded = Library.all.map { it.id }.toSet())
        assertEquals(null, Generator(blocked).addPose(start))
        assertEquals(1, assertNotNull(Generator().addPose(start)).poses.size)
        assertEquals(null, Generator().addPose(Generator().generate(p.copy(poseCount = Style.YIN.maxPoses))))
    }

    @Test
    fun removingAnyMemberSelectsTheWholeCounterposeChain() {
        val items = listOf("camel", "childs_pose", "shoulderstand", "plough", "fish").map {
            PlanItem.Pose(Library.require(it), Role.INVERSION, 30)
        }
        val plan = SessionPlan(params(Style.HATHA, Focus.BALANCED, 5), Focus.BALANCED, items)
        for (i in 0..1) assertEquals(0..1, plan.removalGroup(i))
        for (i in 2..4) assertEquals(2..4, plan.removalGroup(i))
    }

    private fun checkPlan(plan: SessionPlan, n: Int, level: Int, swapped: Boolean = false) {
        val poses = plan.poses
        assertEquals(n, poses.size + poses.count { it.sides }, "pose count for ${plan.params.style}/${plan.focus}")
        assertEquals(n, plan.poseCount)
        val order = Templates.order(plan.params.style)
        // Roles never go backwards.
        poses.zipWithNext().forEach { (a, b) -> assertTrue(order.indexOf(a.role) <= order.indexOf(b.role), "order ${a.asana.id} -> ${b.asana.id}") }
        // Every pose that needs a counterpose gets it right after.
        poses.forEachIndexed { i, pose ->
            val preparation = Library.preparations(pose.asana.id)
            if (preparation.isNotEmpty()) assertTrue(poses.getOrNull(i - 1)?.asana?.id?.let(Library::sourceId) in preparation)
            if (pose.asana.counter.isNotEmpty()) {
                val next = poses.getOrNull(i + 1) ?: fail("${pose.asana.id} is last but needs a counterpose")
                assertTrue(next.asana.id in pose.asana.counter, "${pose.asana.id} followed by ${next.asana.id}")
            }
            assertTrue(pose.asana.level <= (if (plan.focus == Focus.GENTLE) 1 else level), "level of ${pose.asana.id}")
            assertEquals(plan.params.style, pose.asana.style)
        }
        // No duplicates, apart from counterposes such as Child's Pose.
        if (swapped) return // a swapped-out lead may leave its old counterpose behind, which is harmless
        val leads = poses.filterIndexed { i, p -> i == 0 || p.asana.id !in poses[i - 1].asana.counter }.map { it.asana.id }
        assertEquals(leads.size, leads.toSet().size, "duplicates in ${leads}")
    }

    @Test
    fun plansAreValidAcrossManySeeds() {
        for (style in Style.entries) for (focus in Focus.forStyle(style)) for (n in 1..maxOf(style.maxPoses, 12)) {
            for (seed in 0 until 40) {
                val level = 1 + seed % 3
                val learned = if (seed % 2 == 0) Library.optInPoses else emptySet()
                val plan = Generator(random = Random(seed), learnedPoses = learned).generate(params(style, focus, n, level))
                assertTrue(plan.poses.none { Library.sourceId(it.asana.id) in Library.optInPoses - learned })
                val first = plan.poses.first()
                if (first.role == Role.WARMUP) assertTrue(first.asana.order <= Templates.STARTER_ORDER)
                if (plan.focus !in setOf(Focus.BALANCED, Focus.NO_MAT, Focus.GENTLE)) {
                    assertTrue(plan.poses.any { FocusRules.weight(it.asana, plan.focus) == FocusRules.PRIMARY },
                        "no direct match in $style/${plan.focus} at $n holds, seed $seed")
                }
                if (focus == Focus.NO_MAT) {
                    assertTrue(plan.poses.all { it.asana.position == sadhana.core.model.Position.STANDING })
                    val available = Library.all.filter { it.style == style && it.position == sadhana.core.model.Position.STANDING &&
                        it.level <= level && it.id !in Library.optInPoses - learned && it.roles.isNotEmpty() }.sumOf { it.poseCount }
                    checkPlan(plan, minOf(n, available), level)
                } else checkPlan(plan, n, level)
            }
        }
    }

    @Test
    fun excludedPosesNeverAppear() {
        val excluded = setOf("downward_dog", "childs_pose", "triangle", "y_dragon", "y_sphinx")
        repeat(200) { seed ->
            val g = Generator(Preferences(excluded = excluded), random = Random(seed))
            val plan = g.generate(params(if (seed % 2 == 0) Style.HATHA else Style.YIN, Focus.BALANCED, 10))
            assertTrue(plan.poses.none { it.asana.id in excluded })
        }
    }

    @Test
    fun recentPosesAreMostlyAvoided() {
        val last = Generator(random = Random(1)).generate(params(Style.HATHA, Focus.BALANCED, 12)).poses.map { it.asana.id }.toSet()
        var repeats = 0
        repeat(100) { seed ->
            val plan = Generator(recent = listOf(last), random = Random(seed + 100)).generate(params(Style.HATHA, Focus.BALANCED, 12))
            repeats += plan.poses.count { it.asana.id in last }
        }
        // Without the penalty roughly a third would repeat; with it, far fewer.
        assertTrue(repeats / 100.0 < 3.0, "average repeats ${repeats / 100.0}")
    }

    @Test
    fun digestionFavoursThePublishedPosesAndIsOnlyOfferedForYin() {
        assertTrue(Focus.DIGESTION in Focus.forStyle(Style.YIN))
        assertTrue(Focus.DIGESTION !in Focus.forStyle(Style.HATHA))
        fun matches(focus: Focus) = (0 until 100).sumOf { seed ->
            Generator(random = Random(seed)).generate(params(Style.YIN, focus, 5)).poses.count {
                it.asana.id in Templates.digestionPoses
            }
        }
        assertTrue(matches(Focus.DIGESTION) > matches(Focus.BALANCED) * 1.5)
    }

    @Test
    fun focusShiftsTheMix() {
        fun share(focus: Focus, roles: Set<Role>): Double {
            var hits = 0; var total = 0
            repeat(200) { seed ->
                val plan = Generator(random = Random(seed)).generate(params(Style.HATHA, focus, 12))
                hits += plan.poses.count { it.role in roles }; total += plan.poses.size
            }
            return hits.toDouble() / total
        }
        assertTrue(share(Focus.BALANCE_CORE, setOf(Role.BALANCE, Role.CORE)) > share(Focus.BALANCED, setOf(Role.BALANCE, Role.CORE)) + 0.1)
        assertTrue(share(Focus.SPINE, setOf(Role.BACKBEND, Role.TWIST)) > share(Focus.BALANCED, setOf(Role.BACKBEND, Role.TWIST)) + 0.1)
    }

    @Test
    fun sunSalutationsComeAfterWarmup() {
        val plan = Generator(random = Random(3)).generate(params(Style.HATHA, Focus.BALANCED, 10).copy(sunRounds = 3))
        val sunAt = plan.items.indexOfFirst { it is PlanItem.Sun }
        assertTrue(sunAt >= 0)
        assertTrue(plan.items.take(sunAt).all { (it as PlanItem.Pose).role == Role.WARMUP })
        assertEquals(10, plan.poseCount)
    }

    @Test
    fun replacementKeepsStructure() {
        repeat(100) { seed ->
            val g = Generator(random = Random(seed))
            val plan = g.generate(params(Style.HATHA, Focus.BALANCED, 12))
            for (i in plan.items.indices) {
                val swapped = g.replace(plan, i) ?: continue
                assertEquals(plan.items.size, swapped.items.size)
                checkPlan(swapped, 12, 2, swapped = true)
                assertTrue((swapped.items[i] as PlanItem.Pose).asana.id != (plan.items[i] as PlanItem.Pose).asana.id)
            }
        }
    }

    @Test
    fun swapInGentlePracticeStaysAtBeginnerLevel() {
        for (style in Style.entries) repeat(40) { seed ->
            val g = Generator(random = Random(seed))
            val plan = g.generate(params(style, Focus.GENTLE, if (style == Style.YIN) 6 else 12, level = 3))
            for (i in plan.items.indices) repeat(5) {
                val swapped = g.replace(plan, i) ?: return@repeat
                val a = (swapped.items[i] as PlanItem.Pose).asana
                assertTrue(a.level <= 1, "swap brought ${a.id} (level ${a.level}) into a Gentle practice")
            }
        }
    }

    @Test
    fun pickerMatchesBothPosesFirstTwoTargetsAndRanksCloserPosesFirst() {
        val p = params(Style.HATHA, Focus.BALANCED, 1)
        fun choices(id: String, role: Role): ReplacementChoices {
            val pose = PlanItem.Pose(Library.require(id), role, 30)
            return Generator().replacementChoices(SessionPlan(p, p.focus, listOf(pose)), 0)
        }
        val sphinx = choices("sphinx", Role.BACKBEND)
        assertEquals(listOf("cobra", "locust", "fish"), sphinx.similar.map { it.id })
        assertTrue(sphinx.all.any { it.id == "bridge" }) // Only its later targets match.
        assertEquals(sphinx.all.sortedBy { it.english }, sphinx.all)

        val plank = choices("plank", Role.CORE).similar.map { it.id }
        assertTrue("low_plank" in plank) // Same two targets in reverse order.
        assertTrue("side_plank" in plank && "boat" in plank)
        assertTrue(plank.indexOf("side_plank") < plank.indexOf("boat")) // Same position before seated.
    }

    @Test
    fun pickerFallsBackToAnyTargetOnlyInTheAssignedBlock() {
        val p = params(Style.HATHA, Focus.BALANCED, 2)
        val pose = PlanItem.Pose(Library.require("bird_dog"), Role.WARMUP, 20)
        val plan = SessionPlan(p, p.focus, listOf(pose))
        val g = Generator()
        val warmup = g.replacementChoices(plan, 0)
        assertEquals(listOf("knees_to_chest"), warmup.similar.map { it.id }) // Glutes is third on Balancing Table.
        assertTrue(warmup.all.any { it.id == "plank" })
        val core = g.replacementChoices(plan.withItems(listOf(pose.copy(role = Role.CORE))), 0)
        assertTrue(core.similar.any { it.id == "plank" })
        assertTrue(core.similar.all { Role.CORE in it.roles })
        assertEquals(warmup.all, core.all)
    }

    @Test
    fun pickerKeepsTheFullEligibleListWhenThereIsNoSimilarPose() {
        val p = params(Style.YIN, Focus.GENTLE, 1)
        val plan = SessionPlan(p, p.focus, listOf(PlanItem.Pose(Library.require("y_ankle_stretch"), Role.YIN_OPENING, 60)))
        assertEquals(listOf("y_squat"), Generator().replacementChoices(plan, 0).similar.map { it.id })
        val g = Generator(Preferences(excluded = setOf("y_squat")))
        val choices = g.replacementChoices(plan, 0)
        assertTrue(choices.similar.isEmpty())
        assertEquals(g.replacements(plan, 0).sortedBy { it.english }, choices.all)
        assertTrue(choices.all.none { it.id == "y_squat" || it.level > 1 })
        assertTrue(choices.all.any { it.id == "y_eagle_arms" })
        assertNotNull(g.replace(plan, 0, "y_eagle_arms"))
    }

    @Test
    fun showingAllCannotBypassRequiredPreparationsOrRecoveries() {
        val p = params(Style.HATHA, Focus.BALANCED, 3)
        val items = listOf("cobra", "bow", "childs_pose").map { PlanItem.Pose(Library.require(it), Role.BACKBEND, 20) }
        val plan = SessionPlan(p, p.focus, items)
        val g = Generator()
        assertEquals(listOf("locust"), g.replacementChoices(plan, 0).all.map { it.id })
        assertEquals(listOf("crocodile"), g.replacementChoices(plan, 2).all.map { it.id })
        val blocked = Generator(Preferences(excluded = setOf("crocodile")))
        assertTrue(blocked.replacementChoices(plan, 2).all.isEmpty())
    }

    @Test
    fun manualReplacementCanCrossRolesButRespectsCounterposesAndPreferences() {
        val g = Generator(Preferences(excluded = setOf("triangle")))
        val p = params(Style.HATHA, Focus.BALANCED, 3, level = 3)
        val plan = SessionPlan(p, p.focus, listOf(
            PlanItem.Pose(Library.require("easy_pose"), Role.WARMUP, 60),
            PlanItem.Pose(Library.require("headstand"), Role.INVERSION, 60),
            PlanItem.Pose(Library.require("childs_pose"), Role.INVERSION, 45),
        ))
        assertEquals("tree", g.replace(plan, 0, "tree")?.poses?.first()?.asana?.id)
        assertEquals(Role.WARMUP, g.replace(plan, 0, "tree")?.poses?.first()?.role)
        assertEquals(null, g.replace(plan, 0, "triangle"))
        assertEquals(null, g.replace(plan, 0, "plough"))
        assertEquals(null, g.replace(plan, 2, "tree"))
        assertEquals(null, g.replace(plan, 0, "y_butterfly"))
    }

    @Test
    fun placementMovesOrCopiesPosesAndKeepsHistoryIdsAndCounterposes() {
        val original = Library.require("headstand")
        val moved = Library.withPlacements(mapOf(original.id to PosePlacement.MOVE, "childs_pose" to PosePlacement.COPY))
        val transfer = moved.single { it.english == original.english }
        assertEquals(Style.YIN, transfer.style)
        assertEquals(original.id, Library.sourceId(transfer.id))
        assertEquals(original, Library[original.id])
        assertEquals(transfer, Library[transfer.id])
        assertEquals(Timing.holdFor(original, 0.5), Timing.holdFor(transfer, 0.5))
        assertTrue(transfer.roles.all { it.style == Style.YIN })
        val counter = moved.single { it.id in transfer.counter }
        assertEquals(Style.YIN, counter.style)
        assertTrue(moved.any { it.id == "childs_pose" })

        val params = params(Style.YIN, Focus.BALANCED, 2, level = 3)
        val plan = Generator(library = listOf(transfer, counter.copy(roles = emptySet())), learnedPoses = setOf(original.id)).generate(params)
        assertEquals(listOf(transfer.id, counter.id), plan.poses.map { it.asana.id })
        assertEquals(emptyList(), Generator(library = listOf(transfer)).generate(params).poses)
        val blocked = Generator(Preferences(excluded = setOf(original.id)), library = moved).generate(params)
        assertTrue(blocked.poses.none { it.asana.id == transfer.id })
    }

    @Test
    fun customTransferHoldsUseDestinationTimingOnlyForPlacedPoses() {
        val placements = mapOf("triangle" to PosePlacement.COPY, "y_sphinx" to PosePlacement.MOVE)
        val holds = mapOf("triangle" to 90, "y_sphinx" to 25, "tree" to 90)
        val poses = Library.withPlacements(placements, holds).associateBy { it.id }
        val triangle = poses.getValue("y_from_triangle")
        val sphinx = poses.getValue("h_from_y_sphinx")
        assertEquals(Library.require(triangle.id).copy(hold = 90, holdStyle = Style.YIN), triangle)
        assertEquals(Library.require(sphinx.id).copy(hold = 25, holdStyle = Style.HATHA), sphinx)
        assertEquals(Library.require("triangle"), poses["triangle"])
        assertEquals(Library.require("tree"), poses["tree"])
        assertEquals(null, poses["y_sphinx"])
        assertEquals(20, Timing.holdFor(sphinx, 0.8))
        assertEquals(Library.require(triangle.id), Library.withPlacements(placements, mapOf("triangle" to 91)).find { it.id == triangle.id })
        assertEquals(Library.all, Library.withPlacements(emptyMap(), holds))

        val p = params(Style.YIN, Focus.BALANCED, 2).copy(holdScale = 0.8, restSec = 0, savasanaSec = 0)
        val generator = Generator(library = listOf(triangle))
        val plan = generator.generate(p)
        assertEquals(75, plan.poses.single().holdSec)
        assertEquals(p.prepSec + 75 * 2 + p.switchSec, plan.totalSec)
        assertEquals(plan.totalSec, Timing.estimate(p, listOf(triangle)))
        val before = plan.copy(items = listOf(PlanItem.Pose(Library.require("y_butterfly"), Role.YIN_HIPS, 180)))
        val swapped = assertNotNull(generator.replace(before, 0, triangle.id))
        assertEquals(75, swapped.poses.single().holdSec)
    }

    @Test
    fun bowPreparationSurvivesEditsAndSkippingItBypassesBow() {
        val p = params(Style.HATHA, Focus.SPINE, 4).copy(prepSec = 0, restSec = 0)
        val poses = listOf("locust", "bow", "crocodile", "easy_pose").map { PlanItem.Pose(Library.require(it), Role.BACKBEND, 20) }
        val plan = SessionPlan(p, p.focus, poses)
        val g = Generator()
        assertEquals(0..2, plan.removalGroup(0))
        assertEquals(null, g.replace(plan, 0, "tree"))
        assertNotNull(g.replace(plan, 0, "cobra"))
        val runner = sadhana.core.run.SessionRunner(plan) {}
        runner.start()
        runner.skip()
        assertEquals(3, runner.state.itemIndex)
        assertTrue(runner.completed.isEmpty())
    }

    @Test
    fun demandingVariationsRequireTheirOwnOptInAndTheRightLevel() {
        val optional = setOf("overhead_dancer", "shoulder_press", "rooster", "noose", "bound_revolved_side_angle",
            "kneeling_pigeon", "king_pigeon", "one_legged_wheel", "supported_inversion")
        val p = params(Style.HATHA, Focus.BALANCED, 1, level = 3)
        for (id in optional) {
            val pose = Library.require(id)
            val group = Library.preparations(id).toList() + id + pose.counter
            val items = group.map { PlanItem.Pose(Library.require(it), pose.roles.first(), 15) }
            val index = group.indexOf(id)
            val plan = SessionPlan(p.copy(poseCount = items.sumOf { it.poseCount }), p.focus, items)
            assertEquals(group.indices, plan.removalGroup(index))
            val draft = plan.copy(items = items.toMutableList().apply {
                this[index] = PlanItem.Pose(Library.require("mountain"), Role.STANDING, 30)
            })
            val otherChoices = Generator(learnedPoses = Library.optInPoses - id)
            val enabled = Generator(learnedPoses = setOf(id))
            assertEquals(null, otherChoices.replace(draft, index, id), id)
            assertNotNull(enabled.replace(draft, index, id), id)
            assertEquals(null, enabled.replace(draft.copy(params = p.copy(maxLevel = pose.level - 1)), index, id))
            val pool = items.map { if (it.asana.id == id) it.asana else it.asana.copy(roles = emptySet()) }
            assertTrue(Generator(library = pool).generate(plan.params).items.isEmpty())
            val gen = Generator(library = pool, learnedPoses = setOf(id))
            assertEquals(group, gen.generate(plan.params).poses.map { it.asana.id }, id)
            assertTrue(gen.generate(plan.params.copy(poseCount = plan.poseCount - 1)).poses.isEmpty(), id)
        }
    }

    @Test
    fun libraryIsConsistent() {
        val ids = Library.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "duplicate ids")
        for (a in Library.all) {
            for (c in a.counter) assertNotNull(Library[c], "${a.id} counter $c")
            assertTrue(a.roles.all { it.style == a.style }, "role style of ${a.id}")
            assertTrue(a.cues.isNotEmpty() && a.description.isNotBlank(), a.id)
            assertTrue(a.targets.isNotEmpty(), a.id)
        }
    }
}
