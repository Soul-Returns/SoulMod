package com.soulreturns.features.cosmetics.cape

import org.joml.Matrix4f
import org.joml.Matrix4fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A box the cloth may not enter (a body part), in that part's model pixels (x across, y down, z backwards): [toLocal] maps
 * a feet-frame point into the box's space, [toSim] back (both affine, row-major 3x4). [margin] is the distance the cloth
 * keeps, [exits] the faces a node may leave by; a closed top or bottom keeps no margin (the neighbouring part covers it).
 */
internal class ClothBox {
    val toLocal = FloatArray(12)
    val toSim = FloatArray(12)

    /** The box grown by its margin (model px). */
    var x0 = 0f
    var y0 = 0f
    var z0 = 0f
    var x1 = 0f
    var y1 = 0f
    var z1 = 0f
    var exits = ALL

    /** The grown box's bounds in the feet frame: nodes outside skip the transform. */
    var minX = 0f
    var minY = 0f
    var minZ = 0f
    var maxX = 0f
    var maxY = 0f
    var maxZ = 0f

    /** [feetFromLocal]: the part's model pixels into the feet frame; bounds in model pixels. */
    fun set(
        feetFromLocal: Matrix4fc, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        margin: Float = 0f, exits: Int = ALL,
    ) {
        write(feetFromLocal, toSim)
        write(scratch.set(feetFromLocal).invertAffine(), toLocal)
        this.exits = exits
        this.x0 = x0 - margin
        this.x1 = x1 + margin
        this.y0 = if (exits and TOP != 0) y0 - margin else y0
        this.y1 = if (exits and BOTTOM != 0) y1 + margin else y1
        this.z0 = z0 - margin
        this.z1 = z1 + margin
        minX = Float.MAX_VALUE; minY = Float.MAX_VALUE; minZ = Float.MAX_VALUE
        maxX = -Float.MAX_VALUE; maxY = -Float.MAX_VALUE; maxZ = -Float.MAX_VALUE
        val t = toSim
        for (corner in 0 until 8) {
            val lx = if (corner and 1 == 0) this.x0 else this.x1
            val ly = if (corner and 2 == 0) this.y0 else this.y1
            val lz = if (corner and 4 == 0) this.z0 else this.z1
            val x = t[0] * lx + t[1] * ly + t[2] * lz + t[3]
            val y = t[4] * lx + t[5] * ly + t[6] * lz + t[7]
            val z = t[8] * lx + t[9] * ly + t[10] * lz + t[11]
            minX = minOf(minX, x); minY = minOf(minY, y); minZ = minOf(minZ, z)
            maxX = maxOf(maxX, x); maxY = maxOf(maxY, y); maxZ = maxOf(maxZ, z)
        }
    }

    private val scratch = Matrix4f()

    private fun write(m: Matrix4fc, out: FloatArray) {
        out[0] = m.m00(); out[1] = m.m10(); out[2] = m.m20(); out[3] = m.m30()
        out[4] = m.m01(); out[5] = m.m11(); out[6] = m.m21(); out[7] = m.m31()
        out[8] = m.m02(); out[9] = m.m12(); out[10] = m.m22(); out[11] = m.m32()
    }

    companion object {
        const val X0 = 1
        const val X1 = 2
        const val TOP = 4
        const val BOTTOM = 8
        const val FRONT = 16
        const val BACK = 32
        const val ALL = 63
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

    /** Quadratic drag across the cloth surface (per block), linear drag along it (per second), and the share of motion against the shoulders lost per second. */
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

    /**
     * Where the wearer looks, level (unit, simulation space; zero = unknown, then the body's forward counts): motion
     * along it is a run, anything else (strafing, backing up, even with the body turned into the motion) is capped.
     */
    var facingX = 0f
    var facingZ = 0f

    /** How far the cloth may give along its length (0 = not at all, 0.5 = half again as long). */
    var stretch = 0f

    /** Constraint strengths 0..1 for diagonals (shear) and skip-one links (bending). */
    var shear = 0.6f
    var bend = 0.2f
    var iterations = 3

    /** Rounds of tether, limits and body after the passes (where the body and the tether pull against each other). */
    var settle = 2

    /** Where the feet frame sits in simulation space during the current step (the colliders move with it). */
    var ox = 0f
    var oy = 0f
    var oz = 0f

    /** The body's parts (torso, head, arms, legs): the cloth stays outside every one. */
    val boxes = Array(6) { ClothBox() }
    var boxCount = 0

    /**
     * The torso's frame (model px: x across, y down, z backwards) for the hard limits, used when [limits]: the cloth stays
     * behind the plane z = [frontZ] (the shoulder line, a little in front of the body's middle) and within [sideTan]
     * (tan of the angle) of hanging straight from its pin, sideways.
     */
    val body = ClothBox()
    var limits = false
    var frontZ = -1f
    var sideTan = 1.43f

    /** Material from the catalog params (rule://cosmetics, "Capes", the cloth keys). */
    fun material(cloth: ClothParams) {
        val mass = 0.55f + 0.9f * cloth.weight
        // A flat sheet settles where drag across it balances gravity: at the default weight it trails ~20° behind at
        // walking speed (4.3 b/s) and ~30° sprinting (5.6 b/s); gravity wins at a walk.
        dragNormal = 0.4f * cloth.drag / mass
        dragTangent = 0.2f * cloth.drag / mass
        // Swinging against the shoulders dies out: one swing back after a stop, settled in about a second.
        damping = 4.5f + 5f * cloth.damping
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

    /** Each row's flat width, corner to corner: [strut] keeps a row from folding up into a rope. */
    private val restAcross = FloatArray(rows)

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
        for (r in 0 until rows) restAcross[r] = flat(r * cols, r * cols + cols - 1)
    }

    private fun flat(i: Int, j: Int): Float {
        val ex = flatX[j] - flatX[i]
        val ey = flatY[j] - flatY[i]
        return sqrt(ex * ex + ey * ey)
    }

    /** The flat cloth's distance from node [i] to its column's pin, and to the node below it (blocks). */
    fun pinRest(i: Int): Float = restPin[i]
    fun downRest(i: Int): Float = restDown[i]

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
        hasLastO = false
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
        hasLastO = false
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
        lastOx += sx; lastOy += sy; lastOz += sz
    }

    /**
     * Carries the whole cloth with the body when its pose snaps (a crouch): every node, its velocity and its last place
     * go through the affine [t] (row-major 3x4) about ([ox], [oy], [oz]), then move by ([sx], [sy], [sz]). No motion is added.
     */
    fun carry(t: FloatArray, ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float) {
        carry(pos, t, ox, oy, oz, sx, sy, sz)
        carry(old, t, ox, oy, oz, sx, sy, sz)
        carry(last, t, ox, oy, oz, sx, sy, sz)
        lastOx += sx; lastOy += sy; lastOz += sz
    }

    private fun carry(p: FloatArray, t: FloatArray, ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float) {
        for (k in 0 until n * 3 step 3) {
            val x = p[k] - ox
            val y = p[k + 1] - oy
            val z = p[k + 2] - oz
            p[k] = t[0] * x + t[1] * y + t[2] * z + t[3] + ox + sx
            p[k + 1] = t[4] * x + t[5] * y + t[6] * z + t[7] + oy + sy
            p[k + 2] = t[8] * x + t[9] * y + t[10] * z + t[11] + oz + sz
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
        // The shoulders' move this step: damping takes out motion against them, never the walk itself.
        var fx = 0f
        var fy = 0f
        var fz = 0f
        for (c in 0 until cols) {
            fx += anchors[c * 3] - pos[c * 3]
            fy += anchors[c * 3 + 1] - pos[c * 3 + 1]
            fz += anchors[c * 3 + 2] - pos[c * 3 + 2]
        }
        fx /= cols; fy /= cols; fz /= cols
        frameX = fx; frameY = fy; frameZ = fz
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
            vx = fx + (vx - fx) * keep + ax * dt2
            vy = fy + (vy - fy) * keep + ay * dt2
            vz = fz + (vz - fz) * keep + az * dt2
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
        if (!hasLastO) { lastOx = env.ox; lastOy = env.oy; lastOz = env.oz; hasLastO = true }
        if (env.limits) pinsLocal(env)
        // The body first, so the links carry a push on to the neighbours within the same step; the last word is the
        // body's again, so no node ends a step inside it.
        for (it in 0 until env.iterations) {
            collide(env)
            strut()
            solve(env)
            tether(env.stretch)
            if (env.limits) limit(env)
        }
        // Where the body pushes against the tether (an arm swinging into the cape's edge), alternating the two finds
        // the place on the tether's sphere outside the body: the cloth lifts there instead of stretching.
        repeat(env.settle.coerceAtLeast(1)) {
            tether(env.stretch)
            if (env.limits) limit(env)
            collide(env)
        }
        collideEdges(env)
        unspring()
        lastOx = env.ox; lastOy = env.oy; lastOz = env.oz
    }

    /** Where the feet frame sat during the previous step (the colliders then), for [collide]'s entry faces. */
    private var lastOx = 0f
    private var lastOy = 0f
    private var lastOz = 0f
    private var hasLastO = false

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
        // Stretchy cloth gives along its length: its lengthwise links pull softer (the tether still caps it, and
        // [unspring] keeps the give from bouncing).
        val along = 1f / (1f + 4f * env.stretch)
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

    /**
     * In the lower half a row's corners never come closer than [STRUT] of its flat width: wind from the side may fold the
     * cloth, it never rolls it up into a rope. Each pass closes a quarter of the gap, so the links keep up.
     */
    private fun strut() {
        for (r in rows / 2 until rows) {
            val a = r * cols * 3
            val b = a + (cols - 1) * 3
            val ex = pos[b] - pos[a]
            val ey = pos[b + 1] - pos[a + 1]
            val ez = pos[b + 2] - pos[a + 2]
            val d = sqrt(ex * ex + ey * ey + ez * ez)
            val min = restAcross[r] * STRUT
            if (d >= min || d < 1e-6f) continue
            val s = (min - d) / d / 4f
            pos[a] -= ex * s; pos[a + 1] -= ey * s; pos[a + 2] -= ez * s
            pos[b] += ex * s; pos[b + 1] += ey * s; pos[b + 2] += ez * s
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
        for (b in 0 until env.boxCount) {
            val box = env.boxes[b]
            val m = box.toLocal
            val e = box.exits
            for (i in cols until n) {
                val k = i * 3
                val x = pos[k] - env.ox
                if (x < box.minX || x > box.maxX) continue
                val y = pos[k + 1] - env.oy
                if (y < box.minY || y > box.maxY) continue
                val z = pos[k + 2] - env.oz
                if (z < box.minZ || z > box.maxZ) continue
                val lx = m[0] * x + m[1] * y + m[2] * z + m[3]
                if (lx <= box.x0 || lx >= box.x1) continue
                val ly = m[4] * x + m[5] * y + m[6] * z + m[7]
                if (ly <= box.y0 || ly >= box.y1) continue
                val lz = m[8] * x + m[9] * y + m[10] * z + m[11]
                if (lz <= box.z0 || lz >= box.z1) continue
                // Out through the open face the node entered by (where it was before this step), so a fast push never
                // tunnels it out the far side; a node the body moved into (it was inside already) leaves by the
                // nearest open face. No part has an open front: the cloth never gets pushed in front of the body.
                // Before this step the body stood where the last step left it: the entry face is judged there.
                val px0 = last[k] - lastOx
                val py0 = last[k + 1] - lastOy
                val pz0 = last[k + 2] - lastOz
                val qx = m[0] * px0 + m[1] * py0 + m[2] * pz0 + m[3]
                val qy = m[4] * px0 + m[5] * py0 + m[6] * pz0 + m[7]
                val qz = m[8] * px0 + m[9] * py0 + m[10] * pz0 + m[11]
                var axis = -1
                var to = 0f
                // A node resting on a face (a hair inside it) entered by that face too.
                var best = -FACE_SLACK
                if (e and ClothBox.BACK != 0 && qz - box.z1 > best) { best = qz - box.z1; axis = 2; to = box.z1 }
                if (e and ClothBox.FRONT != 0 && box.z0 - qz > best) { best = box.z0 - qz; axis = 2; to = box.z0 }
                if (e and ClothBox.X1 != 0 && qx - box.x1 > best) { best = qx - box.x1; axis = 0; to = box.x1 }
                if (e and ClothBox.X0 != 0 && box.x0 - qx > best) { best = box.x0 - qx; axis = 0; to = box.x0 }
                if (e and ClothBox.TOP != 0 && box.y0 - qy > best) { best = box.y0 - qy; axis = 1; to = box.y0 }
                if (e and ClothBox.BOTTOM != 0 && qy - box.y1 > best) { best = qy - box.y1; axis = 1; to = box.y1 }
                if (axis < 0) {
                    best = Float.MAX_VALUE
                    if (e and ClothBox.BACK != 0 && box.z1 - lz < best) { best = box.z1 - lz; axis = 2; to = box.z1 }
                    if (e and ClothBox.FRONT != 0 && lz - box.z0 < best) { best = lz - box.z0; axis = 2; to = box.z0 }
                    if (e and ClothBox.X1 != 0 && box.x1 - lx < best) { best = box.x1 - lx; axis = 0; to = box.x1 }
                    if (e and ClothBox.X0 != 0 && lx - box.x0 < best) { best = lx - box.x0; axis = 0; to = box.x0 }
                    if (e and ClothBox.TOP != 0 && ly - box.y0 < best) { best = ly - box.y0; axis = 1; to = box.y0 }
                    if (e and ClothBox.BOTTOM != 0 && box.y1 - ly < best) { axis = 1; to = box.y1 }
                }
                val px = if (axis == 0) to else lx
                val py = if (axis == 1) to else ly
                val pz = if (axis == 2) to else lz
                val t = box.toSim
                pos[k] = t[0] * px + t[1] * py + t[2] * pz + t[3] + env.ox
                pos[k + 1] = t[4] * px + t[5] * py + t[6] * pz + t[7] + env.oy
                pos[k + 2] = t[8] * px + t[9] * py + t[10] * pz + t[11] + env.oz
                // The face's outward normal: the box's axis, towards the face the node left by.
                val out = if (to == box.x1 || to == box.y1 || to == box.z1) 1f else -1f
                contact(k, t[axis] * out, t[4 + axis] * out, t[8 + axis] * out, FRICTION)
            }
        }
    }

    /**
     * The mesh between two nodes of a row (up to 4 px apart at a wide hem) must not cut a body part's corner either: the
     * middle of each such edge leaves a part by the face its ends lie beyond, and both ends move with it.
     */
    private fun collideEdges(env: ClothEnv) {
        for (b in 0 until env.boxCount) {
            val box = env.boxes[b]
            val m = box.toLocal
            val e = box.exits
            for (i in cols until n) {
                if (i % cols == cols - 1) continue
                val k = i * 3
                val j = k + 3
                val x = (pos[k] + pos[j]) / 2f - env.ox
                if (x < box.minX || x > box.maxX) continue
                val y = (pos[k + 1] + pos[j + 1]) / 2f - env.oy
                if (y < box.minY || y > box.maxY) continue
                val z = (pos[k + 2] + pos[j + 2]) / 2f - env.oz
                if (z < box.minZ || z > box.maxZ) continue
                val lx = m[0] * x + m[1] * y + m[2] * z + m[3]
                if (lx <= box.x0 || lx >= box.x1) continue
                val ly = m[4] * x + m[5] * y + m[6] * z + m[7]
                if (ly <= box.y0 || ly >= box.y1) continue
                val lz = m[8] * x + m[9] * y + m[10] * z + m[11]
                if (lz <= box.z0 || lz >= box.z1) continue
                // Both ends are outside: leave by the open face nearest to the middle.
                var axis = -1
                var to = 0f
                var best = Float.MAX_VALUE
                if (e and ClothBox.BACK != 0 && box.z1 - lz < best) { best = box.z1 - lz; axis = 2; to = box.z1 }
                if (e and ClothBox.X1 != 0 && box.x1 - lx < best) { best = box.x1 - lx; axis = 0; to = box.x1 }
                if (e and ClothBox.X0 != 0 && lx - box.x0 < best) { best = lx - box.x0; axis = 0; to = box.x0 }
                if (e and ClothBox.TOP != 0 && ly - box.y0 < best) { best = ly - box.y0; axis = 1; to = box.y0 }
                if (e and ClothBox.BOTTOM != 0 && box.y1 - ly < best) { axis = 1; to = box.y1 }
                if (axis < 0) continue
                val px = if (axis == 0) to else lx
                val py = if (axis == 1) to else ly
                val pz = if (axis == 2) to else lz
                val t = box.toSim
                val dx = t[0] * px + t[1] * py + t[2] * pz + t[3] - x
                val dy = t[4] * px + t[5] * py + t[6] * pz + t[7] - y
                val dz = t[8] * px + t[9] * py + t[10] * pz + t[11] - z
                pos[k] += dx; pos[k + 1] += dy; pos[k + 2] += dz
                pos[j] += dx; pos[j + 1] += dy; pos[j + 2] += dz
            }
        }
    }

    /** The pins (row 0) in the torso's frame, for [limit]. */
    private val pinL = FloatArray(cols * 3)

    private fun pinsLocal(env: ClothEnv) {
        val m = env.body.toLocal
        for (c in 0 until cols) {
            val x = pos[c * 3] - env.ox
            val y = pos[c * 3 + 1] - env.oy
            val z = pos[c * 3 + 2] - env.oz
            pinL[c * 3] = m[0] * x + m[1] * y + m[2] * z + m[3]
            pinL[c * 3 + 1] = m[4] * x + m[5] * y + m[6] * z + m[7]
            pinL[c * 3 + 2] = m[8] * x + m[9] * y + m[10] * z + m[11]
        }
    }

    /**
     * The hard limits in the torso's frame: nothing in front of the shoulder line ([ClothEnv.frontZ]), and no node
     * further to the side of its pin than [ClothEnv.sideTan] times its reach down and back. A strafe swings the cape out
     * that far and no further; a spin flares it, never coils it around the body.
     */
    private fun limit(env: ClothEnv) {
        val m = env.body.toLocal
        val t = env.body.toSim
        val front = env.frontZ
        val tan = env.sideTan
        for (i in cols until n) {
            val k = i * 3
            val x = pos[k] - env.ox
            val y = pos[k + 1] - env.oy
            val z = pos[k + 2] - env.oz
            var lx = m[0] * x + m[1] * y + m[2] * z + m[3]
            val ly = m[4] * x + m[5] * y + m[6] * z + m[7]
            var lz = m[8] * x + m[9] * y + m[10] * z + m[11]
            var moved = false
            if (lz < front) { lz = front; moved = true }
            val p = (i % cols) * 3
            val dy = ly - pinL[p + 1]
            val dz = lz - pinL[p + 2]
            val reach = tan * sqrt(dy * dy + dz * dz)
            val dx = lx - pinL[p]
            if (dx > reach) { lx = pinL[p] + reach; moved = true } else if (dx < -reach) { lx = pinL[p] - reach; moved = true }
            if (!moved) continue
            pos[k] = t[0] * lx + t[1] * ly + t[2] * lz + t[3] + env.ox
            pos[k + 1] = t[4] * lx + t[5] * ly + t[6] * lz + t[7] + env.oy
            pos[k + 2] = t[8] * lx + t[9] * ly + t[10] * lz + t[11] + env.oz
            // Held at a limit: the push past it is gone, so the cloth rests there instead of jittering.
            if (lz == front) contact(k, t[2], t[6], t[10], 0f)
            if (dx > reach) contact(k, -t[0], -t[4], -t[8], 0f) else if (dx < -reach) contact(k, t[0], t[4], t[8], 0f)
        }
    }

    /** The shoulders' move this step (the body's velocity at the cloth, per step). */
    private var frameX = 0f
    private var frameY = 0f
    private var frameZ = 0f

    /**
     * Node [k] rests against a surface with outward normal ([nx], [ny], [nz]) (any length): its speed into it, against
     * the body, is taken out (a press never builds up), and [friction] of its sliding speed along it.
     */
    private fun contact(k: Int, nx: Float, ny: Float, nz: Float, friction: Float) {
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l < 1e-9f) return
        val ux = nx / l
        val uy = ny / l
        val uz = nz / l
        var vx = pos[k] - old[k] - frameX
        var vy = pos[k + 1] - old[k + 1] - frameY
        var vz = pos[k + 2] - old[k + 2] - frameZ
        var vn = vx * ux + vy * uy + vz * uz
        if (vn < 0f) {
            vx -= vn * ux; vy -= vn * uy; vz -= vn * uz
            vn = 0f
        }
        val keep = 1f - friction
        vx = vn * ux + (vx - vn * ux) * keep
        vy = vn * uy + (vy - vn * uy) * keep
        vz = vn * uz + (vz - vn * uz) * keep
        old[k] = pos[k] - vx - frameX
        old[k + 1] = pos[k + 1] - vy - frameY
        old[k + 2] = pos[k + 2] - vz - frameZ
    }

    /**
     * No rubber: along each lengthwise link, most of what is left of the two nodes' speed apart or together is taken out
     * (top row down, so it carries through in one pass). The cloth may give, it never springs back.
     */
    private fun unspring() {
        for (i in cols until n) {
            val k = i * 3
            val u = (i - cols) * 3
            var ex = pos[k] - pos[u]
            var ey = pos[k + 1] - pos[u + 1]
            var ez = pos[k + 2] - pos[u + 2]
            val d = sqrt(ex * ex + ey * ey + ez * ez)
            if (d < 1e-6f) continue
            ex /= d; ey /= d; ez /= d
            val rel = (pos[k] - old[k] - pos[u] + old[u]) * ex +
                (pos[k + 1] - old[k + 1] - pos[u + 1] + old[u + 1]) * ey +
                (pos[k + 2] - old[k + 2] - pos[u + 2] + old[u + 2]) * ez
            val s = rel * UNSPRING
            old[k] += ex * s; old[k + 1] += ey * s; old[k + 2] += ez * s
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
        /** The share of sliding speed along the body a contact takes per pass (a few passes a step): it comes to rest. */
        const val FRICTION = 0.12f

        /** The share of a lengthwise link's stretching speed taken out each step. */
        const val UNSPRING = 0.6f

        /** The narrowest a row may get, of its flat width. */
        const val STRUT = 0.6f

        /** How far inside a face (model px) a node's last position may be and still count as having come through it. */
        const val FACE_SLACK = 0.05f
        const val TWO_PI = 6.2831855f

        // The waves (rad per block): along the cape a long one (~0.7 blocks) and a short one; across, enough slant that
        // the two hem corners never lift together.
        const val WAVE_K1 = 9f
        const val WAVE_K2 = 17f
        const val WAVE_ACROSS1 = 5f
        const val WAVE_ACROSS2 = -7f
    }
}
