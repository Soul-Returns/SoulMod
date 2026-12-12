package com.soulreturns.features.slayer

import com.soulreturns.config.cfg
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.MobSpotter
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.gizmos.Gizmos
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.util.ARGB
import java.util.Collections
import java.util.WeakHashMap
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.entity.decoration.ArmorStand

/**
 * Tier V Sven (Packmaster Soul): outlines the wolf to hit right now in the player's own fight ([PackmasterModel]),
 * optionally with a line from the crosshair. Own wolves are the ones under a "<you>'s SLAYER BOSS" stand: the
 * boss (its name stand next to that one reads "Packmaster Soul") and its four Alpha Chiefs. Max health cannot tell
 * them apart: the client clamps the attribute to 1024. Marked only while in line of sight ([MobSpotter]).
 */
object PackmasterTarget {
    private const val SCAN_TICKS = 10

    /** Body tint of a faded wolf: white at 30% opacity. */
    const val FADE_TINT = 0x4DFFFFFF

    /** Render states drawn faded / tinted this frame; states are reused per entity, so membership is rewritten on every extract. */
    private val fadedStates: MutableSet<LivingEntityRenderState> = Collections.newSetFromMap(WeakHashMap())
    private val tintedStates: MutableSet<LivingEntityRenderState> = Collections.newSetFromMap(WeakHashMap())

    private val model = PackmasterModel()
    private var boss: Wolf? = null
    private val chiefs = ArrayList<Wolf>(4)
    private var ticks = 0

    /** The marked entity, already line-of-sight checked; read by the outline mixin and [render]. */
    @JvmStatic
    var target: Entity? = null
        private set

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        LevelRenderEvents.BEFORE_GIZMOS.register { render() }
    }

    /** The outline color for [entity], 0 for none (vanilla's own then stays). */
    @JvmStatic
    fun outlineColor(entity: Entity): Int =
        if (entity === target) ARGB.opaque(cfg.combat.packmaster.color.flat()) else 0

    /**
     * Whether [entity] is one of the player's own chiefs not to hit while another wolf is marked; records that for
     * [isFaded] and whether it is the marked wolf to tint for [modelTint].
     */
    @JvmStatic
    fun fade(entity: Entity, state: LivingEntityRenderState): Boolean {
        val t = target
        val c = cfg.combat.packmaster
        val faded = t != null && entity !== t && c.fadeOthers && chiefs.any { it === entity }
        if (faded) fadedStates.add(state) else fadedStates.remove(state)
        if (t != null && entity === t && c.tint) tintedStates.add(state) else tintedStates.remove(state)
        return faded
    }

    @JvmStatic
    fun isFaded(state: LivingEntityRenderState): Boolean = state in fadedStates

    /** Vanilla's model tint, multiplied with the mark color for the marked wolf. */
    @JvmStatic
    fun modelTint(state: LivingEntityRenderState, tint: Int): Int =
        if (state in tintedStates) ARGB.multiply(tint, ARGB.opaque(cfg.combat.packmaster.color.flat())) else tint

    private fun reset() {
        boss = null
        chiefs.clear()
        model.reset()
        target = null
    }

    private fun tick() {
        val mc = Minecraft.getInstance()
        val self = mc.player
        val level = mc.level
        if (self == null || level == null || !cfg.combat.packmaster.enabled) return reset()
        if (boss?.let { it.isRemoved || it.level() !== level } == true) reset()
        chiefs.removeIf { it.isRemoved }
        if ((boss == null || chiefs.size < 4) && ticks++ % SCAN_TICKS == 0) scan(self.name.string)
        val b = boss ?: run { target = null; return }
        val id = model.update(
            b.snapshot(), b.isInvisible, b.isNoGravity,
            chiefs.map { it.snapshot() },
        )
        val chosen = if (id == b.id) b else chiefs.firstOrNull { it.id == id }
        target = chosen?.takeIf { e -> MobSpotter.findAllVisibleIn(e.boundingBox.inflate(0.1), 1) { if (it === e) 0.0 else null }.isNotEmpty() }
    }

    private fun Wolf.snapshot() = PackmasterModel.Wolf(id, x, y, z, health <= 1f, isInvisible)

    /** Binds each own "SLAYER BOSS" stand to the wolf it floats 1.5 blocks above. */
    private fun scan(me: String) {
        val level = Minecraft.getInstance().level ?: return
        for (entity in level.entitiesForRendering()) {
            if (entity !is ArmorStand) continue
            val name = entity.customName?.string ?: continue
            if (!isOwnLabel(MessageDetector.stripColorCodes(name), me)) continue
            val wolf = level.getEntitiesOfClass(Wolf::class.java, entity.boundingBox.inflate(0.8, 2.5, 0.8))
                .minByOrNull { it.distanceToSqr(entity) } ?: continue
            val isBoss = level.getEntitiesOfClass(ArmorStand::class.java, entity.boundingBox.inflate(0.3, 0.6, 0.3))
                .any { it.customName?.string?.contains("Packmaster Soul") == true }
            if (isBoss) {
                if (boss !== wolf) { reset(); boss = wolf }
            } else if (chiefs.none { it === wolf } && chiefs.size < 4) {
                chiefs += wolf
            }
        }
    }

    /** "Steve's SLAYER BOSS"; names ending in s get a bare apostrophe ("SoulReturns' SLAYER BOSS"). */
    internal fun isOwnLabel(label: String, me: String): Boolean =
        label == "$me's SLAYER BOSS" || label == "$me' SLAYER BOSS"

    private fun render() {
        val t = target ?: return
        val c = cfg.combat.packmaster
        if (!c.line || (t === boss && !c.lineToBoss)) return
        val mc = Minecraft.getInstance()
        val color = c.color.flat()
        val camera = mc.gameRenderer.mainCamera()
        val eye = camera.position()
        val fwd = camera.forwardVector()
        val start = eye.add(fwd.x() * 0.5, fwd.y() * 0.5, fwd.z() * 0.5)
        val partial = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
        val end = t.getPosition(partial).add(0.0, t.bbHeight * 0.5, 0.0)
        mc.levelRenderer.collectPerFrameRenderThreadGizmos().use {
            Gizmos.line(start, end, ARGB.opaque(color), c.lineWidth).setAlwaysOnTop()
        }
    }
}
