package com.soulreturns.features.cosmetics.cape

import org.joml.Matrix4f
import org.joml.Matrix4fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A box the cloth may not enter (a body part), in that part's model pixels: [toLocal] maps a simulation point into the
 * box's space, [toSim] back (both affine, row-major 3x4). The top face is open: a node is never pushed up through it
 * (the cape hangs from there).
 */
internal class ClothBox {
    val toLocal = FloatArray(12)
    val toSim = FloatArray(12)
    var x0 = 0f
    var y0 = 0f
    var z0 = 0f
    var x1 = 0f
    var y1 = 0f
    var z1 = 0f

    /** [feetFromLocal]: the part's model pixels into the feet frame (sim = feet + [ClothEnv.ox]...); bounds in model pixels. */
    fun set(feetFromLocal: Matrix4fc, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        write(feetFromLocal, toSim)
        write(scratch.set(feetFromLocal).invertAffine(), toLocal)
        this.x0 = x0; this.y0 = y0; this.z0 = z0
        this.x1 = x1; this.y1 = y1; this.z1 = z1
    }

    private val scratch = Matrix4f()

    private fun write(m: Matrix4fc, out: FloatArray) {
        out[0] = m.m00(); out[1] = m.m10(); out[2] = m.m20(); out[3] = m.m30()
        out[4] = m.m01(); out[5] = m.m11(); out[6] = m.m21(); out[7] = m.m31()
        out[8] = m.m02(); out[9] = m.m12(); out[10] = m.m22(); out[11] = m.m32()
    }
}

/** Everything around the cloth for one step: forces, material, colliders. Reused, filled by the caller per frame. */
internal class ClothEnv {
    /** Gravity in blocks/s². */
    var gx = 0f
    var gy = -GRAVITY
    var gz = 0f

    /** Velocity of the air (wind) in blocks/s; drag acts on the cloth's speed relative to it. */
    var airX = 0f
    var airY = 0f
    var airZ = 0f

    /** Quadratic drag across the cloth surface (per block), linear drag along it (per second), velocity lost per second. */
    var dragNormal = 1.2f
    var dragTangent = 0.25f
    var damping = 1.2f

    /**
     * The air's restlessness (rule://cosmetics, "Capes"): pressure waves that travel down the sheet and differ across its
     * width. [turbulence] scales them with the airflow over the cape ([flow], blocks/s, the wearer's speed through the
     * air), [breath] is the part that stays at rest (blocks/s²), [billow] cups the sheet across its width in the flow.
     * [phase] is this wearer's offset, [outward] the sign of the grid normal that points away from the back,
     * ([sideX], [sideY], [sideZ]) the wearer's right (unit). [rippleK] scales the waves' length (1 = default),
     * [rippleW] their speed. A plain env has none of it (tests see a still cloth).
     */
    var turbulence = 0f
    var breath = 0f
    var billow = 0f
    var flow = 0f
    var rippleK = 1f
    var rippleW = 1f
    var phase = 0f
    var outward = 1f
    var sideX = 1f
    var sideY = 0f
    var sideZ = 0f

    /** How far the cloth may give along its length (0 = not at all, 0.5 = half again as long). */
    var stretch = 0f

    /** Constraint strengths 0..1 for diagonals (shear) and skip-one links (bending). */
    var shear = 0.6f
    var bend = 0.2f
    var iterations = 3

    /** Distance kept from the colliders, in their model pixels: half the cloth's thickness plus a little air. */
    var margin = 0.6f

    /** Where the feet frame sits in simulation space during the current step (the colliders move with it). */
    var ox = 0f
    var oy = 0f
    var oz = 0f

    val boxes = Array(4) { ClothBox() }
    var boxCount = 0

    /** Material from the catalog params (rule://cosmetics, "Capes", the cloth keys). */
    fun material(cloth: ClothParams) {
        val mass = 0.55f + 0.9f * cloth.weight
        // A flat sheet settles where drag across it balances gravity: with 0.55 at the default weight it lifts ~30° at
        // walking speed (4.3 b/s) and ~41° sprinting (5.6 b/s).
        dragNormal = 0.55f * cloth.drag / mass
        dragTangent = 0.3f * cloth.drag / mass
        // Low damping by default: the cloth overshoots and swings back when the wearer stops or turns.
        damping = 0.15f + 3f * cloth.damping
        shear = 0.45f + 0.5f * cloth.stiffness
        bend = 0.03f + 0.7f * cloth.stiffness * cloth.stiffness
        // The waves act through the drag, so light cloth ripples more.
        turbulence = cloth.ripple
        billow = cloth.billow
        rippleK = 1f / cloth.rippleSize
        rippleW = cloth.rippleSpeed
        breath = BREATH * cloth.wind * cloth.sway / mass
        stretch = cloth.stretch
    }

    companion object {
        const val GRAVITY = 15f

        /** The resting sway's push at `wind` 1 and the default weight, blocks/s² (gravity is 15). */
        const val BREATH = 9f
    }
}

/**
 * The cloth of one cape (rule://cosmetics, "Capes"): a [cols] x [rows] node grid, row 0 pinned to the shoulders, moved with
 * position-based Verlet integration at a fixed step. Structural, shear and bending distance constraints, long-range
 * tethers (no row ever hangs further from its pin than its rest length, so it never stretches like rubber at a low
 * iteration count), quadratic air drag across the surface, collision with the body's boxes.
 *
 * Pure: positions are blocks in the caller's simulation space (world axes, y up). [last] holds the positions before the
 * latest step, for render interpolation.
 */
internal class ClothSim(val cols: Int, val rows: Int) {
    val n = cols * rows
    val pos = FloatArray(n * 3)
    val last = FloatArray(n * 3)
    private val old = FloatArray(n * 3)
    private val normal = FloatArray(n * 3)

    /** Per-row and per-column parts of the two travelling waves (sin(a + b) = sin a cos b + cos a sin b), per step. */
    private val rowSin1 = FloatArray(rows)
    private val rowCos1 = FloatArray(rows)
    private val rowSin2 = FloatArray(rows)
    private val rowCos2 = FloatArray(rows)
    private val colSin1 = FloatArray(cols)
    private val colCos1 = FloatArray(cols)
    private val colSin2 = FloatArray(cols)
    private val colCos2 = FloatArray(cols)

    /** The step size the velocities in [old] belong to; a different next step rescales them. */
    private var lastDt = 0f

    /** Rest spacing at the shoulders across, and down the middle, blocks (the waves' coordinates). */
    var dx = 0f
        private set
    var dy = 0f
        private set
    var initialized = false
        private set

    /**
     * The flat cloth: each node's place across (from the middle) and down (from the shoulder line), blocks. Taper and a
     * round hem live here; every link's rest length and every tether is measured on it.
     */
    private val flatX = FloatArray(n)
    private val flatY = FloatArray(n)
    private val restRight = FloatArray(n)
    private val restDown = FloatArray(n)
    private val restDiagA = FloatArray(n)
    private val restDiagB = FloatArray(n)
    private val restRight2 = FloatArray(n)
    private val restDown2 = FloatArray(n)
    private val restPin = FloatArray(n)

    /**
     * Lays out the flat cloth: [width] at the shoulders, [taper] times that at the hem, [length] down the middle; [round]
     * lifts the hem's corners into a curve (up to half the width, at most 40 % of the length).
     */
    fun shape(width: Float, length: Float, taper: Float = 1f, round: Float = 0f) {
        dx = width / (cols - 1)
        dy = length / (rows - 1)
        val radius = round * minOf(width * taper / 2f, length * 0.4f)
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = r * cols + c
            val t = r.toFloat() / (rows - 1)
            val u = c * 2f / (cols - 1) - 1f
            flatX[i] = u * width * (1f + (taper - 1f) * t) / 2f
            flatY[i] = t * (length - radius * (1f - sqrt((1f - u * u).coerceAtLeast(0f))))
        }
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = r * cols + c
            if (c + 1 < cols) restRight[i] = flat(i, i + 1)
            if (r + 1 < rows) restDown[i] = flat(i, i + cols)
            if (r + 1 < rows && c + 1 < cols) {
                restDiagA[i] = flat(i, i + cols + 1)
                restDiagB[i] = flat(i + 1, i + cols)
            }
            if (c + 2 < cols) restRight2[i] = flat(i, i + 2)
            if (r + 2 < rows) restDown2[i] = flat(i, i + cols * 2)
            restPin[i] = flat(i, c)
        }
    }

    private fun flat(i: Int, j: Int): Float {
        val ex = flatX[j] - flatX[i]
        val ey = flatY[j] - flatY[i]
        return sqrt(ex * ex + ey * ey)
    }

    /** Lays the cloth flat from [anchors] (row 0, `cols * 3`) along [downX]/[downY]/[downZ] (unit), at rest. */
    fun drape(
        anchors: FloatArray, width: Float, length: Float, downX: Float, downY: Float, downZ: Float,
        taper: Float = 1f, round: Float = 0f,
    ) {
        shape(width, length, taper, round)
        rest(anchors, downX, downY, downZ, pos)
        pos.copyInto(old)
        pos.copyInto(last)
        lastDt = 0f
        initialized = true
    }

    /** The flat cloth hung from [anchors] along the drape direction, into [out] (no simulation). */
    fun rest(anchors: FloatArray, downX: Float, downY: Float, downZ: Float, out: FloatArray) {
        val end = (cols - 1) * 3
        var sx = anchors[end] - anchors[0]
        var sy = anchors[end + 1] - anchors[1]
        var sz = anchors[end + 2] - anchors[2]
        val sl = sqrt(sx * sx + sy * sy + sz * sz)
        if (sl > 1e-6f) { sx /= sl; sy /= sl; sz /= sl } else { sx = 0f; sy = 0f; sz = 0f }
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = r * cols + c
            val k = i * 3
            val a = c * 3
            val across = flatX[i] - flatX[c]
            val down = flatY[i]
            out[k] = anchors[a] + downX * down + sx * across
            out[k + 1] = anchors[a + 1] + downY * down + sy * across
            out[k + 2] = anchors[a + 2] + downZ * down + sz * across
        }
    }

    /** Takes over [other]'s shape (another grid resolution or layout), sampled bilinearly; keeps its motion. */
    fun resample(other: ClothSim, width: Float, length: Float, taper: Float = 1f, round: Float = 0f) {
        shape(width, length, taper, round)
        for (r in 0 until rows) for (c in 0 until cols) {
            val k = (r * cols + c) * 3
            other.sample(c.toFloat() / (cols - 1), r.toFloat() / (rows - 1), other.pos, pos, k)
            other.sample(c.toFloat() / (cols - 1), r.toFloat() / (rows - 1), other.old, old, k)
        }
        pos.copyInto(last)
        lastDt = other.lastDt
        initialized = true
    }

    private fun sample(u: Float, v: Float, src: FloatArray, dst: FloatArray, at: Int) {
        val fc = u * (cols - 1)
        val fr = v * (rows - 1)
        val c0 = fc.toInt().coerceAtMost(cols - 2)
        val r0 = fr.toInt().coerceAtMost(rows - 2)
        val tc = fc - c0
        val tr = fr - r0
        for (i in 0..2) {
            val a = src[(r0 * cols + c0) * 3 + i]
            val b = src[(r0 * cols + c0 + 1) * 3 + i]
            val c = src[((r0 + 1) * cols + c0) * 3 + i]
            val d = src[((r0 + 1) * cols + c0 + 1) * 3 + i]
            dst[at + i] = (a + (b - a) * tc) + ((c + (d - c) * tc) - (a + (b - a) * tc)) * tr
        }
    }

    /** Moves every node [shift] (a re-based simulation origin): no motion is added. */
    fun translate(sx: Float, sy: Float, sz: Float) {
        for (k in 0 until n) {
            pos[k * 3] += sx; pos[k * 3 + 1] += sy; pos[k * 3 + 2] += sz
            old[k * 3] += sx; old[k * 3 + 1] += sy; old[k * 3 + 2] += sz
            last[k * 3] += sx; last[k * 3 + 1] += sy; last[k * 3 + 2] += sz
        }
    }

    /** One fixed step of [dt] seconds with row 0 pinned to [anchors]. Any step size; a change keeps the velocities. */
    fun step(dt: Float, anchors: FloatArray, env: ClothEnv) {
        if (lastDt > 0f && dt != lastDt) {
            // Verlet keeps velocity as displacement per step: rescale it to the new step.
            val s = dt / lastDt
            for (k in cols * 3 until n * 3) old[k] = pos[k] - (pos[k] - old[k]) * s
        }
        lastDt = dt
        pos.copyInto(last)
        normals(pos, normal)
        waves(dt, env)
        val dt2 = dt * dt
        val keep = (1f - env.damping * dt).coerceAtLeast(0f)
        val maxMove = MAX_SPEED * dt
        val flow2 = env.flow * env.flow
        val waveAmp = 1.5f * env.turbulence * env.dragNormal * flow2 + env.breath
        val cup = env.outward * env.billow * env.dragNormal * flow2
        // The whole sheet breathes: a slow push out and back, and a slower one sideways.
        val sway = env.breath * 0.9f * sin(clock * 1.3 + env.phase).toFloat()
        val side = env.breath * 0.5f * sin(clock * 0.8 + env.phase * 1.9).toFloat()
        for (i in cols until n) {
            val k = i * 3
            val r = i / cols
            val c = i - r * cols
            var vx = pos[k] - old[k]
            var vy = pos[k + 1] - old[k + 1]
            var vz = pos[k + 2] - old[k + 2]
            val rx = vx / dt - env.airX
            val ry = vy / dt - env.airY
            val rz = vz / dt - env.airZ
            val nx = normal[k]
            val ny = normal[k + 1]
            val nz = normal[k + 2]
            val vn = rx * nx + ry * ny + rz * nz
            // Lower rows move more: the hem lifts and flutters, the shoulders barely.
            val h = r.toFloat() / (rows - 1)
            val u = c * 2f / (cols - 1) - 1f
            val w1 = rowSin1[r] * colCos1[c] + rowCos1[r] * colSin1[c]
            val w2 = rowSin2[r] * colCos2[c] + rowCos2[r] * colSin2[c]
            val fn = -env.dragNormal * vn * abs(vn) +
                waveAmp * (w1 + 0.5f * w2) * (0.3f + 0.7f * h) +
                cup * (0.67f - u * u) +
                sway * (0.3f + 0.7f * h)
            val fs = side * h
            var ax = env.gx + fn * nx + fs * env.sideX - env.dragTangent * rx
            var ay = env.gy + fn * ny + fs * env.sideY - env.dragTangent * ry
            var az = env.gz + fn * nz + fs * env.sideZ - env.dragTangent * rz
            // Drag may stop the node, never push it backwards through zero within one step.
            val a2 = ax * ax + ay * ay + az * az
            val maxA = MAX_ACCEL
            if (a2 > maxA * maxA) {
                val s = maxA / sqrt(a2)
                ax *= s; ay *= s; az *= s
            }
            vx = vx * keep + ax * dt2
            vy = vy * keep + ay * dt2
            vz = vz * keep + az * dt2
            val m2 = vx * vx + vy * vy + vz * vz
            if (m2 > maxMove * maxMove) {
                val s = maxMove / sqrt(m2)
                vx *= s; vy *= s; vz *= s
            }
            old[k] = pos[k]; old[k + 1] = pos[k + 1]; old[k + 2] = pos[k + 2]
            pos[k] += vx; pos[k + 1] += vy; pos[k + 2] += vz
        }
        for (c in 0 until cols) {
            val k = c * 3
            old[k] = pos[k]; old[k + 1] = pos[k + 1]; old[k + 2] = pos[k + 2]
            pos[k] = anchors[k]; pos[k + 1] = anchors[k + 1]; pos[k + 2] = anchors[k + 2]
        }
        for (it in 0 until env.iterations) {
            solve(env)
            tether(env.stretch)
            collide(env)
        }
    }

    /** Simulation time (s) and the two waves' phases, advanced per step so a changing flow never jumps them. */
    private var clock = 0.0
    private var phase1 = 0f
    private var phase2 = 0f

    /**
     * Two pressure waves travelling down the sheet, faster in a stronger flow, slanted across the width (so the hem
     * lifts unevenly and folds run diagonally); split into row and column factors so a step costs a few sines.
     */
    private fun waves(dt: Float, env: ClothEnv) {
        clock += dt
        val omega = (1.8f + 2.2f * env.flow) * env.rippleW
        phase1 = (phase1 + omega * dt) % TWO_PI
        phase2 = (phase2 + 1.7f * omega * dt) % TWO_PI
        val k1 = WAVE_K1 * env.rippleK
        val k2 = WAVE_K2 * env.rippleK
        for (r in 0 until rows) {
            val s = r * dy
            val a1 = k1 * s - phase1
            val a2 = k2 * s - phase2 + env.phase * 1.3f
            rowSin1[r] = sin(a1); rowCos1[r] = cos(a1)
            rowSin2[r] = sin(a2); rowCos2[r] = cos(a2)
        }
        val mid = (cols - 1) / 2f
        for (c in 0 until cols) {
            val x = (c - mid) * dx
            val b1 = WAVE_ACROSS1 * x + env.phase
            val b2 = WAVE_ACROSS2 * x + 2.1f
            colSin1[c] = sin(b1); colCos1[c] = cos(b1)
            colSin2[c] = sin(b2); colCos2[c] = cos(b2)
        }
    }

    private fun solve(env: ClothEnv) {
        // Stretchy cloth gives along its length: its lengthwise links pull softer (the tether still caps it).
        val along = 1f / (1f + 10f * env.stretch)
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = r * cols + c
            if (c + 1 < cols) link(i, i + 1, restRight[i], 1f)
            if (r + 1 < rows) link(i, i + cols, restDown[i], along)
            if (r + 1 < rows && c + 1 < cols) {
                link(i, i + cols + 1, restDiagA[i], env.shear * along)
                link(i + 1, i + cols, restDiagB[i], env.shear * along)
            }
            if (c + 2 < cols) link(i, i + 2, restRight2[i], env.bend)
            if (r + 2 < rows) link(i, i + cols * 2, restDown2[i], env.bend * along)
        }
    }

    /** No node further from its column's pin than the flat cloth's distance down to it, given [stretch]. */
    private fun tether(stretch: Float) {
        val give = 1.01f + stretch
        for (i in cols until n) {
            val k = i * 3
            val a = (i % cols) * 3
            val max = restPin[i] * give
            val ex = pos[k] - pos[a]
            val ey = pos[k + 1] - pos[a + 1]
            val ez = pos[k + 2] - pos[a + 2]
            val d2 = ex * ex + ey * ey + ez * ez
            if (d2 > max * max) {
                val s = max / sqrt(d2)
                pos[k] = pos[a] + ex * s
                pos[k + 1] = pos[a + 1] + ey * s
                pos[k + 2] = pos[a + 2] + ez * s
            }
        }
    }

    private fun link(i: Int, j: Int, rest: Float, strength: Float) {
        val wi = if (i < cols) 0f else 1f
        val wj = if (j < cols) 0f else 1f
        val w = wi + wj
        if (w == 0f) return
        val ki = i * 3
        val kj = j * 3
        val ex = pos[kj] - pos[ki]
        val ey = pos[kj + 1] - pos[ki + 1]
        val ez = pos[kj + 2] - pos[ki + 2]
        val d = sqrt(ex * ex + ey * ey + ez * ez)
        if (d < 1e-6f) return
        val s = (d - rest) / (d * w) * strength
        pos[ki] += ex * s * wi; pos[ki + 1] += ey * s * wi; pos[ki + 2] += ez * s * wi
        pos[kj] -= ex * s * wj; pos[kj + 1] -= ey * s * wj; pos[kj + 2] -= ez * s * wj
    }

    private fun collide(env: ClothEnv) {
        val r = env.margin
        for (b in 0 until env.boxCount) {
            val box = env.boxes[b]
            val m = box.toLocal
            val x0 = box.x0 - r
            val x1 = box.x1 + r
            val y1 = box.y1 + r
            val z0 = box.z0 - r
            val z1 = box.z1 + r
            for (i in cols until n) {
                val k = i * 3
                val x = pos[k] - env.ox
                val y = pos[k + 1] - env.oy
                val z = pos[k + 2] - env.oz
                val lx = m[0] * x + m[1] * y + m[2] * z + m[3]
                if (lx <= x0 || lx >= x1) continue
                val ly = m[4] * x + m[5] * y + m[6] * z + m[7]
                if (ly <= box.y0 || ly >= y1) continue
                val lz = m[8] * x + m[9] * y + m[10] * z + m[11]
                if (lz <= z0 || lz >= z1) continue
                // Out through the face the node entered by (where it was before this step), so a fast push never
                // tunnels it out the far side; a node the body moved into (it was already inside) leaves through
                // the back (+z, where the cape hangs). The top stays open.
                val px0 = last[k] - env.ox
                val py0 = last[k + 1] - env.oy
                val pz0 = last[k + 2] - env.oz
                val qx = m[0] * px0 + m[1] * py0 + m[2] * pz0 + m[3]
                val qy = m[4] * px0 + m[5] * py0 + m[6] * pz0 + m[7]
                val qz = m[8] * px0 + m[9] * py0 + m[10] * pz0 + m[11]
                var axis = 2
                var to = z1
                var best = qz - z1
                if (z0 - qz > best) { best = z0 - qz; to = z0 }
                if (qx - x1 > best) { best = qx - x1; axis = 0; to = x1 }
                if (x0 - qx > best) { best = x0 - qx; axis = 0; to = x0 }
                if (qy - y1 > best) { best = qy - y1; axis = 1; to = y1 }
                if (best <= 0f) { axis = 2; to = z1 }
                val px = if (axis == 0) to else lx
                val py = if (axis == 1) to else ly
                val pz = if (axis == 2) to else lz
                val t = box.toSim
                val nx = t[0] * px + t[1] * py + t[2] * pz + t[3] + env.ox
                val ny = t[4] * px + t[5] * py + t[6] * pz + t[7] + env.oy
                val nz = t[8] * px + t[9] * py + t[10] * pz + t[11] + env.oz
                // Velocity comes from positions, so the step's motion into the body is gone (inelastic contact);
                // a little friction slows sliding on it.
                pos[k] = nx; pos[k + 1] = ny; pos[k + 2] = nz
                old[k] += (pos[k] - old[k]) * FRICTION
                old[k + 1] += (pos[k + 1] - old[k + 1]) * FRICTION
                old[k + 2] += (pos[k + 2] - old[k + 2]) * FRICTION
            }
        }
    }

    /** Unit vertex normals of [p] (any of this grid's position arrays) into [out]; orientation: across × down. */
    fun normals(p: FloatArray, out: FloatArray) {
        for (r in 0 until rows) for (c in 0 until cols) {
            val k = (r * cols + c) * 3
            val cl = (r * cols + maxOf(c - 1, 0)) * 3
            val cr = (r * cols + minOf(c + 1, cols - 1)) * 3
            val ru = (maxOf(r - 1, 0) * cols + c) * 3
            val rd = (minOf(r + 1, rows - 1) * cols + c) * 3
            val ax = p[cr] - p[cl]
            val ay = p[cr + 1] - p[cl + 1]
            val az = p[cr + 2] - p[cl + 2]
            val bx = p[rd] - p[ru]
            val by = p[rd + 1] - p[ru + 1]
            val bz = p[rd + 2] - p[ru + 2]
            var nx = ay * bz - az * by
            var ny = az * bx - ax * bz
            var nz = ax * by - ay * bx
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            if (l > 1e-9f) { nx /= l; ny /= l; nz /= l } else { nx = 0f; ny = 0f; nz = 1f }
            out[k] = nx; out[k + 1] = ny; out[k + 2] = nz
        }
    }

    companion object {
        /** Blocks per second no node exceeds (a guard against explosions, far above any real motion). */
        const val MAX_SPEED = 60f
        const val MAX_ACCEL = 400f
        const val FRICTION = 0.015f
        const val TWO_PI = 6.2831855f

        // The waves (rad per block): along the cape a long one (~0.7 blocks) and a short one; across, enough slant that
        // the two hem corners never lift together.
        const val WAVE_K1 = 9f
        const val WAVE_K2 = 17f
        const val WAVE_ACROSS1 = 5f
        const val WAVE_ACROSS2 = -7f
    }
}
