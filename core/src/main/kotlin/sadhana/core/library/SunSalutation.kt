package sadhana.core.library

/**
 * Surya Namaskara as taught in Swami Satyananda Saraswati's "Asana Pranayama Mudra Bandha":
 * twelve positions per half round, each with its breath. A full round is two halves,
 * leading with the right leg, then the left.
 */
object SunSalutation {
    data class Step(val name: String, val sanskrit: String, val breath: String, val cue: String, val image: String)

    private fun half(backLeg: String, forwardLeg: String): List<Step> = listOf(
        Step("Prayer pose", "Pranamasana", "Exhale", "Palms together. Breathe at your own pace and pause when needed.", "sun_1"),
        Step("Raised arms", "Hasta Uttanasana", "Inhale", "Raise the arms and arch back gently.", "sun_2"),
        Step("Hand to foot", "Padahastasana", "Exhale", "Fold forward, hands beside the feet.", "sun_3"),
        Step("Equestrian", "Ashwa Sanchalanasana", "Inhale", "Step the $backLeg leg back, knee down, look up.", "sun_4"),
        Step("Mountain", "Parvatasana", "Exhale", "Step back, hips high, heels down.", "sun_5"),
        Step("Eight-point salute", "Ashtanga Namaskara", "Pause if comfortable", "Lower knees, chest and chin. Breathe whenever you need to.", "sun_6"),
        Step("Cobra", "Bhujangasana", "Inhale", "Slide forward and lift the chest.", "sun_7"),
        Step("Mountain", "Parvatasana", "Exhale", "Hips high, heels down.", "sun_5"),
        Step("Equestrian", "Ashwa Sanchalanasana", "Inhale", "Bring the $forwardLeg foot forward between the hands.", "sun_4"),
        Step("Hand to foot", "Padahastasana", "Exhale", "Bring the feet together and fold.", "sun_3"),
        Step("Raised arms", "Hasta Uttanasana", "Inhale", "Rise up and arch back gently.", "sun_2"),
        Step("Prayer pose", "Pranamasana", "Exhale", "Palms together. Breathe at your own pace and pause when needed.", "sun_1"),
    )

    /** One full round: right leg leads, then left. */
    val round: List<Step> = half("right", "left") + half("left", "right")

    /** What the voice says for a step. */
    fun spoken(step: Step) = when (step.breath) {
        "Inhale", "Exhale" -> "${step.breath}. ${step.name}"
        else -> "${step.name}. Pause if comfortable"
    }
}
