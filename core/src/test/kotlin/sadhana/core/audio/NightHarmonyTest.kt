package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NightHarmonyTest {
    private val harmony = NightHarmony(1000, listOf(60, 61, 63, 67, 70, 72, 73))

    @Test
    fun keepsTheColourNoteWhenItFitsAndMovesItWhenItClashes() {
        harmony.chord(listOf(60, 63, 67, 70), 9000)
        assertEquals(73, harmony.choose(0, 61, 0))
        assertEquals(73, harmony.choose(0, 61, 12))
        harmony.startBar(9000)
        assertEquals(61, harmony.choose(9000, 61, 0))
    }

    @Test
    fun checksTheFadingChordAtStrikeTime() {
        harmony.chord(listOf(60), 11200)
        harmony.startBar(9000)
        harmony.chord(listOf(63, 67), 20200)
        assertEquals(73, harmony.choose(9000, 61, 0))
        assertEquals(61, harmony.choose(12000, 61, 0))
    }

    @Test
    fun handlesSimultaneousOutOfOrderAndCrossBarStrikes() {
        assertEquals(73, harmony.choose(4000, 73, 0))
        assertEquals(84, harmony.choose(4000, 60, 12))
        assertEquals(60, harmony.choose(3000, 72, 0))
        harmony.startBar(4600)
        assertEquals(60, harmony.choose(4600, 72, 0))
        assertEquals(72, harmony.choose(7400, 72, 0))
    }

    @Test
    fun usesTheNearestSafeNoteWhenNeitherOctaveFits() {
        harmony.chord(listOf(60, 72), 9000)
        assertEquals(60, harmony.choose(0, 61, 0))
    }

    @Test
    fun leavesSpaceIfEveryPitchClashes() {
        harmony.chord(listOf(60, 61, 64, 68, 71, 72), 9000)
        assertNull(harmony.choose(0, 60, 0))
    }
}
