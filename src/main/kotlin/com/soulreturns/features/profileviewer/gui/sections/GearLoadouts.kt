package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.Loadout
import com.soulreturns.data.hypixel.hasLoadouts
import com.soulreturns.data.hypixel.loadouts
import com.soulreturns.data.hypixel.wardrobeEquippedSet
import com.soulreturns.features.pets.PetItems
import com.soulreturns.features.pets.PetState
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.data.hypixel.GearText
import net.minecraft.world.item.ItemStack

internal object GearLoadouts {
    /** [activeId] is the selected loadout in game; [pets] the loadouts' pets by [petKey]. */
    class Data(val list: List<Loadout>, val activeId: Int?, val pets: Map<String, PetsSection.PetRow>)

    fun petKey(uuid: String): String = uuid.replace("-", "").lowercase()

    fun data(ctx: ProfileContext): Data {
        val m = ctx.member
        val list = m.loadouts
        val wanted = list.mapNotNullTo(HashSet()) { it.petUuid?.let(::petKey) }
        val pets = if (wanted.isEmpty()) {
            emptyMap()
        } else {
            val api = PetState.apiPets(m).filter { p -> p.uuid?.let(::petKey) in wanted }
            val rows = PetsSection.rows(api, PetsSection.liveReader(ctx), PetsSection.headReader(ctx), PetsSection::heldIcon, PetsSection::heldName)
            api.zip(rows).associate { (p, r) -> petKey(p.uuid!!) to r }
        }
        val active = if (m.hasLoadouts) m.wardrobeEquippedSet?.plus(1)?.takeIf { id -> list.any { it.id == id } } else null
        return Data(list, active, pets)
    }

    /** The listed loadouts: all of them, or only those with something saved unless [showEmpty]. */
    fun visible(list: List<Loadout>, showEmpty: Boolean): List<Loadout> = if (showEmpty) list else list.filterNot { it.isEmpty }

    /** The opened loadout: the clicked one while it is listed, else the active one, else the first listed. */
    fun selected(shown: List<Loadout>, clicked: Int?, active: Int?): Loadout? =
        shown.firstOrNull { it.id == clicked } ?: shown.firstOrNull { it.id == active } ?: shown.firstOrNull()

    private const val EMPTY_KEY = "gear.loadouts.empty"
    private const val OPEN_KEY = "gear.loadouts.open"

    fun card(ctx: ProfileContext, ui: KitBuilder, d: Data, v: GearSection.View) {
        val showEmpty = ctx.state.flag(EMPTY_KEY)
        val activeName = d.list.firstOrNull { it.id == d.activeId }?.name ?: "none"
        ui.profileCard("Loadouts") {
            row(8) {
                text("${d.list.size} · active: $activeName", Tokens.Type.DETAIL).grow()
                choiceChip("Empty (${d.list.count { it.isEmpty }})", showEmpty) {
                    ctx.state.toggle(EMPTY_KEY)
                    ctx.refresh()
                }
            }
            val shown = visible(d.list, showEmpty)
            val open = selected(shown, ctx.state.get(OPEN_KEY)?.toIntOrNull(), d.activeId)
            when {
                v.wardrobePart.loading || v.equipmentSetsPart.loading -> repeat(4) { skeleton(h = 24) }
                d.list.isEmpty() -> emptyState(KitIcons["shield"], "No loadouts on this profile yet", "Set them up in SkyBlock Menu › Loadouts. Your armor and equipment sets are below.")
                open == null -> emptyState(KitIcons["shield"], "All ${d.list.size} loadouts are empty", "Turn on Empty to list them.")
                else -> {
                    val split = ctx.width >= 610
                    val tracks = if (split) listOf(Track.px(264), Track.fr()) else listOf(Track.fr())
                    grid(tracks, gap = 12) {
                        column(2) {
                            for (l in shown) {
                                val active = l.id == d.activeId
                                listRow(
                                    l.name, selected = l.id == open.id,
                                    leading = {
                                        if (active) dot(Tokens.Tint.GREEN, pulse = false).tooltip("Active loadout")
                                        else text("${l.id}", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                                    },
                                    trailing = {
                                        if (l.isEmpty) text("Empty", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                                        else row(2) {
                                            val armor = l.armorSetId?.let { v.wardrobe.sets.getOrNull(it - 1) }
                                            repeat(4) { itemSlot(armor?.getOrNull(it) ?: ItemStack.EMPTY, 18) }
                                            l.petUuid?.let { d.pets[petKey(it)] }?.let { petTile(it, 18) }
                                        }
                                    },
                                ) {
                                    ctx.state.set(OPEN_KEY, l.id.toString())
                                    ctx.refresh()
                                }.key(l.id)
                            }
                        }
                        column(8) { pane(ctx, open, d, v, ctx.width - 24 - if (split) 276 else 0) }
                    }
                }
            }
        }
    }

    private fun KitBuilder.pane(ctx: ProfileContext, l: Loadout, d: Data, v: GearSection.View, width: Int) {
        row(8) {
            text(l.name, Tokens.Type.TITLE).grow()
            text("Loadout ${l.id}", Tokens.Type.DETAIL)
            if (l.id == d.activeId) chip("Active", Tokens.Tint.GREEN)
        }
        if (l.isEmpty) {
            emptyState(KitIcons["shield"], "Empty loadout", "No sets, pet or stone saved.")
            return
        }
        grid(Track.repeat(((width + 10) / 244).coerceIn(1, 3)), gap = 10) {
            pieces(ctx, "Armor", l.armorSetId, v.wardrobe, GearText.ARMOR_PIECES)
            pieces(ctx, "Equipment", l.equipmentSetId, v.equipmentSets, GearText.EQUIPMENT_PIECES)
            column(5) {
                caption("Pet")
                val pet = l.petUuid?.let { d.pets[petKey(it)] }
                if (pet == null) {
                    text(if (l.petUuid != null) "A pet no longer in the pets list" else "No pet", Tokens.Type.DETAIL, wrap = true)
                } else {
                    listRow(pet.name, "Lv ${pet.level}" + (pet.held?.let { " · $it" } ?: ""), leading = { petTile(pet, 28) })
                }
                caption("Power stone")
                text(l.powerStone?.let { PetItems.titleOf(it.uppercase()) } ?: "No stone")
                profileStat("Tuning points", l.tuningSlot?.let { "preset $it" } ?: "—")
                profileStat("Foraging core", l.foragingCoreSlot?.let { "slot $it" } ?: "—")
                profileStat("Mining core", l.miningCoreSlot?.let { "slot $it" } ?: "—")
                profileStat("Favored bait", l.favoredBait?.let(PetsSection::heldName) ?: "—")
            }
        }
    }

    private fun KitBuilder.pieces(ctx: ProfileContext, title: String, setId: Int?, sets: GearSection.Wardrobe?, names: List<String>) {
        column(2) {
            caption(title + (setId?.let { " · set $it" } ?: ""))
            if (setId == null) {
                text("No ${title.lowercase()} set", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            } else {
                val set = sets?.sets?.getOrNull(setId - 1)
                for (i in names.indices) {
                    GearSection.gearLine(this, ctx, set?.getOrNull(i), "${names[i]} missing", location = "$title · set $setId")
                }
            }
        }
    }
}
