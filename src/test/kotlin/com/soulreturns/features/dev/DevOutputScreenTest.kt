package com.soulreturns.features.dev

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.fixedHeight
import kotlin.test.Test
import kotlin.test.assertEquals

class DevOutputScreenTest {
    @Test
    fun `new lines follow the tail unless reading earlier output`() {
        var rows = 10
        val tree = KitTree {
            add(DevOutputScreen.OutputScroll()) {
                repeat(rows) { text("Output").fixedHeight(20) }
            }
        }
        tree.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        fun frame(): ScrollState {
            tree.invalidate()
            tree.update(240, 100)
            return tree.root!!.state as ScrollState
        }
        assertEquals(100f, frame().target)
        rows += 3
        assertEquals(160f, frame().target)
        tree.scroll(10f, 10f, 0f, 1f)
        rows += 4
        val reading = frame()
        assertEquals(124f, reading.target)
        reading.jumpTo(reading.max.toFloat())
        rows++
        assertEquals(260f, frame().target)
    }
}
