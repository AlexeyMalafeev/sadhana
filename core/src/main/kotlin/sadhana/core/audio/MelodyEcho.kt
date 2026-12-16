package sadhana.core.audio

/** Courtyard's filtered repeat. Only the melody enters the delay line. */
internal class MelodyEcho(beat: Int) {
    private val delay = FloatArray(beat * 3 / 4)
    private var pos = 0
    private var low = 0f
    private var filtered = 0f

    fun mix(b: Bus, melody: Bus, n: Int, guitar: Bus? = null) {
        for (i in 0 until n) {
            val repeat = delay[pos]
            val x = (melody.l[i] + melody.r[i]) * .5f + repeat * .26f
            low += .024f * (x - low)
            filtered += .28f * (x - low - filtered)
            delay[pos] = filtered
            if (++pos == delay.size) pos = 0
            val tail = .16f * repeat
            val left = guitar?.l?.get(i) ?: 0f
            val right = guitar?.r?.get(i) ?: 0f
            b.l[i] += melody.l[i] + left + tail * 1.12f
            b.r[i] += melody.r[i] + right + tail * .84f
            b.sl[i] += melody.sl[i] + (guitar?.sl?.get(i) ?: 0f) + .32f * (melody.l[i] + .48f * left) + .83f * tail
            b.sr[i] += melody.sr[i] + (guitar?.sr?.get(i) ?: 0f) + .32f * (melody.r[i] + .48f * right) + .96f * tail
        }
    }
}

/** Compensate the melody for the extra room sound without turning down the accompaniment. */
internal class EchoLayer(beat: Int, private val gain: Float) {
    private val echo = MelodyEcho(beat)
    private val melody = Bus(Mixer.BLOCK)

    inline fun render(b: Bus, n: Int, play: (Bus) -> Unit) {
        melody.clear(n)
        play(melody)
        for (i in 0 until n) {
            melody.l[i] *= gain; melody.r[i] *= gain
            melody.sl[i] *= gain; melody.sr[i] *= gain
        }
        echo.mix(b, melody, n)
    }
}
