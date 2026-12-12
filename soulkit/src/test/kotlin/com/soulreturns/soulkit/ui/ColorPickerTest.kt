package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private fun pad(t: KitTree): Node = (t.root!!.children[0]).children[0]

    @Test
    fun `dragging the square to black and back keeps the hue`() {
        val color = state(ChromaColor(0xFF3B82F6.toInt()))
        val t = panelTree(color)
        t.update(400, 400)
        val p = pad(t)
        t.pointerDown(p.x + 5f, p.y + 5f, 0)
        t.pointerDragged(p.x + p.w + 20f, p.y + p.h + 20f)
        t.pointerUp(p.x + p.w + 20f, p.y + p.h + 20f, 0)
        t.update(400, 400)
        assertEquals(0xFF000000.toInt(), color.value.argb)
        val p2 = pad(t)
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
        val v = KitColor.toHsv(color.value.argb)[2]
        assertEquals(128f / 255f + 0.1f, v, 0.01f)
        // Tab on to the hex field (square, hue bar, alpha bar, hex).
        t.key(Keys.TAB, 0)
        t.key(Keys.TAB, 0)
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is HexField)
        t.key(Keys.A, Keys.CTRL)
        for (c in "#00ff00") t.char(c.code)
        t.update(400, 400)
        assertEquals(0xFF00FF00.toInt(), color.value.argb)
        val hex = t.focused as HexField
        assertEquals("#00ff00", (hex.state as TextFieldState).edit.text, "what was typed stays as typed")
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        t.update(400, 400)
        assertTrue(color.value.chroma)
        assertEquals(0xFF00FF00.toInt(), color.value.argb, "the base color is kept under chroma")
    }
}
