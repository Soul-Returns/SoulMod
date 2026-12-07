package com.soulreturns.features.dungeons.boss

import com.soulreturns.api.LocationApi
import com.soulreturns.config.cfg
import com.soulreturns.features.dungeons.DungeonRunState
import com.soulreturns.features.dungeons.terminals.LatencyEstimate
import com.soulreturns.features.dungeons.terminals.TerminalSession
import com.soulreturns.platform.ServerTime
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.SkyblockItemUtils
import com.soulreturns.util.SoulLogger
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import java.util.Locale
import kotlin.math.abs

/**
 * F3/M3: the countdown to the Fire Freeze Staff click that freezes the Professor one tick after his barrier falls
 * ([FireFreezeTiming]), in the boss timers' phase place ([CrosshairHud]), then where the player's own freeze landed.
 * The round trip comes from the player's own casts (click to the first charge sound at their feet), else the
 * terminal estimate. Display only.
 */
object ProfessorFireFreeze {
    private val logger = SoulLogger("Soul/FireFreeze")
    private const val STAFF = "FIRE_FREEZE_STAFF"
    private const val CHARGE = "entity.elder_guardian.ambient"
    private const val LAND = "block.anvil.land"
    private const val NEAR = 1.5
    private const val CHARGE_WINDOW_NS = 1_500_000_000L
    private const val LAND_WINDOW_NS = 8_000_000_000L

    private class Cast(val nanos: Long, val x: Double, val y: Double, val z: Double)

    val timing = FireFreezeTiming()
    private val rtt = LatencyEstimate()

    @Volatile private var listening = false
    @Volatile private var lineAt: Double? = null
    @Volatile private var landedAt: Double? = null
    @Volatile private var click: Cast? = null
    @Volatile private var cast: Cast? = null
    /** A round trip measured on the netty thread, added to [rtt] on the client thread. */
    @Volatile private var rttSample: Long? = null

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> reset() }
        UseItemCallback.EVENT.register { player, level, hand ->
            if (listening && level.isClientSide && hand == InteractionHand.MAIN_HAND &&
                SkyblockItemUtils.getSkyblockId(player.getItemInHand(hand)) == STAFF
            ) {
                click = Cast(System.nanoTime(), player.x, player.y, player.z)
            }
            InteractionResult.PASS
        }
    }

    private fun on(): Boolean {
        if (!cfg.dungeons.boss.fireFreeze || !LocationApi.inDungeon) return false
        val floor = DungeonRunState.floor.shortName
        return floor == "F3" || floor == "M3"
    }

    private fun reset() {
        timing.reset()
        lineAt = null
        landedAt = null
        click = null
        cast = null
    }

    private fun tick() {
        listening = on()
        if (!listening) {
            if (timing.line != null) reset()
            return
        }
        rttSample?.let {
            rttSample = null
            rtt.add(it, System.currentTimeMillis())
            logger.info("own cast: round trip $it ms")
        }
        lineAt?.let {
            lineAt = null
            timing.onLine(it)
            logger.info("line at $it, click at ${timing.castAt(rttTicks())} (round trip ${fmt(rttTicks())} ticks)")
        }
        landedAt?.let {
            landedAt = null
            timing.onFreeze(it)
            timing.line?.let { l -> logger.info("own freeze landed at line + ${fmt(it - l)}, ${fmt(it - l - FireFreezeTiming.BARRIER)} after the barrier") }
        }
    }

    /** The round trip in ticks: the own casts' median, else the terminal estimate (150 ms without one). */
    fun rttTicks(): Double = rtt.estimate(System.currentTimeMillis(), TerminalSession.latencyMs()) / 50.0

    /** What the phase place shows now, or null. */
    fun view(): FireFreezeTiming.View? {
        if (!listening) return null
        val now = ServerTime.exact() ?: ServerTime.tick()?.toDouble() ?: return null
        return timing.view(now, rttTicks())
    }

    /** `ClientPacketListenerMixin.handleSystemChat` HEAD; the netty pass stamps the line with its arrival tick. */
    @JvmStatic
    fun onSystemChat(packet: ClientboundSystemChatPacket) {
        if (!listening || packet.overlay() || Minecraft.getInstance().isSameThread) return
        if (MessageDetector.stripColorCodes(packet.content().string).trim() != FireFreezeTiming.LINE) return
        lineAt = ServerTime.exact() ?: return
    }

    /** `ClientPacketListenerMixin.handleSoundEvent` HEAD, netty pass: the own cast's first charge sound and its freeze. */
    @JvmStatic
    fun onSound(packet: ClientboundSoundPacket) {
        if (!listening || Minecraft.getInstance().isSameThread) return
        val path = packet.sound.value().location().path
        val now = System.nanoTime()
        if (path == CHARGE) {
            val c = click ?: return
            if (packet.volume > 0.5f || packet.pitch < 1.99f || !near(c, packet)) return
            click = null
            if (now - c.nanos > CHARGE_WINDOW_NS) return
            rttSample = (now - c.nanos) / 1_000_000L
            cast = c
        } else if (path == LAND) {
            val c = cast ?: return
            if (abs(packet.volume - 0.6f) > 0.05f || !near(c, packet)) return
            cast = null
            if (now - c.nanos > LAND_WINDOW_NS) return
            landedAt = ServerTime.exact()
        }
    }

    private fun near(c: Cast, p: ClientboundSoundPacket): Boolean =
        abs(p.x - c.x) <= NEAR && abs(p.y - c.y) <= NEAR && abs(p.z - c.z) <= NEAR

    private fun fmt(v: Double?): String = if (v == null) "?" else String.format(Locale.ROOT, "%.1f", v)
}
