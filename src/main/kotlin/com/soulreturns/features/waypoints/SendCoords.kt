package com.soulreturns.features.waypoints

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.soulreturns.data.skyblock.SkyblockLocation
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft
import kotlin.math.floor

/**
 * `/soul sendcoords [text]`: sends the block the player stands in as a plain chat message, so it goes to whatever
 * channel `/chat` is set to (all, party, guild, co-op). The line is the shape Skyblocker's `shareCoords`, SkyHanni's
 * `sendcoords` and Soul's own party waypoints ([PartyCoords]) make a waypoint of: `x: 12, y: 70, z: -5 | <label>`,
 * labeled with [text] or else the sublocation (the island when there is none). Protocol text: no `[Soul]` tag.
 */
object SendCoords {
    /** Hypixel's chat input limit. */
    private const val MAX_LENGTH = 256

    fun line(x: Int, y: Int, z: Int, label: String?): String {
        val coords = "x: $x, y: $y, z: $z"
        val text = label?.trim()?.takeIf { it.isNotEmpty() } ?: return coords
        return "$coords | $text".take(MAX_LENGTH)
    }

    fun node(): LiteralArgumentBuilder<FabricClientCommandSource> =
        ClientCommands.literal("sendcoords")
            .executes {
                send(null)
                1
            }
            .then(
                ClientCommands.argument("text", StringArgumentType.greedyString()).executes { ctx ->
                    send(StringArgumentType.getString(ctx, "text"))
                    1
                },
            )

    private fun send(text: String?) {
        val player = Minecraft.getInstance().player ?: return
        val label = text ?: SkyblockLocation.subLocation ?: SkyblockLocation.area
        player.connection.sendChat(line(floor(player.x).toInt(), floor(player.y).toInt(), floor(player.z).toInt(), label))
    }
}
