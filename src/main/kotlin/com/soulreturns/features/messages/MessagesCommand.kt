package com.soulreturns.features.messages

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

/**
 * `/soul messages` (the Messages window), `/soul messages open <name>` (on that conversation; the chat's lock icon runs it),
 * `/soul messages unlock` (the PIN screen, the chat's lock hint runs it) and `/soul messages image <id>` (a message's `[Image]`).
 * Literals only under `messages`: a bare `<name>` argument would be ambiguous with them.
 */
object MessagesCommand {
    private val ATTACHMENT_ID = Regex("[0-9a-f]{32}")

    fun node(): LiteralArgumentBuilder<FabricClientCommandSource> =
        ClientCommands.literal("messages")
            .executes {
                MessagesScreen.open(null)
                1
            }
            .then(
                ClientCommands.literal("unlock").executes {
                    MessagesScreen.openUnlock()
                    1
                },
            )
            .then(
                ClientCommands.literal("image").then(
                    ClientCommands.argument("id", StringArgumentType.word()).executes { ctx ->
                        val id = StringArgumentType.getString(ctx, "id")
                        if (ATTACHMENT_ID.matches(id)) ImageViewerScreen.open(null, id)
                        1
                    },
                ),
            )
            .then(
                ClientCommands.literal("open").then(
                    ClientCommands.argument("name", StringArgumentType.word()).executes { ctx ->
                        MessagesScreen.open(StringArgumentType.getString(ctx, "name"))
                        1
                    },
                ),
            )
}
