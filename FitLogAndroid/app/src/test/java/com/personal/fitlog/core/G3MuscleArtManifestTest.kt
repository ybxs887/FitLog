package com.personal.fitlog.core

import com.personal.fitlog.core.muscle.MuscleArtItem
import com.personal.fitlog.core.muscle.MuscleArtManifest
import com.personal.fitlog.core.muscle.MuscleJsonParser
import com.personal.fitlog.core.muscle.MuscleTaxonomyData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** V2.15.0 (G3): art asset manifest contract & validation preparation (assets pending Google Flow). */
class G3MuscleArtManifestTest {
    private val taxonomy: MuscleTaxonomyData by lazy {
        MuscleJsonParser.parseTaxonomy(File("src/main/assets/muscle_taxonomy.json").readText(Charsets.UTF_8))
    }
    private val manifest: MuscleArtManifest by lazy {
        MuscleArtManifest.parse(File("src/main/assets/muscle_art_manifest.json").readText(Charsets.UTF_8))
    }
    private val shaA = "a".repeat(64)

    @Test
    fun bundledManifest_isPendingEmptyAndWellFormed() {
        assertEquals(MuscleArtManifest.SCHEMA, manifest.schema)
        assertEquals(1, manifest.version)
        assertEquals(MuscleArtManifest.STATUS_PENDING, manifest.status)
        assertTrue(manifest.items.isEmpty())
        assertEquals(emptyList<String>(), manifest.validate(taxonomy))
        assertEquals(0f, manifest.coverage(taxonomy), 0.0001f)
        assertEquals(taxonomy.artStatus, manifest.status) // taxonomy JSON and manifest stay in sync while pending
    }

    @Test
    fun namingAndCoverageScope_matchesPlanCounts() {
        assertEquals("tax_pec_major_clavicular_male_front.webp", MuscleArtManifest.expectedFile("pec_major_clavicular", "male", "front"))
        assertEquals("tax_chest_female_back.webp", MuscleArtManifest.expectedFile("chest", "female", "back"))
        // 81 surface nodes x 4 + 5 deep nodes x 2 (front only) = 334 node images; + 4 base silhouettes = 338 in task plan
        assertEquals(334, manifest.missingKeys(taxonomy).size)
        // 52 surface leaves x 4 + 5 deep x 2 = 218
        assertEquals(218, manifest.missingKeys(taxonomy, taxonomy.muscles.map { it.id }).size)
        assertEquals(92, manifest.missingKeys(taxonomy, taxonomy.groups.map { it.id }).size)
        assertEquals(24, manifest.missingKeys(taxonomy, taxonomy.regions.map { it.id }).size)
    }

    @Test
    fun validItemValidationAndCoverageProgress() {
        val item = MuscleArtItem(
            nodeId = "pec_major_clavicular", gender = "male", view = "front",
            file = "tax_pec_major_clavicular_male_front.webp", sha256 = shaA, reviewedBy = "reviewer", reviewedAt = "2027-01-03"
        )
        val m = manifest.copy(status = MuscleArtManifest.STATUS_PARTIAL, items = listOf(item, item.copy(gender = "female", file = MuscleArtManifest.expectedFile("pec_major_clavicular", "female", "front"))))
        assertEquals(emptyList<String>(), m.validate(taxonomy))
        assertEquals(332, m.missingKeys(taxonomy).size)
        // coverage counts fully covered nodes (all 4 gender/view images present); 2 of 4 is still incomplete
        assertEquals(0f, m.coverage(taxonomy, listOf("pec_major_clavicular")), 0.0001f)
        val allFour = m.copy(items = m.items + listOf(
            MuscleArtItem("pec_major_clavicular", "male", "back", MuscleArtManifest.expectedFile("pec_major_clavicular", "male", "back")),
            MuscleArtItem("pec_major_clavicular", "female", "back", MuscleArtManifest.expectedFile("pec_major_clavicular", "female", "back"))
        ))
        assertEquals(emptyList<String>(), allFour.validate(taxonomy))
        assertEquals(330, allFour.missingKeys(taxonomy).size)
        assertEquals(1f, allFour.coverage(taxonomy, listOf("pec_major_clavicular", "pec_major_sternocostal")).let { it * 2f }, 0.0001f) // 1 of 2 nodes fully covered -> 0.5
        assertEquals(0.5f, allFour.coverage(taxonomy, listOf("pec_major_clavicular", "pec_major_sternocostal")), 0.0001f)
        assertEquals(0f, m.coverage(taxonomy, listOf("pec_major_sternocostal")), 0.0001f)

        // a full manifest for every node passes validation and reaches 100% coverage
        val allItems = ArrayList<MuscleArtItem>()
        for (n in taxonomy.nodes) {
            for (g in MuscleArtManifest.GENDERS) {
                for (v in MuscleArtManifest.VIEWS) {
                    if (n.artRequirement.startsWith("deep_") && v == "back") continue
                    allItems += MuscleArtItem(n.id, g, v, MuscleArtManifest.expectedFile(n.id, g, v), shaA, "rev", "2027-01-03")
                }
            }
        }
        val complete = manifest.copy(status = MuscleArtManifest.STATUS_COMPLETE, items = allItems)
        assertEquals(emptyList<String>(), complete.validate(taxonomy))
        assertTrue(complete.missingKeys(taxonomy).isEmpty())
        assertEquals(1f, complete.coverage(taxonomy), 0.0001f)
        assertEquals(334, allItems.size)
    }

    @Test
    fun invalidManifestEntries_areReported() {
        // pending status cannot already carry generated items
        val pendingWithItem = manifest.copy(items = listOf(MuscleArtItem("chest", "male", "front", "tax_chest_male_front.webp")))
        assertTrue(pendingWithItem.validate(taxonomy).any { it.contains("pending manifest must not contain") })

        val bad = manifest.copy(
            status = MuscleArtManifest.STATUS_PARTIAL,
            items = listOf(
                MuscleArtItem("unknown_node", "male", "front", "tax_unknown_node_male_front.webp"),
                MuscleArtItem("chest", "other", "front", "tax_chest_other_front.webp"),
                MuscleArtItem("chest", "male", "side", "tax_chest_male_side.webp"),
                MuscleArtItem("chest", "male", "front", "wrong_name.webp"),
                MuscleArtItem("chest", "male", "front", "tax_chest_male_front.webp"),
                MuscleArtItem("chest", "male", "front", "tax_chest_male_front.webp"),
                MuscleArtItem("lats", "female", "back", "tax_lats_female_back.webp", sha256 = "xyz", reviewedBy = "rev", reviewedAt = "2027-01-03"),
                MuscleArtItem("gluteal", "female", "back", "tax_gluteal_female_back.webp", reviewedBy = "rev") // missing reviewedAt
            )
        )
        val errs = bad.validate(taxonomy)
        listOf(
            "unknown nodeId: unknown_node", "invalid gender: chest -> other", "invalid view: chest -> side",
            "file name mismatch: wrong_name.webp", "duplicate item: chest|male|front", "invalid sha256: lats",
            "reviewed item missing reviewedBy/reviewedAt: gluteal"
        ).forEach { e -> assertTrue("missing error [$e] in $errs", errs.any { it.contains(e) }) }
        assertTrue(bad.validate(taxonomy).none { it.contains("female|back") }) // lats item's name/gender/view itself is fine

        // deep nodes: only a single front-view deep diagram; back view on the body map is rejected
        val deepBack = manifest.copy(status = MuscleArtManifest.STATUS_PARTIAL, items = listOf(MuscleArtItem("supraspinatus", "male", "back", "tax_supraspinatus_male_back.webp")))
        assertTrue(deepBack.validate(taxonomy).any { it.contains("deep node only supports front deep diagram") })
        val deepFront = manifest.copy(status = MuscleArtManifest.STATUS_PARTIAL, items = listOf(MuscleArtItem("supraspinatus", "male", "front", "tax_supraspinatus_male_front.webp")))
        assertEquals(emptyList<String>(), deepFront.validate(taxonomy))
    }
}
