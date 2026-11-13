package sadhana.core.audio

private val SARGAM = arrayOf("S", "r", "R", "g", "G", "m", "M", "P", "d", "D", "n", "N")

/**
 * Prints the first minutes of the flute's melody in a few ragas, in sargam (capital for
 * shuddha, small for komal, M for tivra Ma; a comma marks the octave below, an apostrophe the
 * one above), with the kind of each phrase. `./gradlew :core:alapSamples`; read it after any
 * change to [Alap], since the tests check the rules, not whether the line makes sense.
 */
fun main() {
    val sr = 8000
    val sa = 62
    for (name in listOf("Yaman", "Bhairav", "Desh", "Malkauns")) {
        val raga = Ragas.all.first { it.name == name }
        val alap = Alap(raga, sa, 7, sr, followEnergy = false)
        println("\n$name")
        var t = 12L * sr
        while (t < 9 * 60 * sr) {
            alap.compose(Energy.NEUTRAL, t)
            val line = (0 until alap.len).joinToString(" ") { k ->
                val d = alap.note[k] - sa
                SARGAM[Math.floorMod(d, 12)] + (if (d < 0) "," else if (d >= 12) "'" else "") + (if (alap.dur[k] > sr * 2) " –" else "")
            }
            println("%5.0fs  reach %.2f  %-8s  %s".format(t.toDouble() / sr, alap.reach, alap.kind.name.lowercase(), line))
            for (k in 0 until alap.len) t += alap.dur[k]
            t += ((if (alap.shortGap) 2.6 else 9.5) * sr).toLong()
        }
    }
}
