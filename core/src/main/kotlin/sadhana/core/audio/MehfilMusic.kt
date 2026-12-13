package sadhana.core.audio

import sadhana.core.audio.Player.*
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MehfilVersion(val label: String) {
    ORIGINAL("Original"), DRIFT("Drift"), COURTYARD("Courtyard")
}

enum class MehfilArrangement(val label: String, internal val lead: Player, internal val reply: Player) {
    DARBAR("Darbar", SITAR, FLUTE), RIVERSIDE("Riverside", FLUTE, SITAR),
    TWILIGHT("Twilight", SARANGI, SITAR), EARTH("Earth", SAROD, SARANGI),
    DIALOGUE("Dialogue", SITAR, FLUTE), MOONLIGHT("Moonlight", FLUTE, SARANGI)
}

fun MusicOptions.mehfilFor(seed: Long) = mehfil ?: Rng(seed xor 0x2AF53L).pick(MehfilArrangement.entries)

// Pairs are beat and offbeat. Lower case strokes enter as the ensemble fills out.
// D dha, H dhin, G ge, K ke, N na, T tin, I ti.
private enum class Cycle(val first: String, val second: String) {
    Dadra("D.HiN.DgT.Ni", "DgH.NiD.TkN."),
    Keharwa("D.GnN.I.NkK.H.Ni", "DiG.NkI.N.KiHnN."),
    Rupak("T.TiN.H.NgH.Ni", "TiT.NkHgN.HiN."),
    Teentaal("D.H.HiD.DgH.H.DiD.T.TiN.TgH.H.Di", "DiH.H.DgD.HnH.D.TiT.T.NkT.HiH.D.")
}

internal class MehfilMusic(private val sr: Int, seed: Long, private val options: MusicOptions) : Music {
    private val rng = Rng(seed)
    private val drums = Rng(seed xor 0x6C8E9CF5L)
    private val arrangement = options.mehfilFor(seed)
    private val moon = arrangement == MehfilArrangement.MOONLIGHT
    private val earth = arrangement == MehfilArrangement.EARTH
    override val root = 48 + rng.int(5)
    private val tuning = Tuning(root, options.pureTuning)
    private val raga = rng.pick(options.dayPart?.let { Ragas.at(it) } ?: Ragas.all)
    private val fifth = if (raga.maDrone) 5 else 7
    private val drone = TanpuraMusic(sr, rng.nextLong(), root, .57f, false, options.pureTuning, fifth)
    private val line = Alap(raga, root + 12, rng.nextLong(), sr, followEnergy = true)
    private val cycle = drums.pick(Cycle.entries)
    private val score = if (drums.chance(.5)) cycle.first else cycle.second
    private val beats = score.length / 2
    private val span = if (beats == 16) 8 else beats
    private val bpm = if (moon) rng.range(54.0, 60.0) else rng.range(59.0, 78.0)
    private val beat = (sr * 60 / bpm).roundToInt()
    private val drift = if (options.mehfilVersion == MehfilVersion.DRIFT) {
        MehfilDrift(sr, seed, beat, span, tuning.hz(root), tuning.hz(root + fifth), moon)
    } else null
    override val scaleName = "${raga.name} · ${cycle.name}"
    override var energy = Energy.NEUTRAL
    var resting = false
    override fun restPercussion(rest: Boolean) { resting = rest }
    private val voices = mutableListOf<Voice>()
    private val percussion = mutableListOf<Voice>()
    private var clock = 0L
    private var next = 2L * sr
    private var count = 0
    private var hasPhrase = false
    private var lastNote = root + 12

    override fun render(b: Bus, n: Int) {
        drone.energy = energy
        drone.render(b, n)
        while (next < clock + n) {
            val delay = (next - clock).toInt()
            val phrase = count / span
            // A long swell even with the lab off. With dynamics, the practice supplies the arc.
            val swell = 1f - abs((phrase % 32) - 16) / 16f
            val fullness = if (options.dynamics) energy else .29f + .62f * swell
            if (!atHome && count % span == 0) melody(phrase, fullness, delay)
            if (phrase >= 2 && fullness > .22f) bass(count % beats, fullness, delay)
            if (options.mehfilPercussion && !resting && fullness > .24f && count >= beats * 2) {
                if (drift == null) rhythm(count % beats, fullness, delay)
                else drift.play(percussion, count, fullness, delay)
                cymbals(count % beats, fullness, delay)
            }
            count++
            next += beat
        }
        play(voices, b, n)
        drift?.colour(b, n)
        if (resting || atHome) percussion.removeAll { it is TablaStroke && it.pending }
        play(percussion, b, n)
        clock += n
    }

    private fun play(parts: MutableList<Voice>, b: Bus, n: Int) {
        for (i in parts.lastIndex downTo 0) {
            val part = parts[i]
            part.render(b, n)
            if (part.done) parts.removeAt(i)
        }
    }

    private fun melody(phrase: Int, fullness: Float, delay: Int) {
        if (phrase > 1 && fullness < .32f && phrase % 2 == 1) return
        val lead = when {
            phrase == 0 -> arrangement.lead
            arrangement == MehfilArrangement.DIALOGUE -> if (phrase % 2 == 0) SITAR else FLUTE
            phrase % 8 == 6 && !moon -> if (arrangement.lead == SARANGI) FLUTE else SARANGI
            phrase % 4 == 1 || phrase % 8 == 7 -> arrangement.reply
            else -> arrangement.lead
        }
        // Pass the opening contour to another instrument, then let Alap develop it.
        if (!hasPhrase || phrase % 8 != 1 && phrase % 8 != 5) {
            line.compose(.13f + .48f * fullness, next)
        }
        val length = span * beat
        val space = if (moon || fullness < .34f) .70 else .91
        var total = 0L
        for (k in 0 until line.len) total += line.dur[k]
        var elapsed = 0L
        var start = 0
        val octave = if (lead == SAROD || lead == SARANGI) -12 else 0
        for (k in 0 until line.len) {
            elapsed += line.dur[k]
            val end = (length * space * elapsed / total).roundToInt()
            val note = line.note[k]
            val glide = k > 0 && (line.glide[k] || (lead == SARANGI && abs(lastNote - note) <= 4))
            val hz = tuning.hz(note + octave)
            val from = if (glide) tuning.hz(lastNote + octave) else hz * .993
            val at = delay + start + rng.int(sr / 55)
            val gain = rng.range(.86, 1.06).toFloat() * (.73f + fullness * .42f)
            voices += MehfilNote(sr, lead, hz, from, end - start, gain, at, rng)
            if (lead == SITAR || lead == SAROD) {
                // Sympathetic strings bloom just after a matching pluck.
                voices += BellVoice(sr, hz * 2, doubleArrayOf(1.0, 1.003, 2.0), floatArrayOf(1f,.7f,.35f),
                    doubleArrayOf(3.8, 3.6, 2.3), level = .012f * gain, pan = .32f, send = .78f,
                    delaySamples = at, attackSec = .085)
            }
            lastNote = note
            start = end
        }
        if (phrase >= 1 && fullness > .29f && lead != SARANGI && phrase % 4 != 3) {
            val hz = tuning.hz(root + if (phrase % 3 == 1) fifth else 0)
            voices += MehfilNote(sr, SARANGI, hz, hz * .966, length * 2 / 3, .44f, delay + beat, rng)
        }
        if (fullness > .52f && (phrase % 4 == 3 || arrangement == MehfilArrangement.RIVERSIDE && phrase % 4 == 1)) {
            val notes = raga.aroha
            for (k in notes.indices) {
                voices += choirPluck(sr, tuning.hz(root + 12 + notes[k]), true, .024f,
                    -.45f + .9f * k / notes.size, delay + length - beat + k * beat / notes.size, rng)
            }
        }
        hasPhrase = true
    }

    private fun bass(step: Int, fullness: Float, delay: Int) {
        val interval = when {
            step == 0 -> 0
            step == beats / 2 -> fifth
            step == beats - 1 && fullness > .61f -> {
                if (count / beats % 4 == 3) {
                    val passing = tuning.hz(root - 12 + raga.avaroha[2])
                    voices += MehfilNote(sr, SAROD, passing, passing, beat / 2, .51f, delay, rng)
                    val landing = tuning.hz(root - 12 + raga.avaroha[1])
                    voices += MehfilNote(sr, SAROD, landing, passing, beat / 2, .48f, delay + beat / 2, rng)
                    return
                }
                raga.avaroha[1]
            }
            beats == 16 && step % 4 == 0 -> if (step == 4) fifth else 0
            else -> return
        }
        val hz = tuning.hz(root - 12 + interval)
        voices += MehfilNote(sr, SAROD, hz, hz * .984, beat * 2, if (earth) .92f else .68f, delay, rng)
    }

    private fun rhythm(step: Int, fullness: Float, delay: Int) {
        val level = (.38f + fullness * .48f) * (if (moon) .54f else 1f)
        val fill = step == beats - 1 && count / beats % 4 == 3 && fullness > .55f
        val tonic = tuning.hz(root)
        for (k in 0 until if (fill) 4 else 2) {
            val stroke = if (fill) "NiKi"[k] else score[step * 2 + k]
            if (stroke == '.' || stroke.isLowerCase() && fullness < .53f) continue
            val gain = level * (if (k > 0) .53f else if (step == 0) 1f else .78f) * drums.range(.86,1.04).toFloat()
            val at = delay + k * beat / (if (fill) 4 else 2) + drums.int(sr / 95)
            val c = stroke.uppercaseChar()
            if (c in "DHGK") percussion += TablaStroke(sr, tonic / 2, true, c == 'K', gain, at, Rng(drums.nextLong()))
            if (c !in "GK") percussion += TablaStroke(sr, tonic * 2, false, c == 'I', gain, at, Rng(drums.nextLong()), c in "ND")
        }
    }

    private fun cymbals(step: Int, fullness: Float, delay: Int) {
        if (step == 0 && fullness > .69f && count / beats % 4 == 0) {
            percussion += BellVoice(sr, 1770.0, doubleArrayOf(1.0,1.48,2.12,2.77,3.51),
                floatArrayOf(.8f,1f,.56f,.37f,.18f), doubleArrayOf(1.4,1.1,.85,.7,.5),
                level = .009f, pan = .42f, send = .54f, delaySamples = delay)
        }
    }
}
