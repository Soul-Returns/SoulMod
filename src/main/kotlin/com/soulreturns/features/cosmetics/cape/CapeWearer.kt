package com.soulreturns.features.cosmetics.cape

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.texture.OverlayTexture
import org.joml.Matrix4f
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * One player's cape between frames (rule://cosmetics, "Capes"): the cloth, the fixed-step clock, the simulation origin,
 * and the mesh it last drew. Render thread only; [CapeCosmetic] fills [anchors], [down] and the env each frame.
 */
internal class CapeWearer(val phase: Float) {
    var sim = ClothSim(FINE_COLS, rows(1f, true))
        private set
    var fine = true
        private set
    private var lookId: String? = null
    private var cloth = ClothParams()

    /** How long the wearer has held still (s): after [REST_AFTER] the cloth steps at the slow rate. */
    private var stillFor = 0f
    private var flow = 0f

    /** The sideways and backward shoulder velocity the cloth feels (blocks/s): capped, and eased in and out. */
    private var feltX = 0f
    private var feltZ = 0f

    /** The step the cloth runs at this frame (s); [STEP] in motion, [REST_STEP] at rest or far away. */
    private var step = STEP

    /** Nanos of the last simulated frame; 0 = none, so the next one starts from the drape. */
    private var lastNs = 0L
    private var acc = 0f
    var lastSeenMs = 0L

    /** Simulation origin (world), so float positions stay small; sim = world - origin. */
    private var originX = 0.0
    private var originY = 0.0
    private var originZ = 0.0
    /** Where the feet sat in simulation space after the last frame: feet frame = [ClothSim.pos] minus this. */
    var prevOffX = 0f
        private set
    var prevOffY = 0f
        private set
    var prevOffZ = 0f
        private set

    /** Row 0 this frame in the feet frame (world axes, origin at the player's feet), filled by the caller. */
    val anchors = FloatArray(FINE_COLS * 3)
    private val simAnchors = FloatArray(FINE_COLS * 3)
    private val prevAnchors = FloatArray(FINE_COLS * 3)
    private val stepAnchors = FloatArray(FINE_COLS * 3)

    /** The drape direction (unit, feet frame): how the cape hangs at rest, vanilla's lean. */
    var downX = 0f
    var downY = -1f
    var downZ = 0f

    /** Sign of the outer face along the grid's normal (across × down): +1 when that normal points away from the back. */
    var outward = 1f

    /**
     * The torso's pose against the model root (HumanoidModel's crouch: lean rad, drop model px) and [root] (model px into
     * the feet frame), filled by [CapeBody]; [dipX]/[dipY]/[dipZ]: the renderer's offset (the sneak dip, blocks) inside the
     * position passed to [simulate]. Both snap in one frame in vanilla: a change carries the cloth with the body
     * ([carryPose]) instead of letting the shoulders jerk it.
     */
    var poseLean = 0f
    var poseDrop = 0f
    val root = Matrix4f()
    var dipX = 0f
    var dipY = 0f
    var dipZ = 0f
    private var lastLean = 0f
    private var lastDrop = 0f
    private var lastDipX = 0f
    private var lastDipY = 0f
    private var lastDipZ = 0f
    private val carryM = Matrix4f()
    private val carryInv = Matrix4f()
    private val carryT = FloatArray(12)

    /** This frame's node positions in the feet frame (row-major, `sim.n` nodes). */
    val render = FloatArray(MAX_N * 3)
    private val renderNormal = FloatArray(MAX_N * 3)
    val solid = Pass(this)
    val blend = Pass(this)

    /** Picks the grid for [cosmeticId]'s cloth and the distance; keeps the motion when only the shape or detail changes. */
    fun prepare(cosmeticId: String, cloth: ClothParams, fineWanted: Boolean) {
        if (cosmeticId != lookId) {
            lookId = cosmeticId
            this.cloth = cloth
            fine = fineWanted
            sim = ClothSim(if (fine) FINE_COLS else COARSE_COLS, rows(cloth.length, fine))
            lastNs = 0L
            return
        }
        if (fineWanted != fine || !cloth.sameShape(this.cloth)) {
            fine = fineWanted
            this.cloth = cloth
            val next = ClothSim(if (fine) FINE_COLS else COARSE_COLS, rows(cloth.length, fine))
            if (sim.initialized && lastNs != 0L) next.resample(sim, widthBlocks(), lengthBlocks(), cloth.taper, cloth.round) else lastNs = 0L
            sim = next
        }
        this.cloth = cloth
    }

    fun widthBlocks(): Float = 10f * cloth.width * PX
    fun lengthBlocks(): Float = 16f * cloth.length * PX

    /** This frame was not simulated (out of the budget): the next simulated one starts again from the drape. */
    fun skip() {
        lastNs = 0L
    }

    /**
     * Advances the cloth to [nowNs] with the feet at world ([fx], [fy], [fz]) (the GUI passes 0: its feet never move) and
     * builds this frame's mesh. [env] holds forces and colliders (feet frame); the anchors come from [anchors].
     */
    fun simulate(nowNs: Long, fx: Double, fy: Double, fz: Double, env: ClothEnv) {
        val cols = sim.cols
        var offX = (fx - originX).toFloat()
        var offY = (fy - originY).toFloat()
        var offZ = (fz - originZ).toFloat()
        val gap = if (lastNs == 0L) Float.MAX_VALUE else (nowNs - lastNs) / 1e9f
        var jumped = false
        if (gap != Float.MAX_VALUE) {
            val jx = anchors[0] + offX - prevAnchors[0]
            val jy = anchors[1] + offY - prevAnchors[1]
            val jz = anchors[2] + offZ - prevAnchors[2]
            jumped = jx * jx + jy * jy + jz * jz > JUMP * JUMP
        }
        if (!sim.initialized || gap > MAX_GAP_S || jumped) {
            // First frame, a teleport, a respawn or a long stall: lay the cape down at rest instead of flinging it.
            originX = fx; originY = fy; originZ = fz
            for (i in 0 until cols * 3) simAnchors[i] = anchors[i]
            sim.drape(simAnchors, widthBlocks(), lengthBlocks(), downX, downY, downZ, cloth.taper, cloth.round)
            stillFor = 0f
            simAnchors.copyInto(prevAnchors, 0, 0, cols * 3)
            prevOffX = 0f; prevOffY = 0f; prevOffZ = 0f
            feltX = 0f; feltZ = 0f
            acc = 0f
            lastNs = nowNs
            keepPose()
            mesh(0f, 0f, 0f, 0f)
            return
        }
        if (offX * offX + offY * offY + offZ * offZ > REBASE * REBASE) {
            // Keep the numbers small: move the origin to the feet, and everything held in sim space with it.
            sim.translate(-offX, -offY, -offZ)
            for (c in 0 until cols) {
                prevAnchors[c * 3] -= offX; prevAnchors[c * 3 + 1] -= offY; prevAnchors[c * 3 + 2] -= offZ
            }
            prevOffX -= offX; prevOffY -= offY; prevOffZ -= offZ
            originX = fx; originY = fy; originZ = fz
            offX = 0f; offY = 0f; offZ = 0f
        }
        val snapped = poseLean != lastLean || poseDrop != lastDrop || dipX != lastDipX || dipY != lastDipY || dipZ != lastDipZ
        if (snapped) carryPose()
        for (c in 0 until cols) {
            simAnchors[c * 3] = anchors[c * 3] + offX
            simAnchors[c * 3 + 1] = anchors[c * 3 + 1] + offY
            simAnchors[c * 3 + 2] = anchors[c * 3 + 2] + offZ
        }
        val frame = gap.coerceAtLeast(0f)
        val end = (cols - 1) * 3
        val mx = (simAnchors[0] + simAnchors[end] - prevAnchors[0] - prevAnchors[end]) / 2f
        val my = (simAnchors[1] + simAnchors[end + 1] - prevAnchors[1] - prevAnchors[end + 1]) / 2f
        val mz = (simAnchors[2] + simAnchors[end + 2] - prevAnchors[2] - prevAnchors[end + 2]) / 2f
        val span = maxOf(frame, STEP)
        // The horizontal shoulder velocity the cloth feels: forward up to a fast run, sideways and backward at most a
        // sprint, and it changes no faster than a sprint starts. The rest of the motion carries the cloth along as a whole:
        // at SkyBlock speeds (400 % and more) strafing, backing up or turning between them swings it out as far as a
        // sprint would, without a whip, and the body never moves through it within a step; a server correction, a short
        // teleport or a stall catching up does not whip it either. Forward the cape still streams out behind.
        var sx = 0f
        var sz = 0f
        if (frame > 0f) {
            var tx = mx / frame
            var tz = mz / frame
            // Forward is where the wearer looks (the body turns into a strafe, the eyes don't), else the body's forward.
            var fwdX = env.facingX
            var fwdZ = env.facingZ
            if (fwdX * fwdX + fwdZ * fwdZ < 0.25f) {
                val sideX = simAnchors[end] - simAnchors[0]
                val sideZ = simAnchors[end + 2] - simAnchors[2]
                val sideL = sqrt(sideX * sideX + sideZ * sideZ)
                fwdX = if (sideL > 1e-6f) -sideZ / sideL else 0f
                fwdZ = if (sideL > 1e-6f) sideX / sideL else 0f
            }
            if (fwdX * fwdX + fwdZ * fwdZ > 0.25f) {
                val along = tx * fwdX + tz * fwdZ
                val ahead = along.coerceIn(0f, MAX_ANCHOR_SPEED)
                var back = along.coerceAtMost(0f)
                // Sideways: the rest of the motion across the facing.
                var lateralX = tx - along * fwdX
                var lateralZ = tz - along * fwdZ
                val off = sqrt(back * back + lateralX * lateralX + lateralZ * lateralZ)
                if (off > MAX_OFF_AXIS_SPEED) {
                    val s = MAX_OFF_AXIS_SPEED / off
                    back *= s; lateralX *= s; lateralZ *= s
                }
                tx = lateralX + (ahead + back) * fwdX
                tz = lateralZ + (ahead + back) * fwdZ
            } else {
                val t = sqrt(tx * tx + tz * tz)
                if (t > MAX_ANCHOR_SPEED) { tx *= MAX_ANCHOR_SPEED / t; tz *= MAX_ANCHOR_SPEED / t }
            }
            var dx = tx - feltX
            var dz = tz - feltZ
            // Slowing down from beyond a sprint eases off slower still: the streaming cape sinks back to a sprint's angle
            // instead of whipping over the shoulders (a stop at SkyBlock speeds, or turning from W to A or D).
            val feltAhead = feltX * fwdX + feltZ * fwdZ
            val dAhead = dx * fwdX + dz * fwdZ
            if (feltAhead > MAX_OFF_AXIS_SPEED && dAhead < 0f) {
                val keep = maxOf(dAhead, -FORWARD_EASE * frame)
                dx += (keep - dAhead) * fwdX
                dz += (keep - dAhead) * fwdZ
            }
            val d = sqrt(dx * dx + dz * dz)
            val maxD = MAX_FELT_ACCEL * frame
            if (d > maxD) { dx *= maxD / d; dz *= maxD / d }
            feltX += dx; feltZ += dz
            sx = mx - feltX * frame
            sz = mz - feltZ * frame
        }
        val capFall = MAX_FALL_SPEED * span
        val sy = if (abs(my) > capFall) my - capFall * sign(my) else 0f
        if (sx != 0f || sy != 0f || sz != 0f) {
            sim.translate(sx, sy, sz)
            for (c in 0 until cols) {
                prevAnchors[c * 3] += sx; prevAnchors[c * 3 + 1] += sy; prevAnchors[c * 3 + 2] += sz
            }
            prevOffX += sx; prevOffY += sy; prevOffZ += sz
        }
        motion(frame, env)
        var backlog = acc + frame
        var steps = floor(backlog / step).toInt()
        if (steps > MAX_STEPS) {
            steps = MAX_STEPS
            backlog = steps * step
        }
        // A snapped pose resolves against the new body this frame, however short the frame is.
        if (snapped && steps == 0) {
            steps = 1
            backlog = step
        }
        for (k in 1..steps) {
            // Where the frame's motion stood at the end of this step: anchors and colliders move smoothly within a frame.
            val f = if (frame > 0f) ((k * step - acc) / frame).coerceIn(0f, 1f) else 1f
            for (i in 0 until cols * 3) stepAnchors[i] = prevAnchors[i] + (simAnchors[i] - prevAnchors[i]) * f
            env.ox = prevOffX + (offX - prevOffX) * f
            env.oy = prevOffY + (offY - prevOffY) * f
            env.oz = prevOffZ + (offZ - prevOffZ) * f
            sim.step(step, stepAnchors, env)
        }
        acc = backlog - steps * step
        simAnchors.copyInto(prevAnchors, 0, 0, cols * 3)
        prevOffX = offX; prevOffY = offY; prevOffZ = offZ
        lastNs = nowNs
        // After a snap, draw the resolved cloth: in-between states would cut through the legs, which move apart from the torso.
        if (snapped) sim.pos.copyInto(sim.last)
        mesh(acc / step, offX, offY, offZ)
    }

    private fun keepPose() {
        lastLean = poseLean; lastDrop = poseDrop
        lastDipX = dipX; lastDipY = dipY; lastDipZ = dipZ
    }

    /**
     * The body's pose snapped since the last frame (a crouch starts or ends): the cloth and last frame's pins go with it
     * rigidly, so the top row stays on the shoulders, nothing ends up inside the leaning torso and the snap is not felt
     * as the shoulders moving. In the feet frame that is root · pose(new) · pose(old)⁻¹ · root⁻¹, plus the dip's change.
     */
    private fun carryPose() {
        carryInv.set(root).invertAffine()
        carryM.set(root).translate(0f, poseDrop, 0f).rotateX(poseLean).rotateX(-lastLean).translate(0f, -lastDrop, 0f).mul(carryInv)
        val t = carryT
        t[0] = carryM.m00(); t[1] = carryM.m10(); t[2] = carryM.m20(); t[3] = carryM.m30()
        t[4] = carryM.m01(); t[5] = carryM.m11(); t[6] = carryM.m21(); t[7] = carryM.m31()
        t[8] = carryM.m02(); t[9] = carryM.m12(); t[10] = carryM.m22(); t[11] = carryM.m32()
        val sx = dipX - lastDipX
        val sy = dipY - lastDipY
        val sz = dipZ - lastDipZ
        sim.carry(t, prevOffX, prevOffY, prevOffZ, sx, sy, sz)
        for (c in 0 until sim.cols) {
            val k = c * 3
            val x = prevAnchors[k] - prevOffX
            val y = prevAnchors[k + 1] - prevOffY
            val z = prevAnchors[k + 2] - prevOffZ
            prevAnchors[k] = t[0] * x + t[1] * y + t[2] * z + t[3] + prevOffX + sx
            prevAnchors[k + 1] = t[4] * x + t[5] * y + t[6] * z + t[7] + prevOffY + sy
            prevAnchors[k + 2] = t[8] * x + t[9] * y + t[10] * z + t[11] + prevOffZ + sz
        }
        prevOffX += sx; prevOffY += sy; prevOffZ += sz
        keepPose()
    }

    /**
     * This frame's airflow, side direction and step rate from how the shoulders moved since the last frame: a wearer
     * that holds still for [REST_AFTER] steps slower (the resting sway is slow), and so does a far one (coarse grid).
     */
    private fun motion(frame: Float, env: ClothEnv) {
        val end = (sim.cols - 1) * 3
        var moved = 0f
        var vx = 0f
        var vy = 0f
        var vz = 0f
        if (frame > 1e-4f) {
            var a = 0
            repeat(2) {
                val ex = simAnchors[a] - prevAnchors[a]
                val ey = simAnchors[a + 1] - prevAnchors[a + 1]
                val ez = simAnchors[a + 2] - prevAnchors[a + 2]
                moved = maxOf(moved, sqrt(ex * ex + ey * ey + ez * ez) / frame)
                vx += ex / frame / 2f; vy += ey / frame / 2f; vz += ez / frame / 2f
                a = end
            }
        }
        stillFor = if (moved < STILL_SPEED) stillFor + frame else 0f
        var sx = simAnchors[end] - simAnchors[0]
        var sy = simAnchors[end + 1] - simAnchors[1]
        var sz = simAnchors[end + 2] - simAnchors[2]
        val sl = sqrt(sx * sx + sy * sy + sz * sz)
        if (sl > 1e-6f) { sx /= sl; sy /= sl; sz /= sl }
        env.sideX = sx; env.sideY = sy; env.sideZ = sz
        val rx = env.airX - vx
        val ry = env.airY - vy
        val rz = env.airZ - vz
        val raw = sqrt(rx * rx + ry * ry + rz * rz)
        flow += (raw - flow) * (frame * 4f).coerceAtMost(1f)
        env.flow = flow
        env.phase = phase
        env.outward = outward
        val resting = !fine || stillFor > REST_AFTER
        step = if (resting) REST_STEP else STEP
        env.iterations = if (resting) 2 else 3
        env.settle = if (resting) 1 else 2
    }

    /** The cape at rest along [downX]/[downY]/[downZ], without simulating (out of the budget, or the first frame). */
    fun static() {
        if (!sim.initialized) sim.shape(widthBlocks(), lengthBlocks(), cloth.taper, cloth.round)
        sim.rest(anchors, downX, downY, downZ, render)
        sim.normals(render, renderNormal)
    }

    private fun mesh(alpha: Float, offX: Float, offY: Float, offZ: Float) {
        val cols = sim.cols
        val p = sim.pos
        val l = sim.last
        for (i in 0 until sim.n) {
            val k = i * 3
            if (i < cols) {
                render[k] = anchors[k]; render[k + 1] = anchors[k + 1]; render[k + 2] = anchors[k + 2]
            } else {
                render[k] = l[k] + (p[k] - l[k]) * alpha - offX
                render[k + 1] = l[k + 1] + (p[k + 1] - l[k + 1]) * alpha - offY
                render[k + 2] = l[k + 2] + (p[k + 2] - l[k + 2]) * alpha - offZ
            }
        }
        sim.normals(render, renderNormal)
    }

    /**
     * One draw of the mesh: [frame] of [frames] in the texture strip, [alpha] 0..255 (the blend pass fades the next frame
     * in over the solid one). A [SubmitNodeCollector.CustomGeometryRenderer], called when the frame is drawn.
     */
    class Pass(private val wearer: CapeWearer) : SubmitNodeCollector.CustomGeometryRenderer {
        var frame = 0
        var frames = 1
        var alpha = 255
        var light = 0

        override fun render(pose: PoseStack.Pose, vc: VertexConsumer) {
            wearer.emit(pose, vc, frame, frames, alpha, light)
        }
    }

    private fun emit(pose: PoseStack.Pose, vc: VertexConsumer, frame: Int, frames: Int, alpha: Int, light: Int) {
        val cols = sim.cols
        val rows = sim.rows
        val color = (alpha shl 24) or 0xFFFFFF
        val half = THICKNESS / 2f * outward
        val vScale = 1f / frames
        val vBase = frame.toFloat() / frames
        fun v(r: Int): Float = vBase + (1f + 16f * r / (rows - 1)) / 32f * vScale
        // Outer face: the texture's back-of-cape region (1,1)-(11,17), seen from behind unmirrored; the player's right
        // (column 0) is the image's right. Inner face: (12,1)-(22,17), seen from the front.
        fun uOut(c: Int): Float = (11f - 10f * c / (cols - 1)) / 64f
        fun uIn(c: Int): Float = (12f + 10f * c / (cols - 1)) / 64f
        for (r in 0 until rows - 1) for (c in 0 until cols - 1) {
            val a = r * cols + c
            val b = a + 1
            val d = a + cols
            val e = d + 1
            // Outer: wound counter-clockwise seen from outside.
            if (outward > 0f) {
                vertex(vc, pose, a, half, uOut(c), v(r), color, light, 1f)
                vertex(vc, pose, b, half, uOut(c + 1), v(r), color, light, 1f)
                vertex(vc, pose, e, half, uOut(c + 1), v(r + 1), color, light, 1f)
                vertex(vc, pose, d, half, uOut(c), v(r + 1), color, light, 1f)
                vertex(vc, pose, a, -half, uIn(c), v(r), color, light, -1f)
                vertex(vc, pose, d, -half, uIn(c), v(r + 1), color, light, -1f)
                vertex(vc, pose, e, -half, uIn(c + 1), v(r + 1), color, light, -1f)
                vertex(vc, pose, b, -half, uIn(c + 1), v(r), color, light, -1f)
            } else {
                vertex(vc, pose, a, half, uOut(c), v(r), color, light, -1f)
                vertex(vc, pose, d, half, uOut(c), v(r + 1), color, light, -1f)
                vertex(vc, pose, e, half, uOut(c + 1), v(r + 1), color, light, -1f)
                vertex(vc, pose, b, half, uOut(c + 1), v(r), color, light, -1f)
                vertex(vc, pose, a, -half, uIn(c), v(r), color, light, 1f)
                vertex(vc, pose, b, -half, uIn(c + 1), v(r), color, light, 1f)
                vertex(vc, pose, e, -half, uIn(c + 1), v(r + 1), color, light, 1f)
                vertex(vc, pose, d, -half, uIn(c), v(r + 1), color, light, 1f)
            }
        }
        // The cloth's thin rims (left, right, hem), textured with the outer face's border texels, so a cut-out hem
        // cuts its rim too.
        val leftU = 10.5f / 64f
        val rightU = 1.5f / 64f
        for (r in 0 until rows - 1) {
            // Walk each boundary so that edge × (across × down) points away from the cloth.
            rim(vc, pose, (r + 1) * cols, r * cols, half, leftU, v(r + 1), leftU, v(r), color, light)
            rim(vc, pose, r * cols + cols - 1, (r + 1) * cols + cols - 1, half, rightU, v(r), rightU, v(r + 1), color, light)
        }
        val hemV = vBase + 16.5f / 32f * vScale
        val last = (rows - 1) * cols
        for (c in 0 until cols - 1) rim(vc, pose, last + c + 1, last + c, half, uOut(c + 1), hemV, uOut(c), hemV, color, light)
    }

    /** A rim quad from node [i] to node [j] across the cloth's thickness, facing away from the cloth along its edge. */
    private fun rim(vc: VertexConsumer, pose: PoseStack.Pose, i: Int, j: Int, half: Float, ui: Float, vi: Float, uj: Float, vj: Float, color: Int, light: Int) {
        val ki = i * 3
        val kj = j * 3
        // Edge direction × surface normal = the rim's outward normal for this winding (i → j along the boundary).
        val ex = render[kj] - render[ki]
        val ey = render[kj + 1] - render[ki + 1]
        val ez = render[kj + 2] - render[ki + 2]
        val nx = renderNormal[ki]
        val ny = renderNormal[ki + 1]
        val nz = renderNormal[ki + 2]
        var rx = ey * nz - ez * ny
        var ry = ez * nx - ex * nz
        var rz = ex * ny - ey * nx
        val len = sqrt(rx * rx + ry * ry + rz * rz)
        if (len < 1e-9f) return
        rx /= len; ry /= len; rz /= len
        val h = half
        // Wind so the quad faces (rx, ry, rz): order i+, j+, j-, i- is counter-clockwise from outside when h > 0.
        if (h > 0f) {
            rimVertex(vc, pose, ki, nx * h, ny * h, nz * h, ui, vi, color, light, rx, ry, rz)
            rimVertex(vc, pose, ki, -nx * h, -ny * h, -nz * h, ui, vi, color, light, rx, ry, rz)
            rimVertex(vc, pose, kj, -nx * h, -ny * h, -nz * h, uj, vj, color, light, rx, ry, rz)
            rimVertex(vc, pose, kj, nx * h, ny * h, nz * h, uj, vj, color, light, rx, ry, rz)
        } else {
            rimVertex(vc, pose, ki, nx * h, ny * h, nz * h, ui, vi, color, light, rx, ry, rz)
            rimVertex(vc, pose, kj, nx * h, ny * h, nz * h, uj, vj, color, light, rx, ry, rz)
            rimVertex(vc, pose, kj, -nx * h, -ny * h, -nz * h, uj, vj, color, light, rx, ry, rz)
            rimVertex(vc, pose, ki, -nx * h, -ny * h, -nz * h, ui, vi, color, light, rx, ry, rz)
        }
    }

    private fun rimVertex(
        vc: VertexConsumer, pose: PoseStack.Pose, k: Int, ox: Float, oy: Float, oz: Float, u: Float, v: Float,
        color: Int, light: Int, nx: Float, ny: Float, nz: Float,
    ) {
        vc.addVertex(pose, render[k] + ox, render[k + 1] + oy, render[k + 2] + oz).setColor(color).setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz)
    }

    /** Node [i] pushed [off] along its normal (half the thickness, signed for the side), normal scaled by [ns]. */
    private fun vertex(vc: VertexConsumer, pose: PoseStack.Pose, i: Int, off: Float, u: Float, v: Float, color: Int, light: Int, ns: Float) {
        val k = i * 3
        val nx = renderNormal[k]
        val ny = renderNormal[k + 1]
        val nz = renderNormal[k + 2]
        vc.addVertex(pose, render[k] + nx * off, render[k + 1] + ny * off, render[k + 2] + nz * off).setColor(color).setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx * ns, ny * ns, nz * ns)
    }

    companion object {
        /** One model pixel of the player (scale 0.9375) in blocks. */
        const val PX = 0.9375f / 16f
        const val THICKNESS = PX
        const val FINE_COLS = 6
        const val COARSE_COLS = 4
        val MAX_N = FINE_COLS * rows(1.6f, true)
        /** The cloth's step in motion and at rest or far (s): fixed, so it looks the same at any frame rate. */
        const val STEP = 1f / 60f
        const val REST_STEP = 1f / 30f
        const val MAX_STEPS = 6

        /** Shoulders slower than this (blocks/s) count as still; after [REST_AFTER] s still the cloth steps slower. */
        const val STILL_SPEED = 0.15f
        const val REST_AFTER = 0.6f
        const val MAX_GAP_S = 0.3f
        const val JUMP = 3f

        /**
         * The fastest the shoulders drag the cloth (blocks/s): across, a flight's sprint; down, a long fall. Anything
         * beyond carries it as a whole.
         */
        const val MAX_ANCHOR_SPEED = 15f
        const val MAX_FALL_SPEED = 40f

        /** Sideways and backward shoulder speed the cloth feels at most (blocks/s, a little over a sprint). */
        const val MAX_OFF_AXIS_SPEED = 6f

        /** How fast the felt shoulder velocity changes at most (blocks/s²): about as fast as a sprint starts. */
        const val MAX_FELT_ACCEL = 60f

        /** How fast a felt forward speed beyond [MAX_OFF_AXIS_SPEED] falls at most (blocks/s²): about a second from a run. */
        const val FORWARD_EASE = 20f
        const val REBASE = 48f

        fun rows(length: Float, fine: Boolean): Int =
            if (fine) (12f * length).roundToInt() + 1 else ((6f * length).roundToInt() + 1).coerceAtLeast(4)
    }
}
