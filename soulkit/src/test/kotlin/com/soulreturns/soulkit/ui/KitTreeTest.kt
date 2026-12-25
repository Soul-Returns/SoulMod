package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Layout, identity, state and input of the component tree, without Minecraft: text is 6 px per character. */
class KitTreeTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun leaf(w: Int, h: Int, key: String? = null): Spacer = Spacer().also { it.width = w; it.height = h; if (key != null) it.key = key }

    @Test
    fun `row grows, gaps and centers across`() {
        lateinit var a: Spacer
        lateinit var b: Spacer
        lateinit var c: Spacer
        val t = tree {
            row(gap = 10) {
                a = add(leaf(50, 20))
                b = add(Spacer().also { it.grow = 1f; it.height = 10 })
                c = add(leaf(30, 40))
            }
        }
        t.update(300, 40)
        assertEquals(listOf(0, 60, 270), listOf(a.x, b.x, c.x))
        assertEquals(200, b.w)
        assertEquals(10, a.y, "centered in the 40 px row")
    }

    @Test
    fun `growing children share by weight and a shrinking text ellipsizes`() {
        lateinit var g1: Spacer
        lateinit var g2: Spacer
        val t = tree {
            row {
                g1 = add(Spacer().also { it.grow = 1f })
                g2 = add(Spacer().also { it.grow = 3f })
            }
        }
        t.update(400, 10)
        assertEquals(100, g1.w)
        assertEquals(300, g2.w)

        lateinit var label: TextNode
        val t2 = tree {
            row(gap = 10) {
                add(leaf(100, 10))
                label = text("A very long label that does not fit", Tokens.Type.BODY)
            }
        }
        t2.update(200, 20)
        assertTrue(label.w <= 90, "shrunk to the space left, was ${label.w}")
    }

    @Test
    fun `column stretches, fixed widths stay, justify end`() {
        lateinit var s: Spacer
        lateinit var f: Spacer
        val t = tree {
            column(gap = 4, justify = Justify.END) {
                s = add(Spacer().also { it.height = 10 })
                f = add(leaf(50, 10))
            }
        }
        t.update(200, 100)
        assertEquals(200, s.w)
        assertEquals(50, f.w)
        assertEquals(76, s.y)
        assertEquals(90, f.y)
    }

    @Test
    fun `grid places spans row-major like CSS grid`() {
        val nodes = ArrayList<Spacer>()
        val t = tree {
            grid(listOf(Track.px(100), Track.fr(), Track.fr()), listOf(Track.px(50), Track.px(50)), gap = 10) {
                nodes += add(Spacer().span(rows = 2))
                nodes += add(Spacer().span(rows = 2))
                nodes += add(Spacer())
                nodes += add(Spacer())
            }
        }
        t.update(320, 110)
        assertEquals(listOf(0 to 0, 110 to 0, 220 to 0, 220 to 60), nodes.map { it.x to it.y })
        assertEquals(110, nodes[0].h)
        assertEquals(100, nodes[2].w)
    }

    @Test
    fun `six cards fill two aligned rows when three columns split an uneven width`() {
        val cards = ArrayList<Node>()
        val t = tree {
            grid(Track.repeat(3), gap = 8) {
                repeat(6) { cards += column { gap(h = 90) } }
            }
        }
        t.update(762, 188)
        val top = cards.take(3)
        val bottom = cards.drop(3)
        assertTrue(top.all { it.y == 0 } && bottom.all { it.y == 98 })
        assertEquals(top.map { it.x to it.w }, bottom.map { it.x to it.w })
        assertTrue(top.zipWithNext().all { (left, right) -> right.x == left.x + left.w + 8 })
        assertEquals(762, top.last().x + top.last().w)
    }

    @Test
    fun `text wraps at spaces and cuts long words`() {
        val lines = Wrap.lines("one two three fourfivesix", 60, Tokens.Type.BODY, metrics)
        assertEquals(listOf("one two", "three", "fourfivesi", "x"), lines)
        assertTrue(lines.all { it.length * 6 <= 60 })
        assertEquals("abcdefg…", Wrap.ellipsize("abcdefghijkl", 48, Tokens.Type.BODY, metrics))
        assertEquals(2, Wrap.lines("a b c d e f g h", 18, Tokens.Type.BODY, metrics, maxLines = 2).size)
    }

    @Test
    fun `a column too short keeps its children's heights`() {
        lateinit var a: TextNode
        lateinit var b: Spacer
        val t = tree { column { a = text("caption"); b = add(leaf(10, 50)) } }
        t.update(100, 20)
        assertTrue(a.h > 0, "text kept its line")
        assertEquals(a.y + a.h, b.y)
        assertEquals(50, b.h)
    }

    @Test
    fun `rich runs keep the space between runs`() {
        lateinit var r: RichTextNode
        val t = tree { column { r = rich(listOf(Run("Good evening, "), Run("Soul", bold = true), Run("Returns"))) } }
        t.update(400, 40)
        assertEquals("Good evening, SoulReturns".length * 6, r.mw)
    }

    @Test
    fun `inline commands wrap as a unit and a long code chip reflows after resize`() {
        lateinit var command: RichTextNode
        lateinit var detail: RichTextNode
        val t = tree {
            column {
                command = rich(listOf(Run("See "), Run("/go now", code = true)))
                detail = rich(listOf(Run("0123456789abcdef", code = true), Run("!"))).apply { breakAnywhere = true }
            }
        }
        val line = lineHeightOf(Tokens.Type.BODY)
        t.update(60, 200)
        assertEquals(2 * line, command.h)
        assertTrue(command.minContent >= metrics.textWidth("/go now", Tokens.Type.BODY))
        assertEquals(60, detail.w)
        assertEquals(2 * line, detail.h)
        t.update(36, 200)
        assertEquals(36, detail.w)
        assertEquals(4 * line, detail.h)
        t.update(160, 200)
        assertEquals(line, detail.h)
        assertEquals(line, command.h)
    }

    @Test
    fun `cutting oversized words keeps surrogate pairs intact`() {
        val letter = String(Character.toChars(0x10437))
        assertEquals(listOf("a", letter, "b"), Wrap.lines("a${letter}b", 12, Tokens.Type.BODY, metrics))
    }

    @Test
    fun `a state the build read rebuilds the tree, and identity keeps retained state`() {
        val count = state(0)
        var builds = 0
        val t = tree {
            builds++
            column {
                text("n=${count.value}")
                add(leaf(10, 10, key = "kept"))
            }
        }
        t.update(100, 100)
        val firstState = (t.root!!.children[1]).state
        t.update(100, 100)
        assertEquals(1, builds, "no change, no rebuild")
        count.value = 1
        t.update(100, 100)
        assertEquals(2, builds)
        assertEquals("n=1", (t.root!!.children[0] as TextNode).text)
        assertSame(firstState, t.root!!.children[1].state, "same key, same retained state")
    }

    @Test
    fun `keys keep state when siblings reorder, unkeyed nodes go by position`() {
        val order = state(listOf("a", "b"))
        val t = tree { row { for (k in order.value) add(leaf(10, 10, key = k)) } }
        t.update(100, 20)
        val a = t.root!!.children[0].state
        order.value = listOf("b", "a")
        t.update(100, 20)
        assertSame(a, t.root!!.children[1].state)
        assertNotSame(a, t.root!!.children[0].state)
    }

    @Test
    fun `click is a press and release over the same node`() {
        var clicks = 0
        val t = tree { row { add(leaf(50, 20)).onClick { clicks++ } } }
        t.update(100, 20)
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertEquals(1, clicks)
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(80f, 10f, 0)
        assertEquals(1, clicks, "released elsewhere: no click")
    }

    @Test
    fun `the deepest pressable node takes the press`() {
        var outer = 0
        var inner = 0
        val t = tree {
            row {
                row { add(leaf(20, 20)).onClick { inner++ } }.onClick { outer++ }
            }
        }
        t.update(100, 20)
        t.pointerDown(5f, 5f, 0)
        t.pointerUp(5f, 5f, 0)
        assertEquals(1 to 0, inner to outer)
    }

    @Test
    fun `Tab cycles focus, Enter activates, arrows move to the nearest`() {
        val hits = ArrayList<String>()
        val t = tree {
            column {
                row {
                    add(leaf(20, 20, "a")).onClick { hits += "a" }
                    add(leaf(20, 20, "b")).onClick { hits += "b" }
                }
                add(leaf(20, 20, "c")).onClick { hits += "c" }
            }
        }
        t.update(100, 100)
        t.key(Keys.TAB, 0)
        assertEquals("a", t.focused?.key)
        assertTrue(t.focusVisible)
        t.key(Keys.TAB, 0)
        assertEquals("b", t.focused?.key)
        t.key(Keys.TAB, Keys.SHIFT)
        assertEquals("a", t.focused?.key)
        t.key(Keys.ENTER, 0)
        assertEquals(listOf("a"), hits)
        t.key(Keys.DOWN, 0)
        assertEquals("c", t.focused?.key)
        t.key(Keys.TAB, 0)
        assertEquals("a", t.focused?.key, "wraps")
    }

    @Test
    fun `focus survives a rebuild`() {
        val n = state(0)
        val t = tree {
            row {
                text("${n.value}")
                add(leaf(20, 20, "x")).onClick { }
            }
        }
        t.update(100, 20)
        t.key(Keys.TAB, 0)
        val before = t.focused
        n.value = 5
        t.update(100, 20)
        assertNotSame(before, t.focused)
        assertEquals("x", t.focused?.key)
    }

    @Test
    fun `Esc closes the top overlay first, then reaches the host`() {
        var escaped = 0
        val t = tree { add(leaf(10, 10)) }
        t.onEscape = { escaped++ }
        t.update(100, 100)
        t.open(KitOverlay("one") { add(leaf(10, 10)) })
        t.open(KitOverlay("two", modal = true) { add(leaf(10, 10)) })
        t.update(100, 100)
        t.key(Keys.ESCAPE, 0)
        assertEquals(listOf("one"), t.openOverlays.map { it.key })
        t.key(Keys.ESCAPE, 0)
        t.key(Keys.ESCAPE, 0)
        assertEquals(1, escaped)
    }

    @Test
    fun `a click outside a popup closes it and goes no further`() {
        var clicks = 0
        val t = tree { row { add(leaf(50, 50)).onClick { clicks++ } } }
        t.update(200, 200)
        t.open(KitOverlay("menu", Placement.BELOW, anchorX = 100, anchorY = 100, anchorW = 20, anchorH = 20) { add(leaf(40, 40)) })
        t.update(200, 200)
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertTrue(t.openOverlays.isEmpty())
        assertEquals(0, clicks)
    }

    @Test
    fun `hover follows the pointer and blocks under a modal`() {
        lateinit var b: Spacer
        val t = tree { row { b = add(leaf(50, 50)).tooltip("tip") } }
        t.update(200, 200)
        t.pointerMoved(b.x + 5f, b.y + 5f)
        t.updateHover()
        assertTrue(b.state.hovered)
        assertSame(b, t.tipNode)
        t.open(KitOverlay("m", modal = true) { add(leaf(10, 10)) })
        t.update(200, 200)
        t.updateHover()
        assertTrue(!b.state.hovered)
    }

    @Test
    fun `a growing scroll column aligns its footer at the bottom until the content needs to scroll`() {
        lateinit var sc: Scroll
        lateinit var footer: Spacer
        val t = tree {
            column {
                sc = scroll {
                    scope(gap = 2) {
                        gap(h = 30)
                        spacer()
                        footer = gap(h = 20).onClick { }
                    }.pad(0, 0, 4, 6).grow()
                }.grow()
            }
        }
        t.update(100, 120)
        assertEquals(114, footer.y + footer.h)
        assertEquals(0, (sc.state as ScrollState).max)
        t.update(100, 60)
        assertEquals(34, footer.y)
        assertEquals(0, (sc.state as ScrollState).max)
        t.update(100, 40)
        assertEquals(34, footer.y)
        t.key(Keys.TAB, 0)
        assertSame(footer, t.focused)
        assertEquals(20f, (sc.state as ScrollState).target)
        t.update(100, 120)
        assertEquals(114, footer.y + footer.h)
        assertEquals(0f, (sc.state as ScrollState).target)
    }

    @Test
    fun `scroll clamps, wheels and reveals the focused node`() {
        lateinit var sc: Scroll
        val t = tree {
            column {
                sc = scroll { column { for (i in 0 until 20) add(leaf(50, 20, "r$i")).onClick { } } }.fixedHeight(100)
            }
        }
        t.update(100, 300)
        val st = sc.state as ScrollState
        assertEquals(400, st.content)
        assertEquals(300, st.max)
        t.scroll(10f, 10f, 0f, -1f)
        assertEquals(sc.step.toFloat(), st.target)
        st.jumpTo(0f)
        for (i in 0 until 10) t.key(Keys.TAB, 0)
        assertTrue(st.target >= 9 * 20 + 20 - 100, "focused row 9 in view, target ${st.target}")
    }
}
