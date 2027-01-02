package com.personal.fitlog.core.muscle

import com.personal.fitlog.model.LibraryExercise

/**
 * V2.15.0 (G3): muscle hierarchy taxonomy — region (部位) -> group (肌群) -> muscle/subhead (细分束).
 * Fine-grained nodes carry `legacySlugs` mapping back to the 21 body-map slugs, so coarse body-map rendering,
 * exercise weights and existing plans stay 100% compatible while the picker can drill into subheads.
 *
 * Term convention: "tax:<nodeId>" selects a taxonomy node at any level (region / group / muscle);
 * legacy terms (slug, "group:<legacyGroupId>") continue to work unchanged.
 */
data class MuscleTaxonomyNode(
    val id: String,
    val name: String,
    val latin: String,
    val english: String,
    val level: String, // region | group | muscle
    val parentId: String,
    val legacySlugs: List<String>,
    val aliases: List<String>,
    val artRequirement: String
)

data class MuscleTaxonomyData(
    val schema: String,
    val version: Int,
    val updatedAt: String,
    val reference: String,
    val artStatus: String,
    val nodes: List<MuscleTaxonomyNode>
) {
    companion object {
        const val LEVEL_REGION = "region"
        const val LEVEL_GROUP = "group"
        const val LEVEL_MUSCLE = "muscle"
        const val TAX_PREFIX = "tax:"
        val LEVELS = listOf(LEVEL_REGION, LEVEL_GROUP, LEVEL_MUSCLE)
    }

    val byId: Map<String, MuscleTaxonomyNode> = nodes.associateBy { it.id }
    // V2.19.0 perf: these are computed once instead of re-filtering all nodes on every getter call.
    val regions: List<MuscleTaxonomyNode> = nodes.filter { it.level == LEVEL_REGION }
    val groups: List<MuscleTaxonomyNode> = nodes.filter { it.level == LEVEL_GROUP }
    val muscles: List<MuscleTaxonomyNode> = nodes.filter { it.level == LEVEL_MUSCLE }

    private val childrenByParent: Map<String, List<MuscleTaxonomyNode>> by lazy { nodes.groupBy { it.parentId } }
    private val descendantsCache = java.util.concurrent.ConcurrentHashMap<String, List<MuscleTaxonomyNode>>()
    private val leavesCache = java.util.concurrent.ConcurrentHashMap<String, List<MuscleTaxonomyNode>>()
    private val legacySlugsCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    // Direct-tag coverage cached per library identity: previously hasDirectCoverage() rescanned the whole
    // 200+ exercise library for every (exercise x leaf) pair, turning one muscle-map tap into millions of checks.
    @Volatile private var coverageLibrary: List<LibraryExercise>? = null
    @Volatile private var coverageIds: Set<String> = emptySet()

    fun childrenOf(id: String): List<MuscleTaxonomyNode> = childrenByParent[id].orEmpty()

    /** All descendants (breadth-first, document order within each level), cycle-safe; cached per node. */
    fun descendantsOf(id: String): List<MuscleTaxonomyNode> = descendantsCache.getOrPut(id) {
        val out = ArrayList<MuscleTaxonomyNode>()
        val visited = hashSetOf(id)
        val queue = ArrayDeque<String>()
        queue.add(id)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (n in childrenByParent[cur].orEmpty()) {
                if (visited.add(n.id)) {
                    out.add(n)
                    queue.add(n.id)
                }
            }
        }
        out
    }

    /** Descendant muscle-level leaves of a node (cached). */
    private fun leavesOf(id: String): List<MuscleTaxonomyNode> = leavesCache.getOrPut(id) {
        descendantsOf(id).filter { it.level == LEVEL_MUSCLE }
    }

    private fun directCoverage(library: List<LibraryExercise>): Set<String> {
        if (coverageLibrary === library) return coverageIds
        val ids = HashSet<String>()
        for (n in muscles) {
            if (library.any { directTagMatch(n, it) }) ids.add(n.id)
        }
        coverageLibrary = library
        coverageIds = ids
        return ids
    }

    /** Root region -> ... -> node. Returns empty list for unknown id; stops on cycle. */
    fun pathOf(id: String): List<MuscleTaxonomyNode> {
        val out = ArrayList<MuscleTaxonomyNode>()
        val visited = hashSetOf<String>()
        var cur = byId[id]
        while (cur != null && visited.add(cur.id)) {
            out.add(cur)
            cur = if (cur.parentId.isBlank()) null else byId[cur.parentId]
        }
        out.reverse()
        return out
    }

    /** Legacy 21-slug set represented by a node (its own + all descendants' legacySlugs), deduped in canonical order. */
    fun legacySlugsOf(id: String): List<String> = legacySlugsCache.getOrPut(id) {
        val node = byId[id] ?: return@getOrPut emptyList()
        val out = LinkedHashSet<String>()
        out.addAll(node.legacySlugs)
        for (d in descendantsOf(id)) out.addAll(d.legacySlugs)
        out.toList()
    }

    /** Expand selection terms ("tax:<id>", legacy slug, "group:<legacyGroup>") into legacy slugs (taxonomy terms only). */
    fun expandTaxonomyTerm(term: String): List<String> =
        if (term.startsWith(TAX_PREFIX)) legacySlugsOf(term.removePrefix(TAX_PREFIX)) else emptyList()

    fun isTaxonomyTerm(term: String): Boolean = term.startsWith(TAX_PREFIX) && byId.containsKey(term.removePrefix(TAX_PREFIX))

    fun labelOfTerm(term: String): String? =
        if (term.startsWith(TAX_PREFIX)) byId[term.removePrefix(TAX_PREFIX)]?.name else null

    fun finestNodeForLegacySlug(slug: String): MuscleTaxonomyNode? =
        muscles.firstOrNull { slug in it.legacySlugs } ?: groups.firstOrNull { slug in it.legacySlugs }

    /** Search by Chinese name, Latin, English, alias or legacy slug. Region/group hits are returned before leaves. */
    fun search(query: String): List<MuscleTaxonomyNode> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val order = mapOf(LEVEL_REGION to 0, LEVEL_GROUP to 1, LEVEL_MUSCLE to 2)
        return nodes.filter { n ->
            n.name.lowercase().contains(q) || n.latin.lowercase().contains(q) || n.english.lowercase().contains(q) ||
                n.aliases.any { it.lowercase().contains(q) } || n.legacySlugs.any { it.lowercase() == q } || n.id.lowercase().contains(q)
        }.sortedWith(compareBy({ order[it.level] ?: 9 }, { it.name.length }))
    }

    /** Human-readable hierarchy validation errors; empty list means structurally valid & compatible with the 21-slug catalog. */
    fun validate(catalog: MuscleCatalogData? = null): List<String> {
        val errors = ArrayList<String>()
        val seen = HashMap<String, Int>()
        for (n in nodes) {
            if (seen.containsKey(n.id)) errors += "duplicate id: ${n.id}"
            seen[n.id] = (seen[n.id] ?: 0) + 1
            if (n.id.isBlank() || n.name.isBlank()) errors += "blank id/name: ${n.id}"
            if (n.level !in LEVELS) errors += "invalid level: ${n.id} -> ${n.level}"
        }
        for (n in nodes) {
            if (n.level == LEVEL_REGION) {
                if (n.parentId.isNotBlank()) errors += "region must be root: ${n.id}"
            } else {
                val parent = byId[n.parentId]
                if (parent == null) {
                    errors += "missing parent: ${n.id} -> ${n.parentId}"
                } else {
                    val expected = if (n.level == LEVEL_GROUP) LEVEL_REGION else LEVEL_GROUP
                    if (parent.level != expected) errors += "bad parent level: ${n.id} (${n.level}) under ${parent.level}"
                }
            }
            // Deep/not-on-body-map leaves (rotator cuff, pelvic floor) are explicitly marked deep_* and may have no 21-slot mapping.
            if (n.level == LEVEL_MUSCLE && n.legacySlugs.isEmpty() && !n.artRequirement.startsWith("deep_")) errors += "leaf missing legacySlugs: ${n.id}"
            if (n.parentId.isNotBlank() && pathOf(n.id).none { it.level == LEVEL_REGION }) errors += "not reachable from region: ${n.id}"
            if (catalog != null) {
                for (s in n.legacySlugs) if (s !in catalog.muscleBySlug) errors += "unknown legacy slug: ${n.id} -> $s"
            }
        }
        if (catalog != null) {
            val mapped = nodes.flatMap { it.legacySlugs }.toSet()
            val unmapped = catalog.muscles.map { it.slug }.filter { it !in mapped }
            if (unmapped.isNotEmpty()) errors += "legacy slugs not covered by taxonomy: $unmapped"
        }
        return errors
    }

    /**
     * Direct tag hit: node's own name/aliases (>=2 chars) appear in the exercise's muscles list or name.
     * E.g. "上胸" hits exercises tagged 上胸; "臀中肌" hits exercises tagged 臀中肌.
     */
    fun directTagMatch(node: MuscleTaxonomyNode, ex: LibraryExercise): Boolean {
        if (node.level != LEVEL_MUSCLE) return false
        val tags = (listOf(node.name) + node.aliases).filter { it.length >= 2 }
        if (tags.isEmpty()) return false
        val labels = ex.muscles.map { it.trim() }.filter { it.isNotEmpty() } + ex.name
        return tags.any { tag -> labels.any { lab -> lab.contains(tag) } }
    }

    /** True when any exercise in the library directly names this leaf or one of its aliases. */
    fun hasDirectCoverage(nodeId: String, library: List<LibraryExercise>): Boolean {
        val n = byId[nodeId] ?: return false
        if (n.level != LEVEL_MUSCLE) return false
        return nodeId in directCoverage(library)
    }

    /**
     * Fine selection match used by explorer filters:
     *  - region/group: any descendant leaf matches;
     *  - leaf with direct tag coverage in library: only direct-tagged exercises (e.g. 上胸 / 臀中肌 / 比目鱼肌);
     *  - leaf without direct tags in library: fall back to legacy-slot weights (e.g. 肱三头肌长头 -> 三头肌).
     * Returns 2 for direct precise hit, 1 for legacy fallback hit, 0 for no match.
     */
    fun matchScore(ex: LibraryExercise, catalog: MuscleCatalogData, nodeId: String, library: List<LibraryExercise>): Int {
        val node = byId[nodeId] ?: return 0
        if (node.level != LEVEL_MUSCLE) {
            // Group/region match is exactly the union of its descendant leaves (no extra legacy fallback):
            // e.g. 胸小肌 group = 2 tagged stretches, not all 33 chest exercises.
            val leaves = leavesOf(nodeId)
            var best = 0
            for (d in leaves) {
                val s = leafScore(ex, catalog, d, library)
                if (s > best) { best = s; if (best == 2) break }
            }
            if (best > 0) return best
            if (leaves.isNotEmpty()) return 0
            val w = catalog.infoForExercise(ex).weights
            return if (legacySlugsOf(nodeId).any { (w[it] ?: 0f) > 0f }) 1 else 0
        }
        return leafScore(ex, catalog, node, library)
    }

    private fun leafScore(ex: LibraryExercise, catalog: MuscleCatalogData, leaf: MuscleTaxonomyNode, library: List<LibraryExercise>): Int {
        if (directTagMatch(leaf, ex)) return 2
        if (leaf.id in directCoverage(library)) return 0
        val w = catalog.infoForExercise(ex).weights
        return if (legacySlugsOf(leaf.id).any { (w[it] ?: 0f) > 0f }) 1 else 0
    }
}
