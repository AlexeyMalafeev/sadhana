package sadhana.core.plan

import sadhana.core.library.Library
import sadhana.core.model.Asana
import sadhana.core.model.Focus
import sadhana.core.model.Position
import sadhana.core.model.Role
import sadhana.core.model.Style
import sadhana.core.model.Target
import kotlin.math.pow
import kotlin.random.Random

/**
 * Builds random but structured practices.
 *
 * @param recent pose ids of the most recent sessions of the style being generated, newest first.
 *   Poses done recently are much less likely to be picked again, which is where day-to-day variety comes from.
 */
class Generator(
    private val prefs: Preferences = Preferences(),
    private val recent: List<Set<String>> = emptyList(),
    private val random: Random = Random.Default,
    private val library: List<Asana> = Library.all,
    private val learnedPoses: Set<String> = emptySet(),
) {
    private val byId = library.associateBy { it.id }
    private val startedRoles = mutableSetOf<Role>()

    fun generate(params: SessionParams): SessionPlan {
        if (params.freeSec > 0) return SessionPlan(params, params.focus, emptyList())
        startedRoles.clear()
        val focus = resolveFocus(params)
        val p = effective(params, focus)
        val roles = Templates.order(p.style)
        val counts = allocate(p, focus, roles)

        val used = mutableSetOf<String>()
        val picked = roles.associateWith { role -> pickGroups(role, counts[role] ?: 0, p, focus, used).toMutableList() }
        // A role can come up short (its poses were used elsewhere, or all need counterposes that
        // don't fit); hand the missing slots to other roles, favouring the heavier ones.
        var missing = p.poseCount - picked.values.sumOf { groups -> groups.sumOf { it.size } }
        val weights = Templates.weights(p.style, focus)
        while (missing > 0) {
            val extra = roles.sortedByDescending { weights[it] ?: 0.0 }.firstNotNullOfOrNull { role ->
                pickGroups(role, missing, p, focus, used, limit = 1).firstOrNull()?.let { role to it }
            } ?: break
            picked.getValue(extra.first) += extra.second
            missing -= extra.second.size
        }
        val items = mutableListOf<PlanItem>()
        for (role in roles) {
            for (group in picked.getValue(role).sortedWith(compareBy({ Templates.flowRank(it.first()) }, { it.first().order }))) {
                group.forEach { a -> items += PlanItem.Pose(a, role, Timing.holdFor(a, p.holdScale)) }
            }
        }
        if (!p.noMat && p.style == Style.HATHA && p.sunRounds > 0) {
            val afterWarmup = items.count { it is PlanItem.Pose && it.role == Role.WARMUP }
            items.add(afterWarmup, PlanItem.Sun(p.sunRounds, p.sunStepSec))
        }
        return SessionPlan(params, focus, items)
    }

    /** Extend the draft by one independent pose, preserving every existing group and edit. */
    fun addPose(plan: SessionPlan): SessionPlan? {
        val poses = plan.poses
        if (plan.free || poses.size >= plan.params.style.maxPoses) return null
        val p = effective(plan.params, plan.focus)
        val counts = poses.groupingBy { it.role }.eachCount()
        val used = poses.mapTo(mutableSetOf()) { it.asana.id }
        val options = Templates.order(p.style).filter { counts.getOrDefault(it, 0) < Templates.cap(it, p.focus) }
            .associateWith { role ->
                library.filter { a ->
                    a.style == p.style && role in a.roles && a.id !in used && allowed(a, p) &&
                        a.counter.isEmpty() && Library.preparations(a.id).isEmpty()
                }
            }.filterValues { it.isNotEmpty() }
        val missing = Templates.skeleton(p.style, plan.focus).toMutableList()
        poses.forEach { missing.remove(it.role) }
        val weights = Templates.weights(p.style, plan.focus)
        val role = missing.firstOrNull { it in options } ?: weighted(options.keys.map {
            it to weights.getValue(it) / (1.0 + counts.getOrDefault(it, 0)).pow(1.3)
        }) ?: return null
        val pool = options.getValue(role)
        val candidates = if (role == Role.WARMUP && role !in counts) {
            pool.filter { it.order <= Templates.STARTER_ORDER }.ifEmpty { pool }
        } else pool
        val pick = weighted(candidates.map { it to weight(it, plan.focus) }) ?: return null
        var index = 0
        while (index < plan.items.size) {
            val item = plan.items[index]
            if (item is PlanItem.Sun) {
                if (role == Role.WARMUP) break
            } else if (item is PlanItem.Pose) {
                if (item.role > role || (item.role == role &&
                    compareValuesBy(item.asana, pick, Templates::flowRank, Asana::order) > 0)) break
            }
            index = plan.removalGroup(index).last + 1
        }
        val items = plan.items.toMutableList()
        items.add(index, PlanItem.Pose(pick, role, Timing.holdFor(pick, p.holdScale)))
        return plan.copy(params = plan.params.copy(poseCount = poses.size + 1), items = items)
    }

    /** A random pose that can stand in for item [index], or null if nothing similar fits. */
    fun replace(plan: SessionPlan, index: Int): SessionPlan? {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return null
        val old = item.asana
        val pool = replacements(plan, index)
        val prev = (plan.items.getOrNull(index - 1) as? PlanItem.Pose)?.asana
        val weights = if (prev != null && old.id in prev.counter) {
            pool.map { it to 1.0 }
        } else {
            // Same role first (a backbend for a backbend); shared targets as a fallback.
            val similar = pool.filter { item.role in it.roles }
                .ifEmpty { pool.filter { a -> a.targets.count { it in old.targets } >= 2 } }
            similar.map { a ->
                val overlap = a.targets.count { it in old.targets }
                a to (1 + overlap) * (if (a.position == old.position) 2.0 else 1.0) * personal(a)
            }
        }
        return weighted(weights)?.let { withReplacement(plan, index, item, it) }
    }

    /** All eligible manual picks, including poses outside the slot's role. */
    fun replacements(plan: SessionPlan, index: Int): List<Asana> {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return emptyList()
        val p = effective(plan.params, plan.focus)
        val old = item.asana
        val prev = (plan.items.getOrNull(index - 1) as? PlanItem.Pose)?.asana
        val next = (plan.items.getOrNull(index + 1) as? PlanItem.Pose)?.asana
        val inPlan = plan.poses.map { it.asana.id }.toSet()

        val pool = if (prev != null && prev.counter.isNotEmpty()) {
            // A required counterpose may repeat elsewhere in the same practice.
            prev.counter.mapNotNull(byId::get)
        } else {
            library.filter { it.id !in inPlan && it.roles.isNotEmpty() }
        }
        return pool.filter { a ->
            a.id != old.id && a.style == p.style && allowed(a, p) &&
                (a.counter.isEmpty() || next?.id in a.counter) &&
                (Library.preparations(a.id).isEmpty() || prev?.let { Library.sourceId(it.id) } in Library.preparations(a.id)) &&
                (next == null || Library.preparations(next.id).isEmpty() || Library.sourceId(a.id) in Library.preparations(next.id))
        }
    }

    fun replace(plan: SessionPlan, index: Int, poseId: String): SessionPlan? {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return null
        val pose = replacements(plan, index).find { it.id == poseId } ?: return null
        return withReplacement(plan, index, item, pose)
    }

    private fun withReplacement(plan: SessionPlan, index: Int, item: PlanItem.Pose, pick: Asana): SessionPlan {
        val items = plan.items.toMutableList()
        items[index] = PlanItem.Pose(pick, item.role, Timing.holdFor(pick, plan.params.holdScale))
        return plan.copy(items = items)
    }

    private fun resolveFocus(p: SessionParams): Focus {
        if (p.focus != Focus.SURPRISE) return p.focus
        return Focus.forStyle(p.style).filter { it != Focus.SURPRISE && it != Focus.NO_MAT }.random(random)
    }

    /** Gentle practices stay at beginner level, whatever the difficulty setting. */
    private fun effective(p: SessionParams, focus: Focus) = if (focus == Focus.GENTLE) p.copy(maxLevel = minOf(p.maxLevel, 1)) else p

    private fun allowed(a: Asana, p: SessionParams): Boolean {
        if (p.noMat && a.position != Position.STANDING) return false
        val source = Library.sourceId(a.id)
        return a.level <= p.maxLevel && source !in prefs.excluded &&
            (source !in Library.optInPoses || source in learnedPoses)
    }

    fun standingCount(p: SessionParams) = library.count {
        it.style == Style.HATHA && it.position == Position.STANDING && it.roles.isNotEmpty() && allowed(it, p)
    }

    private fun available(role: Role, p: SessionParams) =
        library.count { it.style == p.style && role in it.roles && allowed(it, p) }

    private fun allocate(p: SessionParams, focus: Focus, roles: List<Role>): Map<Role, Int> {
        val cap = roles.associateWith { minOf(Templates.cap(it, p.focus), available(it, p)) }
        val counts = roles.associateWith { 0 }.toMutableMap()
        var left = p.poseCount
        for (role in Templates.skeleton(p.style, focus)) {
            if (left == 0) break
            if (counts.getValue(role) < cap.getValue(role)) { counts[role] = counts.getValue(role) + 1; left-- }
        }
        val weights = Templates.weights(p.style, focus)
        while (left > 0) {
            val options = roles.filter { counts.getValue(it) < cap.getValue(it) }
                .map { it to (weights[it] ?: 0.0) / (1.0 + counts.getValue(it)).pow(1.3) }
            val role = weighted(options) ?: break
            counts[role] = counts.getValue(role) + 1
            left--
        }
        return counts
    }

    /**
     * Picks [slots] poses for a role as groups: a pose plus, if it needs one, its counterpose
     * (which may have its own, e.g. Shoulderstand → Plough → Fish). Groups never exceed the slots.
     */
    private fun pickGroups(
        role: Role, slots: Int, p: SessionParams, focus: Focus, used: MutableSet<String>, limit: Int = Int.MAX_VALUE,
    ): List<List<Asana>> {
        val groups = mutableListOf<List<Asana>>()
        var left = slots
        while (left > 0 && groups.size < limit) {
            var options = library.filter { it.style == p.style && role in it.roles && it.id !in used && allowed(it, p) }
                .mapNotNull { a -> if (preparedGroup(a, left, p, used, dryRun = true) == null) null else a to weight(a, focus) }
            // Begin the practice gently: the first warm-up pose comes from the quiet ones.
            if (role == Role.WARMUP && groups.isEmpty() && role !in startedRoles) {
                options.filter { it.first.order <= Templates.STARTER_ORDER }.takeIf { it.isNotEmpty() }?.let { options = it }
                startedRoles += role
            }
            if (p.noMat && role == Role.STANDING && used.isEmpty()) {
                options = options.filter { it.first.order == 0 }.ifEmpty { options }
            }
            val lead = weighted(options) ?: break
            val group = preparedGroup(lead, left, p, used, dryRun = false)!!
            groups += group
            used += group.map { it.id }
            left -= group.size
        }
        return groups
    }

    /** [a] followed by its counterposes, fitting in [budget] slots; null if impossible. */
    private fun preparedGroup(a: Asana, slots: Int, p: SessionParams, used: Set<String>, dryRun: Boolean): List<Asana>? {
        val required = Library.preparations(a.id)
        if (required.isEmpty()) return chain(a, slots, p, dryRun)
        val options = library.filter { it.style == p.style && Library.sourceId(it.id) in required && it.id !in used && allowed(it, p) }
        if (options.isEmpty()) return null
        val tail = chain(a, slots - 1, p, dryRun) ?: return null
        return if (dryRun) tail else listOf(options.random(random)) + tail
    }

    private fun chain(a: Asana, budget: Int, p: SessionParams, dryRun: Boolean): List<Asana>? {
        if (budget < 1) return null
        if (a.counter.isEmpty()) return listOf(a)
        val options = a.counter.mapNotNull(byId::get).filter { it.style == p.style && allowed(it, p) }
            .mapNotNull { c -> chain(c, budget - 1, p, dryRun = true)?.let { c } }
        if (options.isEmpty()) return null
        if (dryRun) return listOf(a)
        // Prefer a longer chain only when there is room for it.
        val c = weighted(options.map { it to (if (it.counter.isEmpty()) 1.0 else 0.7) })!!
        return listOf(a) + chain(c, budget - 1, p, dryRun = false)!!
    }

    private fun weight(a: Asana, focus: Focus): Double {
        var w = 1.0
        if (focus.targets.isNotEmpty()) {
            w *= when {
                a.targets.first() in focus.targets -> 6.0
                a.targets.take(2).any { it in focus.targets } -> 4.0
                a.targets.any { it in focus.targets } -> 2.0
                else -> 1.0
            }
        }
        if (focus == Focus.DIGESTION && a.id in Templates.digestionPoses) w *= 6.0
        if (focus == Focus.GENTLE) {
            if (a.position == Position.STANDING) w *= 0.4
            if (a.targets.any { it == Target.LEGS || it == Target.CORE || it == Target.ARMS }) w *= 0.3
        }
        return w * personal(a)
    }

    /** Favourites up, recently practised poses down. */
    private fun personal(a: Asana): Double {
        var w = if (Library.sourceId(a.id) in prefs.favorites) 1.8 else 1.0
        val penalties = doubleArrayOf(0.12, 0.35, 0.65)
        recent.take(penalties.size).forEachIndexed { i, ids -> if (a.id in ids) w *= penalties[i] }
        return w
    }

    private fun <T> weighted(options: List<Pair<T, Double>>): T? {
        val total = options.sumOf { it.second }
        if (options.isEmpty() || total <= 0.0) return null
        var r = random.nextDouble() * total
        for ((v, w) in options) { r -= w; if (r <= 0) return v }
        return options.last().first
    }
}
