package sadhana.core.audio

/** Stored names are permanent, just like preset names. */
enum class Ground(val label: String) { NONE("None"), DRONE("Deep drone"), SHRUTI("Shruti box"), TANPURA("Tanpura") }
enum class MixVoice(val label: String) { NONE("None"), BANSURI("Bansuri flute"), KALIMBA("Kalimba"), BELLS("Soft bells"), BOWLS("Singing bowls") }

/** One tonic and raga, chosen before either instrument is constructed. */
class MixHarmony(seed: Long, part: DayPart?) {
    private val rng = Rng(seed)
    val root = rng.pick(listOf(48, 49, 50, 51, 52))
    internal val raga = rng.pick(part?.let { Ragas.at(it) } ?: Ragas.original)
    val scale = raga.union
    val second = if (raga.maDrone) 5 else 7
}

/** Independent layers add to the same bus; their built-in accompaniments are disabled. */
internal class CustomMusic(sr: Int, seed: Long, o: MusicOptions) : Music {
    private val harmony = MixHarmony(seed, o.dayPart)
    override val root = harmony.root
    override val scaleName = if (o.ground == Ground.NONE && o.voice == MixVoice.NONE) "No pitched layers" else harmony.raga.name
    private val ground: Music? = when (o.ground) {
        Ground.NONE -> null
        Ground.DRONE -> DroneMusic(sr, seed, o.pureTuning, harmony)
        Ground.SHRUTI -> ShrutiMusic(sr, seed, pure = o.pureTuning, harmony = harmony)
        Ground.TANPURA -> TanpuraMusic(sr, seed, fixedRoot = root, solo = false, pure = o.pureTuning, second = harmony.second)
    }
    private val voice: Music? = when (o.voice) {
        MixVoice.NONE -> null
        MixVoice.BANSURI -> BansuriMusic(sr, seed xor 42L, o, harmony, accompaniment = false)
        MixVoice.KALIMBA -> KalimbaMusic(sr, seed xor 42L, harmony, accompaniment = false, pure = o.pureTuning)
        MixVoice.BELLS -> ShrutiMusic(sr, seed xor 42L, bells = true, pure = o.pureTuning, harmony = harmony, bellsOnly = true)
        MixVoice.BOWLS -> BowlsMusic(sr, seed xor 42L, pure = o.pureTuning, harmony = harmony)
    }
    override var energy = Energy.NEUTRAL
        set(v) { field = v; ground?.energy = v; voice?.energy = v }
    override fun render(b: Bus, n: Int) {
        ground?.render(b, n)
        // Leave headroom for the voice without changing its level between combinations.
        if (voice != null && ground != null) for (i in 0 until n) {
            b.l[i] *= 0.55f; b.r[i] *= 0.55f; b.sl[i] *= 0.55f; b.sr[i] *= 0.55f
        }
        voice?.render(b, n)
    }
}
