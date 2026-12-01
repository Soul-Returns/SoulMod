package com.soulreturns.features.cosmetics.cape

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.util.Util
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * The Cape lab (rule://cosmetics, "Capes"): a developer's tuning aid in the wardrobe. [tuning] replaces the catalog's
 * cloth on the own player's cape, in the preview and in the world, on this client only (never sent anywhere), until
 * reset or the world changes. [motion] moves the preview's feet so the cloth shows how it behaves in motion.
 */
object CapeLab {
    /** The lab's cloth for the own cape; null = the catalog's. */
    @Volatile
    var tuning: ClothParams? = null

    /** The lab panel is open in the wardrobe. */
    var open = false

    enum class Motion(val label: String) {
        IDLE("Idle"), WALK("Walk"), SPRINT("Sprint"), STOP("Stop"), TURN("Turn"), FALL("Fall"),
        BACKWARD("Back"), STRAFE("Strafe"), CIRCLE("Circle"),
    }

    var motion = Motion.IDLE
        private set
    private var since = 0L
    private var lastMs = 0L
    private var walkPos = 0f

    /** The preview's feet this frame, in its feet frame (blocks). */
    var fx = 0.0
        private set
    var fy = 0.0
        private set
    var fz = 0.0
        private set
    private var drivenId = Int.MIN_VALUE

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun start(m: Motion) {
        motion = m
        since = Util.getMillis()
        lastMs = since
        fx = 0.0; fy = 0.0; fz = 0.0
    }

    fun reset() {
        tuning = null
    }

    /** [base], or the lab's cloth when [state] is the own player. */
    fun clothFor(state: AvatarRenderState, base: ClothParams): ClothParams {
        val t = tuning ?: return base
        return if (state.id == Minecraft.getInstance().player?.id) t else base
    }

    /** The preview state the lab moves this frame ([drive] ran for it). */
    fun drives(state: AvatarRenderState): Boolean = open && motion != Motion.IDLE && state.id == drivenId

    /**
     * Moves the wardrobe preview's [state] for the running [motion]: the legs, a spin, and the feet ([fx], [fy], [fz]) the
     * cloth simulates at. Call after the screen set the turntable's [AvatarRenderState.bodyRot].
     */
    fun drive(state: AvatarRenderState) {
        if (!open || motion == Motion.IDLE) {
            drivenId = Int.MIN_VALUE
            return
        }
        drivenId = state.id
        val now = Util.getMillis()
        val dt = ((now - lastMs).coerceIn(0L, 100L)) / 1000f
        lastMs = now
        val t = (now - since) / 1000f
        var speed = 0f
        var side = 0f
        var spin = 0f
        var fall = 0.0
        // A player gets up to speed in about a quarter second and stops almost at once.
        val ramp = min(1f, t / 0.25f)
        if (motion == Motion.WALK) speed = WALK * ramp
        if (motion == Motion.SPRINT) speed = SPRINT * ramp
        if (motion == Motion.BACKWARD) speed = -WALK * ramp
        if (motion == Motion.STRAFE) {
            // Two seconds to the right, two to the left, facing ahead all the while.
            val c = t % 4f
            side = (if (c < 2f) WALK else -WALK) * min(1f, (c % 2f) / 0.25f)
        }
        if (motion == Motion.CIRCLE) {
            // W, D, S, A, a second each, without turning: the case where a cape used to wrap around its wearer.
            val c = t % 4f
            val k = min(1f, (c % 1f) / 0.1f)
            if (c < 1f) speed = WALK * k else if (c < 2f) side = WALK * k else if (c < 3f) speed = -WALK * k else side = -WALK * k
        }
        if (motion == Motion.STOP) {
            val c = t % 3.2f
            speed = if (c < 1.6f) WALK * min(1f, c / 0.25f) else 0f
        }
        if (motion == Motion.TURN) {
            // A full turn in half a second, then a pause to watch the cloth swing out and settle.
            val turns = floor(t / 2f)
            val c = t - turns * 2f
            val e = min(1f, c / 0.5f)
            spin = (turns + e * e * (3f - 2f * e)) * 360f
        }
        if (motion == Motion.FALL) {
            // 1.3 s of falling, then standing where it landed; the next cycle starts at the top again (a teleport).
            val c = (t % 2.4f).coerceAtMost(1.3f)
            fall = -0.5 * FALL_G * c * c
        }
        state.bodyRot += spin
        val yaw = Math.toRadians(state.bodyRot.toDouble())
        // Forward is the way the body faces, right is its right hand.
        fx += (-sin(yaw) * speed - cos(yaw) * side) * dt
        fz += (cos(yaw) * speed - sin(yaw) * side) * dt
        fy = fall
        val pace = abs(speed) + abs(side)
        walkPos += pace * 4f * dt
        state.walkAnimationPos = walkPos
        state.walkAnimationSpeed = min(1f, pace / SPRINT)
    }

    /** The tuned cloth as the backend's `cloth` object: only the keys that differ from the defaults. */
    fun copyText(cloth: ClothParams): String = buildJsonObject { put("cloth", cloth.toJson()) }.toString()

    /** Cloth from pasted text: `{"cloth":{…}}`, a cape's whole params, or the bare cloth object; null when unreadable. */
    fun parse(text: String): ClothParams? {
        val o = runCatching { json.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull() ?: return null
        val cloth = o["cloth"] as? JsonObject ?: o
        if (cloth.keys.none { k -> ClothParams.KEYS.any { it.json == k } }) return null
        return ClothParams.parse(cloth)
    }

    private const val WALK = 4.3f
    private const val SPRINT = 5.6f
    private const val FALL_G = 28.0
}
