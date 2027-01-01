package sadhana.core.audio

import sadhana.core.audio.HandpanMusic.Companion.GHOST
import sadhana.core.audio.HandpanMusic.Companion.NONE

/** Keep a two-bar theme and give its first bar different answers before bringing it back. */
internal class HandpanPhrases(seed: Long, private val grooves: Boolean, fieldCount: Int) {
    private val rng = Rng(seed xor 0x71D6C31A5L)
    private val top = fieldCount - 1
    private var returnAt = 0
    private var lastCentre = -1
    private var lastShape = -1
    private var rested = false

    /** Returns true to leave both bars to the ding. */
    fun next(theme: IntArray, play: IntArray, fresh: Boolean, left: Int, energy: Float): Boolean {
        if (fresh) {
            // Give each bar a note that survives when the offbeats fall away.
            fillCentre(theme, 8)
            fillCentre(theme, 24)
            returnAt = 1 + rng.int(left - 2)
        }
        theme.copyInto(play)
        val reprise = left == returnAt
        rested = !grooves && !fresh && !reprise && !rested && left > 0 &&
            rng.chance(.13 * energyScale(energy, 3.0, 0.0))
        if (rested) return true
        if (!fresh && !reprise) {
            if (!grooves) varyCall(play)
            answer(theme, play, left == 0)
        }
        lastCentre = play[24]
        return false
    }

    private fun fillCentre(theme: IntArray, centre: Int) {
        if (theme[centre] >= 0) return
        for (distance in 2..6 step 2) {
            val field = maxOf(theme[centre - distance], theme[centre + distance])
            if (field < 0) continue
            theme[centre] = neighbour(field, if (field < top / 2) 1 else -1)
            return
        }
        theme[centre] = 1 + rng.int(4)
    }

    private fun varyCall(play: IntArray) {
        // Keep the opening. Sometimes stop on beat three, sometimes lead into the next ding.
        when (rng.int(4)) {
            0 -> play.fill(NONE, 9, 16)
            1 -> {
                val dir = if (play[8] < top / 2) 1 else -1
                play[10] = NONE
                play[12] = play[8] + 2 * dir
                play[14] = play[8] + dir
            }
        }
    }

    private fun answer(theme: IntArray, play: IntArray, closing: Boolean) {
        // A rise, a fall, an arch or a dip, shaped around beat three. End the cycle low.
        val shape = when {
            closing -> 1
            lastShape < 0 -> rng.int(4)
            else -> (lastShape + 1 + rng.int(3)) % 4
        }
        lastShape = shape
        val up = shape == 0 || shape == 2
        val turn = shape >= 2
        val direction = if (up) 1 else -1
        val centre = when {
            closing -> 1 + rng.int(2)
            turn && up -> top - rng.int(3)
            turn -> rng.int(3)
            else -> (theme[8] + direction * (1 + rng.int(3))).coerceIn(2, top - 2)
        }

        // Grooves inherits the theme's offbeats. The lighter player can enter late or finish early.
        val late = !closing && rng.chance(if (grooves) .22 else .45)
        val early = closing || rng.chance(if (grooves) .18 else .36)
        play.fill(NONE, 17, 32)
        play[24] = if (centre != lastCentre) centre else neighbour(centre, if (closing) -1 else direction)
        for (side in -1..1 step 2) {
            var field = play[24]
            var dir = if (side < 0 || turn) -direction else direction
            for (i in 1..3) {
                val s = 24 + side * i * 2
                if (side < 0 && late && i == 3 || side > 0 && early && i >= 2) continue
                val keep = if (grooves) theme[s] >= 0 || rng.chance(.42) else rng.chance(.58)
                if (!keep && !(i == 2 && side < 0 && !late)) continue
                if (field + dir !in 0..top) dir = -dir
                val leap = i == 1 && field + 2 * dir in 0..top && rng.chance(.35)
                field += if (leap) 2 * dir else dir
                play[s] = field
            }
        }
        if (closing) {
            play[26] = NONE
            play[28] = if (play[24] == 0) NONE else 0
        }
        for (s in 19..31 step 2) {
            if (s > 24 && early) break
            if (grooves && s < 31 && play[s + 1] >= 0 && theme[s] >= 0) {
                play[s] = neighbour(play[s + 1], -direction)
            } else if (s % 8 == 7 && rng.chance(if (grooves) .55 else .28)) play[s] = GHOST
        }
    }

    private fun neighbour(field: Int, dir: Int) = if (field + dir in 0..top) field + dir else field - dir
}
