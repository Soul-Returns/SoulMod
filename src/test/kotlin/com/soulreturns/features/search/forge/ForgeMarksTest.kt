package com.soulreturns.features.search.forge

import com.soulreturns.data.recipes.RecipeCatalogSnapshot
import com.soulreturns.data.recipes.RecipeIndex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The player's "done" marks (approved mock `mocks/forge-planner/`, design A) on the Sapphire-Polished Drill Engine
 * of fixture `forge/mock-recipes.json`, with the mock's owned counts. Its three scenes: nothing marked; the Ruby
 * engine + 2 Drill Motors marked; Soul later finds 4 Drill Motors (and 2 Sapphire Crystals are marked).
 */
class ForgeMarksTest {
    private val fixture: JsonObject = Json.parseToJsonElement(javaClass.getResource("/forge/mock-recipes.json")!!.readText()).jsonObject
    private val json = Json { ignoreUnknownKeys = true }
    private val index = RecipeIndex.of(json.decodeFromJsonElement(RecipeCatalogSnapshot.serializer(), fixture["catalog"]!!))
    private val book = ForgeRecipes(index, fixture["locks"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content })
    private val goal = "SAPPHIRE_POLISHED_DRILL_ENGINE"

    /** The mock's owned counts (`GATHER` / `tree` in mock.js). */
    private val owned = mapOf(
        "PRECURSOR_APPARATUS" to 3L, "REFINED_TITANIUM" to 3L, "PERFECT_SAPPHIRE_GEM" to 1L, "PLASMA" to 16L,
        "ENCHANTED_GOLD_BLOCK" to 2L, "ENCHANTED_GOLD" to 121L, "GOLD_INGOT" to 230L, "ENCHANTED_MITHRIL" to 7866L, "MITHRIL_ORE" to 5264L,
        "FLAWLESS_SAPPHIRE_GEM" to 6L, "FINE_SAPPHIRE_GEM" to 40L, "FLAWED_SAPPHIRE_GEM" to 2310L,
        "TREASURITE" to 32L, "GLACITE_JEWEL" to 41L, "ENCHANTED_IRON_BLOCK" to 24L, "ENCHANTED_IRON" to 310L,
    )
    private val marked = mapOf("RUBY_POLISHED_DRILL_ENGINE" to 1L, "DRILL_ENGINE" to 2L)

    private class Run(val root: ForgeNode, val agg: List<ForgeStep>, val gather: List<GatherRow>) {
        val steps = agg.associateBy { it.id }
        val rows = gather.associateBy { it.top.id }
        fun top(id: String) = root.children.first { it.id == id }
    }

    private fun run(have: Map<String, Long>, marks: Map<String, Long> = emptyMap(), id: String = goal): Run {
        val root = ForgeEngine.expand(id, book, { have[it] ?: 0L }) { marks[it] ?: 0L }
        val agg = ForgeEngine.aggregate(root)
        return Run(root, agg, ForgeCompacted.gatherRows(root, agg, book))
    }

    @Test
    fun nothingMarkedIsTheEngineWithoutMarks() {
        val with = run(owned, emptyMap())
        val without = ForgeEngine.aggregate(ForgeEngine.expand(goal, book, { owned[it] ?: 0L }))
        assertEquals(without.map { listOf(it.id, it.need, it.use, it.missing, it.times, it.make) }, with.agg.map { listOf(it.id, it.need, it.use, it.missing, it.times, it.make) })
        assertTrue(with.agg.all { it.marked == 0L })
        // Drill Motor is needed in four places (top 5, Ruby 5, Titanium 2, Mithril 2): its one counter's cap is 14.
        val motor = with.steps.getValue("DRILL_ENGINE")
        assertEquals(4, motor.at)
        assertEquals(14, motor.need)
        // The mock's plan scene where the recipes allow: Treasurite 140 / 32 / 108, Glacite 75 / 41 / 34, Flawless Sapphire 10 / 6 / 4.
        for ((id, numbers) in mapOf("TREASURITE" to listOf(140L, 32L, 108L), "GLACITE_JEWEL" to listOf(75L, 41L, 34L), "FLAWLESS_SAPPHIRE_GEM" to listOf(10L, 6L, 4L))) {
            val top = with.rows.getValue(id).top
            assertEquals(numbers, listOf(top.need, top.found, top.missing), id)
        }
    }

    @Test
    fun aMarkedPartDropsItsSubtreeFromTheTreeAndFromStillToGather() {
        val r = run(owned, marked)
        val ruby = r.top("RUBY_POLISHED_DRILL_ENGINE")
        assertEquals(listOf(1L, 0L, 1L, 0L), listOf(ruby.need, ruby.found, ruby.marked, ruby.missing))
        assertTrue(ruby.children.isEmpty())
        assertEquals(StepState.COVERED, ForgeEngine.status(ruby).state)
        for (gone in listOf("TITANIUM_DRILL_ENGINE", "MITHRIL_DRILL_ENGINE", "PERFECT_RUBY_GEM", "MITHRIL_PLATE", "RUBY_CRYSTAL", "ROUGH_RUBY_GEM")) {
            assertNull(r.steps[gone], gone)
        }
        assertFalse(r.gather.any { it.top.id == "FLAWLESS_RUBY_GEM" || it.top.id == "ENCHANTED_TITANIUM" })
        // The Ruby branch's Precursor Apparatus is gone, so the 3 owned go to the top place: 8 / 3 / 5 as in the mock.
        val apparatus = r.top("PRECURSOR_APPARATUS")
        assertEquals(listOf(8L, 3L, 5L), listOf(apparatus.need, apparatus.found, apparatus.missing))
        // Drill Motor: 5 needed, 2 marked, 3 to forge; now needed in one place only.
        val motor = r.top("DRILL_ENGINE")
        assertEquals(listOf(5L, 0L, 2L, 3L, 3L), listOf(motor.need, motor.found, motor.marked, motor.missing, motor.times))
        assertEquals(5, r.steps.getValue("DRILL_ENGINE").need)
    }

    @Test
    fun stillToGatherShowsTheConsumedFormOnTopWithTheMocksNumbers() {
        val r = run(owned, marked)
        // Golden Plates (3 motors) eat 6 Enchanted Gold Blocks; owned lower forms count only in their own rows.
        val gold = r.rows.getValue("ENCHANTED_GOLD_BLOCK")
        assertEquals(listOf(6L, 2L, 4L), listOf(gold.top.need, gold.top.found, gold.top.missing))
        assertEquals(listOf("ENCHANTED_GOLD", "GOLD_INGOT"), gold.forms.map { it.step.id })
        assertEquals(listOf("ENCHANTED_GOLD_BLOCK", "ENCHANTED_GOLD"), gold.forms.map { it.of })
        assertEquals(listOf(160L, 160L), gold.forms.map { it.per })
        assertEquals(listOf(640L, 121L, 519L), gold.forms[0].step.let { listOf(it.need, it.found, it.missing) })
        assertEquals(listOf(83_040L, 230L, 82_810L), gold.forms[1].step.let { listOf(it.need, it.found, it.missing) })
        assertTrue(gold.defaultOpen)
        val sapphire = r.rows.getValue("FLAWLESS_SAPPHIRE_GEM")
        assertEquals(listOf("FINE_SAPPHIRE_GEM", "FLAWED_SAPPHIRE_GEM", "ROUGH_SAPPHIRE_GEM"), sapphire.forms.map { it.step.id })
        assertEquals(listOf(320L, 22_400L), sapphire.forms.take(2).map { it.step.need })
        assertEquals(listOf(280L, 20_090L), sapphire.forms.take(2).map { it.step.missing })
        // Covered rows of the scene: Treasurite 30 (32 owned), Glacite 15, Enchanted Iron Block 3 (no forms: never expanded), Plasma 16.
        for ((id, need) in mapOf("TREASURITE" to 30L, "GLACITE_JEWEL" to 15L, "ENCHANTED_IRON_BLOCK" to 3L, "PLASMA" to 16L)) {
            val row = r.rows.getValue(id)
            assertEquals(need, row.top.need, id)
            assertEquals(0, row.top.missing, id)
            assertFalse(row.defaultOpen, id)
        }
        assertTrue(r.rows.getValue("ENCHANTED_IRON_BLOCK").forms.isEmpty())
        // A material only crafted into a higher form is in that form's fold, not a row of its own.
        for (lower in listOf("ENCHANTED_GOLD", "GOLD_INGOT", "FINE_SAPPHIRE_GEM", "ROUGH_SAPPHIRE_GEM", "DIAMOND", "REDSTONE")) assertNull(r.rows[lower], lower)
        assertEquals(listOf(2L, 2L), r.rows.getValue("SAPPHIRE_CRYSTAL").top.let { listOf(it.need, it.missing) })
        // Missing first, largest first; covered after.
        val missing = r.gather.takeWhile { it.top.missing > 0 }
        assertEquals(missing.sortedByDescending { it.top.missing }.map { it.top.missing }, missing.map { it.top.missing })
        assertTrue(r.gather.drop(missing.size).all { it.top.missing == 0L })
    }

    @Test
    fun soulFindingTheItemLaterFillsFirstAndTheMarkOnlyTheRest() {
        val r = run(owned + ("DRILL_ENGINE" to 4L), marked + ("SAPPHIRE_CRYSTAL" to 2L))
        val motor = r.top("DRILL_ENGINE")
        // Soul's 4 count first, 1 of the 2 marked is used, the other is not needed now; never above Need.
        assertEquals(listOf(5L, 4L, 1L, 0L), listOf(motor.need, motor.found, motor.marked, motor.missing))
        assertTrue(motor.children.isEmpty())
        val step = r.steps.getValue("DRILL_ENGINE")
        assertEquals(1L, marked.getValue("DRILL_ENGINE") - step.marked) // "1 not needed now"
        // Nothing under the motors is left to gather.
        for (gone in listOf("TREASURITE", "GLACITE_JEWEL", "ENCHANTED_GOLD_BLOCK", "ENCHANTED_IRON_BLOCK", "ENCHANTED_REDSTONE_BLOCK")) assertNull(r.rows[gone], gone)
        // A mark on a base material: Sapphire Crystal 2 of 2 marked, nothing missing, counted in Still to gather.
        val crystal = r.rows.getValue("SAPPHIRE_CRYSTAL").top
        assertEquals(listOf(2L, 0L, 2L, 0L), listOf(crystal.need, crystal.found, crystal.marked, crystal.missing))
        assertEquals(listOf("FLAWLESS_SAPPHIRE_GEM"), r.gather.filter { it.top.missing > 0 && it.top.id in setOf("FLAWLESS_SAPPHIRE_GEM", "SAPPHIRE_CRYSTAL", "PLASMA") }.map { it.top.id })
    }

    @Test
    fun aMarkIsNeverCountedTwiceAndIsCappedAtTheWholeNeed() {
        // Soul already finds all 5 motors: a mark of 2 is not used at all.
        val found = run(owned + ("DRILL_ENGINE" to 5L), mapOf("DRILL_ENGINE" to 2L, "RUBY_POLISHED_DRILL_ENGINE" to 1L))
        assertEquals(0L, found.steps.getValue("DRILL_ENGINE").marked)
        assertEquals(5L, found.steps.getValue("DRILL_ENGINE").use)
        // A mark far above the need fills exactly the need minus Soul's count, over every place of the id (14 in all).
        val huge = run(owned + ("DRILL_ENGINE" to 3L), mapOf("DRILL_ENGINE" to 1000L))
        val motor = huge.steps.getValue("DRILL_ENGINE")
        assertEquals(14L, motor.need)
        assertEquals(3L, motor.found)
        assertEquals(11L, motor.marked)
        assertEquals(0L, motor.missing)
        assertTrue(ForgeEngine.nodes(huge.root).filter { it.id == "DRILL_ENGINE" }.all { it.use <= it.need && it.children.isEmpty() })
    }

    @Test
    fun marksAreHandedOutTopToBottomAfterSoulsCountAtEveryPlace() {
        // Places in order: Mithril engine's 2, Titanium engine's 2, Ruby's 5, the top 5. One found, three marked.
        val r = run(mapOf("DRILL_ENGINE" to 1L), mapOf("DRILL_ENGINE" to 3L))
        val places = ForgeEngine.nodes(r.root).filter { it.id == "DRILL_ENGINE" }.toList()
        assertEquals(listOf(2L, 2L, 5L, 5L), places.map { it.need })
        assertEquals(listOf(1L, 0L, 0L, 0L), places.map { it.found })
        assertEquals(listOf(1L, 2L, 0L, 0L), places.map { it.marked })
        assertEquals(listOf(0L, 0L, 5L, 5L), places.map { it.missing })
        val step = r.steps.getValue("DRILL_ENGINE")
        assertEquals(listOf(14L, 1L, 3L, 10L), listOf(step.need, step.found, step.marked, step.missing))
    }

    @Test
    fun theGoalItselfIsNeverMarkedAndZeroOrNegativeMarksDoNothing() {
        val r = run(owned, mapOf(goal to 1L, "DRILL_ENGINE" to -4L, "PLASMA" to 0L))
        assertEquals(0L, r.root.marked)
        assertEquals(1L, r.root.missing)
        assertTrue(r.agg.all { it.marked == 0L })
    }
}
