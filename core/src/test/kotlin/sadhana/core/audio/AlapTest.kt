package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The flute's melodies with memory: the raga's rules hold, phrases return, and the range opens as an alap does. */
class AlapTest {
    private val sr = 8000
    private val sa = 62

    private class Phrase(val kind: Alap.Kind, val notes: IntArray, val durs: LongArray, val at: Double)

    /** Runs [alap] for [minutes] as the flute would, with [energy] at each time in seconds. */
    private fun run(alap: Alap, minutes: Double, energy: (Double) -> Float = { Energy.NEUTRAL }): List<Phrase> {
        val out = mutableListOf<Phrase>()
        var t = 12L * sr
        while (t < minutes * 60 * sr) {
            alap.compose(energy(t.toDouble() / sr), t)
            out += Phrase(alap.kind, alap.note.copyOf(alap.len), alap.dur.copyOf(alap.len), t.toDouble() / sr)
            for (k in 0 until alap.len) t += alap.dur[k]
            t += ((if (alap.shortGap) 2.6 else 9.5) * sr).toLong()
        }
        return out
    }

    private fun pc(note: Int) = Math.floorMod(note - sa, 12)

    @Test
    fun ragasAreWellFormed() {
        assertEquals(18, Ragas.all.map { it.name }.distinct().size)
        for (part in DayPart.entries) assertTrue(Ragas.at(part).size >= 4, "$part")
        assertEquals(listOf("Bhupali", "Durga", "Malkauns", "Yaman", "Bhairavi", "Khamaj"), Ragas.original.map { it.name })
        for (r in Ragas.all) {
            assertTrue(0 in r.aroha && 0 in r.avaroha, r.name)
            assertTrue(r.rests.all { it in r.union } && 0 in r.rests, r.name)
            assertTrue(r.pakad.size in 3..8, r.name)
            assertTrue(r.pakad.all { it in -5..19 && Math.floorMod(it, 12) in r.union }, r.name)
            assertTrue(Math.floorMod(r.pakad.last(), 12) in r.rests, r.name)
            assertEquals(r.maDrone, 7 !in r.union, r.name)
        }
    }

    @Test
    fun everyMoveFollowsTheRaga() {
        for (r in Ragas.all) for (seed in 1L..4L) for (follow in listOf(false, true)) {
            val phrases = run(Alap(r, sa, seed, sr, follow), 40.0) { (0.5 + 0.45 * Math.sin(it / 70.0)).toFloat() }
            var prev: Phrase? = null
            for (p in phrases) {
                val what = "${r.name} seed $seed ${p.kind} ${p.notes.toList()}"
                assertTrue(p.notes.size in 3..8, what)
                assertTrue(p.durs.all { it > 0 }, what)
                assertTrue(p.notes.all { it in sa - 5..sa + 19 && pc(it) in r.union }, what)
                assertTrue(pc(p.notes.last()) in r.rests, what)
                // The catch phrase is played as written, and so is its opening when it is answered.
                val written = p.kind == Alap.Kind.PAKAD || (p.kind == Alap.Kind.ANSWER && prev?.kind == Alap.Kind.PAKAD)
                if (!written) for (k in 1 until p.notes.size) {
                    if (p.notes[k] > p.notes[k - 1]) assertTrue(pc(p.notes[k]) in r.aroha, "up to a note outside the ascent: $what")
                    if (p.notes[k] < p.notes[k - 1]) assertTrue(pc(p.notes[k]) in r.avaroha, "down to a note outside the descent: $what")
                }
                if (p.kind == Alap.Kind.ANSWER) assertEquals(0, pc(p.notes.last()), what)
                prev = p
            }
        }
    }

    @Test
    fun theCatchPhraseIsPlayedAsWritten() {
        for (r in Ragas.all) {
            var heard = false
            for (seed in 1L..6L) for (p in run(Alap(r, sa, seed, sr, false), 30.0)) if (p.kind == Alap.Kind.PAKAD) {
                assertEquals(r.pakad.map { sa + it }, p.notes.toList(), r.name)
                heard = true
            }
            assertTrue(heard, "${r.name}: the catch phrase never sounded")
        }
    }

    @Test
    fun phrasesComeBack() {
        for (r in Ragas.all) {
            val phrases = (1L..4L).flatMap { run(Alap(r, sa, it, sr, false), 30.0) }
            val new = phrases.count { it.kind == Alap.Kind.NEW || it.kind == Alap.Kind.PEAK }
            val share = new.toDouble() / phrases.size
            assertTrue(share in 0.2..0.6, "${r.name}: ${(share * 100).toInt()}% of phrases are new")
            for (k in listOf(Alap.Kind.THEME, Alap.Kind.RECALL, Alap.Kind.SEQUENCE, Alap.Kind.ANSWER))
                assertTrue(phrases.count { it.kind == k } >= 8, "${r.name}: too few $k")
        }
    }

    @Test
    fun aReturningThemeKeepsItsRhythm() {
        val phrases = run(Alap(Ragas.all.first { it.name == "Yaman" }, sa, 3, sr, false), 30.0)
        val theme = phrases.first { it.kind == Alap.Kind.NEW }
        val returns = phrases.filter { it.kind == Alap.Kind.THEME }
        assertTrue(returns.isNotEmpty())
        // The opening notes last as long as they did the first time; only the end may be drawn out.
        for (p in returns) assertEquals(theme.durs.take(theme.durs.size - 1), p.durs.take(theme.durs.size - 1))
    }

    @Test
    fun theRangeOpensSlowlyAndReachesTheUpperSa() {
        for (r in Ragas.all) for (seed in 1L..4L) {
            val phrases = run(Alap(r, sa, seed, sr, false), 14.0)
            val what = "${r.name} seed $seed"
            assertTrue(phrases.filter { it.at < 75 }.all { p -> p.notes.all { it <= sa + 9 } }, "$what: high notes in the first minute")
            val arrival = phrases.firstOrNull { p -> p.notes.any { it >= sa + 12 } }
            assertTrue(arrival != null && arrival.at in 100.0..440.0, "$what: the upper Sa at ${arrival?.at}")
            assertTrue(phrases.any { it.kind == Alap.Kind.PEAK && it.notes.last() == sa + 12 }, "$what: no arrival on the upper Sa")
            assertTrue(phrases.any { p -> p.notes.any { it > sa + 12 } }, "$what: never above the upper Sa")
        }
    }

    @Test
    fun theRangeFollowsTheEnergy() {
        for (r in Ragas.all) {
            val low = run(Alap(r, sa, 5, sr, true), 10.0) { 0.15f }
            assertTrue(low.all { p -> p.kind == Alap.Kind.PAKAD || p.notes.all { it <= sa + 9 } }, "${r.name}: high notes at low energy")
            val high = run(Alap(r, sa, 5, sr, true), 10.0) { 0.9f }
            assertTrue(high.any { p -> p.notes.any { it >= sa + 12 } }, "${r.name}: no upper Sa at high energy")
        }
    }

    @Test
    fun theHourChoosesTheRaga() {
        for (seed in 1L..30L) {
            for (part in DayPart.entries) {
                assertTrue(BansuriMusic(sr, seed, MusicOptions(dayPart = part)).ragaName in Ragas.at(part).map { it.name })
                assertEquals(BansuriMusic(sr, seed, MusicOptions(dayPart = part)).ragaName, BansuriMusic(sr, seed, MusicOptions(memory = true, dayPart = part)).ragaName)
            }
            // Without a time of day, the switch for melodies leaves the key and the raga alone.
            val plain = BansuriMusic(sr, seed)
            val melodic = BansuriMusic(sr, seed, MusicOptions(memory = true))
            assertEquals(plain.root, melodic.root)
            assertEquals(plain.ragaName, melodic.ragaName)
        }
        assertEquals(DayPart.NIGHT, DayPart.of(4)); assertEquals(DayPart.MORNING, DayPart.of(5))
        assertEquals(DayPart.AFTERNOON, DayPart.of(11)); assertEquals(DayPart.EVENING, DayPart.of(17))
        assertEquals(DayPart.NIGHT, DayPart.of(21)); assertEquals(DayPart.NIGHT, DayPart.of(0))
    }
}
