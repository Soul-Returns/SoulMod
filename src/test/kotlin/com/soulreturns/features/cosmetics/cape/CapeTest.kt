package com.soulreturns.features.cosmetics.cape

import com.soulreturns.features.cosmetics.CosmeticCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.joml.Matrix4f
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CapeTest {
    private fun params(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    // ------------------------------------------------------------------ params

    @Test
    fun `missing cloth uses the defaults, odd values clamp or fall back`() {
        val plain = assertNotNull(CapeSpec.parse(params("""{"image":"image"}""")))
        assertEquals(ClothParams(), plain.cloth)
        assertNull(plain.animation)
        assertEquals(1, plain.frames)

        val odd = assertNotNull(CapeSpec.parse(params("""{"cloth":{"length":9,"width":0.1,"stiffness":"x","weight":-3,"wind":0.75,"extra":1}}""")))
        assertEquals("image", odd.image)
        assertEquals(1.6f, odd.cloth.length)
        assertEquals(0.7f, odd.cloth.width)
        assertEquals(0.5f, odd.cloth.stiffness)
        assertEquals(0f, odd.cloth.weight)
        assertEquals(0.75f, odd.cloth.wind)
    }

    @Test
    fun `an animation needs a frame count the strip can be cut by`() {
        val a = assertNotNull(CapeSpec.parse(params("""{"animation":{"frames":8,"frameMs":5,"blend":true}}"""))).animation
        assertEquals(CapeAnimation(8, 30, true), a)
        assertEquals(CapeAnimation(4, 100, false), CapeSpec.parse(params("""{"animation":{"frames":4}}"""))?.animation)
        assertNull(CapeSpec.parse(params("""{"animation":{"frames":1}}""")))
        assertNull(CapeSpec.parse(params("""{"animation":{"frames":33}}""")))
        assertNull(CapeSpec.parse(params("""{"animation":{"frameMs":90}}""")))
        assertNull(CapeSpec.parse(params("""{"animation":"yes"}""")))
    }

    @Test
    fun `frames follow the wall clock and fade only with blend`() {
        val a = CapeAnimation(frames = 4, frameMs = 100, blend = true)
        assertEquals(0, a.frame(0))
        assertEquals(1, a.frame(150))
        assertEquals(3, a.frame(399))
        assertEquals(0, a.frame(400))
        assertEquals(0.5f, a.fade(150), 1e-4f)
        assertEquals(0f, CapeAnimation(4, 100, false).fade(150))
        // Same moment, same frame, whoever looks: the frame depends on the time only.
        assertEquals(a.frame(1_764_460_000_123L), CapeAnimation(4, 100, true).frame(1_764_460_000_123L))
    }

    // ------------------------------------------------------------------ images

    private fun pngHeader(w: Int, h: Int): ByteArray {
        val b = ByteArray(33)
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(b)
        b[11] = 13
        "IHDR".toByteArray().copyInto(b, 12)
        java.nio.ByteBuffer.wrap(b, 16, 8).putInt(w).putInt(h)
        return b
    }

    @Test
    fun `only PNGs in the cape layout at 1x 2x or 4x, strips cut exactly`() {
        assertEquals(64 to 32, CapeImage.pngSize(pngHeader(64, 32)))
        assertNull(CapeImage.pngSize("GIF89a not a png at all.....".toByteArray()))
        assertTrue(CapeImage.validStrip(64, 32, 1))
        assertTrue(CapeImage.validStrip(128, 64, 1))
        assertTrue(CapeImage.validStrip(256, 128, 1))
        assertFalse(CapeImage.validStrip(64, 64, 1))
        assertFalse(CapeImage.validStrip(22, 17, 1))
        assertFalse(CapeImage.validStrip(512, 256, 1))
        assertTrue(CapeImage.validStrip(64, 256, 8))
        assertFalse(CapeImage.validStrip(64, 256, 4))
        assertFalse(CapeImage.validStrip(64, 250, 8))
        assertTrue(CapeImage.plausible(256, 128 * 32))
        assertFalse(CapeImage.plausible(64, 33))
    }

    @Test
    fun `asset caps are per kind`() {
        assertEquals(256L * 1024, CosmeticCodec.maxAssetBytes("cape_texture"))
        assertEquals(16L * 1024, CosmeticCodec.maxAssetBytes("badge"))
        val sha = "b".repeat(64)
        fun row(kind: String, size: Int) = Json.parseToJsonElement(
            """{"id":"x","kind":"$kind","slot":"s","name":"X","assets":{"image":{"sha256":"$sha","size":$size}}}""",
        )
        assertNotNull(CosmeticCodec.parseEntry(row("cape_texture", 200 * 1024)))
        assertNull(CosmeticCodec.parseEntry(row("cape_texture", 257 * 1024)))
        assertNull(CosmeticCodec.parseEntry(row("badge", 20 * 1024)))
    }

    // ------------------------------------------------------------------ texture lifecycle

    @Test
    fun `idle values are released, used ones stay, the cap evicts the least recently used`() {
        val released = ArrayList<String>()
        val cache = IdleCache<String, String>(idleMs = 1000, max = 2) { released += it }
        cache.put("a", "A", 0)
        cache.put("b", "B", 0)
        assertEquals("A", cache.get("a", 900))
        cache.sweep(1500)
        assertEquals(listOf("B"), released)
        assertEquals(1, cache.size)
        cache.put("c", "C", 1600)
        cache.get("a", 1700)
        cache.put("d", "D", 1800)
        assertEquals(listOf("B", "C"), released)
        cache.clear()
        assertEquals(setOf("B", "C", "A", "D"), released.toSet())
    }

    // ------------------------------------------------------------------ cloth

    private fun anchors(cols: Int, width: Float, x: Float = 0f, y: Float = 0f, z: Float = 0f) =
        FloatArray(cols * 3) { i -> if (i % 3 == 0) x - width / 2 + width * (i / 3) / (cols - 1) else if (i % 3 == 1) y else z }

    private fun finite(a: FloatArray) = a.all { it.isFinite() }

    @Test
    fun `a cape laid out sideways falls and hangs straight down`() {
        val sim = ClothSim(5, 11)
        val a = anchors(5, 0.6f)
        sim.drape(a, 0.6f, 1f, 0f, 0f, 1f)
        val env = ClothEnv()
        repeat(240 * 3) { sim.step(1f / 120f, a, env) }
        val bottom = (10 * 5 + 2) * 3
        assertTrue(finite(sim.pos))
        assertEquals(-1f, sim.pos[bottom + 1], 0.06f)
        assertEquals(0f, sim.pos[bottom + 2], 0.08f)
    }

    @Test
    fun `violent shaking never stretches it or blows it up`() {
        val sim = ClothSim(6, 13)
        var a = anchors(6, 0.6f)
        sim.drape(a, 0.6f, 1f, 0f, -1f, 0f)
        val env = ClothEnv()
        for (i in 0 until 120 * 4) {
            val t = i / 120f
            // Up to ~10 blocks/s of shoulder motion in every direction: harder than sprinting, jumping and turning at once.
            a = anchors(6, 0.6f, x = sin(t * 9f) * 0.8f, y = sin(t * 7f) * 0.5f, z = sin(t * 12f) * 0.8f)
            sim.step(1f / 120f, a, env)
            assertTrue(finite(sim.pos))
        }
        for (r in 0 until 12) for (c in 0 until 6) {
            val k = (r * 6 + c) * 3
            val j = k + 6 * 3
            val d = sqrt((sim.pos[j] - sim.pos[k]).let { it * it } + (sim.pos[j + 1] - sim.pos[k + 1]).let { it * it } + (sim.pos[j + 2] - sim.pos[k + 2]).let { it * it })
            assertTrue(d <= sim.dy * 1.15f, "row $r col $c stretched to ${d / sim.dy}")
        }
    }

    @Test
    fun `the body box keeps the cloth outside`() {
        val sim = ClothSim(5, 11)
        // Anchors just behind a box whose back face is z = 0; the drape points into the box.
        val a = anchors(5, 0.5f, y = 0f, z = 0.04f)
        sim.drape(a, 0.5f, 0.9f, 0f, 0f, -1f)
        val env = ClothEnv()
        env.boxes[0].set(Matrix4f().scale(1f / 16f, -1f / 16f, 1f / 16f), -8f, 0f, -8f, 8f, 16f, 0f, margin = 0.6f, exits = ClothBox.ALL and (ClothBox.TOP or ClothBox.FRONT).inv())
        env.boxCount = 1
        repeat(120 * 2) { sim.step(1f / 120f, a, env) }
        for (i in 5 until sim.n) {
            val y = sim.pos[i * 3 + 1]
            val z = sim.pos[i * 3 + 2]
            // Beside the box's height (its top is closed at y = 0, its bottom open), not on top of it.
            if (y > -1f && y < 0f) assertTrue(z >= 0.03f, "node $i inside the body at y $y z $z")
        }
    }

    @Test
    fun `wind blows it downwind`() {
        val sim = ClothSim(5, 11)
        val a = anchors(5, 0.6f)
        sim.drape(a, 0.6f, 1f, 0f, -1f, 0f)
        val env = ClothEnv()
        env.airZ = 6f
        repeat(120 * 3) { sim.step(1f / 120f, a, env) }
        assertTrue(sim.pos[(10 * 5 + 2) * 3 + 2] > 0.1f)
    }

    /** Runs a wearer walking forward at 4.3 blocks/s for one second at [fps]; the bottom middle node, feet frame. */
    private fun walk(fps: Int): FloatArray {
        val w = CapeWearer(phase = 0f)
        w.prepare("c", ClothParams(), fineWanted = true)
        val env = ClothEnv().apply { material(ClothParams()) }
        val cols = w.sim.cols
        val a = anchors(cols, w.widthBlocks(), y = 1.4f, z = 0.15f)
        a.copyInto(w.anchors)
        w.downX = 0f; w.downY = -1f; w.downZ = 0f
        val frames = fps
        for (f in 0..frames) {
            val t = f.toDouble() / fps
            w.simulate((t * 1e9).toLong() + 1, 0.0, 0.0, -4.3 * t, env)
        }
        val k = ((w.sim.rows - 1) * cols + cols / 2) * 3
        return floatArrayOf(w.render[k], w.render[k + 1], w.render[k + 2])
    }

    @Test
    fun `the same motion looks the same at 30 and 240 fps`() {
        val slow = walk(30)
        val fast = walk(240)
        assertTrue(finite(slow) && finite(fast))
        // Walking toward -z, the cape trails behind (+z) and lifts.
        assertTrue(fast[2] > 0.3f, "trails: ${fast[2]}")
        for (i in 0..2) assertTrue(abs(slow[i] - fast[i]) < 0.05f, "axis $i: ${slow[i]} vs ${fast[i]}")
    }

    @Test
    fun `a teleport lays the cape down instead of flinging it`() {
        val w = CapeWearer(phase = 0f)
        w.prepare("c", ClothParams(), fineWanted = true)
        val env = ClothEnv()
        val a = anchors(w.sim.cols, w.widthBlocks(), y = 1.4f, z = 0.15f)
        a.copyInto(w.anchors)
        w.simulate(1L, 0.0, 0.0, 0.0, env)
        w.simulate(16_000_000L, 0.0, 0.0, 0.0, env)
        w.simulate(32_000_000L, 5000.0, 64.0, -3000.0, env)
        for (i in 0 until w.sim.n) {
            val y = w.render[i * 3 + 1]
            assertTrue(y.isFinite() && y <= 1.41f && y > 1.4f - w.lengthBlocks() - 0.01f, "node $i at y $y")
        }
    }

    // ------------------------------------------------------------------ cloth keys and the Cape lab

    @Test
    fun `cloth keys clamp, and only changed ones go out`() {
        val p = ClothParams.parse(params("""{"taper":9,"round":0.5,"stretch":-1,"rippleSize":"big"}"""))
        assertEquals(1.5f, p.taper)
        assertEquals(0.5f, p.round)
        assertEquals(0f, p.stretch)
        assertEquals(1f, p.rippleSize)
        assertEquals("""{"taper":1.5,"round":0.5}""", p.toJson().toString())
        assertEquals("{}", ClothParams().toJson().toString())
        assertEquals(p, ClothParams.parse(p.toJson()))
        assertEquals(0.7f, ClothParams().with(ClothKey.WIDTH, 0.1f).width)
    }

    @Test
    fun `the lab reads its own copy, a whole params object or a bare cloth object`() {
        val tuned = ClothParams().with(ClothKey.LENGTH, 1.4f).with(ClothKey.STRETCH, 0.3f)
        assertEquals(tuned, CapeLab.parse(CapeLab.copyText(tuned)))
        assertEquals(tuned, CapeLab.parse("""{"image":"image","cloth":{"length":1.4,"stretch":0.3}}"""))
        assertEquals(tuned, CapeLab.parse("""{"length":1.4,"stretch":0.3}"""))
        assertNull(CapeLab.parse("""{"image":"image"}"""))
        assertNull(CapeLab.parse("not json"))
    }

    @Test
    fun `taper narrows the hem and a round hem lifts its corners`() {
        val sim = ClothSim(6, 13)
        val a = anchors(6, 0.6f, y = 0f, z = 0f)
        sim.drape(a, 0.6f, 1f, 0f, -1f, 0f, taper = 0.5f, round = 1f)
        val hem = 12 * 6
        val hemWidth = sim.pos[(hem + 5) * 3] - sim.pos[hem * 3]
        assertEquals(0.3f, hemWidth, 1e-3f)
        val corner = sim.pos[hem * 3 + 1]
        val middle = sim.pos[(hem + 2) * 3 + 1]
        assertTrue(corner > middle + 0.05f, "corner $corner, middle $middle")
    }

    @Test
    fun `stretchy cloth hangs longer, never past its give`() {
        fun hang(stretch: Float): Float {
            val sim = ClothSim(5, 11)
            val a = anchors(5, 0.6f, y = 0f, z = 0f)
            sim.drape(a, 0.6f, 1f, 0f, -1f, 0f)
            val env = ClothEnv().apply { this.stretch = stretch }
            repeat(60 * 3) { sim.step(1f / 60f, a, env) }
            return -sim.pos[(10 * 5 + 2) * 3 + 1]
        }
        val firm = hang(0f)
        val loose = hang(0.5f)
        assertTrue(firm <= 1.011f, "firm $firm")
        assertTrue(loose > firm + 0.1f && loose <= 1.511f, "loose $loose")
    }
}
