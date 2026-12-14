package com.soulreturns.soulkit.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sprite geometry: nine-slice parts, tiling with a cut last copy, borders that shrink, and the PNG size header. */
class SpriteQuadsTest {
    private data class Q(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val u0: Float, val v0: Float, val u1: Float, val v1: Float)

    private fun build(
        x0: Float, y0: Float, x1: Float, y1: Float,
        u: Float, v: Float, w: Float, h: Float,
        slice: NineSlice?, scale: Float = 1f,
    ): List<Q> {
        val out = QuadList()
        SpriteQuads.build(x0, y0, x1, y1, u, v, w, h, slice, scale, out)
        val d = out.data
        return List(out.count) { i -> val s = i * 8; Q(d[s], d[s + 1], d[s + 2], d[s + 3], d[s + 4], d[s + 5], d[s + 6], d[s + 7]) }
    }

    private fun area(qs: List<Q>): Float = qs.sumOf { ((it.x1 - it.x0) * (it.y1 - it.y0)).toDouble() }.toFloat()

    @Test
    fun `no slice is one stretched quad of the region`() {
        assertEquals(listOf(Q(10f, 20f, 110f, 40f, 16f, 32f, 48f, 40f)), build(10f, 20f, 110f, 40f, 16f, 32f, 32f, 8f, null))
    }

    @Test
    fun `stretched nine-slice keeps corners and stretches edges and centre`() {
        // A 32 x 32 region with 4 px borders over 100 x 50 at scale 2: corners 8 x 8 on screen.
        val qs = build(0f, 0f, 100f, 50f, 0f, 0f, 32f, 32f, NineSlice.all(4), 2f)
        assertEquals(9, qs.size)
        assertEquals(Q(0f, 0f, 8f, 8f, 0f, 0f, 4f, 4f), qs[0])
        assertEquals(Q(8f, 0f, 92f, 8f, 4f, 0f, 28f, 4f), qs[1])
        assertEquals(Q(92f, 42f, 100f, 50f, 28f, 28f, 32f, 32f), qs[8])
        assertEquals(Q(8f, 8f, 92f, 42f, 4f, 4f, 28f, 28f), qs[4])
        assertEquals(5000f, area(qs), 1e-3f)
    }

    @Test
    fun `tiled edges repeat along their side and cut the last copy`() {
        // Region 12 x 12, borders 4: the top edge's source is 4 px wide, the box's top edge 30 - 8 = 22 px.
        val qs = build(0f, 0f, 30f, 12f, 0f, 0f, 12f, 12f, NineSlice.all(4, edges = SliceFill.TILE), 1f)
        val top = qs.filter { it.y0 == 0f && it.x0 >= 4f && it.x1 <= 26f }
        assertEquals(6, top.size, "22 px in 4 px copies: five whole and one of 2 px")
        assertEquals(Q(4f, 0f, 8f, 4f, 4f, 0f, 8f, 4f), top[0])
        assertEquals(Q(24f, 0f, 26f, 4f, 4f, 0f, 6f, 4f), top.last())
        // The centre stays one stretched quad.
        assertEquals(1, qs.count { it.x0 == 4f && it.y0 == 4f })
        assertEquals(360f, area(qs), 1e-3f)
    }

    @Test
    fun `left and right edges tile down, the centre tiles both ways`() {
        val qs = build(0f, 0f, 14f, 14f, 0f, 0f, 6f, 6f, NineSlice(2, 2, 2, 2, SliceFill.TILE, SliceFill.TILE), 1f)
        val left = qs.filter { it.x0 == 0f && it.y0 >= 2f && it.y1 <= 12f }
        assertEquals(5, left.size)
        assertTrue(left.all { it.u0 == 0f && it.u1 == 2f && it.v0 == 2f && it.v1 == 4f })
        val centre = qs.filter { it.x0 >= 2f && it.x1 <= 12f && it.y0 >= 2f && it.y1 <= 12f }
        assertEquals(25, centre.size)
        assertEquals(196f, area(qs), 1e-3f)
    }

    @Test
    fun `tiled without borders fills the box from the top-left`() {
        val qs = build(0f, 0f, 20f, 10f, 0f, 0f, 8f, 8f, NineSlice.TILED, 1f)
        assertEquals(6, qs.size)
        assertEquals(Q(16f, 8f, 20f, 10f, 0f, 0f, 4f, 2f), qs.last())
        assertEquals(200f, area(qs), 1e-3f)
    }

    @Test
    fun `borders wider than the box shrink in proportion`() {
        // Borders 6 + 2 at scale 1 in a 4 px wide box: 3 + 1 on screen, the middle column gone.
        val qs = build(0f, 0f, 4f, 20f, 0f, 0f, 16f, 16f, NineSlice(6, 0, 2, 0), 1f)
        assertTrue(qs.none { it.x0 > 0f && it.x1 < 4f && it.x1 - it.x0 > 0f && it.u0 == 6f })
        assertEquals(Q(0f, 0f, 3f, 20f, 0f, 0f, 6f, 16f), qs[0])
        assertEquals(Q(3f, 0f, 4f, 20f, 14f, 0f, 16f, 16f), qs[1])
        assertEquals(80f, area(qs), 1e-3f)
    }

    @Test
    fun `an empty box or region draws nothing`() {
        assertEquals(0, build(5f, 5f, 5f, 9f, 0f, 0f, 8f, 8f, null).size)
        assertEquals(0, build(0f, 0f, 9f, 9f, 0f, 0f, 0f, 8f, NineSlice.all(2)).size)
    }

    @Test
    fun `a tiny scale stretches instead of making thousands of tiles`() {
        val qs = build(0f, 0f, 1000f, 10f, 0f, 0f, 1f, 1f, NineSlice.TILED, 0.5f)
        assertTrue(qs.size <= SpriteQuads.MAX_TILES)
    }

    @Test
    fun `png size comes from the IHDR header`() {
        val header = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0, 0, 0, 13, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0, 0, 0, 200.toByte(), 0, 0, 1, 0,
        )
        val packed = KitSprites.pngSize(header)!!
        assertEquals(200, (packed ushr 32).toInt())
        assertEquals(256, packed.toInt())
        assertNull(KitSprites.pngSize(header.copyOf(20)))
        assertNull(KitSprites.pngSize(header.copyOf().also { it[1] = 0 }))
    }
}
