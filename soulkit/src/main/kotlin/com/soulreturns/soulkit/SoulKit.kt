package com.soulreturns.soulkit

import com.soulreturns.soulkit.hud.editor.HudEditor
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import com.soulreturns.soulkit.scale.AutoUiScale
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.ui.KitCapture
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.hud.tracker.TrackerHudHost
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import org.slf4j.LoggerFactory

/**
 * SoulKit's client entrypoint (`fabric.mod.json`): loads the font atlases' metrics, registers the one-time UI-scale
 * pick for the first client start, drops recorded GUI draws on every resource reload, connects the clipboard, registers
 * the HUD host ([SoulKitHud]) and `/soulkit hud`. Mods never call it. Settings
 * ([com.soulreturns.soulkit.settings.SoulKitSettings]) load on first use, so it does not matter whether this runs before
 * or after a depending mod's entrypoint; render pipelines compile on first draw.
 */
public object SoulKit : ClientModInitializer {
    /** The mod id, also the namespace of SoulKit's assets (`soulkit:core/panel`, `soulkit:textures/font/…`). */
    public const val MOD_ID: String = "soulkit"

    private val log = LoggerFactory.getLogger("SoulKit/Draw")

    /** Runs once at client start (Fabric calls it from `fabric.mod.json`); mods never call it. */
    override fun onInitializeClient() {
        MsdfFonts.init()
        AutoUiScale.register()
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
            Identifier.fromNamespaceAndPath(MOD_ID, "recorded_draws"),
            ResourceManagerReloadListener {
                KitCapture.invalidateAll()
                log.info("[SoulKit/Draw] resources reloaded: recorded GUI draws dropped (generation {})", KitCapture.generation)
            },
        )
        KitClipboard.access = object : KitClipboard.Access {
            override fun read(): String = Minecraft.getInstance().keyboardHandler.clipboard

            override fun write(text: String) {
                Minecraft.getInstance().keyboardHandler.clipboard = text
            }
        }
        SoulKitHud.register()
        // Tracker panels drawn over the player's inventory (mods add theirs with TrackerHudHost.add).
        TrackerHudHost.register()
        // `/soulkit hud`: the way to the HUD editor for a player of any mod that bundles SoulKit. The dev-only
        // soulkit-gallery mod adds `/soulkit [page]` to the same literal (Brigadier merges both registrations).
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommands.literal("soulkit").then(
                    ClientCommands.literal("hud").executes {
                        HudEditor.open(null)
                        1
                    },
                ),
            )
        }
    }
}
