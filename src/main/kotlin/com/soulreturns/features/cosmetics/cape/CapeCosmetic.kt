package com.soulreturns.features.cosmetics.cape

import com.mojang.blaze3d.vertex.PoseStack
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.util.Util
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renderer of kind `cape_texture` (rule://cosmetics, "Capes"): a cloth cape simulated per wearer, drawn instead of
 * vanilla's cape plate. Render thread only.
 *
 * - [extract] (`AvatarRendererCapeMixin`, TAIL of extraction) puts the wearer's [CapeLook] on the render state and the
 *   cape texture on the state's skin (cape and elytra slots), so an elytra wears it exactly as a Mojang cape.
 * - [captureHead] (`LivingEntityRendererCapeMixin`, HEAD of submit) and [captureRoot] (`CapeLayerMixin`, HEAD of the
 *   cape layer) remember the poses that turn the model's space into the player's feet frame.
 * - [submit] (`CapeLayerMixin`, at vanilla's cape draw, after all its checks: invisible, cape part off, elytra worn)
 *   steps the cloth and submits the mesh; vanilla's plate is then skipped.
 * - [beginWorld]/[endWorld] (`LevelRendererCapeMixin`) mark the world pass: only there do capes take part in the
 *   [MAX_SIMULATED] budget and move with the player through the world; GUI previews simulate in place.
 */
object CapeCosmetic {
    @JvmField
    val KEY: RenderStateDataKey<CapeLook> = RenderStateDataKey.create { "soul:cape" }

    /** The skin before the cape went on it, so the wardrobe can show another cape (or none) on the same state. */
    @JvmField
    val BASE_SKIN: RenderStateDataKey<PlayerSkin> = RenderStateDataKey.create { "soul:cape_base_skin" }

    /** At most this many capes simulate at once, the nearest; the others hang at rest. */
    const val MAX_SIMULATED = 24

    // Grid detail by distance, with hysteresis so a cape at the border does not flip every frame.
    private const val COARSE_FROM = 22.0
    private const val FINE_FROM = 18.0

    /** Wind speed at `wind` 1, blocks/s. */
    private const val WIND_MAX = 2.4f

    private val head = Matrix4f()
    private val headNormal = Matrix3f()
    private var headState: Any? = null
    private var renderOffX = 0.0
    private var renderOffY = 0.0
    private var renderOffZ = 0.0
    private val root = Matrix4f()
    private var rootState: Any? = null
    private val inv = Matrix4f()
    private val rootL = Matrix4f()
    private val capeL = Matrix4f()
    private val tmp = Matrix4f()
    private val v = Vector3f()
    private val env = ClothEnv()

    private var inWorld = false
    private var level: Any? = null
    private val world = HashMap<Int, CapeWearer>()
    private val gui = HashMap<Int, CapeWearer>()
    private var candIds = IntArray(64)
    private var candDist = DoubleArray(64)
    private var candCount = 0
    private val allowed = IntOpenHashSet()

    // Cost, measured per second over the world pass.
    private var statNs = 0L
    private var statSimulated = 0
    private var statStatic = 0
    private var statFrames = 0
    private var statFrom = 0L

    /** The last second's cost, for `/soul dev cosmetics`. */
    @Volatile
    var costLine: String = "no capes drawn yet"
        private set

    fun register() {
        var ticks = 0
        ClientTickEvents.END_CLIENT_TICK.register {
            if (++ticks % 20 != 0) return@register
            CapeTextures.sweep()
            val now = Util.getMillis()
            world.values.removeIf { now - it.lastSeenMs > 5_000 }
            gui.values.removeIf { now - it.lastSeenMs > 5_000 }
        }
    }

    // ------------------------------------------------------------------ extraction

    @JvmStatic
    fun extract(avatar: Avatar, state: AvatarRenderState) {
        val cosmetic = Cosmetics.equipped(avatar.uuid, CosmeticSlots.CAPE) ?: return
        if (!state.showCape || state.isInvisible || state.isSpectator) return
        wear(state, CapeTextures.look(cosmetic) ?: return)
    }

    /**
     * The wardrobe's preview: [cosmetic] replaces whatever cape the extraction gave [state] (null = what vanilla shows).
     * The wearer's cape skin part still decides: off = no cape, as everyone else would see it.
     */
    fun preview(state: AvatarRenderState, cosmetic: Cosmetic?) {
        state.getData(BASE_SKIN)?.let { base ->
            state.skin = base
            state.setData(KEY, null)
            state.setData(BASE_SKIN, null)
        }
        if (cosmetic == null || !state.showCape) return
        wear(state, CapeTextures.look(cosmetic) ?: return)
    }

    private fun wear(state: AvatarRenderState, look: CapeLook) {
        state.setData(BASE_SKIN, state.skin)
        state.skin = look.skinFor(state.skin)
        state.setData(KEY, look)
    }

    // ------------------------------------------------------------------ submission

    @JvmStatic
    fun captureHead(state: LivingEntityRenderState, pose: PoseStack, renderOffset: Vec3) {
        if (state !is AvatarRenderState || state.getData(KEY) == null) return
        head.set(pose.last().pose())
        headNormal.set(pose.last().normal())
        renderOffX = renderOffset.x
        renderOffY = renderOffset.y
        renderOffZ = renderOffset.z
        headState = state
    }

    @JvmStatic
    fun captureRoot(state: AvatarRenderState, pose: PoseStack) {
        if (state.getData(KEY) == null) return
        root.set(pose.last().pose())
        rootState = state
    }

    @JvmStatic
    fun beginWorld() {
        inWorld = true
        val lvl = Minecraft.getInstance().level
        if (lvl !== level) {
            world.clear()
            level = lvl
            // The lab's tuning is for one session in one world: leaving drops it.
            CapeLab.reset()
        }
        // Last frame's wearers, nearest first, decide this frame's budget (one frame late, never noticed).
        allowed.clear()
        if (candCount <= MAX_SIMULATED) {
            for (i in 0 until candCount) allowed.add(candIds[i])
        } else {
            val order = (0 until candCount).sortedBy { candDist[it] }
            for (i in 0 until MAX_SIMULATED) allowed.add(candIds[order[i]])
        }
        candCount = 0
    }

    @JvmStatic
    fun endWorld() {
        inWorld = false
        if (candCount > 0) statFrames++
    }

    /**
     * Draws [state]'s cloth cape at vanilla's cape draw ([pose] = the cape layer's, armor offset applied) and returns true,
     * or false to leave the vanilla plate (no cape cosmetic, or the poses were not captured: another path renders it).
     */
    @JvmStatic
    fun submit(state: AvatarRenderState, pose: PoseStack, collector: SubmitNodeCollector, light: Int): Boolean {
        val look = state.getData(KEY) ?: return false
        if (headState !== state || rootState !== state) return false
        val t0 = System.nanoTime()
        inv.set(head).invertAffine()
        rootL.set(inv).mul(root)
        capeL.set(inv).mul(pose.last().pose())
        val inGui = !inWorld
        val wearers = if (inGui) gui else world
        val w = wearers.getOrPut(state.id) { CapeWearer(phase = (state.id * 0.61803f) % 1f * 6.2831855f) }
        w.lastSeenMs = Util.getMillis()
        val cloth = CapeLab.clothFor(state, look.spec.cloth)
        var simulate = true
        var fine = true
        if (!inGui) {
            val d = state.distanceToCameraSq
            candidate(state.id, d)
            simulate = state.id in allowed
            fine = if (w.fine) d < COARSE_FROM * COARSE_FROM else d < FINE_FROM * FINE_FROM
        }
        w.prepare(look.cosmeticId, cloth, fine)
        body(state, w, cloth, simulate)
        if (simulate) {
            forces(state, w, cloth)
            if (!inGui) w.simulate(t0, state.x + renderOffX, state.y + renderOffY, state.z + renderOffZ, env)
            else if (CapeLab.drives(state)) w.simulate(t0, CapeLab.fx, CapeLab.fy, CapeLab.fz, env)
            else w.simulate(t0, 0.0, 0.0, 0.0, env)
        } else {
            w.skip()
            w.static()
        }

        val animation = look.spec.animation
        val now = System.currentTimeMillis()
        val frame = animation?.frame(now) ?: 0
        val frames = look.spec.frames
        w.solid.frame = frame
        w.solid.frames = frames
        w.solid.alpha = 255
        w.solid.light = light
        pose.pushPose()
        pose.last().pose().set(head)
        pose.last().normal().set(headNormal)
        collector.submitCustomGeometry(pose, look.texture.solid, w.solid)
        val fade = if (animation != null) animation.fade(now) else 0f
        if (fade > 0.004f) {
            // The next frame fades in over this one: same mesh, translucent, at the fade's alpha.
            w.blend.frame = (frame + 1) % frames
            w.blend.frames = frames
            w.blend.alpha = (fade * 255f).roundToInt().coerceIn(1, 255)
            w.blend.light = light
            collector.submitCustomGeometry(pose, look.texture.blend, w.blend)
        }
        pose.popPose()
        if (!inGui) count(t0, simulate)
        return true
    }

    /** Anchors (the shoulder line), the rest drape and, when simulating, the body's colliders, all in the feet frame. */
    private fun body(state: AvatarRenderState, w: CapeWearer, cloth: ClothParams, colliders: Boolean) {
        // HumanoidModel's crouch: the body leans 0.5 rad forward around its top, the legs sit 4 px further back.
        val bodyX = if (state.isCrouching) 0.5f else 0f
        tmp.set(capeL).scale(1f / 16f).rotateX(bodyX)
        val cols = w.sim.cols
        for (c in 0 until cols) {
            // The cape hangs at body z 2..3 (vanilla's cape box): its middle sheet at 2.5.
            v.set((-5f + 10f * c / (cols - 1)) * cloth.width, 0f, 2.5f)
            tmp.transformPosition(v)
            w.anchors[c * 3] = v.x
            w.anchors[c * 3 + 1] = v.y
            w.anchors[c * 3 + 2] = v.z
        }
        // Vanilla's resting lean (PlayerCapeModel): 6° plus half the lean plus the flap, backwards.
        val lean = Math.toRadians((6f + state.capeLean / 2f + state.capeFlap).toDouble().coerceIn(0.0, 150.0)).toFloat()
        v.set(0f, cos(lean), sin(lean))
        tmp.transformDirection(v).normalize()
        w.downX = v.x
        w.downY = v.y
        w.downZ = v.z
        w.outward = if (tmp.determinant3x3() >= 0f) 1f else -1f
        if (!colliders) return

        val chest = !state.chestEquipment.isEmpty
        val legs = !state.legsEquipment.isEmpty
        val torsoGrow = if (chest) 1f else if (legs) 0.5f else 0f
        val legGrow = if (legs) 0.5f else 0f
        tmp.set(rootL).scale(1f / 16f).rotateX(bodyX)
        env.boxes[0].set(tmp, -4f - torsoGrow, 0f, -2f - torsoGrow, 4f + torsoGrow, 12f + torsoGrow, 2f + torsoGrow)
        val legZ = if (state.isCrouching) 4f else 0f
        val swing: Float
        val sitting = state.isPassenger
        swing = if (sitting) 0f else cos(state.walkAnimationPos * 0.6662f) * 1.4f * state.walkAnimationSpeed / state.speedValue.coerceAtLeast(1e-3f)
        val rightLeg = if (sitting) -1.4137167f else swing
        val leftLeg = if (sitting) -1.4137167f else -swing
        tmp.set(rootL).scale(1f / 16f).translate(-1.9f, 12f, legZ).rotateX(rightLeg)
        env.boxes[1].set(tmp, -2f - legGrow, 0f, -2f - legGrow, 2f + legGrow, 12f + legGrow, 2f + legGrow)
        tmp.set(rootL).scale(1f / 16f).translate(1.9f, 12f, legZ).rotateX(leftLeg)
        env.boxes[2].set(tmp, -2f - legGrow, 0f, -2f - legGrow, 2f + legGrow, 12f + legGrow, 2f + legGrow)
        env.boxCount = 3
    }

    /** Material, gravity and wind for this frame. Wind is the same for everyone (one world direction), gusts per wearer. */
    private fun forces(state: AvatarRenderState, w: CapeWearer, cloth: ClothParams) {
        env.material(cloth)
        env.gx = 0f
        env.gy = -ClothEnv.GRAVITY
        env.gz = 0f
        if (state.isInWater) {
            // Floats and moves slowly under water.
            env.gy *= 0.25f
            env.dragNormal *= 5f
            env.dragTangent *= 5f
        }
        val t = (Util.getMillis() % 3_600_000L) / 1000f
        val dir = t * 0.11f
        val gust = 0.55f + 0.3f * sin(t * 0.83f + w.phase) + 0.15f * sin(t * 2.3f + w.phase * 1.7f)
        val speed = cloth.wind * WIND_MAX * gust
        env.airX = cos(dir) * speed
        env.airZ = sin(dir) * speed
        env.airY = cloth.wind * WIND_MAX * 0.2f * sin(t * 1.9f + w.phase * 2.3f)
    }

    private fun candidate(id: Int, distSq: Double) {
        if (candCount == candIds.size) {
            candIds = candIds.copyOf(candCount * 2)
            candDist = candDist.copyOf(candCount * 2)
        }
        candIds[candCount] = id
        candDist[candCount] = distSq
        candCount++
    }

    private fun count(t0: Long, simulated: Boolean) {
        val now = System.nanoTime()
        statNs += now - t0
        if (simulated) statSimulated++ else statStatic++
        if (statFrom == 0L) statFrom = now
        if (now - statFrom >= 1_000_000_000L) {
            val frames = statFrames.coerceAtLeast(1)
            val capes = statSimulated + statStatic
            costLine = String.format(
                Locale.ROOT, "%.1f capes simulated + %.1f at rest per frame, %.1f µs per cape, %.1f µs per frame (%d frames)",
                statSimulated.toFloat() / frames, statStatic.toFloat() / frames,
                if (capes == 0) 0f else statNs / 1000f / capes, statNs / 1000f / frames, frames,
            )
            statNs = 0L
            statSimulated = 0
            statStatic = 0
            statFrames = 0
            statFrom = now
        }
    }

    /** For the dev status: how many wearers are held. */
    fun wearers(): String = "world ${world.size}, previews ${gui.size}, simulated budget ${allowed.size}/$MAX_SIMULATED, textures ${CapeTextures.loaded}"
}
