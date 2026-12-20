package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudAnchor
import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudBoxInfo
import com.soulreturns.soulkit.hud.HudEditStore
import com.soulreturns.soulkit.hud.HudEdits
import com.soulreturns.soulkit.hud.HudLayout
import com.soulreturns.soulkit.hud.HudLink
import com.soulreturns.soulkit.hud.HudPlace
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.VanillaElement
import com.soulreturns.soulkit.hud.VanillaIds
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorPlacementTest {
    private val bar = intArrayOf(230, 12, 730, 52)

    @Test
    fun inspectorTracksTheBoxAndFlipsAtTheRightEdge() {
        val b = HudBox(140f, 130f, 100f, 70f)
        fun bounds(box: HudBox) = EditorGeometry.inspector(box, 960, 540, 310, bar, false)
        assertContentEquals(intArrayOf(252, 130, 472, 440), bounds(b))
        assertContentEquals(intArrayOf(253, 140, 473, 450), bounds(b.moved(1f, 10f)))
        val right = b.at(860f, 470f)
        val panel = bounds(right)
        assertEquals(12, right.x0.toInt() - panel[2])
        assertEquals(528, panel[3])
        assertFalse(EditorGeometry.overlaps(panel, right))
    }

    @Test
    fun inspectorAndTagAvoidTheTargetAndTheToolbar() {
        val target = HudBox(490f, 88f, 160f, 40f)
        val b = HudBox(385f, 88f, 100f, 40f, HudBoxInfo(linked = true, target = target.rect()))
        val panel = EditorGeometry.inspector(b, 960, 540, 610, bar, false)
        val label = EditorGeometry.label(b, 960, 540, 168, 32, bar, panel)
        assertEquals(373, panel[2])
        assertFalse(EditorGeometry.overlaps(panel, target))
        assertFalse(EditorGeometry.overlaps(panel, bar))
        assertFalse(EditorGeometry.overlaps(label, bar))
        assertFalse(EditorGeometry.overlaps(label, target))
        assertFalse(EditorGeometry.overlaps(label, panel))
    }

    @Test
    fun nearTheBottomTheTagShiftsClearOfTheInspector() {
        val b = HudBox(600f, 495f, 64f, 20f)
        val panel = EditorGeometry.inspector(b, 960, 540, 310, bar, false)
        val tag = EditorGeometry.label(b, 960, 540, 166, 32, bar, panel)
        assertFalse(EditorGeometry.overlaps(panel, tag))
        assertTrue(tag[0] <= b.x0 && tag[2] >= b.x1)
    }

    @Test
    fun aShortScreenUsesTheVerticalSlotAboveTheBottomToolbar() {
        val b = HudBox(132f, 10f, 92f, 28f)
        assertTrue(EditorGeometry.toolbarBelow(b, 18, 320, 42))
        val bottom = intArrayOf(18, 223, 338, 265)
        val panel = EditorGeometry.inspector(b, 356, 300, 490, bottom, true)
        assertEquals(50, panel[1])
        assertEquals(211, panel[3])
        assertTrue(panel[0] >= 12 && panel[2] <= 344)
        assertFalse(EditorGeometry.overlaps(panel, b))
        assertFalse(EditorGeometry.overlaps(panel, bottom))
    }

    @Test
    fun narrowViewportsKeepTheHeaderReachableEvenForAnOversizedPreview() {
        val top = intArrayOf(12, 12, 200, 80)
        val b = HudBox(0f, 0f, 350f, 260f)
        val panel = EditorGeometry.inspector(b, 212, 188, 490, top, false)
        assertTrue(panel[0] >= 0 && panel[2] <= 212 && panel[1] >= 0 && panel[3] <= 188)
        assertTrue(panel[3] - panel[1] >= 64)
        assertFalse(EditorGeometry.overlaps(panel, top))
    }

    @Test
    fun fitRoundsDownOnTheConstrainingAxis() {
        assertEquals(0.65f, EditorMath.fitScale(520f, 150f, 360f, 300f))
        assertEquals(0.85f, EditorMath.fitScale(100f, 240f, 480f, 210f))
        assertNull(EditorMath.parse("1e999"))
        assertNull(EditorMath.parse("NaN"))
    }

    private class Store(var transform: HudTransform = HudTransform()) : HudEditStore {
        var vanilla: Map<String, VanillaElement> = emptyMap()
        override fun ids(): List<String> = listOf("panel")
        override fun transform(id: String): HudTransform = transform
        override fun size(id: String): FloatArray = floatArrayOf(120f, 52f)
        override fun shown(id: String): Boolean = true
        override fun set(id: String, transform: HudTransform) { this.transform = transform }
        override fun layout(): HudLayout = HudLayout(800f, 460f, vanilla, this)
        fun panel(): HudBox = layout().box("panel")!!
        fun hotbar(rect: FloatArray) {
            vanilla = mapOf(VanillaIds.HOTBAR to VanillaElement(VanillaIds.HOTBAR, "Hotbar", rect, false, rect))
        }
    }

    @Test
    fun typedSubpixelsSurviveAnchorChangesAndSinglePixelNudges() {
        val store = Store()
        val edits = HudEdits(store) { 5f }
        edits.moveBy("panel", 645.25f, 73.75f, true)
        edits.setScreenAnchor("panel", HudAnchor.END, HudAnchor.CENTER)
        edits.moveBy("panel", -1f, 0f, false)
        assertEquals(644.25f, store.panel().x0)
        assertEquals(73.75f, store.panel().y0)
    }

    @Test
    fun quickAttachUsesTheRegisteredBarAndTheConfiguredGap() {
        val store = Store()
        val edits = HudEdits(store) { 7.5f }
        store.hotbar(floatArrayOf(110f, 420f, 330f, 445f))
        edits.attachAboveHotbar("panel")
        assertEquals(160f, store.panel().x0)
        assertEquals(412.5f, store.panel().y1)
        store.hotbar(floatArrayOf(290f, 405f, 550f, 430f))
        assertEquals(360f, store.panel().x0)
        assertEquals(397.5f, store.panel().y1)
        edits.detach("panel")
        assertEquals(397.5f, store.panel().y1)
        assertNull(store.transform.link)
    }

    @Test
    fun movingAFlippedHudEditsTheVisibleGapInTheExpectedDirection() {
        val store = Store(HudTransform(link = HudLink(HudTargets.vanilla(VanillaIds.HOTBAR), HudPlace.CENTER, HudPlace.OUT_END, offsetY = 5f, follow = true)))
        store.hotbar(floatArrayOf(300f, 420f, 500f, 445f))
        val edits = HudEdits(store) { 5f }
        assertTrue(store.panel().info.flipped)
        edits.moveBy("panel", 0f, -3.25f, true)
        assertEquals(411.75f, store.panel().y1)
        assertEquals(8.25f, store.transform.link?.gap)
        edits.moveBy("panel", 0f, 12f, false)
        assertEquals(420f, store.panel().y1)
        store.vanilla = emptyMap()
        assertEquals(420f, store.panel().y1)
    }
}
