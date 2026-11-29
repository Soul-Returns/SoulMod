package com.soulreturns.features.cosmetics

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.cfg
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.util.soulChat
import kotlinx.coroutines.launch
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

/**
 * `/soul cosmetics` opens the wardrobe ([com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen]). `list`: what you own
 * in chat, grouped by slot, the equipped one marked; a click on a line equips (or unequips) it. Not developer-gated.
 * `equip <id>` and `unequip <slot>` are what those clicks run.
 */
internal object CosmeticsCommands {
    private const val PREFIX = "§8[§6Soul§8]§r "

    fun node(): LiteralArgumentBuilder<FabricClientCommandSource> =
        ClientCommands.literal("cosmetics")
            .executes { com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen.open(); 1 }
            .then(ClientCommands.literal("list").executes { run { list() }; 1 })
            .then(
                ClientCommands.literal("equip").then(
                    ClientCommands.argument("id", StringArgumentType.word())
                        .suggests { _, b -> (CosmeticsSync.owned).forEach(b::suggest); b.buildFuture() }
                        .executes { ctx -> run { equip(StringArgumentType.getString(ctx, "id")) }; 1 },
                ),
            )
            .then(
                ClientCommands.literal("unequip").then(
                    ClientCommands.argument("slot", StringArgumentType.word())
                        .suggests { _, b -> CosmeticSlots.KNOWN.forEach(b::suggest); b.buildFuture() }
                        .executes { ctx -> run { unequip(StringArgumentType.getString(ctx, "slot")) }; 1 },
                ),
            )

    private fun run(block: suspend () -> Unit) {
        SoulScope.io.launch { block() }
    }

    /** Null when the command may talk to the backend; else the line to show. */
    private fun unavailable(): String? = when {
        HypixelNetwork.isAlpha -> "Cosmetics are not available on the Hypixel Alpha network."
        !cfg.cosmetics.enabled -> "Cosmetics are off. Turn on §eShow cosmetics§7 in §e/soul§7 (Everyday › Camera & view)."
        !CosmeticsSync.active -> "Cosmetics are not active yet. Give it a few seconds after joining and try again."
        else -> null
    }

    private suspend fun list() {
        unavailable()?.let { return info(it) }
        val outcome = CosmeticsSync.loadMe()
        if (CosmeticsSync.meState == "signed_out") return info("You are not signed in to the Soul backend. Cosmetics need it; try again in a moment.")
        if (CosmeticsSync.meState != "ok") return info("Could not reach the Soul backend ($outcome).")
        val owned = CosmeticsSync.owned
        if (owned.isEmpty()) return info("You do not own any cosmetics yet.")
        if (Cosmetics.store.catalogEntries().isEmpty()) CosmeticsSync.fetchCatalog()

        val self = CosmeticsSync.selfUuid()
        val equipped = self?.let { Cosmetics.store.loadout(it) } ?: emptyMap()
        val bySlot = LinkedHashMap<String, MutableList<String>>()
        for (slot in CosmeticSlots.KNOWN) bySlot[slot] = ArrayList()
        for (id in owned) bySlot.getOrPut(Cosmetics.store.cosmetic(id)?.slot ?: "unknown") { ArrayList() }.add(id)

        send(Component.literal("$PREFIX§7Your cosmetics §8(click a line to equip it)"))
        for ((slot, ids) in bySlot) {
            if (ids.isEmpty()) continue
            send(Component.literal("§e${CosmeticSlots.label(slot)}"))
            for (id in ids) send(line(slot, id, equipped[slot] == id))
        }
    }

    private fun line(slot: String, id: String, equipped: Boolean): MutableComponent {
        val cosmetic = Cosmetics.store.cosmetic(id)
            ?: return Component.literal("  §8• §7$id §8(not in the catalog right now)")
        val style = Style.EMPTY
            .withClickEvent(ClickEvent.RunCommand(if (equipped) "/soul cosmetics unequip $slot" else "/soul cosmetics equip $id"))
            .withHoverEvent(HoverEvent.ShowText(Component.literal(cosmetic.description.ifBlank { cosmetic.name } + if (equipped) "\n§7Click to take it off" else "\n§7Click to wear it")))
        val mark = if (equipped) "§a● " else "§8○ "
        val name = if (equipped) "§a${cosmetic.name} §8(equipped)" else "§f${cosmetic.name}"
        return Component.literal("  $mark$name").withStyle(style)
    }

    private suspend fun equip(id: String) {
        unavailable()?.let { return info(it) }
        if (Cosmetics.store.cosmetic(id) == null) CosmeticsSync.fetchCatalog()
        val cosmetic = Cosmetics.store.cosmetic(id) ?: return info("No cosmetic called §f$id§7. Run §e/soul cosmetics§7 to see yours.")
        val outcome = CosmeticsSync.equip(cosmetic.slot, id)
        info(if (outcome.ok) "Now wearing §f${cosmetic.name}§7." else outcome.message)
    }

    private suspend fun unequip(slot: String) {
        unavailable()?.let { return info(it) }
        val outcome = CosmeticsSync.equip(slot, null)
        info(if (outcome.ok) "Took off your ${CosmeticSlots.label(slot).lowercase()}." else outcome.message)
    }

    private fun info(text: String) = soulChat("§7$text")

    private fun send(component: Component) {
        val mc = Minecraft.getInstance()
        mc.execute { mc.player?.sendSystemMessage(component) }
    }
}
