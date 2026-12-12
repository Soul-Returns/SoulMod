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
 * Tier V Sven (Packmaster Soul): outlines the wolf to hit right now ([PackmasterModel]), optionally with a line from
 * the crosshair. A fight is the boss and its four Alpha Chiefs under "<owner>'s SLAYER BOSS" stands; the player's
 * own fight wins, else (carrying) the nearest other one. Max health cannot tell boss and chiefs apart (the client
 * clamps the attribute to 1024): the name stand above each wolf does. Marked only while in line of sight ([MobSpotter]).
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
    private var boss: Wolf? = null
    private var bossStand: ArmorStand? = null
    private val chiefs = ArrayList<Wolf>(4)
    private val chiefStands = java.util.IdentityHashMap<Wolf, ArmorStand>()
    private var ticks = 0

    /** Another player's fight is taken only this close (blocks, boss to player). */
    private const val CARRY_RANGE = 24.0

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
        // Hypixel makes the boss and chiefs glow red; possessing, the boss is invisible on top of the chief and only its
        // glow is drawn. Every other wolf of the fight (wrong, or not known yet) gets the dimmer other-wolves outline.
        entity === boss && entity.isInvisible -> HIDE_OUTLINE
        entity === boss || chiefs.any { it === entity } -> ARGB.opaque(cfg.combat.packmaster.otherColor.flat())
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
        owner = null
        boss = null
        bossStand = null
        chiefs.clear()
        chiefStands.clear()
        model.reset()
        target = null
        flyingBoss = null
    }

    private fun tick() {
        val mc = Minecraft.getInstance()
        val self = mc.player
        val level = mc.level
        if (self == null || level == null || !cfg.combat.packmaster.enabled) return reset()
        if (boss?.let { it.isRemoved || it.level() !== level || lost(it, bossStand) } == true) reset()
        chiefs.removeIf { c -> (c.isRemoved || lost(c, chiefStands[c])).also { if (it) chiefStands.remove(c) } }
        val me = self.name.string
        if ((boss == null || chiefs.size < 4 || owner != me) && ticks++ % SCAN_TICKS == 0) scan(me, self)
        val b = boss ?: run { target = null; flyingBoss = null; return }
        val id = model.update(
            b.snapshot(), b.isInvisible, b.isNoGravity,
            chiefs.map { it.snapshot() },
        )
        val chosen = if (id == b.id) b else chiefs.firstOrNull { it.id == id }
        target = chosen?.takeIf(::inSight)
        flyingBoss = b.takeIf { !it.isInvisible && it.isNoGravity && it !== target && inSight(it) }
    }

    /** The owner stand rides on its wolf; gone or apart, the binding is wrong. */
    private fun lost(wolf: Wolf, stand: ArmorStand?): Boolean =
        stand == null || stand.isRemoved || Math.hypot(stand.x - wolf.x, stand.z - wolf.z) > 2.0

    private fun inSight(e: Entity) = MobSpotter.findAllVisibleIn(e.boundingBox.inflate(0.1), 1) { if (it === e) 0.0 else null }.isNotEmpty()

    private fun Wolf.snapshot() = PackmasterModel.Wolf(id, x, y, z, health <= 1f, isInvisible)

    private class Label(val stand: ArmorStand, val owner: String, val wolf: Wolf, val isBoss: Boolean)

    /**
     * Every "<owner>'s SLAYER BOSS" stand with the one wolf right under it (1.53 below) and that wolf's name stand
     * (1.25 above it) telling boss from chief. A stand with two wolves or two kinds of name under/over it (two fights
     * spawned on one spot, a Gyrokinetic pile-up) is skipped until they separate: a bound wolf stays bound meanwhile.
     */
    private fun labels(): List<Label> {
        val level = Minecraft.getInstance().level ?: return emptyList()
        val out = ArrayList<Label>()
        for (e in level.entitiesForRendering()) {
            if (e !is ArmorStand) continue
            val owner = e.customName?.string?.let { labelOwner(MessageDetector.stripColorCodes(it)) } ?: continue
            val wolves = level.getEntitiesOfClass(Wolf::class.java, e.boundingBox.inflate(0.5, 2.5, 0.5)) {
                Math.abs(it.x - e.x) < 0.5 && Math.abs(it.z - e.z) < 0.5 && (e.y - it.y) in 1.2..1.9
            }
            val wolf = wolves.singleOrNull() ?: continue
            val names = level.getEntitiesOfClass(ArmorStand::class.java, wolf.boundingBox.inflate(0.5, 2.0, 0.5)) {
                Math.abs(it.x - wolf.x) < 0.5 && Math.abs(it.z - wolf.z) < 0.5 && (it.y - wolf.y) in 1.0..1.45
            }.mapNotNull { it.customName?.string }
            val boss = names.any { "Packmaster Soul" in it }
            val chief = names.any { "Wolf" in it }
            if (boss == chief) continue
            out += Label(e, owner, wolf, boss)
        }
        return out
    }

    private fun scan(me: String, self: Entity) {
        val all = labels()
        val bosses = all.filter { it.isBoss }
        // The player's own fight on one spot with another one: its stands resolve once the wolves part; never take
        // the other one meanwhile.
        if (owner != me && bosses.none { it.owner == me } && ownLabelNear(me)) return
        val chosen = pickOwner(me, owner, bosses.associate { it.owner to self.distanceTo(it.wolf).toDouble() }) ?: return
        if (chosen != owner) {
            reset()
            owner = chosen
        }
        if (boss == null) bosses.firstOrNull { it.owner == chosen }?.let { boss = it.wolf; bossStand = it.stand }
        val b = boss ?: return
        for (l in all) {
            if (chiefs.size >= 4) break
            if (l.owner != chosen || l.isBoss || l.wolf === b || chiefStands.containsKey(l.wolf)) continue
            chiefs += l.wolf
            chiefStands[l.wolf] = l.stand
        }
    }

    private fun ownLabelNear(me: String): Boolean {
        val level = Minecraft.getInstance().level ?: return false
        return level.entitiesForRendering().any { e ->
            e is ArmorStand && e.customName?.string?.let { labelOwner(MessageDetector.stripColorCodes(it)) } == me
        }
    }

    /** "Steve's SLAYER BOSS" -> Steve; names ending in s get a bare apostrophe ("SoulReturns' SLAYER BOSS"). */
    internal fun labelOwner(label: String): String? = OWNER_LABEL.matchEntire(label)?.groupValues?.get(1)

    private val OWNER_LABEL = Regex("""(\w+)(?:'s|') SLAYER BOSS""")

    /**
     * Whose fight to follow, from the owners with a boss in view and its distance: the player's own always; else the
     * one followed so far while its boss is there; else the nearest within [CARRY_RANGE] (carrying another player).
     */
    internal fun pickOwner(me: String, current: String?, bossDistance: Map<String, Double>): String? = when {
        me in bossDistance -> me
        current != null && current in bossDistance -> current
        else -> bossDistance.filterValues { it <= CARRY_RANGE }.minByOrNull { it.value }?.key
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
