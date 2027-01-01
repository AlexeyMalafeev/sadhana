package sadhana.core.audio

import sadhana.core.audio.Part.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Modal acoustic fusion. The eight-bar refrain keeps the same signature
 * while the responses, register and ornamentation evolve between returns. */
internal class CourtyardMusic(
    private val sr: Int, seed: Long, private val options: MusicOptions, private val solo: Part? = null,
) : Music {
    private val form = Rng(seed xor 0x33AF732BL)
    private val touch = Rng(seed xor 0x56C7851EL)
    private val phrases = if (options.variedEnsemble) CourtyardPhrases(seed) else null
    private val leadTouch = if (phrases == null) touch else Rng(seed xor 0x6CBA27L)
    private val drums = Rng(seed xor 0x431AF70EL)
    private val arrangement = options.mehfilFor(seed)
    private val night = arrangement == MehfilArrangement.MOONLIGHT
    private val minor = when (options.dayPart) {
        DayPart.NIGHT, DayPart.AFTERNOON -> true
        DayPart.MORNING, DayPart.EVENING -> false
        null -> night || arrangement == MehfilArrangement.TWILIGHT || form.chance(.38)
    }
    override val root = 48 + form.int(6)
    override val scaleName = if (minor) "Minor pentatonic" else "Major pentatonic"
    override var energy = Energy.NEUTRAL
    private val tuning = Tuning(root, options.pureTuning)
    private val bpm = (if (night) 68 else 78) + form.int(12)
    private val beat = (sr * 60.0 / (bpm * options.courtyardSpeed)).roundToInt()
    private val swing = form.range(.018, .058)
    private val scale = if (minor) intArrayOf(0, 3, 5, 7, 10) else intArrayOf(0, 2, 4, 7, 9)
    // Bass, then a close guitar voicing with common tones between chords.
    private val chords = if (minor) arrayOf(
        intArrayOf(0, 0, 7, 12, 15), intArrayOf(-4, 3, 7, 12, 15),
        intArrayOf(3, 3, 7, 10, 15), intArrayOf(-2, 0, 5, 10, 17)
    ) else arrayOf(
        intArrayOf(0, 0, 7, 14, 16), intArrayOf(-3, 0, 7, 12, 16),
        intArrayOf(5, 0, 5, 9, 16), intArrayOf(-5, 2, 7, 12, 14)
    )
    private val progressions = listOf("00122330", "01230230", "00231120", "02130230")
    private val home = form.pick(progressions)
    private val contrast = Rng(seed xor 0x13579L).pick(progressions.filter { it != home })
    private val progression get() = if (bar / 8 % 6 in 4..5) contrast else home
    private val picking = form.pick(listOf("1..3..S.2..4.u..", "1.3...u.2.S..4..", "1..S..4.2..3..u."))
    private val tabla = drums.pick(listOf("D..t.kN.G.t..Nki", "D.g..N.t..GkN..t", "D..k.N..g.I..Nkt"))
    private val hook = form.pick(listOf("02325320", "32023532", "20323530", "32305210", "53232010", "23203532"))
    private val rhythm = form.pick(listOf(
        intArrayOf(0, 3, 6, 8, 11, 14, 18, 22), intArrayOf(0, 2, 5, 6, 10, 14, 16, 19),
        intArrayOf(2, 5, 6, 10, 12, 15, 18, 22), intArrayOf(0, 3, 4, 7, 10, 12, 16, 22)
    ))
    private val replies = arrayOf(
        intArrayOf(2, 4, 6, 9, 14, 16, 19, 24),
        intArrayOf(0, 6, 8, 11, 12, 15, 20, 22),
        intArrayOf(3, 6, 9, 10, 14, 18, 20, 23),
        intArrayOf(1, 4, 7, 12, 14, 16, 21, 26)
    )
    private val theme = IntArray(hook.length) { hook[it].digitToInt() }
    private val answer = IntArray(hook.length)
    private val bridge get() = bar % 24 in 16..19
    private val refrain get() = bar % 8 == 0 && !bridge
    private val notes = mutableListOf<Voice>()
    private val hits = mutableListOf<Voice>()
    private var bar = 0
    private var clock = 0L
    private var next = sr / 3L
    private var rest = false
    private val pad = listOf(OscSpec(Wave.SINE, cents(-3.0), .83f), OscSpec(Wave.TRIANGLE, cents(3.0), .52f))
    private val sa = PadVoice(sr, tuning.hz(root), pad, .017f, .16f, .62f, 720.0, 2.4)
    private val pa = PadVoice(sr, tuning.hz(root + 7), pad, .009f, -.26f, .69f, 680.0, 4.3)

    init {
        // Keep the opening and resolution intact when personalising the refrain.
        repeat(2) {
            val k = 1 + form.int(5)
            theme[k] += if (form.chance(.5)) 1 else -1
        }
    }

    internal fun themeDegrees() = theme.toList()

    private fun tick(i: Int) = (beat * (i * .25 + if (i % 2 == 1) swing else 0.0)).roundToInt()
    private fun pitch(degree: Int) = root + 12 + 12 * Math.floorDiv(degree, 5) + scale[Math.floorMod(degree, 5)]
    private fun add(part: Part, v: Voice) {
        if (solo != null && part != solo) return
        when (part) {
            TABLA, SHAKER, CAJON -> hits += v
            FLUTE, LUTE -> leads += v
            GUITAR -> strings += v
            else -> notes += v
        }
    }

    override fun restPercussion(rest: Boolean) { this.rest = rest }

    private val leads = mutableListOf<Voice>()
    private val strings = mutableListOf<Voice>()
    private val melody = Bus(Mixer.BLOCK)
    private val guitar = Bus(Mixer.BLOCK)
    private val echo = MelodyEcho(beat)

    override fun render(b: Bus, n: Int) {
        if (solo == null || solo == DRONE) {
            sa.render(b, n)
            pa.render(b, n)
        }
        while (next < clock + n) {
            val at = (next - clock).toInt()
            val section = bar % 8
            val chord = chords[progression[section].digitToInt()]
            val lift = if (options.dynamics) energy else .36f + .54f * (1 - abs(16 - bar % 32) / 16f)
            if (lift >= .1f) {
                accompany(chord, at, lift)
                if (section % 2 == 0) sing(section, at, lift)
                if (options.mehfilPercussion && bar >= 2 && lift > .23f && !bridge) percussion(at, lift)
            }
            next += beat * 4L
            bar++
        }
        renderParts(notes, b, n)
        renderMelody(b, n)
        if (rest || atHome) hits.removeAll { it.waiting }
        renderParts(hits, b, n)
        clock += n
    }

    private fun renderMelody(b: Bus, n: Int) {
        melody.clear(n)
        guitar.clear(n)
        renderParts(leads, melody, n)
        renderParts(strings, guitar, n)
        echo.mix(b, melody, n, guitar)
    }

    private fun renderParts(parts: MutableList<Voice>, b: Bus, n: Int) {
        for (i in parts.lastIndex downTo 0) {
            val v = parts[i]
            v.render(b, n)
            if (v.done) parts.removeAt(i)
        }
    }

    private fun accompany(chord: IntArray, at: Int, lift: Float) {
        val sparse = lift < .32f || bar % 8 == 7
        val pattern = when {
            bridge -> "1.23.4.32.43.2u."
            bar % 4 == 3 -> "1..2.3u..4.3..2."
            bar % 8 == 5 -> "1.3.u..42..3.S.."
            else -> picking
        }
        for (i in pattern.indices) {
            val mark = pattern[i]
            if (mark == '.' || sparse && i > 8) continue
            val start = at + tick(i) + touch.int(sr / 90)
            if (mark.isDigit()) {
                val k = mark.digitToInt()
                add(GUITAR, PickedString(sr, tuning.hz(root + chord[k]), GUITAR, tick(minOf(7, 16 - i)),
                    (.048f + if (bridge) .014f else 0f) * touch.range(.77, 1.06).toFloat(), -.36f, start, touch))
            } else {
                val up = mark == 'u'
                for (j in 0..2) {
                    val k = if (up) 4 - j else j + 2
                    val hold = if (up || bar % 4 == 3) tick(1) else tick(3)
                    add(GUITAR, PickedString(sr, tuning.hz(root + chord[k]), GUITAR, hold,
                        if (up) .021f else .031f, -.32f, start + j * sr / 78, touch))
                }
            }
        }
        if (bar > 0 && lift > .21f) {
            val gain = if (arrangement == MehfilArrangement.EARTH) .109f else .087f
            val bass = root - 12 + chord[0]
            add(BASS, PickedString(sr, tuning.hz(bass), BASS, tick(7), gain, 0f, at, touch))
            if (!sparse && !bridge) {
                val pickup = bar % 4 == 2
                add(BASS, PickedString(sr, tuning.hz(bass + 7), BASS, tick(4), gain * .66f, 0f,
                    at + tick(if (pickup) 9 else 8), touch))
                if (bar % 2 == 1 || pickup) {
                    val dest = root - 12 + chords[progression[(bar + 1) % 8].digitToInt()][0]
                    add(BASS, PickedString(sr, tuning.hz(dest), BASS, tick(2), gain * .52f, 0f, at + tick(14), touch))
                }
            }
        }
        if (bar >= 3 && lift > .37f && bar % 4 != 3 && !bridge) {
            val tone = tuning.hz(root + chord[2])
            add(BOW, BowedVoice(sr, tone, 3.9 * beat / sr, true, .025f, .39f, at, Rng(touch.nextLong())))
        }
    }

    private fun sing(section: Int, at: Int, lift: Float) {
        if (bridge && section == 0) return
        if (lift < .28f && !refrain && phrases?.quietAnswer(bar, lift) != true) return
        val resolve = section == 6
        val improvise = section == 4 || section == 2 && bar >= 8
        val flute = when (arrangement) {
            MehfilArrangement.RIVERSIDE, MehfilArrangement.MOONLIGHT -> section != 2
            MehfilArrangement.TWILIGHT -> section == 2 || section == 4
            MehfilArrangement.EARTH -> section == 6
            else -> section == 2 || section == 6
        }
        val pattern = if (refrain) rhythm else replies[form.int(replies.size)]
        // Resolve to the tonic every eight bars. The middle phrases can roam.
        val rising = form.chance(.5)
        var direction = if (rising) 1 else -1
        for (k in theme.indices) {
            answer[k] = when {
                refrain -> theme[k]
                resolve && k >= 5 -> 7 - k
                k == 0 -> if (rising) form.int(3) else 3 + form.int(3)
                k == 1 && !improvise -> theme[5]
                else -> {
                    val prev = answer[k - 1]
                    if (prev >= 5) direction = -1
                    else if (prev <= 0) direction = 1
                    else if (form.chance(.38)) direction = -direction
                    (prev + direction * if (form.chance(.22)) 2 else 1).coerceIn(-1, 6)
                }
            }
        }
        if (improvise) answer[7] = if (form.chance(.5)) 3 else 0
        val timings = phrases?.shape(bar, lift, pattern, answer) ?: pattern
        val linger = phrases == null && !refrain && (bridge || resolve || lift < .4f)
        val octave = if (arrangement == MehfilArrangement.EARTH && !flute) -12 else 0
        var last = answer[0]
        for (k in timings.indices) {
            val t = timings[k]
            if (linger && k % 2 == 1) continue
            val nextIndex = k + if (linger) 2 else 1
            val until = if (nextIndex >= timings.size) phrases?.end ?: 29 else timings[nextIndex]
            val start = at + tick(t) + leadTouch.int(sr / 65)
            val duration = tick(until) - tick(t)
            val note = pitch(if (phrases == null && resolve && k == 6) 0 else answer[k]) + octave
            val hz = tuning.hz(note)
            val velocity = leadTouch.range(.84, 1.02).toFloat() * (.8f + lift * .27f)
            val swap = arrangement == MehfilArrangement.DIALOGUE && k >= (timings.size + 1) / 2
            if (flute != swap) {
                val slide = k != 0 && abs(last - answer[k]) == 1 && form.chance(.52)
                val from = if (slide) tuning.hz(pitch(last)) else hz * .996
                add(FLUTE, MehfilNote(sr, Player.FLUTE, hz, from, duration, velocity * .89f, start, leadTouch))
            } else {
                add(LUTE, PickedString(sr, hz, LUTE, duration, velocity * .079f, .21f, start, leadTouch,
                    if (abs(last - answer[k]) == 1 && duration > beat / 2 && leadTouch.chance(.4))
                        tuning.hz(pitch(last) + octave) / hz else 1.0))
            }
            if (improvise && lift > .51f && until - t >= 4 && form.chance(.55)) {
                add(LUTE, PickedString(sr, tuning.hz(pitch(answer[k] + 1)), LUTE, tick(1),
                    .042f, .21f, at + tick(until - 1), leadTouch))
            }
            last = answer[k]
        }
    }

    private fun percussion(at: Int, lift: Float) {
        val level = (.43f + lift * .46f) * if (night) .68f else 1f
        val tonic = tuning.hz(root)
        val fill = bar % 8 == 5
        for (i in 0..15) {
            if (bar % 8 == 7 && i >= 8) break
            val time = at + tick(i) + drums.int(sr / 115)
            if (bar >= 4 && lift > .4f && bar % 4 != 3 && (i % 4 == 2 || i == 11 || i == 0 || i == 5 && fill)) {
                add(SHAKER, Brush(sr, SHAKER, level * drums.range(.76, 1.06).toFloat() * (if (i % 4 == 2) .028f else .012f), time, Rng(drums.nextLong())))
            }
            if (i == 4 || i == 12 && bar % 4 != 3) {
                add(CAJON, Brush(sr, CAJON, level * .069f, time + sr / 84, Rng(drums.nextLong())))
                add(CAJON, BellVoice(sr, 165.0, doubleArrayOf(1.0, 1.71), floatArrayOf(1f, .44f),
                    doubleArrayOf(.22, .12), level = level * .076f, pan = -.11f, send = .17f, delaySamples = time))
            }
            val c = when {
                fill && i >= 12 -> "Nkti"[i - 12]
                bar % 4 == 3 && i in 8..11 -> ".gNi"[i - 8]
                else -> tabla[i]
            }
            if (c == '.' || c.isLowerCase() && lift < .41f) continue
            val gain = level * (if (c.isLowerCase()) .49f else .83f) * drums.range(.84, 1.06).toFloat()
            val low = c in "DgGk"
            if (low) add(TABLA, TablaStroke(sr, tonic / 2, true, c == 'k', gain, time, Rng(drums.nextLong())))
            if (!low || c == 'D') {
                add(TABLA, TablaStroke(sr, tonic * 2, false, c == 'i', gain, time, Rng(drums.nextLong()), c in "DN"))
                add(TABLA, Brush(sr, TABLA, gain * .108f, time, Rng(drums.nextLong())))
            }
        }
    }
}

/** Shape the lead in sixteenths across two bars. Keep the opening intact,
 * vary the tail on alternate returns, and leave air around quiet answers. */
internal class CourtyardPhrases(seed: Long) {
    private val rng = Rng(seed xor 0x46AA51L)
    private val quietOffset = rng.int(3)
    private val short = arrayOf(
        intArrayOf(6, 12), intArrayOf(3, 6, 14), intArrayOf(8, 11, 16, 22),
        intArrayOf(2, 9, 12), intArrayOf(5, 8, 14, 16), intArrayOf(10, 16)
    )
    private val flowing = arrayOf(
        intArrayOf(0, 3, 6, 14, 18), intArrayOf(2, 6, 8, 11, 16, 22),
        intArrayOf(4, 7, 10, 12, 15, 18, 24), intArrayOf(0, 6, 9, 16),
        intArrayOf(3, 6, 12, 14, 20, 23), intArrayOf(1, 4, 6, 10, 12, 18, 21)
    )
    private val tail = Array(3) { IntArray(5 + it) }
    private var last = -1
    var end = 29
        private set

    fun quietAnswer(bar: Int, lift: Float) =
        lift >= .15f && bar % 8 == 2 + 2 * ((quietOffset + bar / 8) % 3)

    fun shape(bar: Int, lift: Float, pattern: IntArray, notes: IntArray): IntArray {
        end = 29
        if (bar % 8 == 0) {
            // Every third opening is the instrumental bridge, so count only sung refrains.
            if (bar % 24 == 0) return pattern
            val beats = tail[rng.int(tail.size)]
            for (i in 0..3) beats[i] = pattern[i]
            for (i in 4..beats.lastIndex) beats[i] = 14 + 4 * (i - 4) + rng.int(2)
            notes[beats.lastIndex] = if (notes[beats.lastIndex - 1] == 0) 2 else 0
            return beats
        }

        val sparse = lift < .4f || bar % 24 == 18
        val options = if (sparse) short else flowing
        var index = rng.int(options.size)
        if (index == last) index = (index + 1 + rng.int(options.size - 1)) % options.size
        last = index
        val beats = if (!sparse && lift > .6f && rng.chance(.28)) pattern else options[index]
        end = minOf(29, beats.last() + 4 + rng.int(6))
        if (bar % 8 == 6) {
            val final = beats.lastIndex
            if (final >= 2) notes[final - 1] = if (notes[final - 2] == 1) 2 else 1
            else if (notes[0] == 0) notes[0] = 1
            notes[final] = 0
        } else if (bar % 8 == 4) {
            val previous = notes[beats.lastIndex - 1]
            notes[beats.lastIndex] = if (previous in 1..3) 0 else 3
        }
        return beats
    }
}
