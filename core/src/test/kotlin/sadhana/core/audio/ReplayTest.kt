package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** "Play this one again" rests on this: a preset, a seed and the options decide every sample. */
class ReplayTest {
    private val sr = 24000

    private fun render(preset: MusicPreset, seed: Long?, mixerSeed: Long, options: MusicOptions = MusicOptions()): FloatArray {
        val mixer = Mixer(sr, mixerSeed)
        mixer.startMusic(preset, fadeSec = 0.5, options = options, seed = seed)
        val out = FloatArray(sr * 2 * 20)
        mixer.render(out, sr * 20)
        return out
    }

    @Test fun earlierAndNewEnsemblePhrasesReplaySeparately() {
        for (preset in listOf(MusicPreset.MAJESTIC, MusicPreset.MEHFIL)) {
            val old = MusicOptions(variedEnsemble = false)
            val previous = render(preset, 42, 1, old)
            assertContentEquals(previous, render(preset, 42, 2, old))
            assertFalse(previous.contentEquals(render(preset, 42, 1)))
            val original = if (preset == MusicPreset.MAJESTIC) old.copy(legacyInstruments = true)
                else old.copy(mehfilVersion = MehfilVersion.ORIGINAL)
            assertContentEquals(render(preset, 42, 1, original), render(preset, 42, 1, original.copy(variedEnsemble = true)))
        }
    }

    @Test fun shrutiBellsIgnoreTablaAndMysticalVariantsRemainDistinct() {
        val bells = MusicPreset.SHRUTI_BELLS
        assertTrue(render(bells, 42, 1).contentEquals(render(bells, 42, 1, MusicOptions(tabla = true))))
        val quiet = render(MusicPreset.MYSTICAL, 42, 1)
        val full = render(MusicPreset.MYSTICAL_II, 42, 1)
        assertFalse(quiet.contentEquals(full))
    }

    @Test fun celestialVariesLengthDirectionAndTimingEvenAtLowEnergy() {
        for (energy in listOf(.2f, Energy.NEUTRAL, .9f)) {
            val melody = CelestialPhrases(Rng(42))
            val lengths = mutableListOf<Int>()
            val contours = mutableSetOf<List<Int>>()
            var previous = emptyList<Int>()
            repeat(128) {
                melody.next(energy)
                lengths += melody.size
                val notes = melody.notes.take(melody.size)
                assertTrue(notes != previous)
                previous = notes
                val beats = melody.beats.take(melody.size)
                assertTrue(notes.all { it in 0..9 })
                assertTrue(notes.first() % 7 in listOf(0, 2, 4) && notes.last() % 7 in listOf(0, 2, 4))
                assertTrue(beats.first() > 0 && beats.last() < 8 && beats.zipWithNext().all { (a, b) -> a < b })
                val steps = notes.zipWithNext { a, b -> b - a }
                assertTrue(0 !in steps)
                contours += steps
            }
            val range = if (energy < .35f) 2..5 else 2..7
            assertEquals(range.toSet(), lengths.toSet())
            assertTrue(lengths.windowed(3).none { it.distinct().size == 1 })
            assertTrue(contours.size > 40)
            assertTrue(contours.any { it.all { step -> step > 0 } })
            assertTrue(contours.any { it.all { step -> step < 0 } })
            assertTrue(contours.any { steps -> steps.min() < 0 && steps.max() > 0 })
        }
    }

    @Test fun revisedPresetsDifferFromTheirPreviewVersions() {
        for (preset in listOf(MusicPreset.CELESTIAL, MusicPreset.MAJESTIC)) {
            val previous = render(preset, 42, 1, MusicOptions(legacyInstruments = true))
            assertFalse(previous.contentEquals(render(preset, 42, 1)))
        }
    }

    @Test
    fun handpanAnswersVaryOnStrongBeatsAndBringBackTheTheme() {
        for (grooves in listOf(false, true)) for (energy in listOf(.22f, .5f, .9f)) {
            val replies = mutableSetOf<List<Int>>()
            var same = 0
            var rests = 0
            for (seed in 1L..64L) {
                val line = HandpanPhrases(seed, grooves, 8)
                val theme = IntArray(32) { -1 }
                theme[0] = -2
                theme[16] = -2
                theme[4] = 2
                theme[12] = 5
                theme[20] = 7
                theme[28] = 4
                val play = IntArray(32)
                var previous = emptyList<Int>()
                var returned = false
                for (left in 7 downTo 0) {
                    val rest = line.next(theme, play, left == 7, left, energy)
                    assertEquals(-2, play[0])
                    assertEquals(-2, play[16])
                    assertTrue(play.all { it in -3..7 })
                    if (grooves) assertEquals(theme.take(16), play.take(16))
                    if (rest) {
                        assertTrue(!grooves && left in 1..6 && previous.isNotEmpty())
                        previous = emptyList()
                        rests++
                        continue
                    }
                    assertTrue(play[8] >= 0 && play[24] >= 0)
                    if (left in 1..5 && play.contentEquals(theme)) returned = true
                    if (left == 0) {
                        assertTrue(play[24] in 0..2)
                        assertEquals(-1, play[30])
                    }
                    val reply = listOf(play[20], play[24], play[28])
                    replies += reply
                    if (reply == previous) same++
                    previous = reply
                }
                assertTrue(returned)
            }
            assertTrue(same < 64)
            assertTrue(replies.size > 40)
            if (!grooves && energy < .35f) assertTrue(rests > 0)
        }
    }

    @Test
    fun handpanKeepsBothEarlierVersionsSeparate() {
        for (preset in MusicPreset.playable.filter { it.isHandpan }) {
            val v212 = MusicOptions(variedHandpan = false)
            val old = v212.copy(legacyInstruments = true)
            val previous = render(preset, 42, 1, v212)
            assertContentEquals(previous, render(preset, 42, 2, v212))
            assertFalse(previous.contentEquals(render(preset, 42, 1)))
            assertFalse(previous.contentEquals(render(preset, 42, 1, old)))
            assertContentEquals(render(preset, 42, 1, old), render(preset, 42, 1, old.copy(variedHandpan = true)))
        }
    }

    @Test
    fun handpanPairsDoNotCancelOnContact() {
        // The opening ding is centred and has the same velocity range in every key.
        fun spread(legacy: Boolean): Double {
            val b = Bus(Mixer.BLOCK)
            val energy = DoubleArray(128) { seed ->
                val music = createMusic(MusicPreset.HANDPAN, sr, seed + 1L, MusicOptions(legacyInstruments = legacy))
                var sum = 0.0
                // First 100 ms after the strike at 0.8 s.
                for (pos in 0 until sr * 9 / 10 step Mixer.BLOCK) {
                    val n = minOf(Mixer.BLOCK, sr * 9 / 10 - pos)
                    b.clear(n)
                    music.render(b, n)
                    for (i in maxOf(0, sr * 8 / 10 - pos) until n) sum += b.l[i] * b.l[i]
                }
                sum
            }.sorted()
            assertTrue(energy.first() > 0.0)
            return 10 * kotlin.math.log10(energy[115] / energy[12])
        }
        assertTrue(spread(legacy = true) > 8.0)
        assertTrue(spread(legacy = false) < 2.0)
    }

    @Test
    fun sameSeedPlaysTheSamePiece() {
        for (preset in MusicPreset.playable) for (o in listOf(MusicOptions(), MusicOptions(pureTuning = true), MusicOptions(dynamics = true),
            MusicOptions(memory = true), MusicOptions(dynamics = true, memory = true, dayPart = DayPart.MORNING), MusicOptions(dayPart = DayPart.NIGHT))) {
            val a = render(preset, 1234567L, mixerSeed = 1, o)
            val b = render(preset, 1234567L, mixerSeed = 2, o)
            assertContentEquals(a, b, "$preset $o")
        }
    }

    @Test
    fun expandedPresetsReplayTheNamedScaleAndKeepLegacyTunings() {
        val night = setOf(PitchSet.AEOLIAN, PitchSet.DORIAN, PitchSet.CELTIC_MINOR, PitchSet.PHRYGIAN, PitchSet.LYDIAN, PitchSet.INTEGRAL)
        val handpan = night - PitchSet.DORIAN
        val kalimba = night + PitchSet.MIXOLYDIAN + originalKalimba + PitchSet.FLAT_SIXTH
        val expectedScales = mapOf(MusicPreset.NIGHT to night, MusicPreset.KALIMBA to kalimba,
            MusicPreset.HANDPAN to handpan, MusicPreset.HANDPAN_GROOVES to handpan)
        for ((preset, approved) in expectedScales) {
            assertEquals(approved, preset.scales.toSet())
            assertEquals(approved.size, preset.scales.size)
            val options = MusicOptions()
            val seed = 10L
            val chosen = preset.chosenScale(seed, options)!!
            assertContentEquals(render(preset, seed, 1), render(preset, seed, 2, options.copy(scale = chosen)))
            assertEquals(preset.scales.toSet(), (1L..256L).map { preset.chosenScale(it, options) }.toSet())
            for (scale in preset.scales) {
                val expected = if (preset in listOf(MusicPreset.HANDPAN, MusicPreset.HANDPAN_GROOVES) && scale == PitchSet.AEOLIAN)
                    "Natural minor (Kurd)" else scale.label
                assertEquals(expected, createMusic(preset, sr, seed, options.copy(scale = scale)).scaleName)
            }
            val old = options.copy(alternateScale = false)
            val legacy = when (preset) {
                MusicPreset.NIGHT -> NightMusic(sr, seed)
                MusicPreset.KALIMBA -> KalimbaMusic(sr, seed)
                else -> HandpanMusic(sr, seed, grooves = preset == MusicPreset.HANDPAN_GROOVES)
            }
            assertEquals(legacy.scaleName, createMusic(preset, sr, seed, old).scaleName)
        }
        assertEquals("Dorian", createMusic(MusicPreset.NIGHT, sr, 10, MusicOptions(alternateScale = true)).scaleName)
        assertEquals(PitchSet.FLAT_SIXTH.label, createMusic(MusicPreset.KALIMBA, sr, 10, MusicOptions(alternateScale = true)).scaleName)
    }

    @Test
    fun mixerReportsTheIncomingScaleForEveryPresetAndOptionChange() {
        val silent = MusicOptions(ground = Ground.NONE, voice = MixVoice.NONE)
        assertEquals("No pitched layers", createMusic(MusicPreset.CUSTOM, sr, 10, silent).scaleName)
        var label = ""
        val mixer = Mixer(sr, 1) { _, _, _, name -> label = name }
        val buf = FloatArray(512)
        for (preset in MusicPreset.entries) {
            for (part in listOf(null, DayPart.NIGHT)) {
                val options = MusicOptions(dayPart = part)
                label = ""
                if (part == null) mixer.startMusic(preset, options = options, seed = 10) else mixer.setOptions(options)
                mixer.render(buf, 256)
                assertTrue(label.isNotBlank())
                assertEquals(preset.replayScaleName(10, options), label)
            }
        }
    }

    @Test
    fun mysticalVariesIntervalsEvenWithTheSameChordAndKey() {
        val chord = intArrayOf(2, 4, 7)
        val contours = (1L..64L).map { seed ->
            val degrees = glassPhrase(Rng(seed), chord, sparse = false)
            assertTrue(degrees.last() % 7 in chord.map { it % 7 })
            degrees.toList().zipWithNext { from, to -> to - from }
        }
        assertTrue(contours.distinct().size >= 32)
    }

    @Test
    fun anotherSeedPlaysAnotherPiece() {
        for (preset in MusicPreset.playable)
            assertFalse(render(preset, 1L, mixerSeed = 1).contentEquals(render(preset, 2L, mixerSeed = 1)), "$preset")
    }
}
