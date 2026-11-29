package sadhana.core

import sadhana.core.library.SunSalutation
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionParams
import sadhana.core.run.Chime
import sadhana.core.run.Cue
import sadhana.core.run.Phase
import sadhana.core.run.SessionRunner
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RunnerTest {
    private fun plan(sun: Int = 0, savasana: Int = 300, rest: Int = 15) = Generator(random = Random(7)).generate(
        SessionParams(Style.HATHA, Focus.BALANCED, 8, 1.0, rest, savasana, sunRounds = sun))

    @Test
    fun immediateStartNamesTheFirstPoseAndCountsTheFinishedSide() {
        val base = plan()
        val pose = base.poses.first { it.sides }
        val plan = base.copy(params = base.params.copy(prepSec = 0), items = listOf(pose))
        val cues = mutableListOf<Cue>()
        val runner = SessionRunner(plan) { cues += it }
        runner.start()
        assertEquals(listOf(Cue.Sound(Chime.START), Cue.Say("${pose.asana.spokenName}, right side")), cues)
        assertTrue(runner.completed.isEmpty())
        runner.advance(pose.holdSec * 1000L)
        assertEquals(setOf(0), runner.completed)
        runner.applyReplacement(plan)
        assertTrue(runner.completed.isEmpty())
    }

    @Test
    fun manualYinSwitchWaitsEvenWhenATickCrossesTheBoundary() {
        val base = plan(rest = 0, savasana = 0)
        val pose = PlanItem.Pose(sadhana.core.library.Library.require("y_dragon"), sadhana.core.model.Role.YIN_HIPS, 30)
        val plan = base.copy(params = base.params.copy(style = Style.YIN, prepSec = 0, manualYinSides = true), items = listOf(pose))
        val r = SessionRunner(plan) {}
        r.start()
        assertEquals(60, plan.totalSec)
        r.advance(80_000)
        assertEquals(Phase.SWITCH, r.state.phase)
        assertTrue(r.state.paused)
        r.advance(10_000)
        assertEquals(30_000L, r.state.totalRemainingMs)
        r.togglePause()
        assertEquals(sadhana.core.run.Side.LEFT, r.state.side)
        r.advance(30_000)
        assertTrue(r.isDone)
        assertEquals(60_000L, r.state.elapsedMs)
    }

    @Test
    fun spokenTransitionsMatchThePractice() {
        for (style in Style.entries) for (sav in listOf(0, 20)) {
            val params = SessionParams(style, Focus.BALANCED, 8, 1.0, 10, sav)
            val plan = Generator(random = Random(7)).generate(params)
            val speech = mutableListOf<String>()
            val runner = SessionRunner(plan) { if (it is Cue.Say) speech += it.text }
            runner.start()
            runner.advance(plan.totalSec * 1000L)
            assertTrue(runner.isDone)
            val recovery = speech.filter { "move your fingers and toes" in it }
            assertEquals(if (sav > 0) 1 else 0, recovery.size)
            if (sav == 0) assertEquals("This practice is over. Namaste.", speech.last())
            else assertEquals(recovery.single(), speech.last())
            assertTrue(speech.none { "ease out slowly" in it.lowercase() })
            if (style == Style.YIN) assertTrue(speech.any { it.startsWith("Rebound. Next:") })
        }
    }

    @Test
    fun biharLungesAlternateTheReturningFoot() {
        val round = SunSalutation.round
        for ((i, words) in listOf(3 to "right leg back", 8 to "left foot forward", 15 to "left leg back", 20 to "right foot forward"))
            assertTrue(round[i].cue.contains(words))
    }

    @Test
    fun fullRunTakesExactlyThePlannedTime() {
        for (sun in listOf(0, 2)) for (sav in listOf(0, 300)) for (rest in listOf(0, 15)) {
            val plan = plan(sun, sav, rest)
            val cues = mutableListOf<Cue>()
            val r = SessionRunner(plan) { cues += it }
            r.start()
            assertEquals(plan.totalSec * 1000L, r.state.totalRemainingMs, "estimate at start sun=$sun sav=$sav rest=$rest")
            var t = 0L
            while (!r.isDone && t < 4 * 3600_000) {
                val before = r.state.totalRemainingMs
                r.advance(250); t += 250
                if (!r.isDone) assertEquals(before - 250, r.state.totalRemainingMs, "countdown at $t (${r.state.phase})")
            }
            assertTrue(r.isDone)
            assertEquals(plan.totalSec * 1000L, t, "sun=$sun sav=$sav rest=$rest")
            assertEquals(plan.items.size, r.completed.size)
            assertEquals(sun, r.sunRoundsDone)
            assertEquals(Cue.Sound(Chime.FINISH), cues.filterIsInstance<Cue.Sound>().last())
            val bilateral = plan.poses.count { it.sides }
            assertEquals(bilateral, cues.count { it == Cue.Sound(Chime.SWITCH) })
        }
    }

    @Test
    fun theGongReplacesTheBowlsOnlyAfterSavasana() {
        for (sav in listOf(0, 300)) {
            val cues = mutableListOf<Cue>()
            val r = SessionRunner(plan(savasana = sav), gong = true) { cues += it }
            r.start()
            while (!r.isDone) r.advance(1000)
            val sounds = cues.filterIsInstance<Cue.Sound>().map { it.chime }
            assertEquals(if (sav > 0) Chime.GONG else Chime.FINISH, sounds.last())
            assertEquals(1, sounds.count { it == Chime.GONG || it == Chime.FINISH })
        }
    }

    @Test
    fun skippedSunSalutationRoundsAreNotCounted() {
        val plan = plan(sun = 3)
        val r = SessionRunner(plan) {}
        r.start()
        while (r.state.phase != Phase.SUN) r.skip()
        val sun = plan.items[r.state.itemIndex] as PlanItem.Sun
        r.advance(SunSalutation.round.size * sun.stepSec * 1000L + 500) // one full round and a bit
        r.skip()
        assertEquals(1, r.sunRoundsDone)
        assertTrue(r.state.itemIndex !in r.completed)
    }

    @Test
    fun skipMovesOnAndReplaceRestarts() {
        val plan = plan()
        val r = SessionRunner(plan) {}
        r.start()
        r.skip() // skip "get ready"
        assertEquals(Phase.HOLD, r.state.phase)
        assertEquals(0, r.state.itemIndex)
        r.skip() // skip pose 0
        assertEquals(Phase.REST, r.state.phase)
        assertEquals(1, r.state.itemIndex)
        val g = Generator(random = Random(1))
        val idx = r.replaceableIndex()!!
        r.applyReplacement(g.replace(r.plan, idx)!!)
        assertEquals(Phase.REST, r.state.phase)
        r.skip()
        r.advance(3000)
        r.applyReplacement(g.replace(r.plan, r.replaceableIndex()!!)!!)
        assertEquals(Phase.HOLD, r.state.phase)
        assertEquals((r.plan.items[1] as PlanItem.Pose).holdSec * 1000L, r.state.remainingMs)
        r.togglePause(); r.advance(10_000)
        assertEquals((r.plan.items[1] as PlanItem.Pose).holdSec * 1000L, r.state.remainingMs)
    }
}
