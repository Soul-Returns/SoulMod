package com.soulreturns.features.mining

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import com.soulreturns.config.cfg
import com.soulreturns.data.skyblock.SkyblockLocation
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.state.CreeperRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.monster.Creeper
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * "Ghost Vision" (Mining › Dwarven Mines): the Mist's ghosts are invisible charged creepers, so all vanilla shows of
 * them is the charge swirl. Each ghost is drawn as one of three box models instead (spec: `mocks/ghost-model`,
 * `mocks/mist-vision`): Spectral (a see-through glowing creeper), Sheet (a floating sheet ghost) or Lost miner.
 * The swirl and the vanilla model are skipped. A ghost = a creeper in the Dwarven Mines below y 100 (the Mist floor
 * is at y 75, every other part of the Mines lies higher; the same rule NoFrills' Ghost Vision uses).
 *
 * Drawn depth-tested like any entity: no ghost shows through blocks.
 */
object GhostVision {
    const val AREA = "Dwarven Mines"
    const val MAX_Y = 100.0

    const val SPECTRAL = 0
    const val SHEET = 1
    const val MINER = 2

    @JvmField
    val KEY: RenderStateDataKey<Int> = RenderStateDataKey.create { "soul:ghost_vision" }

    private val TEXTURE: Identifier = Identifier.fromNamespaceAndPath("soul", "textures/entity/ghost.png")
    /** Translucent with depth write: the emissive type writes no depth, so the Mist's glass (drawn later) covered the ghosts. */
    private val TYPE: RenderType by lazy { RenderTypes.entityTranslucent(TEXTURE) }

    /** Creeper extract hook: marks a ghost's state with the look and turns its charge swirl off. */
    @JvmStatic
    fun extract(creeper: Creeper, state: CreeperRenderState) {
        val mining = cfg.mining
        if (!mining.ghostVision || !isGhost(SkyblockLocation.area, creeper.y)) return
        state.isPowered = false
        state.setData(KEY, mining.ghostLook.coerceIn(SPECTRAL, MINER))
    }

    fun isGhost(area: String?, y: Double): Boolean = area == AREA && y < MAX_Y

    /** LivingEntityRenderer submit hook: true = the ghost model was submitted and vanilla's (swirl) is skipped. */
    @JvmStatic
    fun submit(state: LivingEntityRenderState, pose: PoseStack, collector: SubmitNodeCollector): Boolean {
        val look = state.getData(KEY) ?: return false
        // Dying ghosts fade out over vanilla's 20 death ticks instead of tipping over.
        val fade = (1f - state.deathTime / 20f).coerceIn(0f, 1f)
        if (fade <= 0f) return true
        pose.pushPose()
        pose.mulPose(Axis.YP.rotationDegrees(-state.bodyRot))
        pose.scale(1f / 16f, 1f / 16f, 1f / 16f)
        collector.submitCustomGeometry(pose, TYPE, Draw(look, state.ageInTicks, state.walkAnimationPos, state.walkAnimationSpeed, state.yRot, state.xRot, fade, state.hasRedOverlay))
        pose.popPose()
        return true
    }

    /** One ghost's frame, captured at submit (the geometry is built when the frame is drawn). */
    private class Draw(
        val look: Int, val age: Float, val walkPos: Float, val walkSpeed: Float,
        val headYaw: Float, val headPitch: Float, val fade: Float, val hurt: Boolean,
    ) : SubmitNodeCollector.CustomGeometryRenderer {
        override fun render(pose: PoseStack.Pose, vc: VertexConsumer) {
            val m = GhostMesh(pose, vc, fade, hurt)
            if (look == SHEET) sheet(m) else if (look == MINER) miner(m) else spectral(m)
        }

        private val seconds get() = age / 20f
        private fun wave(period: Float, phase: Float = 0f) = sin((seconds / period + phase) * 2f * PI.toFloat())

        private fun spectral(m: GhostMesh) {
            val body = 0x96D7FF
            val swing = cos(walkPos * 0.6662f) * 1.4f * walkSpeed * (180f / PI.toFloat())
            for ((x, z, s) in LEGS) {
                m.part(x, 6f, z, rx = swing * s) { m.box(x - 2, 0f, z - 2, 4f, 6f, 4f, body, 0.42f) }
            }
            m.box(-4f, 6f, -2f, 8f, 12f, 4f, body, 0.42f)
            m.part(0f, 18f, 0f, ry = -headYaw, rx = headPitch) {
                m.box(-4f, 18f, -4f, 8f, 8f, 8f, body, 0.45f)
                val face = 0x0F2346
                m.box(-1f, 21f, 4f, 2f, 1f, 0.3f, face, 0.75f)
                m.box(-2f, 19f, 4f, 4f, 2f, 0.3f, face, 0.75f)
                m.box(-2f, 18f, 4f, 1f, 1f, 0.3f, face, 0.75f)
                m.box(1f, 18f, 4f, 1f, 1f, 0.3f, face, 0.75f)
                m.box(-3f, 22f, 4f, 2f, 2f, 0.4f, 0x8FF6FF, 1f, glow = true)
                m.box(1f, 22f, 4f, 2f, 2f, 0.4f, 0x8FF6FF, 1f, glow = true)
            }
        }

        private fun sheet(m: GhostMesh) {
            val c = 0xEEF2FF
            val ink = 0x1D1733
            m.translate(0f, 2f + 0.75f * (1f + wave(5.2f)), 0f)
            m.box(-5f, 16f, -5f, 10f, 8f, 10f, c, 0.82f)
            m.box(-4f, 24f, -4f, 8f, 1f, 8f, c, 0.82f)
            m.box(-5.5f, 6f, -5.5f, 11f, 10f, 11f, c, 0.72f)
            for (side in 0 until 4) for (k in 0 until 3) {
                val len = 2f + (side * 3 + k) % 3
                val off = -3.7f + k * 3.7f
                val sway = 6f * wave(4.4f, (side + k) * 0.18f)
                when (side) {
                    0 -> m.part(off, 6f, 5f, rx = sway) { m.box(off - 1.8f, 6f - len, 4.5f, 3.6f, len, 1f, c, 0.6f) }
                    1 -> m.part(off, 6f, -5f, rx = sway) { m.box(off - 1.8f, 6f - len, -5.5f, 3.6f, len, 1f, c, 0.6f) }
                    2 -> m.part(-5f, 6f, off, rz = sway) { m.box(-5.5f, 6f - len, off - 1.8f, 1f, len, 3.6f, c, 0.6f) }
                    else -> m.part(5f, 6f, off, rz = sway) { m.box(4.5f, 6f - len, off - 1.8f, 1f, len, 3.6f, c, 0.6f) }
                }
            }
            m.box(-8f, 12f, 0f, 3f, 2f, 5f, c, 0.75f)
            m.box(5f, 12f, 0f, 3f, 2f, 5f, c, 0.75f)
            m.box(-3f, 18f, 5f, 2f, 3f, 0.4f, ink, 1f)
            m.box(1f, 18f, 5f, 2f, 3f, 0.4f, ink, 1f)
            m.box(-0.75f, 16.5f, 5f, 1.5f, 1.2f, 0.4f, ink, 1f)
        }

        private fun miner(m: GhostMesh) {
            val c = 0xCFE0FF
            m.translate(0f, 1f + 0.6f * (1f + wave(5.2f)), 0f)
            m.box(-4f, 2f, -2f, 8f, 4f, 4f, c, 0.25f)
            m.box(-4f, 6f, -2f, 8f, 10f, 4f, c, 0.5f)
            m.box(-7f, 7f, -1.5f, 3f, 9f, 3f, c, 0.5f)
            m.part(5.5f, 15f, 0f, rx = -7.5f + 17.5f * wave(3.6f)) {
                m.box(5.5f, 6f, -1.5f, 3f, 9f, 3f, c, 0.5f)
                m.box(6.5f, 5.5f, -2f, 1f, 1f, 11f, 0xC79A62, 0.6f)
                m.box(6f, 1f, 8f, 2f, 9f, 1.4f, 0xB8C4D6, 0.7f)
            }
            m.part(0f, 16f, 0f, ry = -headYaw, rx = headPitch) {
                m.box(-4f, 16f, -4f, 8f, 8f, 8f, c, 0.6f)
                m.box(-4.5f, 22f, -4.5f, 9f, 3f, 9f, 0xFFD27F, 0.6f)
                m.box(-1f, 22.5f, 4.5f, 2f, 2f, 1f, 0xFFF6B0, 1f, glow = true)
                m.box(-2.5f, 19f, 4f, 1.5f, 1.5f, 0.4f, 0x1B2440, 1f)
                m.box(1f, 19f, 4f, 1.5f, 1.5f, 0.4f, 0x1B2440, 1f)
                m.box(-3.5f, 15f, 4f, 7f, 3.5f, 1.2f, 0xEEF3FF, 0.75f)
            }
        }
    }

    /** Leg pivots (x, z) and swing sign: the diagonal pairs move together, as vanilla's creeper. */
    private val LEGS = listOf(Triple(-2f, 4f, 1f), Triple(2f, -4f, 1f), Triple(2f, 4f, -1f), Triple(-2f, -4f, -1f))
}

/**
 * Emits colored boxes (1 unit = 1/16 block, y up from the feet, the face toward +z), lit by the entity shader's
 * per-face light at full brightness. Glow boxes face their normals up, so every side gets the brightest light.
 * [part] rotates its children about a pivot.
 */
internal class GhostMesh(
    private val pose: PoseStack.Pose,
    private val vc: VertexConsumer,
    private val fade: Float,
    private val hurt: Boolean,
) {
    private val stack = ArrayDeque<Matrix4f>()
    private var m = Matrix4f()
    private val p = Vector3f()
    private val n = Vector3f()

    fun translate(x: Float, y: Float, z: Float) {
        m.translate(x, y, z)
    }

    inline fun part(px: Float, py: Float, pz: Float, rx: Float = 0f, ry: Float = 0f, rz: Float = 0f, body: () -> Unit) {
        push(px, py, pz, rx, ry, rz)
        body()
        pop()
    }

    fun push(px: Float, py: Float, pz: Float, rx: Float, ry: Float, rz: Float) {
        stack.addLast(m)
        m = Matrix4f(m).translate(px, py, pz)
            .rotateY(Math.toRadians(ry.toDouble()).toFloat())
            .rotateX(Math.toRadians(rx.toDouble()).toFloat())
            .rotateZ(Math.toRadians(rz.toDouble()).toFloat())
            .translate(-px, -py, -pz)
    }

    fun pop() {
        m = stack.removeLast()
    }

    fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, rgb: Int, alpha: Float, glow: Boolean = false) {
        val x1 = x + w
        val y1 = y + h
        val z1 = z + d
        face(rgb, alpha, glow, 0f, 0f, 1f, x, y, z1, x1, y, z1, x1, y1, z1, x, y1, z1)
        face(rgb, alpha, glow, 0f, 0f, -1f, x1, y, z, x, y, z, x, y1, z, x1, y1, z)
        face(rgb, alpha, glow, 1f, 0f, 0f, x1, y, z1, x1, y, z, x1, y1, z, x1, y1, z1)
        face(rgb, alpha, glow, -1f, 0f, 0f, x, y, z, x, y, z1, x, y1, z1, x, y1, z)
        face(rgb, alpha, glow, 0f, 1f, 0f, x, y1, z1, x1, y1, z1, x1, y1, z, x, y1, z)
        face(rgb, alpha, glow, 0f, -1f, 0f, x, y, z, x1, y, z, x1, y, z1, x, y, z1)
    }

    private fun face(
        rgb: Int, alpha: Float, glow: Boolean, nx: Float, ny: Float, nz: Float,
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float,
    ) {
        var r = (rgb shr 16 and 255).toFloat()
        var g = (rgb shr 8 and 255).toFloat()
        var b = (rgb and 255).toFloat()
        if (hurt) {
            // Vanilla's hurt flash: the model turns red for a moment.
            r = r * 0.5f + 127f
            g *= 0.4f
            b *= 0.4f
        }
        val a = (alpha * fade * 255f).toInt().coerceIn(0, 255)
        val color = (a shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
        if (glow) n.set(0f, 1f, 0f) else m.transformDirection(n.set(nx, ny, nz))
        vertex(color, ax, ay, az)
        vertex(color, bx, by, bz)
        vertex(color, cx, cy, cz)
        vertex(color, dx, dy, dz)
    }

    private fun vertex(color: Int, x: Float, y: Float, z: Float) {
        m.transformPosition(p.set(x, y, z))
        vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(0.5f, 0.5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, n.x, n.y, n.z)
    }

    private companion object {
        const val FULL_BRIGHT = 0xF000F0
    }
}
