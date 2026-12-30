package sadhana.core.audio

import kotlin.math.abs

/** A line between the two Pas, with Sa in the middle. Times are seconds from the first strike. */
internal class ShrutiPhrases(seed: Long, private val pitches: IntArray, private val home: Int) {
    private val rng = Rng(seed xor 0x314A02C91EL)
    private val landings = intArrayOf(0, home, home, pitches.lastIndex)
    val notes = IntArray(6)
    val times = DoubleArray(6)
    val strength = FloatArray(6)
    var size = 0
        private set
    var rest = 0.0
        private set

    private var lastOpening = -1
    private var lastLanding = -1
    private var repeatedLanding = false
    private var previousSize = 0
    private var recallIn = -1
    private var first = 0
    private var second = 0
    private var gap = 0.0
    private var ending = 0

    fun next(energy: Float) {
        val quiet = energy < .35f
        val repeated = size == previousSize && size > 0
        val recall = recallIn == 0 && !repeated && first != lastOpening && first != lastLanding
        val limit = when {
            repeated && size >= 3 -> minOf(3, size - 1)
            quiet -> 4
            size >= 5 && !recall -> 3
            else -> 6
        }
        // A returning pair keeps its timing but heads somewhere new.
        val landing = choose(landings) {
            if (recall) it != ending && abs(it - second) <= limit - 1
            else !repeatedLanding || it != lastLanding
        }
        previousSize = size
        size = 0
        if (recall) {
            notes[size++] = first
            notes[size++] = second
        } else if (limit == 2) {
            // Two three-note lines invite a short answer.
            notes[size++] = choose(pitches.indices) {
                it != lastOpening && it != lastLanding && it != landing && abs(it - landing) <= 3
            }
            notes[size++] = landing
        } else {
            notes[size++] = choose(pitches.indices) {
                it != lastOpening && it != lastLanding && abs(it - landing) <= limit - 1
            }
        }

        // Either travel straight to the landing or reach past it and turn back.
        val from = notes[size - 1]
        if (size < limit && (from == landing || rng.chance(.57))) {
            val turn = choose(pitches.indices, fallback = from) {
                (it < minOf(from, landing) || it > maxOf(from, landing)) &&
                    abs(it - from) + abs(landing - it) <= limit - size
            }
            travel(turn)
        }
        travel(landing, limit)
        // After two short pairs, let a third pair continue to the next Sa or Pa.
        if (repeated && previousSize == 2 && size == 2) {
            travel(if (landing != home) home else if (notes[0] > home) 0 else pitches.lastIndex, limit)
        }
        repeatedLanding = notes[size - 1] == lastLanding
        lastLanding = notes[size - 1]
        lastOpening = notes[0]

        val pause = if (size >= 4) 2 + rng.int(size - 2) else -1
        val pace = energyScale(energy, 1.28, .87)
        strength[0] = rng.range(.77, .88).toFloat()
        for (i in 1 until size) {
            val interval = abs(pitches[notes[i]] - pitches[notes[i - 1]])
            val delay = when {
                i == 1 && recall -> gap
                i == pause -> rng.range(2.45, 3.45) * pace
                size == 2 || interval == 1 -> rng.range(1.75, 2.55) * pace
                i == size - 1 -> rng.range(1.4, 2.1) * pace
                else -> rng.range(.85, 1.65) * pace
            }
            times[i] = times[i - 1] + delay
            strength[i] = when {
                i == size - 1 -> .88f
                i == pause -> .79f
                else -> rng.range(.62, .76).toFloat()
            }
        }
        rest = rng.range(7.0, 15.0) * energyScale(energy, 2.2, .6)
        if (recallIn < 0) {
            first = notes[0]
            second = notes[1]
            gap = times[1]
            ending = lastLanding
            recallIn = 1 + rng.int(3)
        } else if (recall || recallIn > 0) recallIn--
    }

    /** A single skipped degree can open up a longer stretch or shorten the answer. */
    private fun travel(to: Int, limit: Int = notes.size) {
        val from = notes[size - 1]
        val distance = abs(to - from)
        val skip = if (distance >= 2 && (distance > limit - size || rng.chance(.48))) 1 + rng.int(distance - 1) else 0
        val step = to.compareTo(from)
        for (i in 1..distance) if (i != skip) notes[size++] = from + step * i
    }

    private inline fun choose(candidates: IntRange, fallback: Int = -1, accepts: (Int) -> Boolean): Int {
        var choice = fallback
        var count = 0
        for (i in candidates) if (accepts(i) && rng.int(++count) == 0) choice = i
        return choice
    }

    private inline fun choose(candidates: IntArray, accepts: (Int) -> Boolean): Int =
        candidates[choose(candidates.indices) { accepts(candidates[it]) }]
}
