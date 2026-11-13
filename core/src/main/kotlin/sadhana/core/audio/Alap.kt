package sadhana.core.audio

/** The part of the day a raga belongs to. */
enum class DayPart(val label: String) {
    MORNING("morning"), AFTERNOON("afternoon"), EVENING("evening"), NIGHT("night");

    companion object {
        /** Morning from 5, afternoon from 11, evening from 17, night from 21. */
        fun of(hour: Int) = when (hour) {
            in 5..10 -> MORNING
            in 11..16 -> AFTERNOON
            in 17..20 -> EVENING
            else -> NIGHT
        }
    }
}

/**
 * A raga as the flute needs it, in semitones above Sa: the notes allowed on the way up
 * ([aroha]) and on the way down ([avaroha]), the notes a phrase may rest on, its catch phrase
 * ([pakad], which may dip below Sa), and the time of day it is played. With [maDrone] the
 * tanpura is tuned to Ma instead of Pa, for the ragas that leave Pa out.
 */
internal class Raga(
    val name: String, val part: DayPart, val aroha: IntArray, val avaroha: IntArray, val rests: IntArray, val pakad: IntArray,
    val maDrone: Boolean = false,
) {
    val union: IntArray = (aroha + avaroha).distinct().sorted().toIntArray()
}

internal object Ragas {
    private fun s(vararg v: Int) = v

    val all = listOf(
        Raga("Bhairav", DayPart.MORNING, s(0, 1, 4, 5, 7, 8, 11), s(0, 1, 4, 5, 7, 8, 11), s(0, 5, 7), s(4, 5, 8, 7, 4, 5, 1, 0)),
        Raga("Ahir Bhairav", DayPart.MORNING, s(0, 1, 4, 5, 7, 9, 10), s(0, 1, 4, 5, 7, 9, 10), s(0, 5, 7), s(4, 5, 1, 0, -2, -3, -2, 0)),
        Raga("Bhairavi", DayPart.MORNING, s(0, 1, 3, 5, 7, 8, 10), s(0, 1, 3, 5, 7, 8, 10), s(0, 5, 7), s(5, 3, 1, 0, -4, -2, 0)),
        Raga("Alhaiya Bilawal", DayPart.MORNING, s(0, 2, 4, 7, 9, 11), s(0, 2, 4, 5, 7, 9, 11), s(0, 4, 7), s(4, 2, 4, 7, 5, 4, 2, 0)),
        Raga("Deshkar", DayPart.MORNING, s(0, 2, 4, 7, 9), s(0, 2, 4, 7, 9), s(0, 7, 9), s(12, 9, 7, 4, 7, 9)),

        Raga("Brindavani Sarang", DayPart.AFTERNOON, s(0, 2, 5, 7, 11), s(0, 2, 5, 7, 10), s(0, 2, 7), s(-1, 0, 2, 5, 2, 7, 5, 2)),
        Raga("Madhmad Sarang", DayPart.AFTERNOON, s(0, 2, 5, 7, 10), s(0, 2, 5, 7, 10), s(0, 2, 7), s(2, 5, 7, 10, 7, 5, 2, 0)),
        Raga("Bhimpalasi", DayPart.AFTERNOON, s(0, 3, 5, 7, 10), s(0, 2, 3, 5, 7, 9, 10), s(0, 5, 7), s(-2, 0, 5, 3, 5, 3, 2, 0)),
        Raga("Dhani", DayPart.AFTERNOON, s(0, 3, 5, 7, 10), s(0, 3, 5, 7, 10), s(0, 3, 7), s(3, 5, 7, 10, 7, 3, 0)),

        Raga("Yaman", DayPart.EVENING, s(0, 2, 4, 6, 9, 11), s(0, 2, 4, 6, 7, 9, 11), s(0, 4, 7, 11), s(-1, 2, 4, 6, 4, 2, 0)),
        Raga("Bhupali", DayPart.EVENING, s(0, 2, 4, 7, 9), s(0, 2, 4, 7, 9), s(0, 4, 7), s(4, 2, 0, -3, 0, 2, 4)),
        Raga("Hamsadhwani", DayPart.EVENING, s(0, 2, 4, 7, 11), s(0, 2, 4, 7, 11), s(0, 4, 7), s(4, 7, 11, 7, 4, 2, 0)),
        Raga("Shuddh Kalyan", DayPart.EVENING, s(0, 2, 4, 7, 9), s(0, 2, 4, 6, 7, 9, 11), s(0, 4, 7), s(4, 2, 0, -1, -3, -5, 0)),

        Raga("Durga", DayPart.NIGHT, s(0, 2, 5, 7, 9), s(0, 2, 5, 7, 9), s(0, 5, 7), s(2, 5, 7, 9, 5, 2, -3, 0)),
        Raga("Khamaj", DayPart.NIGHT, s(0, 4, 5, 7, 9, 11), s(0, 2, 4, 5, 7, 9, 10), s(0, 4, 7), s(4, 5, 7, 9, 10, 9, 7, 4)),
        Raga("Desh", DayPart.NIGHT, s(0, 2, 5, 7, 11), s(0, 2, 4, 5, 7, 9, 10), s(0, 2, 7), s(5, 7, 10, 9, 7, 5, 4, 2)),
        Raga("Bageshri", DayPart.NIGHT, s(0, 3, 5, 9, 10), s(0, 2, 3, 5, 9, 10), s(0, 5, 9), s(5, 9, 10, 9, 5, 3, 2, 0), maDrone = true),
        Raga("Malkauns", DayPart.NIGHT, s(0, 3, 5, 8, 10), s(0, 3, 5, 8, 10), s(0, 5), s(3, 5, 8, 10, 8, 5, 3, 0), maDrone = true),
    )

    private fun named(name: String) = all.first { it.name == name }

    /** The six the flute has always played, in the order saved pieces rely on. */
    val original = listOf("Bhupali", "Durga", "Malkauns", "Yaman", "Bhairavi", "Khamaj").map(::named)

    fun at(part: DayPart) = all.filter { it.part == part }
}

/**
 * Composes the flute's phrases for a raga, with memory. Three things set it apart from a
 * random walk:
 *
 * - **The raga's rules.** A step up lands on a note of the ascent, a step down on a note of the
 *   descent, so a raga such as Desh takes shuddha Ni going up and komal Ni coming down.
 * - **Memory.** A phrase is kept as a contour (steps up and down, with its rhythm) and comes
 *   back: answered at once (the same opening, resolved to Sa), repeated a step higher or lower,
 *   recalled later from another note, and every few phrases the piece's theme (its first phrase)
 *   or the raga's catch phrase returns, sometimes lengthened.
 * - **The shape of an alap.** The phrases live in a window of the range that begins around Sa
 *   and below, widens and rises, arrives on the upper Sa (held long), goes beyond it and comes
 *   down again. With [followEnergy] the window follows the music's energy; otherwise it follows
 *   its own arc of several minutes, again and again.
 *
 * Nothing here allocates after construction: [compose] runs on the audio thread.
 */
internal class Alap(private val raga: Raga, private val sa: Int, seed: Long, private val sr: Int, private val followEnergy: Boolean) {
    enum class Kind { NEW, PEAK, THEME, PAKAD, RECALL, SEQUENCE, ANSWER }

    private class Motif {
        val idx = IntArray(MAX)
        val step = IntArray(MAX)
        val dur = LongArray(MAX)
        val glide = BooleanArray(MAX)
        var len = 0
        /** Played as written when it starts on its own note (the catch phrase); otherwise by its contour. */
        var literal = false

        fun copyFrom(o: Motif) {
            for (k in 0 until o.len) { idx[k] = o.idx[k]; step[k] = o.step[k]; dur[k] = o.dur[k]; glide[k] = o.glide[k] }
            len = o.len; literal = o.literal
        }
    }

    private val rng = Rng(seed)

    /** Playable notes from Pa below the flute's Sa to Pa an octave and a half above. */
    val pitches: IntArray = (sa - 5..sa + 19).filter { Math.floorMod(it - sa, 12) in raga.union }.toIntArray()
    private val n = pitches.size
    private val saIdx = pitches.indexOf(sa)
    private val upperSa = pitches.indexOf(sa + 12)
    private val inAroha = BooleanArray(n) { Math.floorMod(pitches[it] - sa, 12) in raga.aroha }
    private val inAvaroha = BooleanArray(n) { Math.floorMod(pitches[it] - sa, 12) in raga.avaroha }
    private val isRest = BooleanArray(n) { Math.floorMod(pitches[it] - sa, 12) in raga.rests }
    private val up = IntArray(n) { neighbour(it, 1) }
    private val down = IntArray(n) { neighbour(it, -1) }
    private val durations = doubleArrayOf(0.6, 0.9, 1.2, 1.6, 2.2)

    // The phrase just composed, for the flute to play.
    val note = IntArray(MAX)
    val dur = LongArray(MAX)
    val glide = BooleanArray(MAX)
    var len = 0; private set
    /** The next phrase follows this one closely: it answers or repeats it. */
    var shortGap = false; private set
    var kind = Kind.NEW; private set
    /** How far the alap has opened, 0 (around Sa) to 1 (the whole range). */
    var reach = 0f; private set

    private val cur = Motif()
    private val tmp = Motif()
    private val theme = Motif()
    private val pakad = Motif()
    private val ring = Array(3) { Motif() }
    private var ringCount = 0
    private var ringNext = 0

    private var position = saIdx
    private var loIdx = 0
    private var hiIdx = n - 1
    private var hadUpper = false
    private var followUp = NONE
    private var sinceTheme = 0
    private var themeEvery = 2 + rng.int(3)
    private var phrases = 0

    // The alap's own arc, used without [followEnergy].
    private var arcStart = 0L
    private var arcBase = 0f
    private var rise = 0L
    private var hold = 0L
    private var fall = 0L
    private var low = 0L

    init {
        newArc()
        val p = raga.pakad
        for (k in p.indices) {
            pakad.idx[k] = pitches.indexOf(sa + p[k])
            pakad.dur[k] = sec(durations[rng.int(4)])
            if (k > 0) {
                pakad.step[k] = stepsBetween(pakad.idx[k - 1], pakad.idx[k])
                pakad.glide[k] = rng.chance(if (pakad.step[k] < 0) 0.4 else 0.2)
            }
        }
        pakad.dur[p.size - 1] = sec(rng.range(3.0, 4.5))
        pakad.len = p.size
        pakad.literal = true
    }

    private fun sec(s: Double) = (s * sr).toLong()

    /**
     * The next note [dir]wards of [i] that the raga allows in that direction. A note that
     * belongs only to the other direction doesn't slide a semitone to its twin (komal Ni to
     * shuddha Ni): it moves past it, unless the semitone leads to Sa.
     */
    private fun neighbour(i: Int, dir: Int): Int {
        val own = if (dir > 0) inAroha else inAvaroha
        var j = i + dir
        while (j in 0 until n) {
            if (own[j] && (own[i] || kotlin.math.abs(pitches[j] - pitches[i]) > 1 || Math.floorMod(pitches[j] - sa, 12) == 0)) return j
            j += dir
        }
        return i
    }

    private fun move(from: Int, step: Int): Int {
        var p = from
        if (step > 0) for (k in 0 until step) p = up[p] else for (k in 0 until -step) p = down[p]
        return p
    }

    /** How many of the raga's steps lead from [a] to [b] (or just past it), signed. */
    private fun stepsBetween(a: Int, b: Int): Int {
        if (a == b) return 0
        val dir = if (b > a) 1 else -1
        var p = a
        var c = 0
        while (c < 6 && (b - p) * dir > 0) {
            val q = if (dir > 0) up[p] else down[p]
            if (q == p) break
            p = q; c++
        }
        return dir * maxOf(1, c)
    }

    /** The nearest resting tone other than [p] that the raga lets the line arrive on from there; the lower of two equally near. */
    private fun rest(p: Int): Int {
        var best = -1
        for (r in 0 until n) {
            if (!isRest[r] || r == p || (r > p && !inAroha[r]) || (r < p && !inAvaroha[r])) continue
            if (r >= upperSa && !hadUpper) continue  // the upper Sa waits for its arrival
            if (best < 0 || kotlin.math.abs(r - p) < kotlin.math.abs(best - p)) best = r
        }
        return if (best >= 0) best else saIdx
    }

    private fun newArc() {
        rise = sec(rng.range(240.0, 420.0))
        hold = sec(rng.range(50.0, 90.0))
        fall = sec(rng.range(70.0, 120.0))
        low = sec(rng.range(40.0, 80.0))
    }

    /** The alap's own course: a slow climb, a while at the top, a quicker descent, a rest low down, and again. */
    private fun arc(t: Long): Float {
        var x = t - arcStart
        if (x >= rise + hold + fall + low) {
            arcStart += rise + hold + fall + low
            arcBase = ARC_LOW
            newArc()
            x = t - arcStart
        }
        return when {
            x < rise -> arcBase + (1f - arcBase) * x.toFloat() / rise
            x < rise + hold -> 1f
            x < rise + hold + fall -> 1f - (1f - ARC_LOW) * (x - rise - hold).toFloat() / fall
            else -> ARC_LOW
        }
    }

    /** The window the phrases live in: from Pa below Sa up to Ga at first, from Ma up to the top of the range when fully open. */
    private fun setWindow() {
        val lo = sa - 5 + (10 * reach).toInt()
        val hi = sa + 4 + (13 * reach).toInt()
        loIdx = 0
        while (loIdx < n - 1 && pitches[loIdx] < lo) loIdx++
        hiIdx = n - 1
        while (hiIdx > 0 && pitches[hiIdx] > hi) hiIdx--
        if (hiIdx - loIdx < 3) hiIdx = minOf(n - 1, loIdx + 3)
        if (hiIdx - loIdx < 3) loIdx = maxOf(0, hiIdx - 3)
    }

    /** The flute has rested for a while (the energy came home): what follows doesn't answer what came before. */
    fun pause() { followUp = NONE }

    /** Composes the next phrase into [note], [dur] and [glide]. [t] is the time in samples. */
    fun compose(energy: Float, t: Long) {
        val before = reach
        reach = if (followEnergy) ((energy - 0.1f) / 0.45f).coerceIn(0f, 1f) else arc(t)
        val rising = reach > before + 0.01f
        val falling = reach < before - 0.01f
        setWindow()
        if (hiIdx < upperSa - 1) hadUpper = false
        val wantLen = (4 + rng.int(4) + (if (energy < 0.25f) -1 else if (energy > 0.75f) 1 else 0)).coerceIn(3, MAX)
        val follow = followUp
        followUp = NONE

        var done = false
        // The arrival on the upper Sa, once each time the alap opens that far.
        if (hiIdx >= upperSa && !hadUpper && climb()) { kind = Kind.PEAK; done = true }
        if (!done && follow == ANSWER) { answer(); kind = Kind.ANSWER; done = true }
        if (!done && follow == SEQUENCE) {
            val first = if (rising) 1 else if (falling) -1 else if (rng.chance(0.5)) 1 else -1
            done = replay(cur, move(cur.idx[0], first), false) || replay(cur, move(cur.idx[0], -first), false)
            if (done) kind = Kind.SEQUENCE
        }
        val followed = done
        if (!done) sinceTheme++
        // The catch phrase opens the piece when it lies low enough.
        if (!done && phrases == 0 && replay(pakad, pakad.idx[0], false)) { kind = Kind.PAKAD; done = true }
        if (!done && sinceTheme >= themeEvery) {
            val usePakad = theme.len == 0 || rng.chance(0.4)
            val extend = rng.chance(0.4)
            if (usePakad && replay(pakad, pakad.idx[0], extend)) { kind = Kind.PAKAD; done = true }
            if (!done && theme.len > 0 && replayNear(theme, theme.idx[0], extend, false)) { kind = Kind.THEME; done = true }
            if (done) { sinceTheme = 0; themeEvery = 2 + rng.int(3) }
        }
        if (!done && ringCount > 0 && rng.chance(0.3)) {
            if (replayNear(ring[rng.int(ringCount)], position.coerceIn(loIdx, hiIdx), false, true)) { kind = Kind.RECALL; done = true }
        }
        if (!done) { newPhrase(wantLen, rising, falling); kind = Kind.NEW }

        if (kind == Kind.NEW || kind == Kind.PEAK) {
            ring[ringNext].copyFrom(cur)
            ringNext = (ringNext + 1) % ring.size
            if (ringCount < ring.size) ringCount++
            // The first phrase long enough to be recognised becomes the piece's theme.
            if (kind == Kind.NEW && theme.len == 0 && cur.len >= 4) theme.copyFrom(cur)
        }
        len = cur.len
        for (k in 0 until len) {
            note[k] = pitches[cur.idx[k]]; dur[k] = cur.dur[k]; glide[k] = k > 0 && cur.glide[k]
            if (cur.idx[k] >= upperSa) hadUpper = true
        }
        position = cur.idx[len - 1]
        // A phrase that ends away from Sa asks a question: often the next one answers it.
        val open = Math.floorMod(pitches[position] - sa, 12) != 0
        followUp = when {
            followed -> NONE
            open && rng.chance(0.55) -> ANSWER
            rng.chance(if (open) 0.15 else 0.3) -> SEQUENCE
            else -> NONE
        }
        shortGap = followUp != NONE
        phrases++
    }

    /** A new phrase from where the last one ended: an arch, a dip, a climb or a descent, turning back at the window's edges. */
    private fun newPhrase(wantLen: Int, rising: Boolean, falling: Boolean) {
        val body = wantLen - 1
        val r = rng.d()
        // 0 arch, 1 dip, 2 climb, 3 descent
        val shape = if (rising) (if (r < 0.4) 0 else if (r < 0.8) 2 else 1)
        else if (falling) (if (r < 0.45) 3 else if (r < 0.7) 1 else 0)
        else (if (r < 0.4) 0 else if (r < 0.65) 1 else if (r < 0.85) 2 else 3)
        var dir = if (shape == 0 || shape == 2) 1 else -1
        val turn = when (shape) { 0 -> 2 + rng.int(maxOf(1, body - 2)); 1 -> 2 + rng.int(2); else -> MAX }
        val slow = 1.2 - 0.35 * reach
        var p = position.coerceIn(loIdx, hiIdx)
        cur.idx[0] = p; cur.step[0] = 0; cur.glide[0] = false
        cur.dur[0] = sec(durations[rng.int(durations.size)] * slow)
        for (k in 1 until body) {
            if (k == turn) dir = -dir
            var s = dir * (if (rng.chance(0.18)) 2 else 1)
            if (shape >= 2 && k % 3 == 0) s = -dir
            else if (k > 1 && k < body - 1 && rng.chance(0.08)) s = 0
            if (s > 0 && (move(p, s) > hiIdx || move(p, s) == p)) { s = -1; dir = -1 }
            else if (s < 0 && (move(p, s) < loIdx || move(p, s) == p)) { s = 1; dir = 1 }
            p = move(p, s)
            cur.idx[k] = p; cur.step[k] = s
            // The line dwells on the note it turns on.
            cur.dur[k] = sec((if (k == turn - 1) durations[3 + rng.int(2)] else durations[rng.int(durations.size)]) * slow)
            cur.glide[k] = s != 0 && rng.chance(if (s < 0) 0.45 else 0.25)
        }
        // It ends on a resting tone: where it stands if that is one, or the nearest.
        var len = body
        if (body < 3 || !isRest[p]) {
            val last = rest(p)
            cur.idx[len] = last; cur.step[len] = stepsBetween(p, last)
            cur.glide[len] = rng.chance(0.35)
            len++
        }
        cur.dur[len - 1] = sec(rng.range(2.5, 5.0))
        cur.len = len
        cur.literal = false
    }

    /** Stepwise up to the upper Sa, held long. False if the line is already above it. */
    private fun climb(): Boolean {
        var start = position.coerceIn(loIdx, hiIdx)
        var count = stepsUp(start)
        if (count < 2 || count > 6) {
            start = -1
            for (s in maxOf(0, upperSa - 7) until upperSa) {
                count = stepsUp(s)
                if (inAroha[s] && count in 2..5) { start = s; break }
            }
            if (start < 0) return false
        }
        var p = start
        cur.idx[0] = p; cur.step[0] = 0; cur.glide[0] = false; cur.dur[0] = sec(durations[1 + rng.int(3)])
        for (k in 1..count) {
            p = up[p]
            cur.idx[k] = p; cur.step[k] = 1
            cur.dur[k] = sec(durations[1 + rng.int(3)])
            cur.glide[k] = rng.chance(0.25)
        }
        cur.dur[count] = sec(rng.range(4.5, 6.5))
        cur.len = count + 1
        cur.literal = false
        return true
    }

    /** Steps of the ascent from [s] to the upper Sa, or -1 if it isn't reached. */
    private fun stepsUp(s: Int): Int {
        var p = s
        var c = 0
        while (p < upperSa && c < MAX) {
            val q = up[p]
            if (q == p) return -1
            p = q; c++
        }
        return if (p == upperSa) c else -1
    }

    /** The last phrase's opening again, then the nearest way to Sa. */
    private fun answer() {
        val head = ((cur.len + 1) / 2).coerceIn(2, 4)
        var p = cur.idx[head - 1]
        // The upper Sa only once the alap has opened that far.
        val target = if (hiIdx >= upperSa && kotlin.math.abs(pitches[p] - pitches[upperSa]) < kotlin.math.abs(pitches[p] - pitches[saIdx])) upperSa else saIdx
        var k = head
        if (p == target) {
            // Already on Sa: lean on the note below, then return.
            p = if (down[p] != p) down[p] else up[p]
            tail(k++, p)
        }
        while (k < MAX - 1) {
            val q = if (p > target) down[p] else up[p]
            if (q == p || (q - target) * (p - target) <= 0) break
            p = q
            tail(k++, p)
        }
        cur.idx[k] = target; cur.step[k] = if (target > p) 1 else -1
        cur.dur[k] = sec(rng.range(3.0, 5.5))
        cur.glide[k] = rng.chance(0.35)
        cur.len = k + 1
        cur.literal = false
    }

    private fun tail(k: Int, p: Int) {
        cur.step[k] = if (p > cur.idx[k - 1]) 1 else -1
        cur.idx[k] = p
        cur.dur[k] = sec(durations[rng.int(3)])
        cur.glide[k] = rng.chance(0.4)
    }

    /** [m] from [start] or, if it doesn't fit the window there, from a note near it. With [skipExact], never from its own first note. */
    private fun replayNear(m: Motif, start: Int, extend: Boolean, skipExact: Boolean): Boolean {
        for (o in NEAR) {
            val s = start + o
            if (s < 0 || s >= n || (skipExact && s == m.idx[0])) continue
            if (replay(m, s, extend)) return true
        }
        return false
    }

    /**
     * Puts [m] into [cur], played from [start]: its contour and rhythm, ending where the contour
     * ends if that is a resting tone, otherwise on the nearest one. With [extend] the line goes
     * on two notes further before it rests, and rests longer. False (and [cur] untouched) if the phrase
     * would leave the window or the flute's range.
     */
    private fun replay(m: Motif, start: Int, extend: Boolean): Boolean {
        if (m.len < 3 || start < 0 || start >= n) return false
        var len: Int
        if (m.literal && start == m.idx[0]) {
            tmp.copyFrom(m)
            len = m.len
        } else {
            val body = m.len - 1
            tmp.idx[0] = start; tmp.step[0] = 0; tmp.dur[0] = m.dur[0]; tmp.glide[0] = false
            for (k in 1 until body) {
                val p = move(tmp.idx[k - 1], m.step[k])
                if (m.step[k] != 0 && p == tmp.idx[k - 1]) return false
                tmp.idx[k] = p; tmp.step[k] = m.step[k]; tmp.dur[k] = m.dur[k]; tmp.glide[k] = m.glide[k]
            }
            len = body
            if (extend && body <= 5) {
                var d = -1
                for (k in 1 until body) if (m.step[k] != 0) d = if (m.step[k] > 0) 1 else -1
                for (e in 0 until 2) {
                    val prev = tmp.idx[len - 1]
                    val p = move(prev, d)
                    if (p == prev || p > hiIdx || p < loIdx) break
                    tmp.idx[len] = p; tmp.step[len] = d; tmp.dur[len] = sec(durations[rng.int(3)]); tmp.glide[len] = false
                    len++
                }
            }
            val p = tmp.idx[len - 1]
            var last = move(p, m.step[body])
            if (last == p || !isRest[last]) last = rest(p)
            tmp.idx[len] = last; tmp.step[len] = m.step[body]
            tmp.dur[len] = m.dur[body]; tmp.glide[len] = m.glide[body]
            len++
        }
        for (k in 0 until len - 1) if (tmp.idx[k] < loIdx - 1 || tmp.idx[k] > hiIdx + 1) return false
        if (!hadUpper) for (k in 0 until len) if (tmp.idx[k] >= upperSa) return false
        tmp.len = len
        tmp.literal = false
        if (extend) tmp.dur[len - 1] += sec(1.5)
        cur.copyFrom(tmp)
        return true
    }

    private companion object {
        const val MAX = 8
        const val NONE = 0
        const val ANSWER = 1
        const val SEQUENCE = 2
        const val ARC_LOW = 0.2f
        val NEAR = intArrayOf(0, 1, -1, 2, -2, 3, -3)
    }
}
