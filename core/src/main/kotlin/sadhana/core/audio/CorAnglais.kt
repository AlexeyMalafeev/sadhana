package sadhana.core.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Mono excerpts from one Sound performance, split at breaths. */
internal object CorAnglais {
    private const val RATE = 16000
    private val ends = intArrayOf(0, 116800, 176000, 243200, 336000, 422400, 508800, 604800)
    private val samples by lazy {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/sadhana/cor-anglais.pcm")).use { it.readBytes() }
        require(bytes.size == ends.last() * 2)
        ShortArray(ends.last()).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    fun preload() { samples }

    class Player(sr: Int, root: Int, seed: Long) {
        private val pcm = samples
        private val rng = Rng(seed xor 0x471AC2L)
        // The recorded C sits about 20 cents sharp. Match it to the preset's tonic.
        private val step = RATE.toDouble() / sr * 2.0.pow((root - 48.2) / 12.0)
        private val order = IntArray(ends.lastIndex) { it }
        private var cursor = order.size
        private var last = -1
        private var position = 0.0
        private var end = 0
        private var level = 0f
        private val glide = 1f / (.25f * sr)

        private fun begin() {
            if (cursor == order.size) {
                for (i in order.lastIndex downTo 1) {
                    val j = rng.int(i + 1)
                    val tmp = order[i]
                    order[i] = order[j]
                    order[j] = tmp
                }
                if (order[0] == last) {
                    order[0] = order[1]
                    order[1] = last
                }
                cursor = 0
            }
            last = order[cursor++]
            position = ends[last].toDouble()
            end = ends[last + 1]
        }

        fun render(b: Bus, n: Int, energy: Float, barStart: Int) {
            val target = ((energy - .14f) * 2.8f).coerceIn(0f, 1f) * (.56f / 32768f)
            for (i in 0 until n) {
                if (i == barStart && position >= end && energy > .22f) begin()
                level += (target - level) * glide
                if (position >= end) continue
                val j = position.toInt()
                val v = pcm[j].toFloat()
                val x = (v + (pcm[minOf(j + 1, end - 1)] - v) * (position - j).toFloat()) * level
                b.l[i] += .64f * x
                b.r[i] += .77f * x
                b.sl[i] += .32f * x
                b.sr[i] += .38f * x
                position += step
            }
        }
    }
}
