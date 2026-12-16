package sadhana.core.audio

/** Spoken names for the strokes. Dha and Dhin use both hands, Ge and Ke the bass alone. */
internal enum class Bol { DHA, DHIN, GE, KE, NA, TIN, TI }

internal enum class Tala(private vararg val pattern: Bol) {
    KEHARWA(Bol.DHA, Bol.GE, Bol.NA, Bol.TI, Bol.NA, Bol.KE, Bol.DHIN, Bol.NA),
    DADRA(Bol.DHA, Bol.DHIN, Bol.NA, Bol.DHA, Bol.TIN, Bol.NA);

    val beats get() = pattern.size
    operator fun get(step: Int) = pattern[step]
}

/**
 * Each word spans one beat, divided equally. X plays the tala stroke. Capitals carry the
 * rhythm even at low energy. Lower case adds light strokes. Digits reserve quiet taps
 * (1 ti, 2 ke) for sustained flute notes. A 3 adds a regular light Na with flute.
 * A dot is a rest.
 *
 * The two endings develop the last beat of the same line. Keep its accent in place so
 * the listener can anticipate the next Dha even on the busiest pass.
 */
private class Groove(score: String, val turn: String, val close: String) {
    val beats = score.split(' ')

    init {
        require((beats + turn + close).all { word ->
            word.isNotEmpty() && TablaPhrases.TICKS % word.length == 0 &&
                word.all { it in ".XDGKNITgknit123" }
        })
    }
}

private val dadra = arrayOf(
    Groove("X13t .K1t X.2t X13t .I2t X..k", "X.tk", "Xntk"),
    Groove("X1t X32t .Nt X1t X32k .Nk", "..N.kn", "..Ntkn"),
    Groove("X..ktn .N X13k X.31tn ..I2.. X..t", "X.kt", "Xnkt"),
    Groove("X2n .I1k X3t X2n .N1t X.k", "Xtk", "Xtn.k."),
    Groove("X31t Xk1t .N X31t Xn2t .N", "..Nt", "...Ntn"),
    Groove("X..1kn X3t .Nk X..1tn X3k .Nt", "..N.tn", "..Nktn"),
    Groove("X13k ..N2t. X..n X13k ..I2t. X..n", "X.tn", "Xktn"),
    Groove("X.2n .K1t X3tn X.2n .I3t X..t", "X.nt", "Xknt"),
)

private val keharwa = arrayOf(
    Groove("X..n .K X.t Xk X..t .N X.k X..n", "X.tn", "Xktn"),
    Groove("X Xkt .N X..t X Xtn .K X.k", "Xtk", "Xtn.k."),
    Groove("X..ktn .N X X.t X..tnk .N X X.t", "Xkt", "Xkn.t."),
    Groove("Xn .K.t X..n .t Xk .N.t X..k .N", "..Nt", "...Ntn"),
    Groove("X.t .Nk Xk X X.k .Nt Xn X", "X..t", "X..ktn"),
    Groove("X.kt .N X..k Xn X.nt .K X..t Xk", "X.kt", "Xnkt"),
    Groove("X..t X .Nkt X X..n X .Ktn X", "X.t", "Xkt"),
    Groove("Xkt X .N X..t Xtn X .K X..n", "X.kn", "Xtkn"),
)

internal class TablaPhrases(private val tala: Tala, seed: Long, private val continuous: Boolean = false) {
    private val groove = (if (tala == Tala.DADRA) dadra else keharwa).let {
        it[Rng(seed xor 0x36D2B57A41E90C13L).int(it.size)]
    }
    private var step = 0
    private var density = 0
    private var flute = false
    private var held = false
    private var line = "."

    fun beginBeat(cycle: Int, beat: Int, energy: Float, fluteHeld: Boolean?) {
        step = beat
        flute = fluteHeld != null
        held = fluteHeld == true
        val section = cycle % arc.size
        if (beat == 0) {
            // Keep the two halves audible through the turnaround after the first build.
            val level = if (continuous && cycle > 0) maxOf(1, arc[section]) else arc[section]
            density = minOf(level, ceiling(energy))
        }
        val half = tala.beats / 2
        line = when {
            density < 0 -> "."
            density == 0 -> if (beat == 0) "G" else "."
            density == 1 && beat % half == 0 -> "X"
            density == 1 && (energy < 0.32f || beat % half != half - 1) -> "."
            density == 4 && beat == tala.beats - 1 && section == 6 -> groove.turn
            density == 4 && beat == tala.beats - 1 && section == 8 -> groove.close
            else -> groove.beats[beat]
        }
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
        val spacing = TICKS / line.length
        if (tick % spacing != 0) return '.'
        val mark = line[tick / spacing]
        if (mark.isUpperCase()) return mark
        if (density < 2) return '.'
        // Let the last beat of each half introduce the lighter strokes before the full line.
        if (density == 2 && !flute && (step + 1) % (tala.beats / 2) != 0) return '.'
        return when (mark) {
            '1' -> if (held && density >= 3) 't' else '.'
            '2' -> if (held && density >= 3) 'k' else '.'
            '3' -> if (flute && density >= 3) 'n' else '.'
            else -> mark
        }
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
    }
}
