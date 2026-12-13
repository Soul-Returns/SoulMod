package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.FaceFallback
import com.soulreturns.soulkit.ui.FaceShape
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.SlotMark
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.itemGrid
import com.soulreturns.soulkit.ui.itemSlot
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.mcText
import com.soulreturns.soulkit.ui.profileOf
import com.soulreturns.soulkit.ui.state
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile

// The samples of components-minecraft.md.

// region face
fun KitBuilder.faces() {
    row(gap = 12) {
        // Yourself: the profile already carries the skin.
        face(Minecraft.getInstance().gameProfile, 32, presence = Presence.ONLINE)
        // Anyone by name (or UUID): looked up through Minecraft's own profile resolver and skin cache.
        face("Notch", 32, FaceShape.CIRCLE)
        face("jeb_", 32, FaceShape.SQUARE, Presence.AWAY, fallback = FaceFallback.SILHOUETTE)
    }
}
// endregion

// region faceRow
fun KitBuilder.friendRow(name: String, island: String, online: Boolean) {
    listRow(name, island, leading = { face(name, 24, presence = if (online) Presence.ONLINE else Presence.OFFLINE) })
}
// endregion

// region faceStack
// Resolve profiles once (in your model), not in every build.
private val PARTY: List<ResolvableProfile> = listOf("Notch", "jeb_", "Kibo_", "Lumiya", "Tarnished", "Aurelia")
    .map { ResolvableProfile.createUnresolved(it) }

fun KitBuilder.partyFaces() {
    row(gap = 24) {
        faceStack(PARTY, max = 4, presenceOf = { if (it < 2) Presence.ONLINE else null })
        faceStack(PARTY.take(3) + profileOf(Minecraft.getInstance().gameProfile), 20, shape = FaceShape.CIRCLE)
    }
}
// endregion

// region itemSlot
fun KitBuilder.slots(open: () -> Unit) {
    row(gap = 14) {
        itemSlot(ItemStack(Items.DIAMOND, 64))
        itemSlot(ItemStack(Items.GOLDEN_APPLE, 12), 32, onClick = open)
        itemSlot(ItemStack(Items.ENCHANTED_BOOK), 32, markTint = Tokens.State.OK)
        itemSlot(ItemStack(Items.DIAMOND_PICKAXE), 32, markTint = Tokens.Tint.AMBER, mark = SlotMark.DOT)
    }
}
// endregion

// region itemGrid
private val marked = state(setOf(1, 4))

fun KitBuilder.markableGrid(stacks: List<ItemStack>) {
    scope {
        val set = marked.value
        itemGrid(stacks, 9, markOf = { if (it in set) Tokens.State.OK else 0 }) { i ->
            marked.update { if (i in it) it - i else it + i }
        }
    }
}
// endregion

// region mcText
fun KitBuilder.minecraftText() {
    mcText("§6§lLEGENDARY §r§7Hyperion")
    mcText("§x§f§f§7§7§a§aHex color §r§bthen aqua")
    mcText(
        Component.literal("RARE DROP! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
            .append(Component.literal("Enchanted Book").withStyle(ChatFormatting.BLUE)),
    )
    mcText("§7Gain §a+20 §7strength for every §c1% §7of health you are missing.\n§5§lEPIC SWORD").fixedWidth(240)
    mcText("§eShadowed §fwhite", Tokens.Type.TITLE, shadow = true)
}
// endregion
