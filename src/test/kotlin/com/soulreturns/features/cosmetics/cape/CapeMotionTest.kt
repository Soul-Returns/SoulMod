package com.soulreturns.features.cosmetics.cape

import org.joml.Matrix4f
import org.joml.Vector3f
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The cape in motion, headless (rule://cosmetics, "Capes"): a scripted wearer (the renderer's own [CapeBody]) walks,
 * strafes, circles with a fixed facing, sprints, spins, falls and teleports while every node of every frame is checked
 * against the body (true model volumes, no margin), the shoulder plane, the side cone and its length from the pin;
 * after each motion the cloth has to settle.
 */
class CapeMotionTest {
    private class Stats {
        var frames = 0
        var maxPinRatio = 0f
        var maxLinkRatio = 0f
        var insideNodes = 0
        var maxDepth = 0f
        var maxEdgeDepth = 0f
        var frontNodes = 0
        var maxFront = 0f
        var maxSideDeg = 0f
        var nan = false
        var settle = 0f
        var crossings = 0
        var maxHemSpeed = 0f
        var pinRow = 0
        var linkRow = 0
        var maxExcess = 0f
        var hemRatio = 0f

        /** Closest a node over the back came to it (px; the back is body z 2). */
        var minBack = Float.MAX_VALUE

        /** Largest turn of the hem's direction from one frame to the next (degrees), and the narrowest hem (of its width). */
        var maxTurn = 0f
        var minHemWidth = Float.MAX_VALUE
        var turnAt = 0
        var excessAt = 0
        var excessNode = 0
        val excessL = Vector3f()
        val excessPin = Vector3f()
        var excessArm = 0f
        var excessYaw = 0f
        var insideAt = 0
        var insideNode = 0
        val insideL = Vector3f()
        var sideAt = 0
        var sideNode = 0
        val sideL = Vector3f()
        val sidePin = Vector3f()
        val dir = FloatArray(3)
        var hasDir = false
    }

    /** A motion: target velocity forward and to the right (blocks/s), yaw rate (deg/s) and extras, by time. */
    private class Script(
        val name: String,
        val moveFor: Float,
        val fwd: (Float) -> Float = { 0f },
        val right: (Float) -> Float = { 0f },
        val yawRate: (Float) -> Float = { 0f },
        val fallFor: Float = 0f,
        val teleportAt: Float = -1f,
        /** Spins, falls and jolts may flare the cape out to the side; walking motions keep it in the side cone. */
        val flares: Boolean = false,
    )

    private class Rig(val cloth: ClothParams) {
        val w = CapeWearer(phase = 0.7f)
        val env = ClothEnv()
        val pose = CapeBody.Pose()
        val root = Matrix4f()
        val scaled = Matrix4f()
        val bodyInv = Matrix4f()
        val part = Matrix4f()
        val v = Vector3f()
        var x = 0.0
        var y = 0.0
        var z = 0.0
        var vx = 0f
        var vy = 0f
        var vz = 0f
        /** Where the head looks (the camera, the scripts move relative to it) and where the body faces (degrees). */
        var yaw = 0f
        var bodyYaw = 0f
        var walkPos = 0f
        var anim = 0f
        var now = 1_000_000_000L
        var armR = 0f
        var armL = 0f

        init {
            w.prepare("c", cloth, fineWanted = true)
        }

        fun frame(dt: Float, fwd: Float, right: Float, yawRate: Float, falling: Boolean) {
            yaw += yawRate * dt
            val a = Math.toRadians(yaw.toDouble())
            val fx = (-sin(a)).toFloat()
            val fz = cos(a).toFloat()
            val rx = (-cos(a)).toFloat()
            val rz = (-sin(a)).toFloat()
            val tx = fwd * fx + right * rx
            val tz = fwd * fz + right * rz
            // A player gets up to speed (and stops) in about a tenth of a second.
            val k = min(1f, dt / 0.1f)
            vx += (tx - vx) * k
            vz += (tz - vz) * k
            vy = if (falling) max(vy - 32f * dt, -40f) else 0f
            x += vx * dt; y += vy * dt; z += vz * dt
            val speed = sqrt(vx * vx + vz * vz)
            // Vanilla's walk animation: its speed eases towards the distance per tick (times 4) by 0.4 a tick.
            anim += (min(1f, speed / 20f * 4f) - anim) * (1f - Math.pow(0.6, dt * 20.0).toFloat())
            walkPos += anim * 20f * dt
            pose.legSwing = cos(walkPos * 0.6662f) * 1.4f * anim
            // Vanilla's body turn (LivingEntity.tick, tickHeadTurn): towards the motion (backwards when backing up),
            // 0.3 a tick, at most 50° from the head.
            var target = bodyYaw
            if (speed > 1f) {
                target = Math.toDegrees(atan2(vz.toDouble(), vx.toDouble())).toFloat() - 90f
                val g = abs(wrap(yaw) - target)
                if (g > 95f && g < 265f) target -= 180f
            }
            bodyYaw += wrap(target - bodyYaw) * (1f - Math.pow(0.7, dt * 20.0).toFloat())
            val g = wrap(yaw - bodyYaw)
            if (abs(g) > 50f) bodyYaw += g - kotlin.math.sign(g) * 50f
            pose.headYaw = Math.toRadians(wrap(yaw - bodyYaw).toDouble()).toFloat()
            armR = -pose.legSwing / 1.4f
            armL = pose.legSwing / 1.4f
            root.identity().rotateY(Math.toRadians(180.0 - bodyYaw).toFloat()).scale(-0.9375f, -0.9375f, 0.9375f).translate(0f, -1.501f, 0f)
            CapeBody.fill(w, env, root, root, cloth, pose, colliders = true)
            env.material(cloth)
            env.gx = 0f; env.gy = -ClothEnv.GRAVITY; env.gz = 0f
            env.airX = 0f; env.airY = 0f; env.airZ = 0f
            now += (dt * 1e9).toLong()
            w.simulate(now, x, y, z, env)
        }

        fun teleport(dx: Double) {
            x += dx
        }

        /** Node [i] in the body's model pixels (x across, y down from the shoulders, z backwards). */
        fun local(i: Int, out: Vector3f): Vector3f {
            val p = w.sim.pos
            out.set(p[i * 3] - w.prevOffX, p[i * 3 + 1] - w.prevOffY, p[i * 3 + 2] - w.prevOffZ)
            bodyInv.set(root).scale(1f / 16f).invertAffine().transformPosition(out)
            return out
        }

        /** How deep (model px) the body-local point [p] is inside the body; 0 = outside. */
        fun depth(p: Vector3f): Float {
            var d = box(p, -4f, 0f, -2f, 4f, 12f, 2f)
            head.identity().rotateY(pose.headYaw).invertAffine().transformPosition(q.set(p))
            d = max(d, box(q, -4f, -8f, -4f, 4f, 0f, 4f))
            d = max(d, part(p, -5f, 2f, 0f, armR, -3f, -2f, -2f, 1f, 10f, 2f))
            d = max(d, part(p, 5f, 2f, 0f, armL, -1f, -2f, -2f, 3f, 10f, 2f))
            d = max(d, part(p, -1.9f, 12f, 0f, pose.legSwing, -2f, 0f, -2f, 2f, 12f, 2f))
            d = max(d, part(p, 1.9f, 12f, 0f, -pose.legSwing, -2f, 0f, -2f, 2f, 12f, 2f))
            return d
        }

        private val q = Vector3f()
        private val head = Matrix4f()

        private fun wrap(deg: Float): Float {
            var d = deg % 360f
            if (d >= 180f) d -= 360f
            if (d < -180f) d += 360f
            return d
        }

        private fun part(p: Vector3f, px: Float, py: Float, pz: Float, rot: Float, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Float {
            part.identity().translate(px, py, pz).rotateX(rot).invertAffine()
            part.transformPosition(q.set(p))
            return box(q, x0, y0, z0, x1, y1, z1)
        }

        private fun box(p: Vector3f, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Float {
            val d = minOf(minOf(p.x - x0, x1 - p.x), minOf(p.y - y0, y1 - p.y), minOf(p.z - z0, z1 - p.z))
            return max(0f, d)
        }
    }

    private val a = Vector3f()
    private val b = Vector3f()
    private val m = Vector3f()

    private fun feet(rig: Rig): FloatArray {
        val sim = rig.w.sim
        return FloatArray(sim.n * 3) { k -> sim.pos[k] - (if (k % 3 == 0) rig.w.prevOffX else if (k % 3 == 1) rig.w.prevOffY else rig.w.prevOffZ) }
    }

    private fun rms(p: FloatArray, q: FloatArray): Float {
        var sum = 0f
        for (k in p.indices) sum += (p[k] - q[k]) * (p[k] - q[k])
        return sqrt(sum / (p.size / 3))
    }

    private fun run(cloth: ClothParams, s: Script, fps: Int = 60, settleFor: Float = 3f): Stats {
        val rig = Rig(cloth)
        val st = Stats()
        val dt = 1f / fps
        // Hang still first, so the motion starts from the rest pose; the resting sway's speed is the floor for settling.
        // Speeds are averaged over a tenth of a second: at rest the cloth steps at half the frame rate.
        val window = fps / 10
        var calm = 0f
        var calmLo = Float.MAX_VALUE
        var calmHi = -Float.MAX_VALUE
        val hemRow = (rig.w.sim.rows - 1) * rig.w.sim.cols
        val hang = ArrayList<FloatArray>()
        repeat(fps * 6) { f ->
            rig.frame(dt, 0f, 0f, 0f, false)
            hang.add(feet(rig))
            if (f >= fps * 2) {
                // Over a whole cycle of the resting sway (about five seconds).
                calm = max(calm, rms(hang[f], hang[f - window]) / (window * dt))
                var hz = 0f
                for (c in 0 until rig.w.sim.cols) hz += rig.local(hemRow + c, a).z
                calmLo = minOf(calmLo, hz / rig.w.sim.cols)
                calmHi = max(calmHi, hz / rig.w.sim.cols)
            }
        }
        val settled = max(SETTLE_SPEED, calm * 2f)
        // A swing counts once it goes further than the resting sway does.
        val swing = max(SWING_PX, calmHi - calmLo)
        val total = s.moveFor + settleFor
        var t = 0f
        var teleported = false
        val hem = (rig.w.sim.rows - 1) * rig.w.sim.cols
        val hemTrace = ArrayList<Float>()
        val speedTrace = ArrayList<Float>()
        val frames = ArrayList<FloatArray>()
        var prev: FloatArray? = null
        while (t < total) {
            val moving = t < s.moveFor
            if (moving && s.teleportAt >= 0f && t >= s.teleportAt && !teleported) {
                rig.teleport(2.5)
                teleported = true
            }
            rig.frame(dt, if (moving) s.fwd(t) else 0f, if (moving) s.right(t) else 0f, if (moving) s.yawRate(t) else 0f, t < s.fallFor)
            t += dt
            check(rig, st)
            val sim = rig.w.sim
            val cur = FloatArray(sim.n * 3) { k -> sim.pos[k] - (if (k % 3 == 0) rig.w.prevOffX else if (k % 3 == 1) rig.w.prevOffY else rig.w.prevOffZ) }
            val p = prev
            if (p != null) {
                var sum = 0f
                for (k in cur.indices) {
                    val d = cur[k] - p[k]
                    sum += d * d
                }
                val hk = (hem + sim.cols / 2) * 3
                val hs = sqrt((cur[hk] - p[hk]).let { it * it } + (cur[hk + 1] - p[hk + 1]).let { it * it } + (cur[hk + 2] - p[hk + 2]).let { it * it }) / dt
                if (!moving) {
                    frames.add(cur)
                    if (frames.size > window) speedTrace.add(rms(cur, frames[frames.size - 1 - window]) / (window * dt))
                }
                if (moving) st.maxHemSpeed = max(st.maxHemSpeed, hs)
            }
            prev = cur
            if (!moving) {
                var hz = 0f
                for (c in 0 until sim.cols) hz += rig.local(hem + c, a).z
                hemTrace.add(hz / sim.cols)
            }
        }
        // Settled: the last moment the cloth still moved faster than a slow drift.
        var last = -1
        for (i in speedTrace.indices) if (speedTrace[i] > settled) last = i
        st.settle = (last + 1 + window) * dt
        // Swings: sign changes of the hem's depth against where it ends, counted beyond a pixel either side.
        val end = hemTrace.last()
        var sign = 0
        for (h in hemTrace) {
            val d = h - end
            if (abs(d) < swing) continue
            val sg = if (d > 0f) 1 else -1
            if (sign != 0 && sg != sign) st.crossings++
            sign = sg
        }
        return st
    }

    private fun check(rig: Rig, st: Stats) {
        val sim = rig.w.sim
        val cols = sim.cols
        st.frames++
        for (i in 0 until sim.n) {
            val k = i * 3
            val px = sim.pos[k]; val py = sim.pos[k + 1]; val pz = sim.pos[k + 2]
            if (!px.isFinite() || !py.isFinite() || !pz.isFinite()) { st.nan = true; return }
            if (i < cols) continue
            val c = i % cols
            val pin = c * 3
            val ex = px - sim.pos[pin]; val ey = py - sim.pos[pin + 1]; val ez = pz - sim.pos[pin + 2]
            val dist = sqrt(ex * ex + ey * ey + ez * ez)
            val ratio = dist / sim.pinRest(i)
            if (ratio > st.maxPinRatio) { st.maxPinRatio = ratio; st.pinRow = i / cols }
            val excess = (dist - sim.pinRest(i) * (1f + rig.cloth.stretch)) / CapeWearer.PX
            if (excess > st.maxExcess) {
                st.maxExcess = excess; st.excessAt = st.frames; st.excessNode = i
                rig.local(i, st.excessL); rig.local(c, st.excessPin); st.excessArm = rig.armR; st.excessYaw = rig.pose.headYaw
            }
            if (i / cols >= sim.rows / 2) st.hemRatio = max(st.hemRatio, ratio)
            val up = i - cols
            val ux = px - sim.pos[up * 3]; val uy = py - sim.pos[up * 3 + 1]; val uz = pz - sim.pos[up * 3 + 2]
            val lr = sqrt(ux * ux + uy * uy + uz * uz) / sim.downRest(up)
            if (lr > st.maxLinkRatio) { st.maxLinkRatio = lr; st.linkRow = i / cols }
            rig.local(i, a)
            val d = rig.depth(a)
            if (d > 0.05f) { st.insideNodes++; st.insideAt = st.frames; st.insideNode = i; st.insideL.set(a) }
            st.maxDepth = max(st.maxDepth, d)
            if (a.z < FRONT_PX - 0.05f) st.frontNodes++
            st.maxFront = max(st.maxFront, FRONT_PX - a.z)
            if (i / cols >= sim.rows / 2) {
                rig.local(c, b)
                val dx = abs(a.x - b.x)
                val along = sqrt((a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))
                val deg = Math.toDegrees(atan2(dx, along).toDouble()).toFloat()
                if (deg > st.maxSideDeg) { st.maxSideDeg = deg; st.sideAt = st.frames; st.sideNode = i; st.sideL.set(a); st.sidePin.set(b) }
            }
            if (a.x > -4f && a.x < 4f && a.y > 0f && a.y < 12f && a.z > 0f) st.minBack = minOf(st.minBack, a.z - 2f)
            // The mesh between the nodes: the middle of each edge up and to the left.
            rig.local(up, b)
            st.maxEdgeDepth = max(st.maxEdgeDepth, rig.depth(m.set(a).add(b).mul(0.5f)))
            if (c > 0) {
                rig.local(i - 1, b)
                st.maxEdgeDepth = max(st.maxEdgeDepth, rig.depth(m.set(a).add(b).mul(0.5f)))
            }
        }
        // The hem's direction from the shoulders as seen in the world (a body turning under the cape is no snap), and its
        // width: a flip between sides or a twist into a rope shows here.
        val hem = (sim.rows - 1) * cols
        var hx = 0f; var hy = 0f; var hz = 0f
        for (c in 0 until cols) {
            hx += sim.pos[(hem + c) * 3] - sim.pos[c * 3]
            hy += sim.pos[(hem + c) * 3 + 1] - sim.pos[c * 3 + 1]
            hz += sim.pos[(hem + c) * 3 + 2] - sim.pos[c * 3 + 2]
        }
        val hl = sqrt(hx * hx + hy * hy + hz * hz)
        if (hl > 1e-4f) {
            hx /= hl; hy /= hl; hz /= hl
            if (st.hasDir) {
                val dot = (hx * st.dir[0] + hy * st.dir[1] + hz * st.dir[2]).coerceIn(-1f, 1f)
                val turn = Math.toDegrees(kotlin.math.acos(dot).toDouble()).toFloat()
                if (turn > st.maxTurn) { st.maxTurn = turn; st.turnAt = st.frames }
            }
            st.dir[0] = hx; st.dir[1] = hy; st.dir[2] = hz; st.hasDir = true
        }
        rig.local(hem, a); rig.local(hem + cols - 1, b)
        st.minHemWidth = minOf(st.minHemWidth, a.distance(b) / (10f * rig.cloth.width * rig.cloth.taper))
    }

    private val scripts = listOf(
        Script("walk", 3f, fwd = { WALK }),
        Script("backward", 3f, fwd = { -WALK }),
        Script("strafe left", 3f, right = { -WALK }),
        Script("strafe right", 3f, right = { WALK }),
        // The owner's case: W, D, S, A, a second each, facing one way.
        Script("circle", 10f, fwd = { t -> when ((t % 4f).toInt()) { 0 -> WALK; 2 -> -WALK; else -> 0f } },
            right = { t -> when ((t % 4f).toInt()) { 1 -> WALK; 3 -> -WALK; else -> 0f } }),
        Script("sprint", 3f, fwd = { SPRINT }),
        Script("spin", 2f, yawRate = { 720f }, flares = true),
        Script("fall", 1.2f, fallFor = 1.2f, flares = true),
        Script("teleport", 3f, fwd = { WALK }, teleportAt = 1.5f, flares = true),
    )

    private fun params(): List<Pair<String, ClothParams>> {
        val out = ArrayList<Pair<String, ClothParams>>()
        out.add("default" to ClothParams())
        out.add("owner" to ClothParams.parse(params(OWNER)))
        var lo = ClothParams()
        var hi = ClothParams()
        for (k in ClothKey.entries) { lo = lo.with(k, k.min); hi = hi.with(k, k.max) }
        out.add("all min" to lo)
        out.add("all max" to hi)
        for (k in PHYSICS) {
            out.add("${k.json} min" to ClothParams().with(k, k.min))
            out.add("${k.json} max" to ClothParams().with(k, k.max))
        }
        out.add("heavy stiff cloak" to ClothParams().with(ClothKey.STIFFNESS, 1f).with(ClothKey.WEIGHT, 1f).with(ClothKey.DRAG, 0.3f))
        return out
    }

    private fun params(json: String) = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject

    @Test
    fun `capes stay behind and outside the body, never stretch, and settle`() {
        val lines = ArrayList<String>()
        lines.add(String.format(Locale.ROOT, "%-18s %-12s %6s %3s %5s %6s %6s %3s %5s %6s %6s %5s %6s %6s %5s %3s %6s %5s", "params", "motion",
            "pin", "row", "expx", "hem", "link", "row", "in", "depth", "edge", "front", "fpx", "side", "settl", "x", "hemv", "turn"))
        val failures = ArrayList<String>()
        for ((pn, p) in params()) for (s in scripts) {
            val st = run(p, s)
            lines.add(String.format(Locale.ROOT, "%-18s %-12s %6.3f %3d %5.2f %6.3f %6.3f %3d %5d %6.2f %6.2f %5d %6.2f %6.1f %5.2f %3d %6.1f %5.1f", pn, s.name,
                st.maxPinRatio, st.pinRow, st.maxExcess, st.hemRatio, st.maxLinkRatio, st.linkRow, st.insideNodes, st.maxDepth, st.maxEdgeDepth, st.frontNodes, st.maxFront,
                st.maxSideDeg, st.settle, st.crossings, st.maxHemSpeed, st.maxTurn))
            val give = 1f + p.stretch + 0.02f
            if (st.nan) failures.add("$pn/${s.name}: NaN")
            if (st.maxExcess > (if (s.flares) EXCESS_FLARE_PX else EXCESS_PX)) failures.add("$pn/${s.name}: ${st.maxExcess} px further from the pin than its length")
            if (st.maxDepth > 0.05f) failures.add("$pn/${s.name}: ${st.insideNodes} nodes inside, ${st.maxDepth} px")
            if (st.maxEdgeDepth > EDGE_PX) failures.add("$pn/${s.name}: an edge ${st.maxEdgeDepth} px inside")
            if (st.maxFront > 0.05f) failures.add("$pn/${s.name}: ${st.frontNodes} nodes in front, ${st.maxFront} px")
            if (!s.flares && st.maxSideDeg > SIDE_DEG + 2f) failures.add("$pn/${s.name}: ${st.maxSideDeg}° to the side")
            if (st.settle > (if (s.flares) SETTLE_FLARE_S else SETTLE_S)) failures.add("$pn/${s.name}: settles after ${st.settle} s")
            if (st.crossings > (if (s.flares) 3 else 1)) failures.add("$pn/${s.name}: swings back ${st.crossings} times")
        }
        File("build/cape-motion.txt").writeText(lines.joinToString("\n") + "\n\n" + failures.joinToString("\n") + "\n")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** Walking motions at SkyBlock speeds (100 %, 400 %, 600 % of a walk): backward, sideways, diagonals, the circle. */
    private fun fast(speed: Float): List<Script> {
        val v = WALK * speed
        val d = v / sqrt(2f)
        return listOf(
            Script("back x$speed", 3f, fwd = { -v }),
            Script("left x$speed", 3f, right = { -v }),
            Script("right x$speed", 3f, right = { v }),
            Script("W+A x$speed", 3f, fwd = { d }, right = { -d }),
            Script("S+D x$speed", 3f, fwd = { -d }, right = { d }),
            Script("circle x$speed", 8f, fwd = { t -> when ((t % 4f).toInt()) { 0 -> v; 2 -> -v; else -> 0f } },
                right = { t -> when ((t % 4f).toInt()) { 1 -> v; 3 -> -v; else -> 0f } }),
        )
    }

    @Test
    fun `fast backward and sideways motion stays calm, visible and outside the body`() {
        val lines = ArrayList<String>()
        lines.add(String.format(Locale.ROOT, "%-8s %-14s %5s %5s %6s %5s %6s %6s %6s %5s %6s %5s %5s", "params", "motion",
            "in", "depth", "edge", "front", "back", "side", "turn", "at s", "width", "expx", "settl"))
        val failures = ArrayList<String>()
        for ((pn, p) in listOf("default" to ClothParams(), "owner" to ClothParams.parse(params(OWNER)))) {
            for (speed in listOf(1f, 4f, 6f)) for (s in fast(speed)) {
                val st = run(p, s)
                lines.add(String.format(Locale.ROOT, "%-8s %-14s %5d %5.2f %6.2f %5d %6.2f %6.1f %6.1f %5.2f %6.2f %5.2f %5.2f", pn, s.name,
                    st.insideNodes, st.maxDepth, st.maxEdgeDepth, st.frontNodes, st.minBack, st.maxSideDeg, st.maxTurn, st.turnAt / 60f,
                    st.minHemWidth, st.maxExcess, st.settle))
                val n = "$pn/${s.name}"
                if (st.nan) failures.add("$n: NaN")
                if (st.maxDepth > 0.05f) failures.add("$n: ${st.insideNodes} nodes inside, ${st.maxDepth} px (node ${st.insideNode} at ${st.insideAt / 60f} s, ${st.insideL})")
                if (st.maxEdgeDepth > EDGE_PX) failures.add("$n: an edge ${st.maxEdgeDepth} px inside")
                if (st.maxFront > 0.05f) failures.add("$n: ${st.frontNodes} nodes in front, ${st.maxFront} px")
                if (st.minBack < BACK_PX) failures.add("$n: ${st.minBack} px off the back")
                if (st.maxSideDeg > SIDE_DEG + 2f) failures.add("$n: ${st.maxSideDeg}° to the side at ${st.sideAt / 60f} s, node ${st.sideNode} ${st.sideL} pin ${st.sidePin}")
                if (st.maxTurn > TURN_DEG) failures.add("$n: the hem turns ${st.maxTurn}° in a frame")
                if (st.minHemWidth < HEM_WIDTH) failures.add("$n: the hem narrows to ${st.minHemWidth} of its width")
                if (st.maxExcess > EXCESS_PX) failures.add("$n: ${st.maxExcess} px further from the pin than its length (node ${st.excessNode} at ${st.excessAt / 60f} s, ${st.excessL} pin ${st.excessPin} armR ${st.excessArm} head ${st.excessYaw})")
                if (st.settle > SETTLE_S) failures.add("$n: settles after ${st.settle} s")
            }
        }
        File("build/cape-motion-fast.txt").writeText(lines.joinToString("\n") + "\n\n" + failures.joinToString("\n") + "\n")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    companion object {
        const val WALK = 4.317f
        const val SPRINT = 5.612f
        const val OWNER = """{"length":1.22,"width":1.15,"taper":1.21,"round":0.25,"stretch":0.13,"stiffness":1.0,"weight":1.0,"drag":0.3}"""
        val PHYSICS = listOf(ClothKey.STIFFNESS, ClothKey.WEIGHT, ClothKey.DRAG, ClothKey.DAMPING, ClothKey.STRETCH, ClothKey.WIND,
            ClothKey.SWAY, ClothKey.RIPPLE, ClothKey.BILLOW, ClothKey.LENGTH, ClothKey.TAPER)

        /** The shoulder plane the cloth stays behind (body z, model px; the body is -2..2 deep, the back at +2). */
        const val FRONT_PX = -1f
        const val SIDE_DEG = 55f
        const val EDGE_PX = 0.7f
        const val EXCESS_PX = 2f
        const val EXCESS_FLARE_PX = 2.5f

        /** Over the back the cloth's middle stays this far off it (px): its inner face clears the skin's outer layer. */
        const val BACK_PX = 0.8f
        const val TURN_DEG = 12f
        const val HEM_WIDTH = 0.4f
        const val SETTLE_SPEED = 0.06f
        const val SETTLE_S = 1.5f
        const val SETTLE_FLARE_S = 2.5f
        const val SWING_PX = 1f
    }
}
