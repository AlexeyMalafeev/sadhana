package sadhana.core.audio

/** Spoken names for the strokes. Dha and Dhin use both hands, Ge and Ke the bass alone. */
internal enum class Bol { DHA, DHIN, GE, KE, NA, TIN, TI }

internal enum class Tala(private vararg val pattern: Bol) {
    KEHARWA(Bol.DHA, Bol.GE, Bol.NA, Bol.TI, Bol.NA, Bol.KE, Bol.DHIN, Bol.NA),
    DADRA(Bol.DHA, Bol.DHIN, Bol.NA, Bol.DHA, Bol.TIN, Bol.NA);

    val beats get() = pattern.size
    operator fun get(step: Int) = pattern[step]
}

/** Compress the spacing of three flute notes into three quarters of a beat. */
internal class FluteEnding(first: Long, second: Long, rises: Boolean, landsHigher: Boolean) {
    private val middle = ((9 * first + (first + second) / 2) / (first + second)).toInt().coerceIn(2, 7)
    private val turn = if (rises) 'n' else 'k'
    private val landing = if (landsHigher) 'I' else 'G'

    fun symbol(tick: Int, downbeat: Boolean) = when (tick) {
        0 -> if (downbeat) 'D' else 't'
        middle -> turn
        9 -> landing
        else -> '.'
    }
}

internal enum class FluteCue { ENTRY, MOVING, RISING, FALLING, ENDING, BREATH }

/**
 * Twelve positions per beat let a phrase move between two, three, four and six subdivisions.
 * Each string divides one beat equally. A dot leaves space, X takes the underlying tala stroke,
 * and lower case plays a lighter stroke. Read neighbouring strings together, across the beat.
 */
internal class TablaPhrases(private val tala: Tala, seed: Long) {
    private val rng = Rng(seed xor 0x36D2B57A41E90C13L)
    private var theme = rng.int(couplets.size)
    private var reply = 0
    private var breakCycle = 6
    private var surge = 0
    private var cadence = 0
    private var density = 0
    private var step = 0
    private var line = "."
    private var cadenceBeat = -1
    private var previousFlute: FluteCue? = null
    private var ending: FluteEnding? = null
    private var echo: FluteEnding? = null

    fun beginBeat(cycle: Int, beat: Int, energy: Float, flute: FluteCue?, heldEnding: FluteEnding? = null) {
        val justReleased = previousFlute == FluteCue.ENDING && flute == FluteCue.BREATH
        if (flute == FluteCue.ENDING) ending = heldEnding
        previousFlute = flute
        step = beat
        val section = cycle % arc.size
        if (beat == 0) {
            density = minOf(arc[section], ceiling(energy))
            if (section == 0) {
                theme = otherThan(theme)
                cadence = rng.int(endings.size)
                breakCycle = 5 + rng.int(2)
                surge = rng.int(surges.size)
            }
            reply = otherThan(theme)
        }
        // The last full cycle closes with a tihai. Its third Dha is the next cycle's downbeat.
        cadenceBeat = if (density == 4 && section == 8) beat - (tala.beats - 4) else -1
        echo = if (justReleased && density >= 2 && cadenceBeat < 0) ending else null
        if (cadenceBeat >= 0 || echo != null) return
        val half = tala.beats / 2
        val pos = beat % half
        val first = beat < half
        // Present a two-beat idea, move it to the other half, then bring it back with a new ending.
        val motif = when (section) {
            4, 6 -> if (first) theme else reply
            5 -> if (first) reply else theme
            else -> if (first) reply else (reply + 1) % couplets.size
        }
        val turn = (motif + cycle + beat) % 4
        line = when (density) {
            -1 -> "."
            0 -> when {
                beat == 0 -> "G"
                energy >= 0.32f && section == 0 && pos == 2 && flute?.isHeld == true -> ".tN"
                else -> "."
            }
            1 -> when {
                pos == 0 -> "X"
                energy >= 0.32f && section == 1 && flute?.isHeld == true -> lightAnswers[turn]
                energy >= 0.32f && section == 1 && beat == tala.beats - 1 -> "...ktn"
                else -> "."
            }
            2 -> when {
                flute?.isHeld == true && pos != 0 -> if (section == 2 && energy >= 0.40f) runs[turn] else lightAnswers[turn]
                section == 10 && pos == 1 -> if (first) ".N" else "."
                beat == tala.beats - 1 && section == 2 -> "X..t"
                else -> "X"
            }
            // Suspend the pulse after the returning theme. A pickup points to the next downbeat.
            else -> when {
                density == 4 && section == breakCycle && !first && flute == null -> when (pos) {
                    0 -> "X"
                    half - 1 -> "...ktn"
                    else -> "."
                }
                density == 4 && section == breakCycle + 1 && !first && flute == null -> surges[surge][pos]
                else -> decorate(motif, pos, turn, flute, justReleased)
            }
        }
    }

    private fun decorate(motif: Int, pos: Int, turn: Int, flute: FluteCue?, justReleased: Boolean): String {
        val base = when {
            density == 3 && pos == 0 -> "X"
            density == 3 -> lightAnswers[turn]
            pos < 2 -> couplets[motif][pos]
            pos == tala.beats / 2 - 1 -> turns[turn]
            else -> links[turn]
        }
        return when {
            flute == null -> base
            justReleased -> if (step == 0) "X..ktn" else ".Nkt"
            else -> answer(flute, base, turn, pos)
        }
    }

    private fun otherThan(index: Int) = (index + 1 + rng.int(couplets.size - 1)) % couplets.size

    private val FluteCue.isHeld get() = this == FluteCue.RISING || this == FluteCue.FALLING || this == FluteCue.ENDING

    private fun answer(cue: FluteCue, base: String, turn: Int, pos: Int): String = when {
        // Let the breath attack through. Keep the cycle audible even when the flute moves quickly.
        cue == FluteCue.ENTRY -> if (step == 0) "X" else if (pos == 0) ".tk" else "...t"
        cue == FluteCue.MOVING -> base
        cue == FluteCue.BREATH -> if (pos == 0) "X" else if (pos == 1) "." else "...ktn"
        density == 3 -> if (pos == 0) "X..t" else runs[turn]
        // Displace a reply into the middle of a held note. Keep the first beat of each half.
        pos != 0 && turn == 2 -> ".tn.Kt"
        cue == FluteCue.ENDING -> finishes[turn]
        cue == FluteCue.RISING -> runs[turn]
        else -> answers[turn]
    }

    fun stroke(tick: Int): Bol? = when (symbol(tick).uppercaseChar()) {
        'X' -> tala[step]
        'D' -> Bol.DHA
        'G' -> Bol.GE
        'K' -> Bol.KE
        'N' -> Bol.NA
        'I' -> Bol.TIN
        'T' -> Bol.TI
        else -> null
    }

    fun accent(tick: Int): Float = when {
        symbol(tick).isLowerCase() -> 0.55f
        step == 0 && tick == 0 -> 1f
        step == tala.beats / 2 && tick == 0 -> 0.84f
        else -> 0.76f
    }

    private fun symbol(tick: Int): Char {
        if (cadenceBeat >= 0) {
            // Three one-beat phrases, half a beat of air between them. The shared final
            // downbeat is played by the next cycle, never doubled.
            val offset = (cadenceBeat * TICKS + tick) % 18
            return endings[cadence].getOrNull(offset) ?: '.'
        }
        echo?.let { return it.symbol(tick, step == 0) }
        val spacing = TICKS / line.length
        return if (tick % spacing == 0) line[tick / spacing] else '.'
    }

    private fun ceiling(energy: Float) = when {
        energy <= 0.18f -> -1
        energy < 0.26f -> 1
        energy < 0.32f -> 2
        energy < 0.40f -> 3
        else -> 4
    }

    companion object {
        const val TICKS = 12
        private val arc = intArrayOf(0, 1, 2, 3, 4, 4, 4, 4, 4, 3, 2, 1, 0, -1)
        private val couplets = arrayOf(
            arrayOf("X..n", "..K."),      // 3 + 3 + 2 across two beats
            arrayOf("X", ".gN.t."),
            arrayOf("X.kt", ".N.."),
            arrayOf("X.t", "K..n"),
            arrayOf("X..tkn", ".G"),
            arrayOf("Xk", ".tnK"),
            arrayOf("X", "...ktn"),
            arrayOf("Xtn", "..K."),
        )
        private val surges = arrayOf(
            arrayOf("X.tkN.", "Tkn.tn", ".Nk", "T..ktn"),
            arrayOf("X..ktn", "T.k.Nt", "Knt..n", ".tNk"),
            arrayOf("Xkn", ".tNktn", "K..t", "Nkt.nk"),
        )
        private val links = arrayOf("X..k", ".N.t", "X", "Xkt")
        private val turns = arrayOf(".tKn", "X..ktn", "X", ".Nk")
        private val lightAnswers = arrayOf("X..t", ".N", "X", "X.k")
        private val runs = arrayOf("X.tkN.", "X.kn", "X.tknI", "Xkt.Nt")
        private val answers = arrayOf("Xn.kGt", "X..ntk", "Xktg", "X.nKt.")
        private val finishes = arrayOf("X.tkn.", "Xkn.tn", "X..k", "XtnK")
        // One character per tick, including the landing on tick twelve.
        private val endings = arrayOf("N..t..k.....D", "T.k.n...G...D", "N.....t.k...D")
    }
}
