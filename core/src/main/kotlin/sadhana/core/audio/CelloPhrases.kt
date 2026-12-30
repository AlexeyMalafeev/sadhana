package sadhana.core.audio

import kotlin.math.abs
import kotlin.math.sign

/** Plan the long bows first. Short passing notes connect them when there is room. */
internal class CelloPhrases(
    seed: Long, arrangement: ChoirArrangement, private val root: Int, private val mode: IntArray,
) {
    private val harp = arrangement == ChoirArrangement.CELLO_HARP
    private val piano = arrangement == ChoirArrangement.CONTEMPLATIVE
    private val rng = Rng(seed xor when {
        harp -> 0x65A0C38BL
        piano -> 0x83DC1172L
        else -> 0x19C64D7EL
    })
    private val anchors = IntArray(4)
    val notes = IntArray(7)
    val starts = DoubleArray(7)
    val lengths = DoubleArray(7)
    val strength = FloatArray(7)
    val bows = LongArray(7)
    var size = 0
        private set
    private var last = if (piano) 44 else 48
    private var previousCount = 0
    private var celloLeads = 0
    private var direction = if (rng.chance(.5)) 1 else -1

    private fun midi(d: Int) = root + mode[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7)

    /** Times in seconds from the cello's earliest entrance. [partner] is the first pluck. */
    fun compose(chord: Int, span: Double, energy: Float, partner: Double) {
        // Sometimes give the harp its opening run, or let the piano ask the question.
        val late = when {
            harp && (celloLeads >= 2 || rng.chance(.38)) -> partner + rng.range(.9, 1.8)
            piano && rng.chance(.28) -> partner + rng.range(.6, 1.6)
            else -> 0.0
        }.coerceAtMost(span * .4)
        celloLeads = if (late == 0.0) celloLeads + 1 else 0
        val quiet = energy < .35f
        val split = piano && late == 0.0
        val response = if (split) minOf(partner + rng.range(.8, 1.7), span * .52) else late
        val room = span - response
        val maxBows = when {
            piano -> if (quiet) 2 else 3
            harp || quiet -> 3
            else -> 4
        }
        val minBows = if (piano || quiet) 1 else 2
        var count = minBows + rng.int(maxBows - minBows + 1)
        // Follow a long line with a short answer. Let a late entry unfold after the harp.
        if (size >= 5) count = minOf(count, 2)
        else if (harp && late > 0 && !quiet) count = 3
        if (count == 1 && (size == 1 || room > 19)) count = 2
        count = minOf(count, maxOf(2, (room / 2.1).toInt()))
        chooseTones(chord, count, energy)
        val oldSize = size
        val limit = minOf(if (piano) 4 else if (harp) 6 else 7, maxOf(count, (room / 1.85).toInt()))
        size = 0
        var passing = -1
        for (i in 0 until count) {
            val note = anchors[i]
            if (i > 0 && size + count - i < limit && rng.chance(if (quiet || piano) .29 else .61)) {
                passing = size
                notes[size++] = note - (note - anchors[i - 1]).sign
            }
            notes[size++] = note
        }
        // Break a run of equal lengths with a turn back to a chord tone.
        if (size == oldSize && size == previousCount) {
            if (count >= 2 && size < limit) notes[size++] = anchors[count - 2]
            else if (size > 1) {
                if (passing >= 0) notes.copyInto(notes, passing, passing + 1, size)
                size--
            }
        }
        previousCount = oldSize
        last = midi(notes[size - 1])
        phrase(chord, late, span, partner, response)
    }

    private fun chooseTones(chord: Int, count: Int, energy: Float) {
        // Choose among the chord's roots, thirds and fifths in the cello's register.
        val centre = (if (piano) 44 else 49) + (energy - .5) * 10
        val target = last * .55 + centre * .45 + rng.range(-3.5, 3.5)
        var distance = Double.MAX_VALUE
        for (d in chord - 14..chord + 11) {
            if (!chordTone(d - chord)) continue
            val pitch = midi(d)
            if (pitch in 36..62 && abs(pitch - target) < distance) {
                distance = abs(pitch - target)
                anchors[0] = d
            }
        }
        if (rng.chance(.55)) direction = -direction
        for (i in 1 until count) {
            if (i > 1 && rng.chance(.48)) direction = -direction
            val from = anchors[i - 1]
            var to = neighbour(from, chord, direction)
            if (midi(to) !in 36..62) {
                direction = -direction
                to = neighbour(from, chord, direction)
            }
            // An occasional wider opening leap encourages a turn back.
            if (i == 1 && rng.chance(.32)) {
                val leap = neighbour(to, chord, direction)
                if (midi(leap) in 36..62) {
                    to = leap
                    direction = -direction
                }
            }
            anchors[i] = to
        }
    }

    private fun chordTone(offset: Int) = when (Math.floorMod(offset, 7)) {
        0, 2, 4 -> true
        else -> false
    }

    private fun neighbour(d: Int, chord: Int, dir: Int): Int =
        d + dir * if (chordTone(d + dir * 2 - chord)) 2 else 3

    private fun phrase(chord: Int, late: Double, span: Double, partner: Double, response: Double) {
        // Sustain under the harp's quick notes. Leave a breath around the piano's entrance.
        val split = piano && late == 0.0 && size > 1
        val firstEnd = when {
            split -> partner - .45
            harp && late == 0.0 && size > 1 -> minOf(partner + rng.range(1.2, 2.2), span * .45)
            else -> 0.0
        }
        val begin = if (firstEnd > 0) 1 else 0
        val end = span * when {
            size == 1 -> rng.range(.56, .91)
            piano -> rng.range(.82, .99)
            else -> rng.range(.9, 1.0)
        }
        var at = late
        if (begin == 1) {
            starts[0] = 0.0
            lengths[0] = firstEnd + .65
            at = if (split) response else firstEnd
        }
        var weight = 0.0
        for (i in begin until size) {
            lengths[i] = when {
                i == size - 1 -> rng.range(1.25, 1.75)
                chordTone(notes[i] - chord) -> rng.range(.85, 1.45)
                else -> rng.range(.38, .63)
            }
            weight += lengths[i]
        }
        val unit = (end - at) / weight
        for (i in 0 until size) {
            if (i >= begin) {
                starts[i] = at
                val length = lengths[i] * unit
                lengths[i] = length + .65
                at += length
            }
            strength[i] = when {
                i == size - 1 -> .94f
                !chordTone(notes[i] - chord) -> .87f
                else -> 1.06f
            }
            bows[i] = rng.nextLong()
        }
    }
}
