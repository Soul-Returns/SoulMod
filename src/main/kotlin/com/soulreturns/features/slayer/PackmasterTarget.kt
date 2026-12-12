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

    /** The boss while it flies to its next chief (marked next to a predicted [target]), line-of-sight checked. */
    private var flyingBoss: Entity? = null

    private fun marked(entity: Entity) = entity === target || entity === flyingBoss

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        LevelRenderEvents.BEFORE_GIZMOS.register { render() }
    }

    /** The outline color for [entity], 0 for none (vanilla's own then stays). */
    @JvmStatic
    fun outlineColor(entity: Entity): Int = when {
        marked(entity) -> ARGB.opaque(cfg.combat.packmaster.color.flat())
        // Hypixel makes the boss and chiefs glow; possessing, the boss is invisible on top of the chief and only its
        // glow is drawn, and a faded chief's glow would undo the fade.
        entity === boss && entity.isInvisible -> HIDE_OUTLINE
        target != null && cfg.combat.packmaster.fadeOthers && chiefs.any { it === entity } -> HIDE_OUTLINE
        else -> 0
    }

    /** [outlineColor] result: draw no outline at all (an opaque color is never 1). */
    const val HIDE_OUTLINE = 1

    /**
     * Whether [entity] is one of the player's own chiefs not to hit while another wolf is marked; records that for
     * [isFaded] and whether it is the marked wolf to tint for [modelTint].
     */
    @JvmStatic
    fun fade(entity: Entity, state: LivingEntityRenderState): Boolean {
        val c = cfg.combat.packmaster
        val faded = target != null && !marked(entity) && entity !== boss && c.fadeOthers && chiefs.any { it === entity }
        if (faded) fadedStates.add(state) else fadedStates.remove(state)
        if (marked(entity) && c.tint) tintedStates.add(state) else tintedStates.remove(state)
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
        flyingBoss = null
    }

    private fun tick() {
        val mc = Minecraft.getInstance()
        val self = mc.player
        val level = mc.level
        if (self == null || level == null || !cfg.combat.packmaster.enabled) return reset()
        if (boss?.let { it.isRemoved || it.level() !== level } == true) reset()
        chiefs.removeIf { it.isRemoved }
        if ((boss == null || chiefs.size < 4) && ticks++ % SCAN_TICKS == 0) scan(self.name.string)
        val b = boss ?: run { target = null; flyingBoss = null; return }
        val id = model.update(
            b.snapshot(), b.isInvisible, b.isNoGravity,
            chiefs.map { it.snapshot() },
        )
        val chosen = if (id == b.id) b else chiefs.firstOrNull { it.id == id }
        target = chosen?.takeIf(::inSight)
        flyingBoss = b.takeIf { !it.isInvisible && it.isNoGravity && it !== target && inSight(it) }
    }

    private fun inSight(e: Entity) = MobSpotter.findAllVisibleIn(e.boundingBox.inflate(0.1), 1) { if (it === e) 0.0 else null }.isNotEmpty()

    private fun Wolf.snapshot() = PackmasterModel.Wolf(id, x, y, z, health <= 1f, isInvisible)

    /**
     * Binds each own "SLAYER BOSS" stand to the wolf it floats 1.5 blocks above, the boss first: a chief is never
     * the boss wolf, and a bound wolf stays bound (a Gyrokinetic Wand piles all five within a block, where "the
     * wolf nearest a stand" may be another one).
     */
    private fun scan(me: String) {
        val level = Minecraft.getInstance().level ?: return
        val labels = level.entitiesForRendering().filter { e ->
            e is ArmorStand && e.customName?.string?.let { isOwnLabel(MessageDetector.stripColorCodes(it), me) } == true
        }
        fun wolfUnder(stand: Entity) = level.getEntitiesOfClass(Wolf::class.java, stand.boundingBox.inflate(0.8, 2.5, 0.8))
            .filter { it !== boss && chiefs.none { c -> c === it } }
            .minByOrNull { it.distanceToSqr(stand) }
        val (bossLabels, chiefLabels) = labels.partition { stand ->
            level.getEntitiesOfClass(ArmorStand::class.java, stand.boundingBox.inflate(0.3, 0.6, 0.3))
                .any { it.customName?.string?.contains("Packmaster Soul") == true }
        }
        if (boss == null) bossLabels.firstNotNullOfOrNull(::wolfUnder)?.let { reset(); boss = it }
        if (boss == null) return
        for (stand in chiefLabels) {
            if (chiefs.size >= 4) break
            wolfUnder(stand)?.let { chiefs += it }
        }
    }

    /** "Steve's SLAYER BOSS"; names ending in s get a bare apostrophe ("SoulReturns' SLAYER BOSS"). */
    internal fun isOwnLabel(label: String, me: String): Boolean =
        label == "$me's SLAYER BOSS" || label == "$me' SLAYER BOSS"

    private fun render() {
        val t = target ?: flyingBoss ?: return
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
