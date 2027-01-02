package com.personal.fitlog.core

import com.personal.fitlog.core.muscle.MuscleCatalogData
import com.personal.fitlog.core.muscle.MuscleJsonParser
import com.personal.fitlog.core.muscle.MuscleTaxonomyData
import com.personal.fitlog.core.muscle.MuscleSessionBuilder
import com.personal.fitlog.core.muscle.MuscleTaxonomyNode
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.LibraryExercise
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** V2.15.0 (G3): muscle hierarchy taxonomy (region -> group -> muscle/subhead) data model & compatibility tests. */
class G3MuscleTaxonomyTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val catalog: MuscleCatalogData by lazy {
        MuscleJsonParser.parseCatalog(File("src/main/assets/muscle_catalog.json").readText(Charsets.UTF_8))
    }
    private val taxonomy: MuscleTaxonomyData by lazy {
        MuscleJsonParser.parseTaxonomy(File("src/main/assets/muscle_taxonomy.json").readText(Charsets.UTF_8))
    }
    private val library: List<LibraryExercise> by lazy {
        json.decodeFromString(ListSerializer(LibraryExercise.serializer()), File("src/main/assets/exercises.json").readText(Charsets.UTF_8))
    }

    @Test
    fun taxonomy_loadsValidatesStructure_andCoversAll21LegacySlugs() {
        assertEquals("fitlog.muscle.taxonomy/v1", taxonomy.schema)
        assertEquals(1, taxonomy.version)
        assertTrue(taxonomy.reference.isNotBlank())
        assertTrue(taxonomy.artStatus.contains("pending"))
        assertEquals(6, taxonomy.regions.size)
        assertEquals(23, taxonomy.groups.size)
        assertEquals(57, taxonomy.muscles.size)
        assertEquals(86, taxonomy.nodes.size)
        assertEquals(emptyList<String>(), taxonomy.validate(catalog))

        // every node has art requirement metadata and a resolvable root -> node path
        for (n in taxonomy.nodes) {
            assertTrue("missing artRequirement: ${n.id}", n.artRequirement.isNotBlank())
            val path = taxonomy.pathOf(n.id)
            assertTrue("empty path: ${n.id}", path.isNotEmpty())
            assertEquals(MuscleTaxonomyData.LEVEL_REGION, path.first().level)
            assertEquals(n.id, path.last().id)
            assertEquals(if (n.level == "region") 1 else if (n.level == "group") 2 else 3, path.size)
            assertTrue("missing english: ${n.id}", n.english.isNotBlank())
            if (n.level == "muscle") assertTrue("missing latin: ${n.id}", n.latin.isNotBlank())
        }
        // legacy 21 slugs all covered and resolvable
        for (m in catalog.muscles) {
            assertNotNull("legacy slug not mapped: ${m.slug}", taxonomy.finestNodeForLegacySlug(m.slug))
            assertTrue(taxonomy.finestNodeForLegacySlug(m.slug)!!.legacySlugs.contains(m.slug))
        }
        // every region has groups, every group has muscle leaves; no duplicate sibling names
        for (r in taxonomy.regions) {
            val gs = taxonomy.childrenOf(r.id)
            val expectedGroups = mapOf("chest" to 3, "back" to 4, "shoulders" to 2, "arms" to 4, "core" to 3, "legs" to 7)
            assertEquals(expectedGroups.getValue(r.id), gs.size)
            assertTrue(gs.all { it.level == "group" })
            for (g in gs) {
                val ms = taxonomy.childrenOf(g.id)
                assertTrue("group without leaves: ${g.id}", ms.isNotEmpty())
                assertTrue(ms.all { it.level == "muscle" })
                assertEquals(ms.size, ms.map { it.name }.distinct().size)
            }
        }
    }

    @Test
    fun taxonomy_pathsAndTermExpansion_supportCoarseAndFineSelection() {
        assertEquals(
            listOf("chest", "group_chest_pec_major", "pec_major_clavicular"),
            taxonomy.pathOf("pec_major_clavicular").map { it.id }
        )
        assertEquals(setOf("group_shoulders_deltoid", "group_shoulders_rotator"), taxonomy.childrenOf("shoulders").map { it.id }.toSet())

        // taxonomy region expands to every legacy slug beneath it (including serratus for chest)
        assertEquals(setOf("chest", "serratus"), taxonomy.legacySlugsOf("chest").toSet())
        assertEquals(setOf("front-delts", "side-delts", "rear-delts"), taxonomy.legacySlugsOf("group_shoulders_deltoid").toSet())
        assertEquals(setOf("quadriceps"), taxonomy.legacySlugsOf("vastus_medialis").toSet())

        // catalog shownMuscles/termLabel accept "tax:" terms while legacy terms stay unchanged
        assertEquals(listOf("chest"), catalog.shownMuscles(listOf("chest")))
        assertEquals(listOf("front-delts", "side-delts", "rear-delts"), catalog.shownMuscles(listOf("group:shoulders")))
        assertEquals(listOf("chest", "serratus"), catalog.shownMuscles(listOf("tax:chest"), taxonomy))
        assertEquals(listOf("front-delts", "side-delts", "rear-delts"), catalog.shownMuscles(listOf("tax:group_shoulders_deltoid"), taxonomy))
        assertEquals("胸大肌上束", catalog.termLabel("tax:pec_major_clavicular", taxonomy))
        assertEquals("胸大肌", catalog.termLabel("chest", taxonomy))
        assertTrue(catalog.expandTerms(listOf("tax:pec_major_clavicular", "group:arms"), taxonomy).containsAll(listOf("chest", "biceps", "triceps", "forearm")))

        // search by Chinese alias / English / Latin / legacy slug
        assertTrue(taxonomy.search("上胸").any { it.id == "pec_major_clavicular" })
        assertTrue(taxonomy.search("gluteus medius").any { it.id == "gluteus_medius" })
        assertTrue(taxonomy.search("biceps femoris").any { it.id == "biceps_femoris" })
        assertTrue(taxonomy.search("lats").any { it.level == "group" && it.id == "group_back_lats" } || taxonomy.search("lats").any { it.legacySlugs.contains("lats") })
        assertTrue(taxonomy.search("不存在的肌肉XYZ").isEmpty())
    }

    @Test
    fun taxonomy_fineSelectionMatchesExercisesPreciselyOrFallsBackToLegacySlot() {
        // 1) leaf with direct library tags: 上胸 -> only exercises explicitly tagged 上胸 (6)
        val clav = "pec_major_clavicular"
        assertTrue(taxonomy.hasDirectCoverage(clav, library))
        val clavHits = library.filter { taxonomy.matchScore(it, catalog, clav, library) > 0 }
        assertTrue("expected >= 5 upper-chest exercises, got ${clavHits.size}", clavHits.size >= 5)
        assertTrue(clavHits.all { taxonomy.matchScore(it, catalog, clav, library) == 2 })
        assertTrue(clavHits.all { ex -> (ex.muscles + ex.name).any { it.contains("上胸") } })

        // 2) another directly tagged leaf: 臀中肌
        val gmed = "gluteus_medius"
        assertTrue(taxonomy.hasDirectCoverage(gmed, library))
        val gmedHits = library.filter { taxonomy.matchScore(it, catalog, gmed, library) > 0 }
        assertTrue(gmedHits.isNotEmpty())
        assertTrue(gmedHits.all { ex -> ex.muscles.any { it.contains("臀中肌") } })

        // 3) leaf without direct tags: 肱三头肌长头 falls back to legacy triceps weights
        val tricepsLong = "triceps_long"
        assertFalse(taxonomy.hasDirectCoverage(tricepsLong, library))
        val fallbackHits = library.filter { taxonomy.matchScore(it, catalog, tricepsLong, library) > 0 }
        val legacyTricepsHits = library.filter { (catalog.infoForExercise(it).weights["triceps"] ?: 0f) > 0f }
        assertTrue(legacyTricepsHits.isNotEmpty())
        assertEquals(legacyTricepsHits.map { it.id }.toSet(), fallbackHits.map { it.id }.toSet())
        assertTrue(fallbackHits.all { taxonomy.matchScore(it, catalog, tricepsLong, library) == 1 })

        // 3b) group count must be the union of its leaves, not a legacy fallback:
        // 胸小肌 group only matches its 2 directly-tagged stretches; 前锯肌 has no library/legacy hits.
        val pecMinorGroupHits = library.filter { taxonomy.matchScore(it, catalog, "group_chest_pec_minor", library) > 0 }
        assertEquals(2, pecMinorGroupHits.size)
        assertTrue(pecMinorGroupHits.all { ex -> ex.muscles.any { it.contains("胸小肌") } && taxonomy.matchScore(ex, catalog, "pectoralis_minor", library) == 2 })
        assertTrue(library.none { taxonomy.matchScore(it, catalog, "group_chest_serratus", library) > 0 })

        // 4) group & region are the union of descendant leaf matches (still legacy-compatible for coarse usage)
        val groupHits = library.filter { taxonomy.matchScore(it, catalog, "group_chest_pec_major", library) > 0 }
        assertTrue(groupHits.any { ex -> ex.muscles.any { it.contains("上胸") } })
        assertTrue(groupHits.any { ex -> ex.muscles.any { it == "胸大肌" } })
        val regionHits = library.filter { taxonomy.matchScore(it, catalog, "chest", library) > 0 }
        assertTrue(regionHits.size >= groupHits.size)
        assertTrue(regionHits.all { ex -> catalog.infoForExercise(ex).weights.keys.any { it == "chest" || it == "serratus" } })
        // deep/not-on-body-map leaves (rotator cuff, pelvic floor) are explicitly marked deep_* and allowed to have no legacy slot
        val deepLeaves = taxonomy.muscles.filter { it.legacySlugs.isEmpty() }
        assertEquals(5, deepLeaves.size)
        assertTrue(deepLeaves.all { it.artRequirement.startsWith("deep_") })
        assertEquals(emptyList<String>(), taxonomy.validate(catalog))

        // 5) unknown node id never matches
        assertEquals(0, taxonomy.matchScore(library.first(), catalog, "nope", library))
    }

    @Test
    fun taxonomy_invalidStructure_isRejectedByValidate() {
        val base = taxonomy.nodes
        fun with(extra: List<MuscleTaxonomyNode>) = taxonomy.copy(nodes = base + extra)
        val badLevel = MuscleTaxonomyNode("x_bad_parent", "错父级", "", "Bad", "muscle", "chest", listOf("chest"), emptyList(), "t")
        val badLeaf = MuscleTaxonomyNode("x_no_legacy", "无映射", "", "No legacy", "muscle", "group_chest_serratus", emptyList(), emptyList(), "t")
        val unknownSlug = MuscleTaxonomyNode("x_slug", "未知映射", "", "Unknown slug", "muscle", "group_chest_serratus", listOf("not-a-slug"), emptyList(), "t")
        val orphan = MuscleTaxonomyNode("x_orphan", "孤儿", "", "Orphan", "group", "no_such_parent", emptyList(), emptyList(), "t")
        val dup = MuscleTaxonomyNode("chest", "重复", "", "Dup", "region", "", emptyList(), emptyList(), "t")
        val nodeErrors = with(listOf(badLevel, badLeaf, unknownSlug, orphan, dup)).validate(catalog)
        assertTrue(nodeErrors.any { it.contains("duplicate id: chest") })
        assertTrue(nodeErrors.any { it.contains("bad parent level: x_bad_parent") })
        assertTrue(nodeErrors.any { it.contains("leaf missing legacySlugs: x_no_legacy") })
        assertTrue(nodeErrors.any { it.contains("unknown legacy slug: x_slug") })
        assertTrue(nodeErrors.any { it.contains("missing parent: x_orphan") })
        // covering check: removing every node that maps serratus leaves an uncovered legacy slug
        val noSerratus = taxonomy.copy(nodes = base.filter { "serratus" !in it.legacySlugs })
        val coverErrors = noSerratus.validate(catalog)
        assertTrue(coverErrors.any { it.contains("serratus") })
    }

    @Test
    fun sessionBuilder_acceptsTaxonomyTerms_andFineLeafRestrictsToDirectMatches() {
        val state = AppState(history = emptyList())
        // fine leaf 上胸: session picks must all be direct-tagged 上胸 exercises (not generic chest work)
        val upper = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("tax:pec_major_clavicular"), minutes = 40, seed = 7, taxonomy = taxonomy)
        assertTrue("upper-chest session should have picks", upper.picks.isNotEmpty())
        assertTrue("taxonomy terms should produce legacy main slugs", upper.allMainSlugsIn(listOf("chest")))
        upper.picks.forEach { p ->
            assertEquals("strength", p.exercise.trainingType)
            assertEquals(2, taxonomy.matchScore(p.exercise, catalog, "pec_major_clavicular", library))
        }
        // determinism with taxonomy terms
        val upper2 = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("tax:pec_major_clavicular"), minutes = 40, seed = 7, taxonomy = taxonomy)
        assertEquals(upper.picks.map { it.exercise.id }, upper2.picks.map { it.exercise.id })

        // coarse region tax:chest expands to the same legacy slot set as group:chest and stays deterministic
        val taxRegion = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("tax:chest"), minutes = 40, seed = 7, taxonomy = taxonomy)
        val taxRegion2 = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("tax:chest"), minutes = 40, seed = 7, taxonomy = taxonomy)
        val legacyGroup = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("group:chest"), minutes = 40, seed = 7)
        assertTrue(taxRegion.picks.isNotEmpty())
        assertTrue(taxRegion.picks.all { p -> p.mainSlugs.all { it == "chest" || it == "serratus" } })
        assertEquals(taxRegion.picks.map { it.exercise.id }, taxRegion2.picks.map { it.exercise.id })
        assertTrue("legacy group selection should stay non-empty", legacyGroup.picks.isNotEmpty())
        assertTrue("tax:chest must only pick chest/serratus-primary lifts", legacyGroup.picks.all { p -> p.mainSlugs.all { it == "chest" || it == "serratus" } || p.mainSlugs.isEmpty() })

        // fallback leaf 三头长头 still plans using legacy triceps weights
        val longHead = MuscleSessionBuilder.buildSession(state, catalog, library, listOf("tax:triceps_long"), minutes = 20, seed = 3, taxonomy = taxonomy)
        assertTrue(longHead.picks.isNotEmpty())
        assertTrue(longHead.picks.all { it.exercise.trainingType == "strength" })
        assertTrue(longHead.picks.all { p -> (catalog.infoForExercise(p.exercise).weights["triceps"] ?: 0f) > 0f })
    }

    private fun MuscleSessionBuilder.BuiltSession.allMainSlugsIn(allowed: List<String>): Boolean =
        picks.all { p -> p.mainSlugs.all { it in allowed } }

    /**
     * V2.19.0 perf regression guard for the "tap muscle map freezes" bug:
     *  - all-node counts (86 taxonomy nodes x library) used to trigger millions of directTagMatch checks
     *    because direct coverage rescanned the whole library for every (exercise x leaf) pair.
     *  - with cached descendants / legacy slugs / direct-coverage index, both the initial counts and a
     *    single selection (matchScore across the library) must finish well under a second on the JVM.
     */
    @Test
    fun taxonomy_matchingIsIndexed_fastCountsAndFastSelection() {
        // warm-up + JIT
        taxonomy.matchScore(library.first(), catalog, "chest", library)
        val tCounts0 = System.nanoTime()
        val counts = HashMap<String, Int>()
        for (n in taxonomy.nodes) counts[n.id] = library.count { ex -> taxonomy.matchScore(ex, catalog, n.id, library) > 0 }
        val countsMs = (System.nanoTime() - tCounts0) / 1_000_000
        assertTrue("all-node counts took ${countsMs}ms (expected < 1500ms)", countsMs < 1500)
        assertTrue("chest count should be positive", (counts["chest"] ?: 0) > 0)
        assertTrue("region count must be >= any child group count", (counts["chest"] ?: 0) >= (counts["group_chest_pec_major"] ?: 0))

        val tSel0 = System.nanoTime()
        var hits = 0
        for (i in 0 until 20) {
            hits = library.count { ex -> taxonomy.matchScore(ex, catalog, "chest", library) > 0 }
            library.count { ex -> taxonomy.matchScore(ex, catalog, "group_chest_pec_major", library) > 0 }
            library.count { ex -> taxonomy.matchScore(ex, catalog, "pec_major_clavicular", library) > 0 }
        }
        val selMs = (System.nanoTime() - tSel0) / 1_000_000
        assertTrue("20 selection rounds took ${selMs}ms (expected < 1500ms)", selMs < 1500)
        assertEquals(counts["chest"], hits)

        // matching must stay correct after the coverage cache is built for another (equal but distinct) library instance
        val otherList = library.toList()
        assertEquals(counts["chest"], otherList.count { ex -> taxonomy.matchScore(ex, catalog, "chest", otherList) > 0 })
        // cached collections must not leak mutable state to callers
        assertTrue(taxonomy.legacySlugsOf("chest").toSet() == setOf("chest", "serratus"))
        assertTrue(taxonomy.childrenOf("chest").all { it.parentId == "chest" })
    }
}
