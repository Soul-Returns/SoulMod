package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.Cosmetic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WardrobeModelTest {
    private fun c(id: String, slot: String, name: String, unlock: String? = null) =
        Cosmetic(id = id, kind = "k", slot = slot, name = name, unlock = unlock)

    private val ender = c("glint_ender", "name_effect", "Ender Glint")
    private val molten = c("glint_molten", "name_effect", "Molten Glint")
    private val glacite = c("glint_glacite", "name_effect", "Glacite Glint")
    private val ruby = c("glint_ruby", "name_effect", "Ruby Glint", unlock = "Find a Perfect Ruby Gemstone")
    private val amber = c("glint_amber", "name_effect", "Amber Glint", unlock = "Find a Perfect Amber Gemstone")
    private val blank = c("glint_blank", "name_effect", "Blank Glint", unlock = "  ")
    private val dev = c("badge_dev", "badge", "Developer")
    private val scatha = c("companion_scatha", "companion", "Scatha")
    private val hat = c("hat_wizard", "hat", "Wizard Hat")
    private val cape = c("cape_soul", "cape", "Soul Cape")
    private val catalog = listOf(hat, ruby, scatha, molten, cape, dev, blank, glacite, ender, amber)

    @Test
    fun `slots are the catalog's, known ones first in their order (cape before companion), others by name`() {
        assertEquals(listOf("name_effect", "badge", "cape", "companion", "hat"), WardrobeModel.slots(catalog))
        assertEquals(listOf("badge", "cape"), WardrobeModel.slots(listOf(cape, dev)))
        assertEquals(listOf("badge"), WardrobeModel.slots(listOf(dev)))
        assertEquals(emptyList(), WardrobeModel.slots(emptyList()))
    }

    @Test
    fun `a slot lists owned ones first, then only unlockable ones, each by name`() {
        val owned = setOf("glint_molten", "glint_ender")
        val ids = WardrobeModel.entries(catalog, "name_effect", owned).map { it.id }
        // Glacite (hand-granted, not owned) and the blank unlock line are not listed.
        assertEquals(listOf("glint_ender", "glint_molten", "glint_amber", "glint_ruby"), ids)
    }

    @Test
    fun `nothing owned and nothing unlockable lists nothing`() {
        assertEquals(emptyList(), WardrobeModel.entries(catalog, "badge", emptySet()))
        assertEquals(0 to 0, WardrobeModel.counts(catalog, "badge", emptySet()))
        assertEquals(1 to 1, WardrobeModel.counts(catalog, "badge", setOf("badge_dev")))
        assertEquals(1 to 3, WardrobeModel.counts(catalog, "name_effect", setOf("glint_ender")))
    }

    @Test
    fun `unlockable needs a non-blank unlock line`() {
        assertTrue(WardrobeModel.unlockable(ruby))
        assertFalse(WardrobeModel.unlockable(blank))
        assertFalse(WardrobeModel.unlockable(glacite))
        assertTrue(WardrobeModel.listed(glacite, setOf("glint_glacite")))
        assertFalse(WardrobeModel.listed(glacite, emptySet()))
    }

    @Test
    fun `search and filter narrow the list`() {
        val owned = setOf("glint_molten", "glint_ender")
        val all = WardrobeModel.entries(catalog, "name_effect", owned)
        assertEquals(listOf("glint_ender"), WardrobeModel.filter(all, owned, " ender ", WardrobeModel.FILTER_ALL).map { it.id })
        assertEquals(listOf("glint_ender", "glint_molten"), WardrobeModel.filter(all, owned, "", WardrobeModel.FILTER_OWNED).map { it.id })
        assertEquals(listOf("glint_amber", "glint_ruby"), WardrobeModel.filter(all, owned, "", WardrobeModel.FILTER_LOCKED).map { it.id })
        assertEquals(listOf("glint_ruby"), WardrobeModel.filter(all, owned, "RUBY", WardrobeModel.FILTER_LOCKED).map { it.id })
        assertEquals(emptyList(), WardrobeModel.filter(all, owned, "ruby", WardrobeModel.FILTER_OWNED))
    }

    @Test
    fun `tools appear above twelve listed cosmetics`() {
        assertFalse(WardrobeModel.showTools(12))
        assertTrue(WardrobeModel.showTools(13))
    }

    @Test
    fun `the preview look is the worn loadout with the selection on its slot`() {
        val byId = catalog.associateBy { it.id }
        val worn = mapOf("name_effect" to "glint_ender", "badge" to "badge_dev", "companion" to "companion_scatha")
        assertEquals(mapOf("name_effect" to ender, "badge" to dev, "companion" to scatha), WardrobeModel.look(worn, null, true, byId::get))
        // A previewed glint replaces only the name effect; a locked one previews the same way.
        assertEquals(mapOf("name_effect" to ruby, "badge" to dev, "companion" to scatha), WardrobeModel.look(worn, ruby, true, byId::get))
        // Worn ids the catalog does not hold, or that sit in another slot, resolve to nothing.
        assertEquals(mapOf("badge" to dev), WardrobeModel.look(mapOf("badge" to "badge_dev", "name_effect" to "gone", "companion" to "badge_dev"), null, true, byId::get))
        // Cosmetics off: nothing at all, the selection included.
        assertEquals(emptyMap(), WardrobeModel.look(worn, ruby, false, byId::get))
    }

    @Test
    fun `previewing is a selection other than what is worn`() {
        val worn = mapOf("name_effect" to "glint_ender")
        assertFalse(WardrobeModel.previewing(worn, null))
        assertFalse(WardrobeModel.previewing(worn, ender))
        assertTrue(WardrobeModel.previewing(worn, molten))
        assertTrue(WardrobeModel.previewing(worn, dev))
    }

    @Test
    fun `an equip press ends the preview and shows the item asked for, in any slot`() {
        val byId = catalog.associateBy { it.id }
        val worn = mapOf("name_effect" to "glint_ender", "badge" to "badge_dev")
        // Ruby is previewed; then Equip is pressed on a badge (another slot): the screen drops its selection, so the
        // look is the worn loadout plus the request in flight, and nothing is previewed any more.
        val friend = c("badge_friend", "badge", "Friend")
        val resolve = { id: String -> if (id == friend.id) friend else byId[id] }
        val during = WardrobeModel.wornWithPending(worn, mapOf("badge" to "badge_friend"))
        assertEquals(mapOf("name_effect" to ender, "badge" to friend), WardrobeModel.look(during, null, true, resolve))
        assertFalse(WardrobeModel.previewing(during, null))
        // An Unequip in flight already shows the slot empty.
        assertEquals(mapOf("name_effect" to ender), WardrobeModel.look(WardrobeModel.wornWithPending(worn, mapOf("badge" to null)), null, true, resolve))
        // Once the backend answered there is nothing pending: exactly what is worn.
        assertEquals(worn, WardrobeModel.wornWithPending(worn, emptyMap()))
    }
}
