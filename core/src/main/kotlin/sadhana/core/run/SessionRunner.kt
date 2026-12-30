package sadhana.core.run

import sadhana.core.library.Library
import sadhana.core.library.SunSalutation
import sadhana.core.model.Asana
import sadhana.core.model.Style
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionPlan
import sadhana.core.plan.Timing

enum class Phase { PREPARE, HOLD, SWITCH, REST, SUN, SAVASANA, FREE, DONE }

enum class Side { RIGHT, LEFT }

enum class Chime {
    /** A pose (or Savasana) begins. */
    START,
    /** A pose ends. */
    END,
    /** Change sides. */
    SWITCH,
    /** One soft tick per Sun Salutation movement, used when the voice is off. */
    TICK,
    /** Practice complete: three strikes. */
    FINISH,
    /** Practice complete, in place of [FINISH]: one deep gong at the end of Savasana. */
    GONG,
}

enum class SpokenNames { ENGLISH, SANSKRIT, BOTH }

enum class SpokenInstructions(val label: String) { OFF("Off"), LIMITED("Limited"), FULL("Full") }

sealed interface Cue {
    data object StopSpeech : Cue
    data class Sound(val chime: Chime) : Cue
    data class Say(val text: String) : Cue
}

data class RunnerState(
    val plan: SessionPlan,
    val phase: Phase,
    /** The item being held, or for PREPARE / REST the one coming next. */
    val itemIndex: Int,
    val side: Side?,
    val remainingMs: Long,
    val phaseMs: Long,
    val paused: Boolean,
    /** Index into [SunSalutation.round] and the round number (from 0), during SUN. */
    val sunStep: Int = 0,
    val sunRound: Int = 0,
    val elapsedMs: Long = 0,
    val totalRemainingMs: Long = 0,
) {
    val item: PlanItem? get() = plan.items.getOrNull(itemIndex)

    /** Prepare, rest and switch show the number of the upcoming hold. */
    val poseNumber: Int?
        get() {
            if (item !is PlanItem.Pose) return null
            val before = plan.items.subList(0, itemIndex).sumOf { it.poseCount }
            return before + if (phase == Phase.SWITCH || side == Side.LEFT) 2 else 1
        }
}

/**
 * The practice clock: a pure state machine driven by [advance], reporting chimes and speech
 * through [onCue]. Not thread-safe; the caller serialises access.
 */
class SessionRunner(
    plan: SessionPlan,
    private val names: SpokenNames = SpokenNames.ENGLISH,
    voiceOn: Boolean = true,
    /** End Savasana with [Chime.GONG] instead of [Chime.FINISH]. */
    private val gong: Boolean = false,
    instructions: SpokenInstructions = SpokenInstructions.OFF,
    private val speechRate: Float = 0.9f,
    private val voiceIdle: () -> Boolean = { true },
    private val onCue: (Cue) -> Unit,
) {
    var plan: SessionPlan = plan
        private set
    private val p get() = plan.params

    private var phase = Phase.PREPARE
    private var index = 0
    private var side: Side? = null
    private var remaining = 0L
    private var phaseLen = 0L
    private var paused = false
    private var sunStep = 0
    private var sunRound = 0
    private var elapsed = 0L

    private var voiceOn = voiceOn
    private var instructions = instructions
    // 0 is the How to description, followed by its bullets. Carry the cursor from rest into hold.
    private var nextLine = 0
    private var speakingInstruction = false

    fun setVoice(on: Boolean, level: SpokenInstructions) {
        val detailDisabled = level == SpokenInstructions.LIMITED && nextLine > 1
        val cancelInstruction = speakingInstruction && (level == SpokenInstructions.OFF || detailDisabled)
        if ((voiceOn && !on) || cancelInstruction) {
            if (speakingInstruction && !voiceIdle()) nextLine--
            onCue(Cue.StopSpeech)
            speakingInstruction = false
        }
        voiceOn = on
        instructions = level
    }

    /** Item index to finished holds. A completed Sun Salutation block contributes no poses. */
    private val completedHolds = sortedMapOf<Int, Int>()
    val completed: Set<Int> get() = completedHolds.keys
    val completedPoses: List<Pair<String, Int>> get() = completedHolds.mapNotNull { (i, holds) ->
        val pose = plan.items[i] as? PlanItem.Pose ?: return@mapNotNull null
        pose.asana.id to holds
    }
    var skipped = 0
        private set
    /** Sun Salutation rounds actually finished; a skipped round doesn't count. */
    var sunRoundsDone = 0
        private set

    val state: RunnerState
        get() = RunnerState(plan, phase, index, side, remaining, phaseLen, paused, sunStep, sunRound, elapsed, totalRemaining())

    val isDone get() = phase == Phase.DONE

    fun start() {
        if (plan.free) {
            enter(Phase.FREE, p.freeSec)
        } else if (p.prepSec > 0) {
            enter(Phase.PREPARE, p.prepSec)
            say("Get ready. ${introFor(0)}")
        } else {
            beginItem(0)
        }
    }

    fun advance(dtMs: Long) {
        if (paused || phase == Phase.DONE) return
        var dt = dtMs
        while (dt > 0 && !paused && phase != Phase.DONE) {
            val step = minOf(dt, remaining)
            remaining -= step
            elapsed += step
            dt -= step
            if (remaining <= 0) onPhaseEnd()
        }
        offerInstruction()
    }

    fun togglePause() {
        if (phase == Phase.DONE) return
        paused = !paused
        if (!paused && phase == Phase.SWITCH && p.waitForSide) onPhaseEnd()
    }

    fun skip() {
        when (phase) {
            Phase.FREE -> return
            Phase.PREPARE, Phase.REST -> beginItem(index)
            Phase.HOLD, Phase.SWITCH, Phase.SUN -> {
                if (index !in completed) skipped++
                sound(Chime.END)
                val next = (plan.items.getOrNull(index + 1) as? PlanItem.Pose)?.asana
                val current = (plan.items[index] as? PlanItem.Pose)?.asana
                if (next != null && current != null && Library.sourceId(current.id) in Library.preparations(next.id)) {
                    val end = plan.removalGroup(index).last
                    skipped += end - index
                    rest(end + 1)
                } else rest(index + 1)
            }
            Phase.SAVASANA -> finish()
            Phase.DONE -> Unit
        }
    }

    /** The item that "replace" acts on right now, or null when replacing makes no sense. */
    fun replaceableIndex(): Int? = when (phase) {
        Phase.PREPARE, Phase.REST, Phase.HOLD, Phase.SWITCH -> index.takeIf { plan.items.getOrNull(it) is PlanItem.Pose }
        else -> null
    }

    /** Swap in a new plan where item [replaceableIndex] changed. Restarts that pose if it was being held. */
    fun applyReplacement(newPlan: SessionPlan) {
        nextLine = 0
        plan = newPlan
        val a = (plan.items[index] as PlanItem.Pose).asana
        if (phase == Phase.HOLD || phase == Phase.SWITCH) {
            completedHolds.remove(index)
            side = if (a.sides) Side.RIGHT else null
            enter(Phase.HOLD, (plan.items[index] as PlanItem.Pose).holdSec)
            sound(Chime.START)
            say(nameWithSide(a))
        } else {
            say("Instead: ${nameWithSide(a)}")
        }
    }

    private fun onPhaseEnd() {
        when (phase) {
            Phase.PREPARE, Phase.REST -> beginItem(index)
            Phase.HOLD -> {
                val pose = plan.items[index] as PlanItem.Pose
                if (side == Side.RIGHT) {
                    completedHolds[index] = 1
                    sound(Chime.SWITCH)
                    if (p.waitForSide) {
                        enter(Phase.SWITCH, 0)
                        paused = true
                        say("Resume when ready for the left side.")
                    } else {
                        say("Switch sides")
                        if (p.switchSec > 0) enter(Phase.SWITCH, p.switchSec) else holdLeft(pose)
                    }
                } else {
                    completedHolds[index] = pose.poseCount
                    sound(Chime.END)
                    rest(index + 1)
                }
            }
            Phase.SWITCH -> {
                holdLeft(plan.items[index] as PlanItem.Pose)
                sound(Chime.START)
            }
            Phase.SUN -> {
                val sun = plan.items[index] as PlanItem.Sun
                sunStep++
                if (sunStep == SunSalutation.round.size) { sunStep = 0; sunRound++; sunRoundsDone++ }
                if (sunRound >= sun.rounds) {
                    completedHolds[index] = 0
                    sound(Chime.END)
                    rest(index + 1)
                } else {
                    enter(Phase.SUN, sun.stepSec)
                    sunCue(sun)
                }
            }
            Phase.SAVASANA, Phase.FREE -> finish()
            Phase.DONE -> Unit
        }
    }

    private fun holdLeft(pose: PlanItem.Pose) {
        side = Side.LEFT
        enter(Phase.HOLD, pose.holdSec)
    }

    private fun beginItem(i: Int) {
        index = i
        when (val item = plan.items.getOrNull(i)) {
            null -> if (p.savasanaSec > 0) savasana() else finish()
            is PlanItem.Pose -> {
                val announced = (phase == Phase.PREPARE && p.prepSec > 0) || (phase == Phase.REST && p.restSec >= 4)
                side = if (item.sides) Side.RIGHT else null
                enter(Phase.HOLD, item.holdSec)
                sound(Chime.START)
                if (!announced && nextLine == 0) say(nameWithSide(item.asana))
            }
            is PlanItem.Sun -> {
                side = null
                sunStep = 0
                sunRound = 0
                enter(Phase.SUN, item.stepSec)
                sound(Chime.START)
                sunCue(item)
            }
        }
    }

    private fun rest(next: Int) {
        nextLine = 0
        index = next
        side = null
        val atEnd = next >= plan.items.size
        if (atEnd && p.savasanaSec == 0) return finish()
        if (p.restSec == 0) return beginItem(next)
        enter(Phase.REST, p.restSec)
        val word = if (p.style == Style.YIN) "Rebound" else "Rest"
        say(if (atEnd) "$word. Then, ${p.closingName.lowercase()}" else "$word. Next: ${introFor(next)}")
    }

    private fun savasana() {
        side = null
        enter(Phase.SAVASANA, p.savasanaSec)
        sound(Chime.START)
        if (p.noMat) say("Seated meditation. Sit comfortably, on a chair if you like. Let the breath settle.")
        else say("Savasana. Lie down, close your eyes, and let the whole body relax")
    }

    private fun finish() {
        val fromSavasana = phase == Phase.SAVASANA
        phase = Phase.DONE
        remaining = 0
        phaseLen = 0
        sound(if (gong && fromSavasana) Chime.GONG else Chime.FINISH)
        say(if (fromSavasana) "Slowly deepen the breath, move your fingers and toes, and gently come back. Namaste" else "This practice is over. Namaste.")
    }

    private fun sound(c: Chime) = onCue(Cue.Sound(c))

    private fun say(text: String) {
        speakingInstruction = false
        if (voiceOn && !plan.free) onCue(Cue.Say(text))
    }

    /** Offer one line after the preceding utterance finishes. The clock never waits for speech. */
    private fun offerInstruction() {
        if (plan.free || !voiceOn || instructions == SpokenInstructions.OFF || paused || !voiceIdle()) return
        val available: Long
        val line: String
        if (phase == Phase.SUN) {
            if (nextLine != 0) return
            available = remaining
            line = SunSalutation.round[sunStep].cue
        } else {
            val pose = plan.items.getOrNull(index) as? PlanItem.Pose ?: return
            available = when (phase) {
                Phase.PREPARE, Phase.REST -> remaining + pose.holdSec * 1000L
                Phase.HOLD -> if (side != Side.LEFT) remaining else return
                else -> return
            }
            line = if (nextLine == 0) pose.asana.description else {
                if (instructions != SpokenInstructions.FULL) return
                pose.asana.cues.getOrNull(nextLine - 1) ?: return
            }
            if (nextLine == 0 && (phase == Phase.PREPARE || phase == Phase.REST)) {
                // Start near the hold, or earlier if a short hold needs more of the transition.
                val setupMs = speechMs(line)
                val detailMs = if (instructions == SpokenInstructions.FULL) pose.asana.cues.sumOf(::speechMs) else 0L
                if (remaining > maxOf(setupMs, setupMs + detailMs - pose.holdSec * 1000L)) return
            }
        }
        // Always offer the main setup. Optional details must fit before the next timed cue.
        if ((nextLine > 0 || phase == Phase.SUN) && speechMs(line) > available) return
        onCue(Cue.Say(line))
        speakingInstruction = true
        nextLine++
    }

    // Roughly 145 words per minute at normal speed, with a margin for pauses and engine latency.
    private fun speechMs(line: String) = 600L + ((1 + line.count { it == ' ' }) * 420 / speechRate).toLong()

    private fun enter(ph: Phase, sec: Int) {
        phase = ph
        phaseLen = sec * 1000L
        remaining = phaseLen
    }

    private fun sunCue(sun: PlanItem.Sun) {
        nextLine = 0
        val step = SunSalutation.round[sunStep]
        if (voiceOn) {
            val prefix = if (sunStep == 0 && sun.rounds > 1) "Round ${sunRound + 1}. " else ""
            say(prefix + SunSalutation.spoken(step))
        } else if (sunStep > 0 || sunRound > 0) {
            sound(Chime.TICK)
        }
    }

    private fun introFor(i: Int): String = when (val item = plan.items.getOrNull(i)) {
        is PlanItem.Pose -> nameWithSide(item.asana, first = true)
        is PlanItem.Sun -> "Sun salutation, ${item.rounds} ${if (item.rounds == 1) "round" else "rounds"}"
        null -> p.closingName.lowercase()
    }

    private fun nameWithSide(a: Asana, first: Boolean = false): String {
        val name = when (names) {
            SpokenNames.ENGLISH -> a.spokenName
            SpokenNames.SANSKRIT -> a.sanskrit?.let(::speakable) ?: a.spokenName
            SpokenNames.BOTH -> a.sanskrit?.let { "${speakable(it)}, ${a.spokenName}" } ?: a.spokenName
        }
        return if (a.sides) "$name, right side${if (first) " first" else ""}" else name
    }

    private fun speakable(s: String) = s.replace(Regex("\\(.*?\\)"), "").replace('–', ' ').trim()

    private fun totalRemaining(): Long {
        val items = plan.items
        val restMs = p.restSec * 1000L
        val restsFrom = { i: Int -> maxOf(0, Timing.restCount(items.size, p) - i) * restMs }
        val itemsFrom = { i: Int -> items.drop(i).sumOf { Timing.itemSec(it, p) * 1000L } }
        val i = index
        val ms = when (phase) {
            Phase.PREPARE, Phase.REST -> remaining + itemsFrom(i) + restsFrom(i)
            Phase.HOLD -> {
                val pose = items[i] as PlanItem.Pose
                val rightLeft = if (side == Side.RIGHT) (p.timedSwitchSec + pose.holdSec) * 1000L else 0L
                remaining + rightLeft + itemsFrom(i + 1) + restsFrom(i)
            }
            Phase.SWITCH -> remaining + (items[i] as PlanItem.Pose).holdSec * 1000L + itemsFrom(i + 1) + restsFrom(i)
            Phase.SUN -> {
                val sun = items[i] as PlanItem.Sun
                val stepsLeft = sun.steps - (sunRound * SunSalutation.round.size + sunStep) - 1
                remaining + stepsLeft * sun.stepSec * 1000L + itemsFrom(i + 1) + restsFrom(i)
            }
            Phase.SAVASANA, Phase.FREE -> return remaining
            Phase.DONE -> return 0
        }
        return ms + p.savasanaSec * 1000L
    }
}
