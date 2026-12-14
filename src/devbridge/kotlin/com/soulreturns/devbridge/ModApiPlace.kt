package com.soulreturns.devbridge

import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import net.minecraft.client.Minecraft

/**
 * Hypixel's location packets for [Place], read only when the `hypixel-mod-api` mod is installed (only this class
 * references it). A handler, never a subscription: Hypixel sends the packet only to a client some mod subscribed
 * for (Soul does, SoulGuard will), and subscribing would make the client send a registration the bridge must not cause.
 */
internal object ModApiPlace {
    fun register() {
        HypixelModAPI.getInstance().createHandler(ClientboundLocationPacket::class.java) { packet ->
            val serverId = packet.serverName
            val serverType = packet.serverType.map { it.name() }.orElse(null)
            val mode = packet.mode.orElse(null)
            val map = packet.map.orElse(null)
            Minecraft.getInstance().execute {
                Gate.run {
                    Place.serverId = serverId
                    Place.serverType = serverType
                    Place.mode = mode
                    Place.map = map
                    Place.onServerSwitch()
                }
            }
        }
    }
}
