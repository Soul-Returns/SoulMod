package com.soulreturns.soulkit.samples

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.minecraft.client.Minecraft

// region command
class HelloMod : ClientModInitializer {
    override fun onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommands.literal("hello").executes {
                    val mc = Minecraft.getInstance()
                    // Run it as the next client task, after the chat screen is done with the command.
                    mc.execute { mc.setScreenAndShow(HelloScreen()) }
                    1
                },
            )
        }
    }
}
// endregion
