package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.Loadout
import com.soulreturns.data.hypixel.hasLoadouts
import com.soulreturns.data.hypixel.loadouts
import com.soulreturns.data.hypixel.wardrobeEquippedSet
import com.soulreturns.features.pets.PetItems
import com.soulreturns.features.pets.PetState
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.kit.Chip
import com.soulreturns.features.profileviewer.gui.kit.Corner
import com.soulreturns.features.profileviewer.gui.kit.CustomNode
import com.soulreturns.features.profileviewer.gui.kit.ItemLineNode
import com.soulreturns.features.profileviewer.gui.kit.KitCanvas
import com.soulreturns.features.profileviewer.gui.kit.KitMeasure
import com.soulreturns.features.profileviewer.gui.kit.KitStyle as S
import com.soulreturns.features.profileviewer.gui.kit.LH_BODY
import com.soulreturns.features.profileviewer.gui.kit.LH_CAPTION
import com.soulreturns.features.profileviewer.gui.kit.Node
import com.soulreturns.features.profileviewer.gui.kit.Rich
import com.soulreturns.features.profileviewer.gui.kit.StackNode
import com.soulreturns.features.profileviewer.gui.kit.Ui
import com.soulreturns.features.profileviewer.gui.kit.framed
import com.soulreturns.features.profileviewer.gui.kit.slot
import com.soulreturns.data.hypixel.GearText
import net.minecraft.world.item.ItemStack

/**
 * The Gear page's Loadouts browser (mock `loadouts`, design C): the loadouts as a list at the left, the opened
 * one's armor set, equipment set, pet, power stone and presets in a detail pane at the right. Empty loadouts
 * are hidden until the Empty toggle is on; the active loadout (`inventory.wardrobe_equipped_slot`) gets the
 * accent stripe and dot, the opened one the accent outline.
 */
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

    private const val EMPTY_KEY = "loadouts.empty"
    private const val OPEN_KEY = "loadouts.open"
    private const val LIST_W = 290
    private val ROW_BG = 0xFF202020.toInt()
    private val ROW_HOVER = 0xFF262626.toInt()
    private val ROW_ACTIVE = 0xFF1F2A3D.toInt()
    private val DETAIL_BG = 0xFF171717.toInt()

    fun card(ui: Ui, d: Data, v: GearSection.View) {
        val showEmpty = ui.flag(EMPTY_KEY)
        val emptyCount = d.list.count { it.isEmpty }
        val activeName = d.list.firstOrNull { it.id == d.activeId }?.name ?: "none"
        ui.card(
            "Loadouts",
            sub = "${d.list.size} · active: $activeName",
            tools = { toggle("Empty ($emptyCount)", showEmpty) { toggleFlag(EMPTY_KEY) } },
        ) {
            val shown = visible(d.list, showEmpty)
            val open = selected(shown, value(OPEN_KEY, "").toIntOrNull(), d.activeId)
            if (v.wardrobePart.loading || v.equipmentSetsPart.loading) {
                skeleton(4)
            } else if (d.list.isEmpty()) {
                empty("pv_helmet", "No loadouts on this profile yet", "Set them up in SkyBlock Menu › Loadouts. Your armor and equipment sets are below.")
            } else if (open == null) {
                empty("pv_helmet", "All ${d.list.size} loadouts are empty", "Turn on Empty to list them.")
            } else {
                split(
                    LIST_W,
                    left = {
                        stack(gap = 2) {
                            for (l in shown) {
                                add(RowNode(l, armorOf(v, l), l.petUuid?.let { d.pets[petKey(it)] }, l.id == d.activeId, l.id == open.id) { setValue(OPEN_KEY, l.id.toString()) })
                            }
                        }
                    },
                    right = { pane(this, open, d, v) },
                    minRightW = 280,
                )
            }
        }
    }

    private fun armorOf(v: GearSection.View, l: Loadout): List<ItemStack?>? =
        l.armorSetId?.let { v.wardrobe.sets.getOrNull(it - 1) }

    private fun equipmentOf(v: GearSection.View, l: Loadout): List<ItemStack?>? =
        l.equipmentSetId?.let { v.equipmentSets?.sets?.getOrNull(it - 1) }

    private fun pane(ui: Ui, l: Loadout, d: Data, v: GearSection.View) {
        val active = l.id == d.activeId
        ui.add(
            CustomNode({ _, _ -> 22 }) { c, x, y, w, h ->
                val name = Rich.colored(l.name, S.TEXT, bold = true).ellipsize(c, S.TITLE, w - 140, true)
                var end = name.draw(c, x, y, y + h, S.TITLE, S.TEXT, true)
                end = Rich.of("loadout ${l.id}").draw(c, end + 10, y, y + h, S.CAPTION, S.TEXT_DIM)
                if (active) ACTIVE.paint(c, end + 10, y + h / 2)
            },
        )
        if (l.isEmpty) {
            ui.empty("pv_helmet", "Empty loadout", "No sets, pet or stone saved.")
            return
        }
        val detail = ui.collect {
            grid(230) {
                stack(gap = 2) {
                    label("Armor" + (l.armorSetId?.let { " · set $it" } ?: ""))
                    pieces(this, l.armorSetId, armorOf(v, l), GearText.ARMOR_PIECES, "no armor set")
                }
                stack(gap = 2) {
                    label("Equipment" + (l.equipmentSetId?.let { " · set $it" } ?: ""))
                    pieces(this, l.equipmentSetId, equipmentOf(v, l), GearText.EQUIPMENT_PIECES, "no equipment set")
                }
                stack(gap = 4) {
                    label("Pet")
                    val pet = l.petUuid?.let { d.pets[petKey(it)] }
                    if (pet != null) {
                        add(PetLineNode(pet))
                    } else {
                        text(if (l.petUuid != null) "A pet no longer in the pets list" else "no pet", size = S.SMALL, color = S.TEXT_FAINT)
                    }
                    space(2)
                    label("Power stone")
                    text(l.powerStone?.let { PetItems.titleOf(it.uppercase()) } ?: "no stone", size = S.SMALL, color = if (l.powerStone != null) S.TEXT else S.TEXT_FAINT)
                    space(2)
                    kvs {
                        kv("Tuning points", l.tuningSlot?.let { "preset $it" } ?: "—")
                        kv("Foraging core", l.foragingCoreSlot?.let { "slot $it" } ?: "—")
                        kv("Mining core", l.miningCoreSlot?.let { "slot $it" } ?: "—")
                        kv("Favored bait", l.favoredBait?.let(PetsSection::heldName) ?: "—")
                    }
                }
            }
        }
        val inner = StackNode(detail)
        ui.add(
            CustomNode({ m, w -> inner.height(m, w - 24) + 18 }) { c, x, y, w, h ->
                c.rect(x, y, x + w, y + h, DETAIL_BG, Corner.SMALL)
                inner.paint(c, x + 12, y + 10, w - 24, h - 18)
            },
        )
    }

    /** The four pieces of a set as `.dl` lines (28 px slots, name over the rarity line); missing pieces say so. */
    private fun pieces(ui: Ui, setId: Int?, set: List<ItemStack?>?, names: List<String>, none: String) {
        if (setId == null) {
            ui.text(none, size = S.SMALL, color = S.TEXT_FAINT)
            return
        }
        for (i in 0 until 4) {
            val stack = set?.getOrNull(i)
            ui.add(
                if (stack == null) {
                    ItemLineNode(null, Rich.colored("${names[i]} missing", S.TEXT_FAINT), slotSize = PIECE)
                } else {
                    ItemLineNode(stack, Rich.of(GearSection.plainName(stack)), Rich.of(GearSection.typeLine(stack)), slotSize = PIECE)
                },
            )
        }
    }

    private const val PIECE = 28
    private const val ROW_SLOT = 18
    private val ACTIVE = Chip("ACTIVE", 0xFFFFFFFF.toInt(), S.ACCENT)

    /** One `.lr` row of the list: number (a dot when active), name, the armor set's four pieces and the pet. */
    private class RowNode(
        val l: Loadout,
        val armor: List<ItemStack?>?,
        val pet: PetsSection.PetRow?,
        val active: Boolean,
        val open: Boolean,
        val onClick: () -> Unit,
    ) : Node() {
        override fun measure(m: KitMeasure, w: Int): Int = if (l.isEmpty) 24 else ROW_SLOT + 10

        override fun paint(c: KitCanvas, x: Int, y: Int, w: Int, h: Int) {
            val hover = c.hovered(x, y, x + w, y + h)
            val bg = if (active) ROW_ACTIVE else if (hover) ROW_HOVER else ROW_BG
            c.framed(x, y, x + w, y + h, bg, if (open) S.ACCENT else 0, Corner.SMALL)
            if (active) c.rect(x, y, x + 3, y + h, S.ACCENT, Corner.SQUARE)
            var tx = x + 11
            if (active) {
                c.rect(tx + 1, y + h / 2 - 3, tx + 7, y + h / 2 + 3, S.ACCENT, Corner.PILL)
            } else {
                c.text("${l.id}", tx, y, y + h, if (l.isEmpty) S.TEXT_FAINT else S.TEXT_DIM, S.SMALL)
            }
            tx += 22 + 10
            val name = Rich.colored(l.name, if (l.isEmpty) S.TEXT_DIM else S.TEXT).ellipsize(c, S.BODY, 100)
            name.draw(c, tx, y, y + h, S.BODY, S.TEXT)
            tx += 100 + 10
            if (l.isEmpty) {
                c.text("empty", tx, y, y + h, S.TEXT_FAINT, S.SMALL)
            } else {
                val sy = y + (h - ROW_SLOT) / 2
                for (i in 0 until 4) c.slot(armor?.getOrNull(i), tx + i * (ROW_SLOT + 2), sy, ROW_SLOT)
                tx += 4 * (ROW_SLOT + 2) + 8
                if (pet != null) {
                    c.petTile(pet, tx, sy, ROW_SLOT)
                    c.tooltip(tx, sy, tx + ROW_SLOT, sy + ROW_SLOT, petTooltipLines(pet), "loadout-pet:${l.id}")
                }
            }
            c.onClick(x, y, x + w, y + h, onClick)
        }
    }

    /** The pane's pet: its tile, the rarity-colored name and `Lv N · held item`. */
    private class PetLineNode(val p: PetsSection.PetRow) : Node() {
        override fun measure(m: KitMeasure, w: Int): Int = PIECE + 4

        override fun paint(c: KitCanvas, x: Int, y: Int, w: Int, h: Int) {
            val iy = y + (h - PIECE) / 2
            c.petTile(p, x, iy, PIECE)
            c.tooltip(x, iy, x + PIECE, iy + PIECE, petTooltipLines(p), "loadout-pane-pet:${p.name}:${p.level}")
            val tx = x + PIECE + 8
            val tw = x + w - tx
            var cy = y + (h - LH_BODY - LH_CAPTION) / 2
            Rich.colored(p.name, p.color, bold = true).ellipsize(c, S.BODY, tw, true).draw(c, tx, cy, cy + LH_BODY, S.BODY, S.TEXT, true)
            cy += LH_BODY
            val sub = "Lv ${p.level}" + (p.held?.let { " · $it" } ?: "")
            Rich.of(sub).ellipsize(c, S.CAPTION, tw).draw(c, tx, cy, cy + LH_CAPTION, S.CAPTION, S.TEXT_DIM)
        }
    }
}
