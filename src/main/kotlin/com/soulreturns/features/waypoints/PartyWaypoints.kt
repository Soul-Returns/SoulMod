package com.soulreturns.features.waypoints

import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.data.skyblock.AreaChanged
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.features.dev.DevState
import com.soulreturns.features.mining.TargetWaypoint
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.SoulLogger
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.AABB

/**
 * Temporary waypoints where party members' chat lines point (rule://waypoints, Party coordinates): any
 * `x: N, y: N, z: N` (or three bare numbers) another member sends in party chat marks that block, labeled with
 * the sender and what they wrote with it. Gone once the player is within `reachBlocks`, after `durationMinutes`,
 * or on a server or area change. Lines a mob kind takes itself ([MobWaypoints.takes]) are left to it.
 */
object PartyWaypoints {
    private const val CHECK_TICKS = 5
    private const val LINE_WIDTH = 3f

    private val logger = SoulLogger("Soul/Waypoints")
    private val list = PartyWaypointList()
    private var ticks = 0

    private var received = 0
    private var leftToMobs = 0
    private var reached = 0
    private var expired = 0
    private var lastReceived: String? = null

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register(ClientTickEvents.EndTick { tick() })
        // Party chat is a PLAYER-source line (MessageDetector); the parser is anchored on `Party > `.
        Events.subscribe<ChatMessage> { onChat(it.raw) }
        Events.subscribe<AreaChanged> { list.clear() }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> list.clear() }
        LevelRenderEvents.BEFORE_GIZMOS.register { render() }
        DevState.register("party_waypoints") { state() }
    }

    private fun active(): Boolean = cfg.waypoints.party.enabled && SkyblockState.onSkyblock

    private fun onChat(raw: String) {
        if (!active()) return
        val stripped = MessageDetector.stripColorCodes(raw)
        val c = PartyCoords.parse(stripped) ?: return
        if (c.sender.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return
        if (cfg.waypoints.party.ignoreDiana && PartyCoords.isDianaMob(c.label)) return
        if (MobWaypoints.takes(stripped)) {
            leftToMobs++
            return
        }
        val w = list.add(c, System.currentTimeMillis())
        received++
        lastReceived = "${w.title}: ${w.bx}, ${w.by}, ${w.bz}"
        logger.info("Party waypoint from ${c.sender} at ${w.bx}, ${w.by}, ${w.bz}${c.label?.let { " ($it)" } ?: ""}")
    }

    private fun tick() {
        if (++ticks % CHECK_TICKS != 0 || list.all.isEmpty()) return
        if (!active()) {
            list.clear()
            return
        }
        val c = cfg.waypoints.party
        expired += list.expire(System.currentTimeMillis(), c.durationMinutes * 60_000L).size
        val p = Minecraft.getInstance().player ?: return
        reached += list.removeReached(p.x, p.y, p.z, c.reachBlocks.toDouble()).size
    }

    private fun render() {
        if (list.all.isEmpty() || !active()) return
        val c = cfg.waypoints.party
        val color = c.color.flat()
        Minecraft.getInstance().levelRenderer.collectPerFrameRenderThreadGizmos().use {
            for (w in list.all) {
                val box = AABB(w.bx.toDouble(), w.by.toDouble(), w.bz.toDouble(), w.bx + 1.0, w.by + 1.0, w.bz + 1.0)
                TargetWaypoint.drawWithDistance(box, color, LINE_WIDTH, w.title, c.line)
            }
        }
    }

    private fun state(): Map<String, Any?> {
        val now = System.currentTimeMillis()
        return mapOf(
            "enabled" to cfg.waypoints.party.enabled,
            "active" to active(),
            "waypoints" to list.all.map { mapOf("pos" to listOf(it.bx, it.by, it.bz), "title" to it.title, "age_s" to (now - it.receivedAtMs) / 1000.0) },
            "received" to received,
            "left_to_mob_waypoints" to leftToMobs,
            "reached" to reached,
            "expired" to expired,
            "last_received" to lastReceived,
        )
    }
}
