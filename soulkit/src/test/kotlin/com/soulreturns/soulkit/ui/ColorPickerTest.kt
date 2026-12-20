package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** HSV and hex color math, and the picker panel's drags, keys and hex field without Minecraft. */
class ColorPickerTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    @Test
    fun `hsv corners are the pure colors`() {
        assertEquals(0xFFFF0000.toInt(), KitColor.hsv(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), KitColor.hsv(1f / 3f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), KitColor.hsv(2f / 3f, 1f, 1f))
        assertEquals(0xFFFF0000.toInt(), KitColor.hsv(1f, 1f, 1f), "hue wraps")
        assertEquals(0xFF808080.toInt(), KitColor.hsv(0.4f, 0f, 128f / 255f))
        assertEquals(0x80000000.toInt(), KitColor.hsv(0.7f, 0.5f, 0f, 0x80))
    }

    @Test
    fun `rgb to hsv and back is exact for 8-bit colors`() {
        val out = FloatArray(3)
        for (r in 0..255 step 17) for (g in 0..255 step 15) for (b in 0..255 step 5) {
            val c = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            KitColor.toHsv(c, out)
            assertEquals(c, KitColor.hsv(out[0], out[1], out[2]), "round trip of #%06X".format(c and 0xFFFFFF))
        }
        KitColor.toHsv(0xFF3B82F6.toInt(), out)
        assertEquals(217f, out[0] * 360f, 0.5f)
    }

    @Test
    fun `hex parses three, six and eight digits and formats upper case`() {
        assertEquals(0xFF3B82F6.toInt(), KitColor.parseHex("#3B82F6"))
        assertEquals(0xFF3B82F6.toInt(), KitColor.parseHex(" 3b82f6 "))
        assertEquals(0xFFFFFFFF.toInt(), KitColor.parseHex("#fff"))
        assertEquals(0x803B82F6.toInt(), KitColor.parseHex("#803B82F6"))
        for (bad in listOf("", "#", "#12", "#12345", "#GGGGGG", "#3B82F6A", "red")) assertNull(KitColor.parseHex(bad), bad)
        assertEquals("#3B82F6", KitColor.hex(0xFF3B82F6.toInt()))
        assertEquals("#803B82F6", KitColor.hex(0x803B82F6.toInt()))
        assertEquals("#FF3B82F6", KitColor.hex(0xFF3B82F6.toInt(), alpha = true))
    }

    private fun panelTree(color: KitState<ChromaColor>): KitTree =
        KitTree(content = { column { colorPanel(color.value) { color.value = it } } }).also { it.metrics = metrics }

    private fun Node.descendants(): Sequence<Node> = sequence {
        yield(this@descendants)
        for (c in children) yieldAll(c.descendants())
    }

    private inline fun <reified T : Node> KitTree.control(): T =
        (openOverlays.lastOrNull()?.root ?: root!!).descendants().filterIsInstance<T>().single()

    private fun KitTree.typeHex(text: String) {
        setFocus(control<HexField>(), true)
        key(Keys.A, Keys.CTRL)
        for (c in text) char(c.code)
    }

    @Test
    fun `dragging the square to black and back keeps the hue`() {
        val color = state(ChromaColor(0xFF3B82F6.toInt()))
        val t = panelTree(color)
        t.update(400, 400)
        val p = t.control<SatValPad>()
        t.pointerDown(p.x + 5f, p.y + 5f, 0)
        t.pointerDragged(p.x + p.w + 20f, p.y + p.h + 20f)
        t.pointerUp(p.x + p.w + 20f, p.y + p.h + 20f, 0)
        t.update(400, 400)
        assertEquals(0xFF000000.toInt(), color.value.argb)
        val p2 = t.control<SatValPad>()
        t.pointerDown(p2.x + 5f, p2.y + 5f, 0)
        t.pointerDragged(p2.x + p2.w + 20f, p2.y - 20f)
        t.pointerUp(p2.x + p2.w + 20f, p2.y - 20f, 0)
        t.update(400, 400)
        val hsv = KitColor.toHsv(color.value.argb)
        assertEquals(217f, hsv[0] * 360f, 1.5f)
        assertEquals(1f, hsv[1], 0.01f)
        assertEquals(1f, hsv[2], 0.01f)
    }

    @Test
    fun `arrows nudge, the hex field takes a typed color, chroma switches`() {
        val color = state(ChromaColor(0xFF808080.toInt()))
        val t = panelTree(color)
        t.update(400, 400)
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is SatValPad)
        t.key(Keys.UP, Keys.SHIFT)
        t.update(400, 400)
        val nudged = color.value.argb
        val v = KitColor.toHsv(nudged)[2]
        assertEquals(128f / 255f + 0.1f, v, 0.01f)
        // Tab on to the hex field (square, hue bar, alpha bar, hex).
        t.key(Keys.TAB, 0)
        t.key(Keys.TAB, 0)
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is HexField)
        t.key(Keys.A, Keys.CTRL)
        for (c in "#00ff00") t.char(c.code)
        t.update(400, 400)
        assertEquals(nudged, color.value.argb, "valid shorter prefixes are still a draft")
        val hex = t.focused as HexField
        assertEquals("#00ff00", (hex.state as TextFieldState).edit.text, "what was typed stays as typed")
        t.key(Keys.TAB, 0)
        assertEquals(0xFF00FF00.toInt(), color.value.argb)
        t.key(Keys.ENTER, 0)
        t.update(400, 400)
        assertTrue(color.value.chroma)
        assertEquals(0xFF00FF00.toInt(), color.value.argb, "the base color is kept under chroma")
    }

    @Test
    fun `invalid hex survives blur and a rebuild until Use current, without reporting a valid prefix`() {
        val changes = mutableListOf<ChromaColor>()
        val t = KitTree(content = { column { colorPanel(ChromaColor(0xCC69A5FF.toInt())) { changes.add(it) } } })
        t.metrics = metrics
        t.update(340, 400)
        t.typeHex("#xyz123456")
        val field = t.control<HexField>()
        assertNull(field.currentError(), "do not flag an unfinished edit before a commit")
        t.key(Keys.TAB, 0)
        t.invalidate()
        t.update(340, 400)
        val invalid = t.control<HexField>()
        assertNotNull(invalid.currentError())
        assertEquals("#xyz123456", (invalid.state as TextFieldState).edit.text)
        val fix = invalid.children.single { it.key == "recover" }
        val cx = fix.x + fix.w / 2f
        val cy = fix.y + fix.h / 2f
        t.pointerDown(cx, cy, Keys.MOUSE_LEFT)
        t.pointerUp(cx, cy, Keys.MOUSE_LEFT)
        t.update(340, 400)
        assertNull(t.control<HexField>().currentError())
        assertEquals("#CC69A5FF", (t.control<HexField>().state as TextFieldState).edit.text)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `hex submit reports one alpha-first color, not intermediate values or a second change on blur`() {
        val color = state(ChromaColor(0xFF133C81.toInt(), speed = 4f))
        val changes = mutableListOf<ChromaColor>()
        val t = KitTree(content = {
            column { colorPanel(color.value) { color.value = it; changes.add(it) } }
        })
        t.metrics = metrics
        t.update(340, 400)
        t.typeHex("#80123456F")
        t.key(Keys.ENTER, 0)
        assertNotNull(t.control<HexField>().currentError())
        t.key(Keys.BACKSPACE, 0)
        assertTrue(changes.isEmpty())
        t.key(Keys.ENTER, 0)
        t.update(340, 400)
        t.key(Keys.TAB, 0)
        assertEquals(listOf(ChromaColor(0x80123456.toInt(), speed = 4f)), changes)
        assertNull(t.control<HexField>().currentError())
    }

    @Test
    fun `chroma keeps opacity and the base but skips locked controls and yields to opaque presets`() {
        val original = ChromaColor(0xCC69A5FF.toInt(), chroma = true, speed = 9f)
        val color = state(original)
        val sky = 0x69A5FF
        val t = KitTree(content = {
            column {
                colorPanel(color.value, presets = listOf(sky)) { color.value = it }.presetNames = mapOf(sky to "Sky")
            }
        })
        t.metrics = metrics
        t.update(300, 400)
        assertFalse(t.control<SatValPad>().enabled)
        assertFalse(t.control<HexField>().enabled)
        t.key(Keys.TAB, 0)
        assertTrue(t.focused!!.narration()!!.contains("Sky · #69A5FF"))
        assertTrue(t.focused!!.narration()!!.contains("not selected"))
        t.key(Keys.TAB, 0)
        assertEquals("Opacity", t.focused?.label)
        t.key(Keys.UP, Keys.SHIFT)
        t.update(300, 400)
        assertEquals(original.copy(argb = 0xE669A5FF.toInt()), color.value)
        t.key(Keys.TAB, 0)
        assertEquals("Chroma", t.focused?.label)
        t.key(Keys.ENTER, 0)
        t.update(300, 400)
        assertEquals(original.copy(argb = 0xE669A5FF.toInt(), chroma = false), color.value)
        assertTrue(t.control<PresetSwatch>().narration().contains("not selected"), "the preset is opaque")
        t.key(Keys.ENTER, 0)
        t.update(300, 400)
        t.setFocus(t.control<PresetSwatch>(), true)
        t.key(Keys.ENTER, 0)
        t.update(300, 400)
        assertEquals(original.copy(argb = 0xFF69A5FF.toInt(), chroma = false), color.value)
        assertTrue(t.control<PresetSwatch>().narration().endsWith(", selected"))
        assertTrue(t.control<SatValPad>().enabled)
        assertTrue(t.control<HexField>().enabled)
    }

    @Test
    fun `gray remembers keyboard hue changes without reporting a color until saturation returns`() {
        val changes = mutableListOf<ChromaColor>()
        val t = KitTree(content = { column { colorPanel(ChromaColor(-1), alpha = false) { changes.add(it) } } })
        t.metrics = metrics
        t.update(300, 400)
        t.setFocus(t.control<ColorBar>(), true)
        repeat(12) { t.key(Keys.RIGHT, Keys.SHIFT) }
        assertTrue(changes.isEmpty())
        assertTrue(t.control<ColorBar>().narration().contains("120 degrees"))
        t.key(Keys.TAB, Keys.SHIFT)
        t.key(Keys.RIGHT, Keys.SHIFT)
        assertEquals(listOf(ChromaColor(KitColor.hsv(1f / 3f, 0.1f, 1f))), changes)
    }

    @Test
    fun `a narrow popup scrolls to the controls, Escape cancels a draft before closing and returns focus`() {
        val color = state(ChromaColor(0x80445566.toInt()))
        val t = KitTree(content = {
            center { colorButton(color.value, presets = List(16) { it * 0x111111 }) { color.value = it } }
        })
        t.metrics = metrics
        t.update(184, 250)
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        t.update(184, 250)
        val popup = t.openOverlays.single().root.children.single()
        assertTrue(popup.x >= 4 && popup.x + popup.w <= 180)
        assertTrue(popup.y >= 4 && popup.y + popup.h <= 246)
        val scroll = t.control<Scroll>()
        val scrollState = scroll.state as ScrollState
        val toggle = t.control<Toggle>()
        t.setFocus(toggle, true)
        scrollState.jumpTo(scrollState.target)
        val bottom = toggle.y + toggle.h - t.scrollAbove(toggle)
        assertTrue(bottom <= scroll.y + scroll.h && bottom - toggle.h >= scroll.y)
        t.typeHex("#ff0")
        t.key(Keys.ESCAPE, 0)
        t.update(184, 250)
        assertTrue(t.hasOverlay)
        assertEquals("#80445566", (t.control<HexField>().state as TextFieldState).edit.text)
        t.key(Keys.ESCAPE, 0)
        t.update(184, 250)
        assertFalse(t.hasOverlay)
        assertTrue(t.focused is ColorButton)
        assertEquals(0x80445566.toInt(), color.value.argb)
    }
}
