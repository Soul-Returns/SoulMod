package com.soulreturns.features.slayer

import com.soulreturns.config.cfg
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.MobSpotter
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.gizmos.Gizmos
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.util.ARGB
import java.util.Collections
import java.util.WeakHashMap
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.entity.decoration.ArmorStand

/**
 * Tier V Sven (Packmaster Soul): outlines the wolf to hit right now ([PackmasterModel]), optionally with a line from
 * the crosshair. The fight (boss and four Alpha Chiefs) is found by entity ids ([PackmasterFights]); the player's
 * own fight wins, else (carrying) the nearest other one. Only the marked wolf's outline is replaced: the others keep
 * Hypixel's glow. Marked only while in line of sight ([MobSpotter]).
 */
object PackmasterTarget {
    private const val SCAN_TICKS = 10

    /** Body tint of a faded wolf: white at the configured opacity. */
    @JvmStatic
    fun fadeTint(): Int = ((cfg.combat.packmaster.fadeOpacity.coerceIn(0, 100) * 255 / 100) shl 24) or 0xFFFFFF

    /** Render states drawn faded / tinted this frame; states are reused per entity, so membership is rewritten on every extract. */
    private val fadedStates: MutableSet<LivingEntityRenderState> = Collections.newSetFromMap(WeakHashMap())
    private val tintedStates: MutableSet<LivingEntityRenderState> = Collections.newSetFromMap(WeakHashMap())

    private val model = PackmasterModel()
    private var owner: String? = null
    /** Entity id of the fight's head stand ("<owner>'s SLAYER BOSS" on the boss), 0 for none. */
    private var head = 0
    private var bossId: Int? = null
    private var chiefIds: List<Int> = emptyList()
    private var boss: Wolf? = null
    private val chiefs = ArrayList<Wolf>(4)
    private var ticks = 0

    /** The marked entity, already line-of-sight checked; read by the outline mixin and [render]. */
    @JvmStatic
    var target: Entity? = null
        private set

    /** The boss while it flies to its next chief (marked next to a predicted [target]), line-of-sight checked. */
    private var flyingBoss: Entity? = null

    /**
     * The chief the boss possesses, kept after the possession until the two split ([PackmasterModel.split]): the boss
     * sits on it for up to 1.3 s afterwards, and a faded chief drawn there washed the marked boss out.
     */
    private var held: Wolf? = null

    private fun marked(entity: Entity) = entity === target || entity === flyingBoss

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        LevelRenderEvents.BEFORE_GIZMOS.register { render() }
    }

    /** The outline color for [entity], 0 for none (Hypixel's own then stays). */
    @JvmStatic
    fun outlineColor(entity: Entity): Int = when {
        marked(entity) -> ARGB.opaque(cfg.combat.packmaster.color.flat())
        // Hypixel makes the boss glow; possessing, it is invisible on the marked chief and only its glow is drawn.
        entity === boss && entity.isInvisible -> HIDE_OUTLINE
        else -> 0
    }

    /** [outlineColor] result: draw no outline at all (an opaque color is never 1). */
    const val HIDE_OUTLINE = 1

    /**
     * Whether [entity] is one of the player's own chiefs not to hit while another wolf is marked (never the [held]
     * one); records that for [isFaded] and whether it is the marked wolf to tint for [modelTint].
     */
    @JvmStatic
    fun fade(entity: Entity, state: LivingEntityRenderState): Boolean {
        val c = cfg.combat.packmaster
        // An invisible chief (hidden while the boss reshuffles them) stays invisible: fading would show it.
        val faded = target != null && !marked(entity) && entity !== held && !entity.isInvisible && c.fadeOthers &&
            chiefs.any { it === entity }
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
        owner = null
        head = 0
        bossId = null
        chiefIds = emptyList()
        boss = null
        chiefs.clear()
        model.reset()
        target = null
        flyingBoss = null
        held = null
    }

    private fun tick() {
        val mc = Minecraft.getInstance()
        val self = mc.player
        val level = mc.level
        if (self == null || level == null || !cfg.combat.packmaster.enabled) return reset()
        if (head != 0 && level.getEntity(head).let { it == null || it.isRemoved }) reset()
        if (ticks++ % SCAN_TICKS == 0) scan(self, level)
        boss = bossId?.let { level.getEntity(it) as? Wolf }
        chiefs.clear()
        for (id in chiefIds) (level.getEntity(id) as? Wolf)?.let { chiefs += it }
        val b = boss ?: run { target = null; flyingBoss = null; held = null; return }
        val id = model.update(
            b.snapshot(), b.isInvisible, b.isNoGravity,
            chiefs.map { it.snapshot() },
        )
        val chosen = if (id == b.id) b else chiefs.firstOrNull { it.id == id }
        target = chosen?.takeIf(::inSight)
        flyingBoss = b.takeIf { !it.isInvisible && it.isNoGravity && it !== target && inSight(it) }
        val possessed = model.possessed
        held = when {
            possessed != null -> chiefs.firstOrNull { it.id == possessed }
            else -> held?.takeIf { h -> chiefs.any { it === h } && !PackmasterModel.split(b.snapshot(), h.snapshot()) }
        }
    }

    private fun inSight(e: Entity) = MobSpotter.findAllVisibleIn(e.boundingBox.inflate(0.1), 1) { if (it === e) 0.0 else null }.isNotEmpty()

    private fun Wolf.snapshot() = PackmasterModel.Wolf(id, x, y, z, health <= 1f, isInvisible)

    private class LevelEntities(private val level: ClientLevel) : PackmasterFights.Entities {
        override fun isWolf(id: Int) = level.getEntity(id) is Wolf
        override fun name(id: Int) = (level.getEntity(id) as? ArmorStand)?.customName?.string?.let(MessageDetector::stripColorCodes)
        override fun xz(id: Int) = level.getEntity(id)?.let { doubleArrayOf(it.x, it.z) }
    }

    /** Every fight head in view; follows the one [PackmasterFights.pickOwner] picks and refreshes its ids. */
    private fun scan(self: Entity, level: ClientLevel) {
        val ents = LevelEntities(level)
        val fights = HashMap<String, Pair<Int, PackmasterFights.Fight>>()
        val distance = HashMap<String, Double>()
        for (e in level.entitiesForRendering()) {
            if (e !is ArmorStand) continue
            val f = PackmasterFights.fight(e.id, ents) ?: continue
            val d = self.distanceTo(e).toDouble()
            if (d < (distance[f.owner] ?: Double.MAX_VALUE)) {
                distance[f.owner] = d
                fights[f.owner] = e.id to f
            }
        }
        val chosen = PackmasterFights.pickOwner(self.name.string, owner, distance) ?: return
        val (h, f) = fights.getValue(chosen)
        if (chosen != owner || h != head) {
            reset()
            owner = chosen
            head = h
        }
        if (bossId == null) bossId = f.boss
        chiefIds = f.chiefs
    }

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
