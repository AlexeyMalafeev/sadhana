package sadhana.core.audio

/** The note collections used by the synths. The enum names of saved scale choices are permanent. */
enum class PitchSet(val label: String, vararg val notes: Int) {
    MAJOR("Major", 0, 2, 4, 5, 7, 9, 11),
    DORIAN("Dorian", 0, 2, 3, 5, 7, 9, 10),
    AEOLIAN("Natural minor (Aeolian)", 0, 2, 3, 5, 7, 8, 10),
    PHRYGIAN("Phrygian", 0, 1, 3, 5, 7, 8, 10),
    LYDIAN("Lydian", 0, 2, 4, 6, 7, 9, 11),
    MIXOLYDIAN("Mixolydian", 0, 2, 4, 5, 7, 9, 10),
    CELTIC_MINOR("Celtic minor", 0, 2, 3, 5, 7, 10),
    INTEGRAL("Integral", 0, 2, 3, 7, 8, 10),
    MAJOR_PENTATONIC("Major pentatonic", 0, 2, 4, 7, 9),
    MINOR_PENTATONIC("Minor pentatonic", 0, 3, 5, 7, 10),
    SUSPENDED_PENTATONIC("Suspended pentatonic (1, 2, 4, 5, 6)", 0, 2, 5, 7, 9),
    FLAT_SIXTH("Five-note minor (flat sixth)", 0, 2, 3, 7, 8),
    BHUPALI("Bhupali", 0, 2, 4, 7, 9),
    DURGA("Durga", 0, 2, 5, 7, 9),
    MADHMAD_SARANG("Madhmad Sarang", 0, 2, 5, 7, 10),
    DHANI("Dhani", 0, 3, 5, 7, 10),
    DESHKAR("Deshkar", 0, 2, 4, 7, 9),
    BIBHAS("Bibhas", 0, 1, 4, 7, 8),
    GUNKALI("Gunkali", 0, 1, 5, 7, 8),
    HAMSADHWANI("Hamsadhwani", 0, 2, 4, 7, 11),
    SHIVARANJANI("Shivaranjani", 0, 2, 3, 7, 9),
    MAJOR_NINTH("Major ninth chord", 0, 2, 4, 7, 11),
    SIX_NINE("Major 6/9 chord", 0, 2, 4, 7, 9),
    MINOR_NINTH("Minor ninth chord", 0, 2, 3, 7, 10),
    MINOR_ELEVENTH("Minor eleventh chord", 0, 3, 5, 7, 10),
    SUSPENDED("Suspended ninth chord", 0, 2, 5, 7, 10),
}

internal val MODES = listOf(PitchSet.DORIAN, PitchSet.AEOLIAN, PitchSet.PHRYGIAN, PitchSet.LYDIAN, PitchSet.MIXOLYDIAN)
internal val originalKalimba = listOf(PitchSet.MAJOR_PENTATONIC, PitchSet.MINOR_PENTATONIC, PitchSet.SUSPENDED_PENTATONIC)
internal val originalHandpan = listOf(PitchSet.AEOLIAN, PitchSet.CELTIC_MINOR, PitchSet.INTEGRAL)
private val nightScales = listOf(PitchSet.AEOLIAN, PitchSet.DORIAN, PitchSet.CELTIC_MINOR, PitchSet.PHRYGIAN, PitchSet.LYDIAN, PitchSet.INTEGRAL)
private val kalimbaScales = originalKalimba + PitchSet.FLAT_SIXTH + nightScales + PitchSet.MIXOLYDIAN
private val handpanScales = originalHandpan + listOf(PitchSet.PHRYGIAN, PitchSet.LYDIAN)

val MusicPreset.scales: List<PitchSet> get() = when (this) {
    MusicPreset.NIGHT -> nightScales
    MusicPreset.KALIMBA -> kalimbaScales
    MusicPreset.HANDPAN, MusicPreset.HANDPAN_GROOVES -> handpanScales
    else -> emptyList()
}

/** A fresh piece gets one independent draw. A legacy piece without a named scale uses the
 * original instrument's seeded tuning draw, unless it recorded the old alternative explicitly. */
fun MusicPreset.chosenScale(seed: Long, options: MusicOptions): PitchSet? {
    if (scales.isEmpty()) return null
    options.scale?.takeIf { it in scales }?.let { return it }
    if (options.alternateScale == null) return Rng(seed xor 0x6A09E667F3BCC909L).pick(scales)
    return when (this) {
        MusicPreset.NIGHT -> if (options.alternateScale) PitchSet.DORIAN else PitchSet.AEOLIAN
        MusicPreset.KALIMBA -> PitchSet.FLAT_SIXTH.takeIf { options.alternateScale }
        else -> null
    }
}
