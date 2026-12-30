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

data class ReplacementChoices(val similar: List<Asana>, val all: List<Asana>)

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

    fun generate(params: SessionParams): SessionPlan {
        if (params.freeSec > 0) return SessionPlan(params, params.focus, emptyList())
        val focus = resolveFocus(params)
        val p = effective(params, focus)
        val roles = Templates.order(p.style)
        val picked = pickGroups(p, focus, roles)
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
        val remaining = plan.params.style.maxPoses - plan.poseCount
        if (plan.free || remaining <= 0) return null
        val p = effective(plan.params, plan.focus)
        val counts = poses.groupingBy { it.role }.eachCount()
        val used = poses.mapTo(mutableSetOf()) { it.asana.id }
        val options = Templates.order(p.style).filter { counts.getOrDefault(it, 0) < Templates.cap(it, p.focus) }
            .associateWith { role ->
                library.filter { a ->
                    a.style == p.style && role in a.roles && a.id !in used && allowed(a, p) &&
                        a.poseCount <= remaining && a.counter.isEmpty() && Library.preparations(a.id).isEmpty()
                }
            }.filterValues { it.isNotEmpty() }
        val missing = Templates.skeleton(p.style, plan.focus).toMutableList()
        plan.items.forEachIndexed { i, item ->
            if (item is PlanItem.Pose && plan.removalGroup(i).first == i) missing.remove(item.role)
        }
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
        return plan.withItems(items)
    }

    /** A random pose that can stand in for item [index], or null if nothing similar fits. */
    fun replace(plan: SessionPlan, index: Int): SessionPlan? {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return null
        val old = item.asana
        val pool = replacements(plan, index).filter { it.poseCount == old.poseCount }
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
        val available = p.style.maxPoses - plan.poseCount + old.poseCount
        return pool.filter { a ->
            a.poseCount <= available && a.id != old.id && a.style == p.style && allowed(a, p) &&
                (a.counter.isEmpty() || next?.id in a.counter) &&
                (Library.preparations(a.id).isEmpty() || prev?.let { Library.sourceId(it.id) } in Library.preparations(a.id)) &&
                (next == null || Library.preparations(next.id).isEmpty() || Library.sourceId(a.id) in Library.preparations(next.id))
        }
    }

    /** The manual picker narrows the eligible list without changing what a person may choose. */
    fun replacementChoices(plan: SessionPlan, index: Int): ReplacementChoices {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return ReplacementChoices(emptyList(), emptyList())
        val all = replacements(plan, index).sortedBy { it.english }
        val block = all.filter { item.role in it.roles }
        val old = item.asana
        val main = old.targets.take(2)
        val similar = block.filter { a -> a.targets.take(2).any { it in main } }
            .ifEmpty { block.filter { a -> a.targets.any { it in old.targets } } }
            .sortedWith(compareByDescending<Asana> { it.targets.first() == old.targets.first() }
                .thenByDescending { it.position == old.position }
                .thenBy { it.english })
        return ReplacementChoices(similar, all)
    }

    fun replace(plan: SessionPlan, index: Int, poseId: String): SessionPlan? {
        val item = plan.items.getOrNull(index) as? PlanItem.Pose ?: return null
        val pose = replacements(plan, index).find { it.id == poseId } ?: return null
        return withReplacement(plan, index, item, pose)
    }

    private fun withReplacement(plan: SessionPlan, index: Int, item: PlanItem.Pose, pick: Asana): SessionPlan {
        val items = plan.items.toMutableList()
        items[index] = PlanItem.Pose(pick, item.role, Timing.holdFor(pick, plan.params.holdScale))
        return plan.withItems(items)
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

    fun standingCount(p: SessionParams) = library.filter {
        it.style == Style.HATHA && it.position == Position.STANDING && it.roles.isNotEmpty() && allowed(it, p)
    }.sumOf { it.poseCount }

    private class Group(val lead: Asana, val members: List<Asana>) {
        val count = members.sumOf { it.poseCount }
        val preparationAndLead = members.take(members.indexOf(lead) + 1)

        // Counterposes may repeat, leads and preparations may not.
        fun availableAfter(used: List<Asana>) = preparationAndLead.none { it in used }
    }

    /** Draw a whole group against the remaining holds, then perform the groups in block order. */
    private fun pickGroups(p: SessionParams, focus: Focus, roles: List<Role>): Map<Role, List<List<Asana>>> {
        val picked = roles.associateWith { mutableListOf<List<Asana>>() }
        val counts = roles.associateWith { 0 }.toMutableMap()
        val skeleton = Templates.skeleton(p.style, focus).toMutableList()
        val weights = Templates.weights(p.style, focus)
        var left = p.poseCount
        var groups = eligibleGroups(p)
        while (left > 0) {
            val options = fittingGroups(groups, left)
            if (options.isEmpty()) break
            val byRole = roles.associateWith { role ->
                val room = Templates.cap(role, focus) - counts.getValue(role)
                options.filter { role in it.lead.roles && it.members.size <= room }
            }.filterValues { it.isNotEmpty() }
            // As before, exceed a block cap only if no block has room for a remaining choice.
            val role = skeleton.firstOrNull { it in byRole } ?: weighted(byRole.keys.map {
                it to weights.getValue(it) / (1.0 + counts.getValue(it)).pow(1.3)
            }) ?: roles.filter { role -> options.any { role in it.lead.roles } }.maxBy { weights.getValue(it) }
            var pool = byRole[role] ?: options.filter { role in it.lead.roles }
            if (role == Role.WARMUP && counts.getValue(role) == 0) {
                pool = pool.filter { it.lead.order <= Templates.STARTER_ORDER }.ifEmpty { pool }
            }
            if (p.noMat && role == Role.STANDING && left == p.poseCount) {
                pool = pool.filter { it.lead.order == 0 }.ifEmpty { pool }
            }
            // Extra choices of preparation or counterpose must not increase the chance of the lead.
            val variants = pool.groupBy { it.lead }
            val lead = weighted(variants.keys.map { it to weight(it, focus) })!!
            val group = weighted(variants.getValue(lead).map {
                it to if (it.members.any { a -> a != lead && a.counter.isNotEmpty() }) 0.7 else 1.0
            })!!
            picked.getValue(role) += group.members
            counts[role] = counts.getValue(role) + group.members.size
            skeleton.remove(role)
            left -= group.count
            groups = groups.filter { it.availableAfter(group.members) }
        }
        return picked
    }

    /** Avoid stranding the last hold when blocks or transfers leave very few choices. */
    private fun fittingGroups(groups: List<Group>, left: Int): List<Group> {
        val fitting = groups.filter { it.count <= left }
        // With enough independent singles any draw can be completed.
        if (fitting.count { it.count == 1 } >= left) return fitting
        val byTotal = fitting.groupBy { group ->
            val rest = fitting.filter { it.availableAfter(group.members) }
            group.count + fillable(rest, left - group.count)
        }
        return byTotal.maxByOrNull { it.key }?.value.orEmpty()
    }

    /** Singles and pairs fill any size up to their total, except odd sizes with pairs alone.
     * Only linked groups need a choice between taking the group and leaving its members free. */
    private fun fillable(groups: List<Group>, limit: Int): Int {
        if (limit == 0) return 0
        val independent = groups.filter { it.members.size == 1 }
        val capacity = independent.sumOf { it.count }
        val best = minOf(capacity, if (independent.any { it.count == 1 }) limit else limit - limit % 2)
        if (best == limit) return best
        val group = groups.firstOrNull { it.members.size > 1 && it.count <= limit } ?: return best
        // A future counterpose may still be drawn independently before its group.
        val others = groups.filter { it.availableAfter(group.preparationAndLead) }
        val with = group.count + fillable(others, limit - group.count)
        return if (with == limit) with else maxOf(with, fillable(groups - group, limit))
    }

    /** All legal choices, including each possible preparation and counterpose chain. */
    private fun eligibleGroups(p: SessionParams): List<Group> {
        val eligible = library.filter { it.style == p.style && allowed(it, p) }
        fun chains(a: Asana): List<List<Asana>> {
            if (a.counter.isEmpty()) return listOf(listOf(a))
            return a.counter.mapNotNull(byId::get).filter { it in eligible }
                .flatMap { c -> chains(c).map { listOf(a) + it } }
        }
        return eligible.filter { it.roles.isNotEmpty() }.flatMap { lead ->
            val required = Library.preparations(lead.id)
            val tails = chains(lead)
            if (required.isEmpty()) tails.map { Group(lead, it) }
            else eligible.filter { Library.sourceId(it.id) in required }.flatMap { prep ->
                tails.map { Group(lead, listOf(prep) + it) }
            }
        }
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
