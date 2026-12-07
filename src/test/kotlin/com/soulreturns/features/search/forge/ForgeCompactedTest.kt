package com.soulreturns.features.search.forge

import com.soulreturns.data.recipes.RecipeCatalogSnapshot
import com.soulreturns.data.recipes.RecipeIndex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Still to gather's rows (the form the recipes consume on top, lower forms in its fold) on the mock fixture (goal TITANIUM_DRILL_4). */
class ForgeCompactedTest {
    private val fixture: JsonObject = Json.parseToJsonElement(javaClass.getResource("/forge/mock-recipes.json")!!.readText()).jsonObject
    private val json = Json { ignoreUnknownKeys = true }
    private val index = RecipeIndex.of(json.decodeFromJsonElement(RecipeCatalogSnapshot.serializer(), fixture["catalog"]!!))
    private val book = ForgeRecipes(index, fixture["locks"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content })

    private fun owned(scenario: String): Map<String, Long> =
        fixture["scenarios"]!!.jsonObject[scenario]!!.jsonObject.mapValues { it.value.jsonPrimitive.long }

    private class Run(val agg: List<ForgeStep>, val rows: List<GatherRow>) {
        val steps = agg.associateBy { it.id }
        val byTop = rows.associateBy { it.top.id }
    }

    private fun run(have: Map<String, Long>): Run {
        val root = ForgeEngine.expand("TITANIUM_DRILL_4", book, { have[it] ?: 0L })
        val agg = ForgeEngine.aggregate(root)
        return Run(agg, ForgeCompacted.gatherRows(root, agg, book))
    }

    @Test
    fun theConsumedFormIsTheRowAndItsLowerFormsAreItsFoldClosestFirst() {
        val r = run(emptyMap())
        val diamond = r.byTop.getValue("ENCHANTED_DIAMOND_BLOCK")
        assertEquals(listOf("ENCHANTED_DIAMOND", "DIAMOND"), diamond.forms.map { it.step.id })
        assertEquals(listOf("ENCHANTED_DIAMOND_BLOCK", "ENCHANTED_DIAMOND"), diamond.forms.map { it.of })
        assertEquals(listOf("ENCHANTED_GOLD", "GOLD_INGOT"), r.byTop.getValue("ENCHANTED_GOLD_BLOCK").forms.map { it.step.id })
        assertEquals(listOf("MITHRIL_ORE"), r.byTop.getValue("ENCHANTED_MITHRIL").forms.map { it.step.id })
        assertEquals(listOf(160L), r.byTop.getValue("ENCHANTED_MITHRIL").forms.map { it.per })
        // Lower forms are not rows of their own.
        for (lower in listOf("DIAMOND", "ENCHANTED_DIAMOND", "GOLD_INGOT", "ENCHANTED_GOLD", "MITHRIL_ORE")) assertNull(r.byTop[lower], lower)
    }

    @Test
    fun baseMaterialsWithoutFormsStayRowsAndEveryRawMaterialIsReachable() {
        val r = run(emptyMap())
        val plain = r.rows.filter { it.forms.isEmpty() }
        assertTrue(plain.isNotEmpty())
        assertTrue(plain.all { it.top.kind == StepKind.BASE || it.top.kind == StepKind.COINS })
        // Every base material of the goal is a row or sits in a row's fold.
        val reached = r.rows.flatMap { listOf(it.top.id) + it.forms.map { f -> f.step.id } }.toSet()
        assertTrue(ForgeEngine.gather(r.agg).all { it.id in reached })
    }

    @Test
    fun forgeProcessesAreNeverForms() {
        val r = run(emptyMap())
        val all = r.rows.flatMap { it.forms }.map { it.step }
        assertTrue(all.all { it.kind == StepKind.CRAFT || it.kind == StepKind.BASE })
        for (forge in listOf("REFINED_MITHRIL", "REFINED_TITANIUM", "REFINED_DIAMOND")) {
            assertEquals(StepKind.FORGE, r.steps.getValue(forge).kind)
            assertFalse(all.any { it.id == forge })
            assertNull(r.byTop[forge])
        }
    }

    @Test
    fun foldNumbersAreTheTreeStepsNumbers() {
        val r = run(owned("mid"))
        val row = r.byTop.getValue("ENCHANTED_MITHRIL")
        val ench = row.top
        assertTrue(ench === r.steps.getValue("ENCHANTED_MITHRIL"))
        assertTrue(ench.use > 0)
        assertEquals(ench.need - ench.use, ench.missing)
        val ore = row.forms.single().step
        // Owned Enchanted Mithril is spent first: only what is still missing of it is crafted from ore (160 each).
        assertEquals(160 * ench.missing, ore.need)
        assertTrue(ore.need < run(emptyMap()).steps.getValue("MITHRIL_ORE").need)
    }

    @Test
    fun aCoveredRowIsNeverExpandedSoItHasNoFold() {
        // Folds start closed (the view's `ForgeSession.gatherOpen` default); a missing row with forms can be opened.
        assertTrue(run(emptyMap()).byTop.getValue("ENCHANTED_GOLD_BLOCK").forms.isNotEmpty())
        // Owning every Enchanted Iron Block covers the row: the tree never expands it, so it has no forms to open.
        val covered = run(mapOf("ENCHANTED_IRON_BLOCK" to 1000L))
        val iron = covered.byTop.getValue("ENCHANTED_IRON_BLOCK")
        assertEquals(0L, iron.top.missing)
        assertTrue(iron.forms.isEmpty())
        assertNull(covered.steps["IRON_INGOT"])
    }

    @Test
    fun theBarCountsLowerFormsInTheTopsUnits() {
        val need = run(emptyMap()).byTop.getValue("ENCHANTED_MITHRIL").top.need
        assertTrue(need >= 4)
        val row = run(mapOf("ENCHANTED_MITHRIL" to 1L, "MITHRIL_ORE" to 400L)).byTop.getValue("ENCHANTED_MITHRIL")
        assertEquals(1.0, row.found.getValue("ENCHANTED_MITHRIL"))
        assertEquals(2.5, row.found.getValue("MITHRIL_ORE"), 1e-9)
        assertEquals(2.5, row.lower, 1e-9)
        // Enough ore for every missing one fills the row, never more.
        val full = run(mapOf("ENCHANTED_MITHRIL" to 1L, "MITHRIL_ORE" to 160 * need * 2)).byTop.getValue("ENCHANTED_MITHRIL")
        assertEquals(need.toDouble(), full.found.values.sum(), 1e-9)
        // Two forms down: 160 × 160 Diamond make one Enchanted Diamond Block.
        val diamond = run(mapOf("DIAMOND" to 160L * 160)).byTop.getValue("ENCHANTED_DIAMOND_BLOCK")
        assertEquals(1.0, diamond.found.getValue("DIAMOND"), 1e-9)
        assertEquals(0.0, diamond.found.getValue("ENCHANTED_DIAMOND"), 1e-9)
    }
}
