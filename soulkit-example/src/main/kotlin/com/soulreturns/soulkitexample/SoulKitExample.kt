package com.soulreturns.soulkitexample

import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.hud.tracker.TrackerHudHost
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.icon
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/**
 * SoulKit Example's client entrypoint (`fabric.mod.json`): registers the tracker HUD with SoulKit's HUD host, the
 * `/soulkitexample` command and the counting. Everything it uses from SoulKit is public API.
 */
object SoulKitExample : ClientModInitializer {
    /** The mod id: the HUD editor's tab for this mod is named after the `name` in `fabric.mod.json`. */
    const val MOD_ID = "soulkit_example"

    /** The id of this mod's one HUD group (an editor tab inside the mod's tab). */
    const val GROUP = "example"

    private var greeted = false

    override fun onInitializeClient() {
        // An editor tab for the mod's HUDs; a HUD that names an unregistered group still gets one, titled from its id.
        HudGroups.register(MOD_ID, HudGroup(GROUP, "Example", 0))
        // Draws the tracker on the HUD and lists it in the HUD editor.
        SoulKitHud.add(ExampleTrackerHud)
        // Also draws it over the player's inventory, with the tab strip and footer controls. Safe to call when
        // another mod (Soul) did already: it hooks the inventory screen once.
        TrackerHudHost.add(ExampleTrackerHud)
        TrackerHudHost.register()

        ClientTickEvents.END_CLIENT_TICK.register(ClientTickEvents.EndTick { mc -> ExampleCounters.tick(mc) })
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> greetOnce() }
        registerCommand()
    }

    /** A HUD toast, once per game session, on the first world or server join. Any thread may push. */
    private fun greetOnce() {
        if (greeted) return
        greeted = true
        KitHud.toasts.push(
            "SoulKit Example is loaded",
            "Open the screen with /soulkitexample. Move the tracker with /soulkit hud.",
            icon("spark"),
            Tokens.Tint.VIOLET,
            durationMs = 8000,
        )
    }

    private fun registerCommand() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommands.literal("soulkitexample")
                    .executes {
                        open { ExampleScreen() }
                        1
                    }
                    .then(
                        ClientCommands.literal("settings").executes {
                            open { ExampleScreen(startPage = ExampleScreen.PAGE_SETTINGS) }
                            1
                        },
                    )
                    .then(
                        ClientCommands.literal("hud").executes {
                            HudEditor.open(null)
                            1
                        },
                    ),
            )
        }
    }

    /** Opens a screen on the next client tick's task queue: the chat screen that ran the command closes first. */
    private fun open(screen: () -> Screen) {
        val mc = Minecraft.getInstance()
        mc.execute { mc.setScreenAndShow(screen()) }
    }
}
