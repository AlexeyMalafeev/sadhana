package sadhana.core.audio

// Each word lasts one beat. The second line answers the first, keeping the bass
// accents while shifting the treble. Lower case is a ghost stroke, dots are rests.
private class DriftPattern(call: String, reply: String, val turn: String) {
    val a = call.split(' ')
    val b = reply.split(' ')

    init {
        require(a.size == b.size && (a + b + turn).all { word ->
            word.length in 1..6 && 12 % word.length == 0 && word.all { it in ".DHGNKTInkigt" }
        })
    }
}

private val six = listOf(
    DriftPattern("D..n .K I.t G..k .N ..Tkn.", "D..n .kiN . G.t .Nk T..g", "T.ktn."),
    DriftPattern("D.k .N G..t T.n .gK N..i", "D.k ..N G.in . .gK Ntk", "N..ikt"),
    DriftPattern("D...tn . I..g H.k .N T..k", "D..t .kn I..g H .Ni .T", ".Tnk")
)
private val seven = listOf(
    DriftPattern("G..n .K T.i D..t .n G.k .N", "G..n .ki T D.t .N G..t .Nk", ".Nkt"),
    DriftPattern("D.t . .Ng G..k T.n .K I..g", "D.t .kn .N G..k T .Ki I.g", "I..knt"),
    DriftPattern("G..i .N T..k D.n . K.t .Ng", "G.i .Nt T D..n .k K..t .N", "..Nktn")
)
private val eight = listOf(
    DriftPattern("D..n .K T.k .ng G..t .N K..n T.g", "D..n .Ki T .ng G.tk .N . T..g", "T..knt"),
    DriftPattern("D.t .N G..i .k T..n . G.k .Nt", "D.t .N G.i .kn T..n .i G .Nk", "..Nikt"),
    DriftPattern("D..k . T.n .G I..t .K G.n .T", "D..k .tn T .G I.t .Kn G..n .", ".Tnk")
)

/** Alternate accompaniment for the listening comparison. No draws from the soloists' RNG. */
internal class MehfilDrift(
    private val sr: Int, seed: Long, private val beat: Int, private val span: Int,
    private val tonic: Double, fifth: Double, private val moon: Boolean,
) {
    private val rng = Rng(seed xor 0x3F81551L)
    private val pattern = rng.pick(when (span) {
        6 -> six
        7 -> seven
        else -> eight
    })
    private val lag = rng.range(.018, .042)
    private val pads = Array(3) { i ->
        val hz = when (i) { 0 -> tonic; 1 -> fifth; else -> tonic * 2 }
        PadVoice(sr, hz, listOf(OscSpec(Wave.TRIANGLE, cents(-4.0), .6f), OscSpec(Wave.SINE, cents(3.0), .85f)),
            .019f, (i - 1) * .51f, .75f, 950.0, 3.5 + i, rng = Rng(seed + i))
    }
    private val left = FloatArray(beat * 3 / 4)
    private val right = FloatArray(beat / 2)
    private var l = 0
    private var r = 0
    private var lowL = 0f
    private var lowR = 0f

    // Dark, cross-fed echoes of the pitched instruments only. Leave the drums clear.
    fun colour(bus: Bus, n: Int) {
        for (i in 0 until n) {
            lowL += .18f * (left[l] - lowL)
            lowR += .18f * (right[r] - lowR)
            left[l] = bus.r[i] + lowR * .24f
            right[r] = bus.l[i] + lowL * .24f
            if (++l == left.size) l = 0
            if (++r == right.size) r = 0
            bus.l[i] += lowL * .18f
            bus.r[i] += lowR * .14f
        }
        for (i in pads.indices) pads[i].render(bus, n)
    }

    fun play(parts: MutableList<Voice>, count: Int, fullness: Float, delay: Int) {
        val step = count % span
        val section = (count / span) % 8
        val reply = section == 3 || section == 5 || section == 7
        val turn = step == span - 1 && section == 5 && fullness > .48f
        val word = when {
            turn -> pattern.turn
            section == 7 && step >= span - 2 -> "." // leave the cadence to the strings
            reply -> pattern.b[step]
            else -> pattern.a[step]
        }
        val level = (.39f + fullness * .50f) * if (moon) .56f else 1f
        for (k in word.indices) {
            val mark = word[k]
            if (mark == '.') continue
            val ghost = mark.isLowerCase()
            if (ghost && !turn && (fullness < .36f || section == 0 || section == 7)) continue
            if (ghost && fullness < .54f && step % 2 == 0 && k != word.lastIndex) continue
            val accent = when {
                ghost -> if (mark == 'g') .62f else .48f
                step == 0 -> 1f
                k > 0 -> .87f
                else -> .74f
            }
            val gain = level * accent * rng.range(.87, 1.07).toFloat()
            val swing = if (word.length % 2 == 0 && k % 2 == 1) lag else 0.0
            val at = delay + (beat * (k.toDouble() / word.length + swing)).toInt() + rng.int(sr / 110)
            val c = mark.uppercaseChar()
            if (c in "DHGK") parts += TablaStroke(sr, tonic / 2, true, c == 'K', gain, at, Rng(rng.nextLong()))
            if (c !in "GK") parts += TablaStroke(sr, tonic * 2, false, c == 'I', gain, at, Rng(rng.nextLong()), c in "ND")
        }
    }
}
