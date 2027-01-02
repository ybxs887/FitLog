package com.personal.fitlog.core.muscle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * V2.15.0 (G3): art asset manifest for taxonomy illustrations (Google Flow output).
 * Preparing the contract & validation now lets generated assets drop in without touching app logic.
 * Manifest stays empty while artStatus = pending_google_flow_generation (Flow automation paused).
 */
@Serializable
data class MuscleArtItem(
    val nodeId: String = "",
    val gender: String = "", // male | female
    val view: String = "", // front | back
    val file: String = "", // assets/muscles/<file>
    val sha256: String = "",
    val reviewedBy: String = "",
    val reviewedAt: String = ""
)

@Serializable
data class MuscleArtManifest(
    val schema: String = SCHEMA,
    val version: Int = 1,
    val status: String = STATUS_PENDING,
    val updatedAt: String = "",
    val naming: String = NAMING,
    val items: List<MuscleArtItem> = emptyList()
) {
    companion object {
        const val SCHEMA = "fitlog.muscle.art.manifest/v1"
        const val STATUS_PENDING = "pending_google_flow_generation"
        const val STATUS_PARTIAL = "partial_generation"
        const val STATUS_COMPLETE = "complete"
        const val NAMING = "tax_<nodeId>_<male|female>_<front|back>.webp"
        val GENDERS = listOf("male", "female")
        val VIEWS = listOf("front", "back")
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val SHA256_RE = Regex("^[0-9a-f]{64}$")

        fun parse(text: String): MuscleArtManifest = json.decodeFromString(serializer(), text)

        fun expectedFile(nodeId: String, gender: String, view: String): String = "tax_${nodeId}_${gender}_${view}.webp"

        private fun key(nodeId: String, gender: String, view: String): String = "$nodeId|$gender|$view"
    }

    fun keyOf(item: MuscleArtItem): String = "${item.nodeId}|${item.gender}|${item.view}"

    /** Metadata-level validation against the taxonomy. Empty list = valid (does NOT check file existence on disk). */
    fun validate(taxonomy: MuscleTaxonomyData): List<String> {
        val errors = ArrayList<String>()
        if (schema != SCHEMA) errors += "schema mismatch: $schema"
        if (version < 1) errors += "version must be >= 1"
        if (status !in setOf(STATUS_PENDING, STATUS_PARTIAL, STATUS_COMPLETE)) errors += "unknown status: $status"
        if (status == STATUS_PENDING && items.isNotEmpty()) errors += "pending manifest must not contain generated items"
        val seen = HashMap<String, Int>()
        for (it in items) {
            val node = taxonomy.byId[it.nodeId]
            if (node == null) {
                errors += "unknown nodeId: ${it.nodeId}"
            } else if (node.artRequirement.startsWith("deep_") && it.view != "front") {
                // deep structures are not body-surface rendered; only a single front-view deep diagram may be supplied
                errors += "deep node only supports front deep diagram: ${it.nodeId}"
            }
            if (it.gender !in GENDERS) errors += "invalid gender: ${it.nodeId} -> ${it.gender}"
            if (it.view !in VIEWS) errors += "invalid view: ${it.nodeId} -> ${it.view}"
            if (it.gender in GENDERS && it.view in VIEWS) {
                val expected = expectedFile(it.nodeId, it.gender, it.view)
                if (it.file != expected) errors += "file name mismatch: ${it.file} (expected $expected)"
                val k = keyOf(it)
                seen[k] = (seen[k] ?: 0) + 1
                if (seen[k] == 2) errors += "duplicate item: $k"
            }
            if (it.sha256.isNotBlank() && !SHA256_RE.matches(it.sha256)) errors += "invalid sha256: ${it.nodeId}"
            if (it.statusIsReviewed() && (it.reviewedBy.isBlank() || it.reviewedAt.isBlank())) {
                errors += "reviewed item missing reviewedBy/reviewedAt: ${it.nodeId}"
            }
        }
        return errors
    }

    private fun MuscleArtItem.statusIsReviewed(): Boolean = sha256.isNotBlank() || reviewedBy.isNotBlank() || reviewedAt.isNotBlank()

    /** Node/gender/view keys still missing from the manifest for the requested scope. */
    fun missingKeys(
        taxonomy: MuscleTaxonomyData,
        nodeIds: Collection<String> = taxonomy.nodes.map { it.id },
        genders: List<String> = GENDERS,
        views: List<String> = VIEWS
    ): List<String> {
        val have = items.map { keyOf(it) }.toSet()
        val out = ArrayList<String>()
        for (id in nodeIds) {
            val node = taxonomy.byId[id] ?: continue
            for (g in genders) {
                for (v in views) {
                    if (node.artRequirement.startsWith("deep_") && v == "back") continue // deep diagram is single-sided
                    val k = key(id, g, v)
                    if (k !in have) out += k
                }
            }
        }
        return out
    }

    fun coverage(taxonomy: MuscleTaxonomyData, nodeIds: Collection<String> = taxonomy.nodes.map { it.id }): Float {
        val expected = missingKeys(taxonomy, nodeIds).size
        if (expected == 0) return 1f
        val have = items.map { keyOf(it) }.toSet()
        val covered = nodeIds.count { id ->
            val node = taxonomy.byId[id] ?: return@count false
            var total = 0
            var hit = 0
            for (g in GENDERS) for (v in VIEWS) {
                if (node.artRequirement.startsWith("deep_") && v == "back") continue
                total++
                if (key(id, g, v) in have) hit++
            }
            total > 0 && hit == total
        }
        return covered.toFloat() / nodeIds.count { taxonomy.byId.containsKey(it) }.coerceAtLeast(1).toFloat()
    }
}
