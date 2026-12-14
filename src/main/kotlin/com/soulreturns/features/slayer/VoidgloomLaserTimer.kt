package com.soulreturns.features.slayer

import com.soulreturns.config.cfg
import com.soulreturns.platform.ServerTime
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.MobSpotter
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import com.soulreturns.soulkit.hud.HudElement
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.render.WorldProjection
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import java.util.Locale
import org.joml.Vector2f

/**
 * The time left in the Voidgloom Seraph's laser phase ([VoidgloomLaser]), in SoulKit text on the HUD at the boss's
 * body center ([WorldProjection]). The boss is the
 * enderman right before its "Voidgloom Seraph" name stand; the "<owner>'s SLAYER BOSS" stand is name + 2 (every
 * fight of the recording). The player's own boss, else the nearest other one within
 * [PackmasterFights.CARRY_RANGE] (carrying). Only while the boss is in line of sight ([MobSpotter]).
 */
object VoidgloomLaserTimer {
    private const val SCAN_TICKS = 10
    /** Nominal text size (8 = vanilla at 1x). */
    private const val SIZE = 14f
    private val at = Vector2f()

    private val laser = VoidgloomLaser()
    private var owner: String? = null
    private var bossId = 0
    private var ticks = 0

    /** The boss while its laser phase runs and it is in sight, and the server tick the phase ends at. */
    private var shown: Entity? = null
    private var endTick = 0.0

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        SoulKitHud.add(Hud)
    }

    private fun reset() {
        owner = null
        bossId = 0
        laser.reset()
        shown = null
    }

    private fun tick() {
        val mc = Minecraft.getInstance()
        val self = mc.player
        val level = mc.level
        if (self == null || level == null || !cfg.combat.voidgloom.laserTimer) return reset()
        if (ticks++ % SCAN_TICKS == 0) scan(self.name.string)
        shown = null
        val boss = level.getEntity(bossId)?.takeIf { it.type === EntityTypes.ENDERMAN }
        if (boss == null || boss.isRemoved) return reset()
        val now = ServerTime.exact() ?: ServerTime.tick()?.toDouble() ?: return
        val riding = boss.vehicle as? ArmorStand
        val loaded = laser.stand != 0 && level.getEntity(laser.stand).let { it != null && !it.isRemoved }
        val end = laser.update(riding?.id ?: 0, riding?.tickCount ?: 0, loaded, now) ?: return
        if (MobSpotter.findAllVisibleIn(boss.boundingBox.inflate(0.1), 1) { if (it === boss) 0.0 else null }.isEmpty()) return
        shown = boss
        endTick = end
    }

    /** Every Voidgloom name stand in view; follows the fight [PackmasterFights.pickOwner] picks. */
    private fun scan(me: String) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        val self = mc.player ?: return
        val bosses = HashMap<String, Int>()
        val distance = HashMap<String, Double>()
        for (e in level.entitiesForRendering()) {
            if (e !is ArmorStand) continue
            if (e.customName?.string?.contains("Voidgloom Seraph") != true) continue
            val boss = level.getEntity(e.id - 1)?.takeIf { it.type === EntityTypes.ENDERMAN } ?: continue
            val label = (level.getEntity(e.id + 2) as? ArmorStand)?.customName?.string ?: continue
            val who = PackmasterFights.labelOwner(MessageDetector.stripColorCodes(label)) ?: continue
            val d = self.distanceTo(boss).toDouble()
            if (d < (distance[who] ?: Double.MAX_VALUE)) {
                distance[who] = d
                bosses[who] = boss.id
            }
        }
        val chosen = PackmasterFights.pickOwner(me, owner, distance) ?: return
        val id = bosses.getValue(chosen)
        if (chosen != owner || id != bossId) {
            reset()
            owner = chosen
            bossId = id
        }
    }

    private object Hud : HudElement("soul", "voidgloom_laser") {
        override fun isEnabled() = shown != null

        override fun extract(g: GuiGraphicsExtractor) {
            val boss = shown ?: return
            val now = ServerTime.exact() ?: ServerTime.tick()?.toDouble() ?: return
            val partial = Minecraft.getInstance().deltaTracker.getGameTimeDeltaPartialTick(false)
            val p = boss.getPosition(partial)
            if (!WorldProjection.toHud(p.x, p.y + boss.bbHeight * 0.5, p.z, at)) return
            val text = String.format(Locale.ROOT, "%.1fs", (endTick - now).coerceAtLeast(0.0) / 20.0)
            val font = MsdfFonts.semibold
            val w = SoulText.width(text, SIZE, font)
            SoulText.draw(g, text, (at.x - w / 2f).toInt(), (at.y - SIZE / 2f).toInt(), SIZE, cfg.combat.voidgloom.color.effective(), font)
        }
    }
}
