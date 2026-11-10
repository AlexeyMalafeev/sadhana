package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

class LoudnessTest {
    private fun sine(hz: Double, amp: Double, sr: Int, sec: Double, stereo: Boolean = true) = FloatArray((sr * sec).toInt() * 2).also { x ->
        for (f in 0 until x.size / 2) {
            val v = (amp * sin(2 * PI * hz * f / sr)).toFloat()
            x[f * 2] = v; x[f * 2 + 1] = if (stereo) v else 0f
        }
    }

    @Test
    fun matchesTheStandardsReferenceTone() {
        // BS.1770: a 0 dBFS 1 kHz sine in one channel reads −3.01 LUFS.
        assertEquals(-3.01, loudness(sine(1000.0, 1.0, 48000, 5.0, stereo = false), 48000), 0.05)
        assertEquals(-20.0 - 3.01 + 3.01, loudness(sine(1000.0, 0.1, 44100, 5.0), 44100), 0.1)
    }

    @Test
    fun phoneWeightingDropsTheBass() {
        val low = sine(60.0, 0.1, 44100, 5.0)
        assert(loudness(low, 44100, phone = true) < loudness(low, 44100) - 15)
    }
}
