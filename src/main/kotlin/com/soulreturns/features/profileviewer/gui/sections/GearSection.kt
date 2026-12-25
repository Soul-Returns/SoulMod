package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.GearText
import com.soulreturns.data.hypixel.Loadout
import com.soulreturns.data.hypixel.LoadoutSets
import com.soulreturns.data.hypixel.armorSets
import com.soulreturns.data.hypixel.equipmentSets
import com.soulreturns.data.hypixel.hasLoadouts
import com.soulreturns.data.hypixel.loadouts
import com.soulreturns.data.hypixel.armorBlob
import com.soulreturns.data.hypixel.backpackBlobs
import com.soulreturns.data.hypixel.enderChestBlob
import com.soulreturns.data.hypixel.equipmentBlob
import com.soulreturns.data.hypixel.inventoryBlob
import com.soulreturns.data.hypixel.path
import com.soulreturns.data.hypixel.wardrobeBlob
import com.soulreturns.data.hypixel.wardrobeEquippedSet
import com.soulreturns.data.prices.MarketItemKey
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.SoulLogger
import com.soulreturns.util.toLegacyText
import kotlinx.serialization.json.JsonObject
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack

/**
 * Armor, equipment, wardrobe and the weapons and tools found in the inventory, Ender Chest and backpacks
 * (mock `gear`). Items are real decoded stacks with their vanilla tooltips; the Inventory API being off
 * shows the notice instead of empty slots.
 */
object GearSection : ProfileSection {
    override val id = "gear"
    override val title = "Gear"
    override val group = ProfileSection.GROUP_ITEMS
    override val icon = "pv_helmet"

    override fun locked(ctx: ProfileContext): String? = if (ctx.member.apiAccessDisabled) "Inventory API off" else null

    /** The mock's rail badge: how many weapons and tools were found; null until every container is decoded. */
    override fun badge(ctx: ProfileContext): String? {
        if (ctx.member.apiAccessDisabled) return null
        val found = weapons(ctx)
        return if (found.loading) null else found.list.size.toString()
    }

    // ------------------------------------------------------------------ data

    /** One weapon or tool and where it was found (`Hotbar 2`, `Ender Chest 3`, `Backpack 1`). */
    internal class Weapon(val stack: ItemStack, val where: String)

    /** A group of blobs: still decoding, or one of them could not be read. */
    internal class Part(val loading: Boolean = false, val failed: Boolean = false) {
        val ready: Boolean get() = !loading && !failed
    }

    /**
     * One card of sets (the wardrobe's armor sets, or the equipment sets). [present] is whether Hypixel's data
     * has any source for it (it can have neither with the Inventory API on); [slotCount]/[filled]/[unreadable]
     * what the source held: slots, occupied slots that decoded, occupied slots that could not be decoded.
     */
    internal class Wardrobe(
        /** Four pieces per set, helmet first; nine sets per page, as many pages as the data has; column n is set n + 1. */
        val sets: List<List<ItemStack?>> = emptyList(),
        /** 0-based worn set, always inside [sets] when set. */
        val worn: Int? = null,
        val present: Boolean = true,
        val slotCount: Int = 0,
        val filled: Int = 0,
        val unreadable: Int = 0,
        /** Where the sets came from: `loadout` (`loadout.armor`) or `blob` (the old `wardrobe_contents`), for the log and the notice. */
        val source: String = "blob",
        /** What the source looked like, for the log (`blob 1234 chars, 72 slots`). */
        val detail: String = "",
        /** 0-based column to the names of the loadouts that use that set. */
        val usedBy: Map<Int, List<String>> = emptyMap(),
        /** False when the worn set's own entry holds pieces (or ones that did not decode): the body's items never replace those. */
        val wornEntryEmpty: Boolean = true,
        /** True when the worn column shows the items on the body instead of its own (empty) entry. */
        val wornFromBody: Boolean = false,
    ) {
        val pages: Int get() = sets.size / GearText.WARDROBE_COLUMNS
        val setsWithPieces: Int get() = sets.count { set -> set.any { it != null } }

        /** Nothing to draw: no source at all, or a source without a single slot or set. */
        val noData: Boolean get() = !present || slotCount == 0

        /**
         * The worn set's column filled with the items on the body ([worn]: `inv_armor` helmet first, or
         * `equipment_contents` in slot order) when the set's own entry has no pieces; the set's own pieces always win.
         * Display only: the Market value counts the physical items once, from the body.
         */
        fun withWorn(items: List<ItemStack?>): Wardrobe {
            val n = worn ?: return this
            if (!wornEntryEmpty || sets.getOrNull(n)?.all { it == null } != true || items.none { it != null }) return this
            val filledSets = sets.toMutableList()
            filledSets[n] = List(4) { items.getOrNull(it) }
            return Wardrobe(filledSets, worn, present, slotCount, filled, unreadable, source, detail, usedBy, wornEntryEmpty, wornFromBody = true)
        }
    }

    internal class View(
        /** Helmet, chestplate, leggings, boots. */
        val armor: List<ItemStack?>,
        /** Necklace, cloak, belt, gloves. */
        val equipment: List<ItemStack?>,
        val equipped: Part,
        val wardrobe: Wardrobe,
        val wardrobePart: Part,
        val weapons: List<Weapon>,
        val weaponsPart: Part,
        /** The equipment sets (`loadout.equipment`); null when the member has none, which hides their card. */
        val equipmentSets: Wardrobe? = null,
        val equipmentSetsPart: Part = Part(),
        /** The Loadouts browser's data; null for a member without `loadout` data, who keeps the plain set grids. */
        val loadouts: GearLoadouts.Data? = null,
    )

    private class Found(val list: List<Weapon>, val loading: Boolean, val failed: Boolean)

    private class Memo(val raw: JsonObject, val found: Found)

    /** The last finished weapon scan: walking ~500 slots' lore every frame would be wasteful. */
    @Volatile private var memo: Memo? = null

    private class Pass {
        var loading = false
        var failed = false
        fun part() = Part(loading, failed)
    }

    private fun slots(ctx: ProfileContext, data: String?, pass: Pass): List<ItemStack?> {
        if (data == null) return emptyList()
        val blob = ctx.items.get(data)
        if (blob.loading) {
            pass.loading = true
            return emptyList()
        }
        if (blob.failed) {
            pass.failed = true
            return emptyList()
        }
        return blob.stacks.map { s -> s?.takeUnless { it.isEmpty } }
    }

    internal fun typeLine(stack: ItemStack): String =
        stack.get(DataComponents.LORE)?.lines()?.lastOrNull()?.toLegacyText()?.let(GearText::typeLine).orEmpty()

    /** The item's full name with its colors, without the star glyphs the font lacks. */
    internal fun plainName(stack: ItemStack): String = GearText.cleanName(stack.hoverName.toLegacyText())

    private fun weapons(ctx: ProfileContext): Found {
        memo?.takeIf { it.raw === ctx.member.raw }?.let { return it.found }
        val pass = Pass()
        val out = ArrayList<Weapon>()
        fun scan(data: String?, place: (Int) -> String) {
            val stacks = slots(ctx, data, pass)
            for ((i, stack) in stacks.withIndex()) {
                if (stack != null && GearText.isWeapon(typeLine(stack))) out += Weapon(stack, place(i))
            }
        }
        scan(ctx.member.inventoryBlob, GearText::inventoryPlace)
        scan(ctx.member.enderChestBlob, GearText::enderPlace)
        for (bp in ctx.member.backpackBlobs) scan(bp.data) { "Backpack ${bp.index + 1}" }
        val found = Found(out, pass.loading, pass.failed)
        if (!found.loading) memo = Memo(ctx.member.raw, found)
        return found
    }

    /**
     * Wardrobe slots (36 per page: row = piece, column = set) as sets of four, helmet first; one page of nine sets
     * per 36 slots, at least two pages, and enough pages to hold the [worn] set.
     */
    internal fun wardrobeSets(slots: List<ItemStack?>, worn: Int? = null): List<List<ItemStack?>> =
        List(GearText.wardrobeSetCount(slots.size, worn)) { n ->
            val page = n / GearText.WARDROBE_COLUMNS
            val column = n % GearText.WARDROBE_COLUMNS
            val pieces = List(4) { row -> slots.getOrNull(page * GearText.WARDROBE_PAGE + row * GearText.WARDROBE_COLUMNS + column) }
            GearText.orderArmor(pieces, reverseFallback = false) { typeLine(it) }
        }

    private val logger = SoulLogger("Soul/SpvGear")

    /** The last wardrobe line logged, so a frame that changes nothing logs nothing. */
    @Volatile private var lastLogged: String? = null

    /** What an API element is, for the log when the wardrobe is not where it should be. */
    private fun shape(e: kotlinx.serialization.json.JsonElement?): String = when {
        e == null -> "missing"
        e is JsonObject -> "object" + e.entries.joinToString(",", "{", "}") { (k, v) -> "$k:" + (if (v is JsonObject) "object" else if (v is kotlinx.serialization.json.JsonArray) "array" else "value") }
        e is kotlinx.serialization.json.JsonArray -> "array(${e.size})"
        else -> "value"
    }

    private fun describe(w: Wardrobe?): String = when {
        w == null -> "none"
        !w.present -> "absent"
        else -> "${w.source} ${w.detail}, ${w.filled} decoded, ${w.unreadable} unreadable, " +
            "${w.setsWithPieces} of ${w.sets.size} sets with a piece (${w.pages} pages), worn=${w.worn?.plus(1)}" + if (w.wornFromBody) " (shown from the body)" else ""
    }

    private fun looksWrong(w: Wardrobe?) = w != null && (!w.present || w.slotCount == 0 || w.filled == 0 || w.unreadable > 0)

    /** One line per change of the wardrobe's and the equipment sets' state, at WARN when anything looks wrong (INFO is hidden unless debug mode is on). */
    private fun logWardrobe(ctx: ProfileContext, w: Wardrobe, equipment: Wardrobe?) {
        val inv = ctx.member.raw.path("inventory")
        val where = if (!w.present) {
            ", inventory keys=${inv?.keys?.sorted()}, wardrobe_contents=${shape(inv?.get("wardrobe_contents"))}, loadout=${shape(ctx.member.raw["loadout"])}"
        } else {
            ""
        }
        val line = "wardrobe: ${describe(w)}$where; equipment sets: ${describe(equipment)}; wardrobe_equipped_slot=${inv?.get("wardrobe_equipped_slot")}"
        if (line == lastLogged) return
        lastLogged = line
        if (looksWrong(w) || looksWrong(equipment)) logger.warn(line) else logger.info(line)
    }

    /** Loadout names per 0-based set column, from [pick] (a loadout's armor or equipment set id). */
    private fun usedBy(ctx: ProfileContext, pick: (Loadout) -> Int?): Map<Int, List<String>> =
        ctx.member.loadouts.mapNotNull { l -> pick(l)?.let { (it - 1) to l.name } }.groupBy({ it.first }, { it.second })

    /**
     * Sets from the new Loadouts data: column n is set id n + 1 (ids are sparse), pieces straight from their keys.
     * The set count is the highest id rounded up to a page and never below [minPages] pages (nor below the worn set).
     */
    private fun fromSets(ctx: ProfileContext, sets: LoadoutSets, tag: String, worn: Int?, used: Map<Int, List<String>>, pass: Pass, minPages: Int): Wardrobe {
        val blob = ctx.items.getPieces(ctx.member.raw, tag) { sets.blobs }
        if (blob.loading) {
            pass.loading = true
            return Wardrobe(source = "loadout")
        }
        val count = GearText.wardrobeSetCount(sets.highestId * 4, worn, minPages)
        val columns = MutableList<List<ItemStack?>>(count) { List(4) { null } }
        var next = 0
        var pieces = 0
        var filled = 0
        var unreadable = 0
        for (set in sets.sets) {
            val row = set.pieces.map { blobText ->
                if (blobText == null) {
                    null
                } else {
                    pieces++
                    val stack = blob.stacks.getOrNull(next++)
                    if (stack == null) {
                        unreadable++
                        null
                    } else if (stack.isEmpty) {
                        null
                    } else {
                        filled++
                        stack
                    }
                }
            }
            if (set.id - 1 < count) columns[set.id - 1] = row
        }
        val wornEntryEmpty = worn == null || sets.sets.firstOrNull { it.id - 1 == worn }?.pieces?.all { it == null } != false
        return Wardrobe(
            columns, worn?.takeIf { it < count }, slotCount = sets.sets.size * 4, filled = filled, unreadable = unreadable,
            source = "loadout", detail = "${sets.sets.size} sets (highest id ${sets.highestId}), $pieces pieces", usedBy = used, wornEntryEmpty = wornEntryEmpty,
        )
    }

    /** The old wardrobe: `inventory.wardrobe_contents`, kept for members whose data has not been migrated. */
    private fun fromBlob(ctx: ProfileContext, pass: Pass): Wardrobe {
        val data = ctx.member.wardrobeBlob
            ?: return if (ctx.member.armorSets != null) Wardrobe(source = "loadout", detail = "no sets") else Wardrobe(present = false)
        val blob = ctx.items.get(data)
        if (blob.loading) {
            pass.loading = true
            return Wardrobe()
        }
        if (blob.failed) {
            pass.failed = true
            val line = "wardrobe: blob ${data.length} chars could not be read"
            if (line != lastLogged) {
                lastLogged = line
                logger.warn(line)
            }
            return Wardrobe()
        }
        val worn = ctx.member.wardrobeEquippedSet
        val stacks = blob.stacks.map { s -> s?.takeUnless { it.isEmpty } }
        val sets = wardrobeSets(stacks, worn)
        // the worn set's slots in the blob, to tell an empty worn column from one whose items did not decode
        val wornEntryEmpty = worn == null || List(4) { row -> blob.stacks.getOrNull((worn / GearText.WARDROBE_COLUMNS) * GearText.WARDROBE_PAGE + row * GearText.WARDROBE_COLUMNS + worn % GearText.WARDROBE_COLUMNS) }.all { it != null && it.isEmpty }
        return Wardrobe(
            sets, worn?.takeIf { it < sets.size }, slotCount = blob.stacks.size, filled = stacks.count { it != null },
            unreadable = blob.stacks.count { it == null }, detail = "blob ${data.length} chars, ${blob.stacks.size} slots", wornEntryEmpty = wornEntryEmpty,
        )
    }

    /**
     * The wardrobe card: the Loadouts armor sets when present, else the old blob. The worn set is `equipped_set`
     * (`wardrobe_equipped_slot` is the selected loadout there); a member migrated without it and without
     * `loadouts` still has the old meaning of `wardrobe_equipped_slot`.
     */
    private fun wardrobe(ctx: ProfileContext, pass: Pass): Wardrobe {
        val m = ctx.member
        val sets = m.armorSets?.takeIf { it.sets.isNotEmpty() } ?: return fromBlob(ctx, pass)
        val worn = sets.equippedId?.minus(1) ?: if (m.hasLoadouts) null else m.wardrobeEquippedSet
        return fromSets(ctx, sets, "armor", worn, usedBy(ctx) { it.armorSetId }, pass, minPages = 2)
    }

    /** The equipment sets card; null when the member has none (the card is then not drawn). */
    private fun equipmentSets(ctx: ProfileContext, pass: Pass): Wardrobe? {
        val sets = ctx.member.equipmentSets?.takeIf { it.sets.isNotEmpty() } ?: return null
        return fromSets(ctx, sets, "equipment", sets.equippedId?.minus(1), usedBy(ctx) { it.equipmentSetId }, pass, minPages = 1)
    }

    internal fun view(ctx: ProfileContext): View {
        val eq = Pass()
        val armorApi = slots(ctx, ctx.member.armorBlob, eq)
        val armor = GearText.orderArmor(armorApi.take(4), reverseFallback = true) { typeLine(it) }
        val equipmentApi = slots(ctx, ctx.member.equipmentBlob, eq)
        val equipment = List(4) { equipmentApi.getOrNull(it) }
        val wd = Pass()
        val wardrobe = wardrobe(ctx, wd).let { if (eq.part().ready) it.withWorn(armor) else it }
        val es = Pass()
        val equipmentSets = equipmentSets(ctx, es)?.let { if (eq.part().ready) it.withWorn(equipment) else it }
        if (!wd.loading && !wd.failed && !es.loading) logWardrobe(ctx, wardrobe, equipmentSets)
        val found = weapons(ctx)
        val loadouts = if (ctx.member.raw["loadout"] is JsonObject) GearLoadouts.data(ctx) else null
        return View(armor, equipment, eq.part(), wardrobe, wd.part(), found.list, Part(found.loading, found.failed), equipmentSets, es.part(), loadouts)
    }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            if (ctx.member.apiAccessDisabled) {
                profileApiOff(ctx, "Inventory API", "armor, equipment, wardrobe and weapons")
                return
            }
            render(ctx, this, view(ctx))
        }
    }

    private fun price(stack: ItemStack): Long? = MarketItemKey.of(stack)?.let { PriceCache.value(it) }?.takeIf { it > 0 }

    internal fun inspect(ctx: ProfileContext, stack: ItemStack, location: String = "Gear") {
        if (stack.isEmpty) return
        ctx.tree.dialog(
            title = MessageDetector.stripColorCodes(plainName(stack)),
            text = "Item details",
            actions = listOf(DialogAction("Done", DialogRole.PRIMARY)),
        ) {
            row(10) {
                itemSlot(stack, 42)
                column(4) {
                    mcText(plainName(stack), Tokens.Type.TITLE)
                    typeLine(stack).takeIf { it.isNotBlank() }?.let { text(it, Tokens.Type.DETAIL, wrap = true) }
                }.grow()
            }
            profileStat("Location", location)
            profileStat("Profile", ctx.profile.cuteName)
            price(stack)?.let { profileStat("Base price", Format.num(it), color = Tokens.Tint.AMBER) }
        }
    }

    internal fun gearLine(ui: KitBuilder, ctx: ProfileContext, stack: ItemStack?, emptyLabel: String, where: String? = null, location: String = "Gear") {
        if (stack == null) {
            ui.listRow("Empty", emptyLabel, leading = { itemSlot(ItemStack.EMPTY) })
            return
        }
        val type = typeLine(stack)
        val coins = price(stack)
        ui.listRow(
            MessageDetector.stripColorCodes(plainName(stack)),
            sub = if (where == null) type else "$type · $where",
            leading = { itemSlot(stack) },
            trailing = if (coins == null) null else ({ text(Format.short(coins), Tokens.Type.DETAIL, Tokens.Tint.AMBER) }),
        ) { inspect(ctx, stack, where ?: location) }
    }

    internal fun setName(armor: List<ItemStack?>): String = GearText.setName(
        armor.map { s -> s?.let { GearText.withoutReforge(MessageDetector.stripColorCodes(plainName(it)).trim(), modifier(it)) } },
    )

    private fun KitBuilder.part(status: Part, content: KitBuilder.() -> Unit) {
        when {
            status.loading -> repeat(4) { skeleton(h = 24) }
            status.failed -> text("Hypixel's item data for this part could not be read.", Tokens.Type.DETAIL, wrap = true)
            else -> content()
        }
    }

    internal const val SETS_KEY = "sets.open"

    internal fun render(ctx: ProfileContext, ui: KitBuilder, v: View): Unit = with(ui) {
        val columns = if (ctx.width >= 590) 2 else 1
        val loadouts = v.loadouts
        val setsKey = "$id.$SETS_KEY"
        val showSets = loadouts == null || ctx.state.flag(setsKey)
        grid(Track.repeat(columns), gap = 10) {
            column(10) {
                profileCard("Armor") {
                    part(v.equipped) {
                        text(setName(v.armor), Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                        for (i in v.armor.indices) gearLine(this, ctx, v.armor[i], GearText.ARMOR_PIECES[i], location = "Armor")
                    }
                }
                if (loadouts == null) wardrobeCard(ctx, v.wardrobe, v.wardrobePart, "Wardrobe", "wardrobe", (ctx.width + 10) / columns - 34)
                if (loadouts != null || columns == 1) equipment(ctx, v)
            }
            column(10) {
                profileCard("Weapons and tools") {
                    text("Found in inventory, Ender Chest and backpacks", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
                    if (v.weaponsPart.loading) {
                        repeat(3) { skeleton(h = 24) }
                    } else {
                        if (v.weapons.isEmpty()) emptyState(KitIcons["sword"], "No weapons or tools found", "Nothing in the inventory, Ender Chest or backpacks.")
                        for (w in v.weapons) gearLine(this, ctx, w.stack, "", w.where)
                        if (v.weaponsPart.failed) text("Hypixel's item data for this part could not be read.", Tokens.Type.DETAIL, wrap = true)
                    }
                }
                if (loadouts == null && columns == 2) equipment(ctx, v)
            }
        }
        if (loadouts != null) {
            GearLoadouts.card(ctx, this, loadouts, v)
            val es = v.equipmentSets
            val sub = if (!v.wardrobePart.ready || v.wardrobe.noData) null else
                "${v.wardrobe.setsWithPieces} of ${v.wardrobe.sets.size} armor" + (if (es != null && v.equipmentSetsPart.ready) " · ${es.setsWithPieces} of ${es.sets.size} equipment" else "")
            listRow("Armor and equipment sets", sub, selected = showSets, trailing = {
                text(if (showSets) "Hide the grids" else "Show the grids", Tokens.Type.DETAIL, Tokens.Tint.CYAN)
            }) {
                ctx.state.toggle(setsKey)
                ctx.refresh()
            }
            if (showSets) wardrobeCard(ctx, v.wardrobe, v.wardrobePart, "Wardrobe", "wardrobe", ctx.width - 24)
        }
        if (showSets) v.equipmentSets?.let { wardrobeCard(ctx, it, v.equipmentSetsPart, "Equipment sets", "equipment", ctx.width - 24) }
    }

    private fun KitBuilder.equipment(ctx: ProfileContext, v: View) {
        profileCard("Equipment") {
            part(v.equipped) {
                for (i in v.equipment.indices) gearLine(this, ctx, v.equipment[i], GearText.EQUIPMENT_PIECES[i], location = "Equipment")
            }
        }
    }

    private fun modifier(stack: ItemStack): String? =
        stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("modifier", "")?.takeIf { it.isNotEmpty() }

    private fun KitBuilder.wardrobeCard(ctx: ProfileContext, w: Wardrobe, status: Part, title: String, kind: String, width: Int) {
        profileCard(title) {
            part(status) {
                if (w.noData) {
                    emptyState(KitIcons["shield"], "No wardrobe data", when {
                        !w.present -> "Hypixel did not send a wardrobe for this profile, although the Inventory API is on."
                        w.source == "loadout" -> "Hypixel's wardrobe for this profile holds no sets."
                        else -> "Hypixel's wardrobe for this profile holds no slots."
                    })
                    return@part
                }
                row(8) {
                    text("${w.setsWithPieces} of ${w.sets.size} sets", Tokens.Type.DETAIL)
                    w.worn?.let { chip("Equipped: ${it + 1}", Tokens.Tint.GREEN) }
                }
                val columns = GearText.WARDROBE_COLUMNS
                val side = ((width + 4) / columns - 4).coerceIn(16, 29)
                flow(gap = 12) {
                    repeat(w.pages) { page ->
                        column(4) {
                            caption("PAGE ${page + 1}")
                            row(4) {
                                repeat(columns) { col ->
                                    val n = page * columns + col
                                    val worn = n == w.worn
                                    val mark = if (worn) Tokens.Tint.GREEN else 0
                                    column(3, Align.CENTER) {
                                        for (piece in w.sets[n]) {
                                            if (piece == null) itemSlot(ItemStack.EMPTY, side, mark)
                                            else itemSlot(piece, side, mark) { inspect(ctx, piece, "$title · set ${n + 1}") }
                                        }
                                        val number = text("${n + 1}", Tokens.Type.SMALL, if (worn) Tokens.Tint.GREEN else Tokens.Text.SECONDARY)
                                        val lines = setTooltip(worn, w.usedBy[n])
                                        if (lines.isNotEmpty()) number.tooltip { lines.forEach { line(it) } }
                                    }
                                }
                            }
                        }
                    }
                }
                if (w.unreadable > 0) text("${w.unreadable} $kind ${if (w.unreadable == 1) "item" else "items"} could not be read.", Tokens.Type.DETAIL, wrap = true)
            }
        }
    }
    internal fun setTooltip(isWorn: Boolean, usedBy: List<String>?): List<String> = buildList {
        if (isWorn) add("Equipped right now")
        if (!usedBy.isNullOrEmpty()) add("Used by: ${usedBy.joinToString(", ")}")
    }

}
