package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.OwnedSack
import com.soulreturns.data.hypixel.SackLine
import com.soulreturns.data.items.ItemIcons
import com.soulreturns.data.sacks.SackCatalogIndex
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.world.item.ItemStack
import java.util.Locale
import kotlin.math.min

/** One owned sack (or the "Other items" fallback) and the sack lines that belong to it. */
internal class SackGroup(val key: String, val name: String, val owned: OwnedSack?, val lines: List<SackLine>)

/** [groups] in owned order, [other] = lines in no known sack, [unknown] = owned sacks the catalog has no entry for. */
internal class SackGrouping(val groups: List<SackGroup>, val other: SackGroup?, val unknown: List<OwnedSack>)

internal object SackView {
    const val OTHER_KEY = "OTHER"

    /**
     * Sorts every sack line into the owned sacks whose catalog entry lists it. An item that several owned sacks list
     * is in each of them (totals count it once, see [totals]); an item in no owned, catalogued sack lands in
     * [SackGrouping.other], so nothing disappears (an empty catalog puts everything there). A catalogued item the
     * profile has no count for (`sacks_counts` omits some, e.g. baits) still shows in its sack with 0. Other items
     * skips zero counts: `sacks_counts` keeps 0 under ids no sack holds any more (`ENCHANTED_HAY_BLOCK`,
     * `PERFECT_OPAL_GEM`), so a 0 there is noise.
     */
    fun group(owned: List<OwnedSack>, catalog: SackCatalogIndex, lines: List<SackLine>): SackGrouping {
        val groups = ArrayList<SackGroup>()
        val unknown = ArrayList<OwnedSack>()
        val covered = HashSet<String>()
        val byId = lines.associateBy { it.id }
        for (sack in owned) {
            val entry = catalog.byKey(sack.key) ?: catalog.byName(sack.name)
            val runes = if (sack.key == RUNE_SACK) lines.map { it.id }.filter(::isRune).takeIf { it.isNotEmpty() } else null
            val ids = entry?.items?.distinct() ?: runes
            if (ids == null) {
                unknown += sack
                continue
            }
            covered += ids
            val members = ids.map { byId[it] ?: SackLine(it, 0, false) }
            groups += SackGroup(sack.key, sack.name, sack, members.sortedWith(compareByDescending<SackLine> { it.count }.thenBy { it.id }))
        }
        val rest = lines.filter { it.id !in covered && it.count > 0 }
        return SackGrouping(groups, if (rest.isEmpty()) null else SackGroup(OTHER_KEY, "Other items", null, rest), unknown)
    }

    /**
     * The Rune Sack's rows carry no SkyBlock ids (live 2026-11-23: player heads named "◆ Blood Rune" with I/II/III
     * counts), so the reporter learns nothing there; `sacks_counts` keys its runes `RUNE_<NAME>_<tier>` with Hypixel's
     * internal names (`RUNE_ZOMBIE_SLAYER_1` is the Pestilence Rune), and those make up the Rune Sack.
     */
    private const val RUNE_SACK = "RUNE_SACK"
    private val RUNE_ID = Regex("""^RUNE_([A-Z0-9_]+)_(\d+)$""")

    fun isRune(id: String): Boolean = RUNE_ID.matches(id)

    /**
     * The in-game name of a `RUNE_<NAME>_<tier>` id: the one the backend's auction scan saw for its [marketKey]
     * (`RUNE_ZOMBIE_SLAYER_1` = "Pestilence Rune I", `/prices` `names`), else derived from the id ("Zombie Slayer
     * Rune I"). Null for any other id.
     */
    fun runeName(id: String): String? {
        val m = RUNE_ID.matchEntire(id) ?: return null
        InventoryLookups.marketName(marketKey(id))?.takeIf { it.isNotBlank() }?.let { return it }
        val name = m.groupValues[1].split('_').joinToString(" ") { w -> w.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } }
        val tier = m.groupValues[2].toInt()
        return "$name Rune ${ROMAN.getOrElse(tier) { tier.toString() }}"
    }

    /** The market key of a sack id: runes are `<NAME>_RUNE;<tier>` there (rule://catalogs-prices), the rest unchanged. */
    fun marketKey(id: String): String {
        val m = RUNE_ID.matchEntire(id) ?: return id
        return "${m.groupValues[1]}_RUNE;${m.groupValues[2]}"
    }

    private val ROMAN = listOf("", "I", "II", "III", "IV", "V")

    /** Whole-profile figures over each distinct item once: value, count, kinds, most valuable item. */
    class Totals(val value: Long, val items: Long, val kinds: Int, val top: SackLine?, val topValue: Long)

    fun totals(lines: List<SackLine>, price: (String) -> Long): Totals {
        var value = 0L
        var items = 0L
        var kinds = 0
        var top: SackLine? = null
        var topValue = 0L
        for (line in lines) {
            if (line.count <= 0) continue
            val v = price(line.id) * line.count
            value += v
            items += line.count
            kinds++
            if (top == null || v > topValue) {
                top = line
                topValue = v
            }
        }
        return Totals(value, items, kinds, top, topValue)
    }

    class Row(val id: String, val name: String, val count: Long, val cap: Long, val price: Long, val soul: Boolean) {
        val value: Long get() = price * count
        val fraction: Float get() = if (cap > 0) min(1f, count.toFloat() / cap) else 0f
        val full: Boolean get() = cap > 0 && count > 0 && fraction >= FULL_AT
    }

    /** [gems] = the Gemstone Sack's rows grouped per type, null for any other sack; [loose] = rows in no group. */
    class Tile(val key: String, val name: String, val color: Int, val sub: String, val owned: OwnedSack?, val rows: List<Row>, val gems: List<Gem>? = null) {
        val value: Long = rows.sumOf { it.value }
        val count: Long = rows.sumOf { it.count }
        val full: Int = rows.count { it.full } + (gems?.count { it.full } ?: 0)
        val soul: Boolean = rows.any { it.soul }
        val loose: List<Row> = if (gems == null) rows else rows.filter { !GEM_ID.matches(it.id) }
    }

    const val FULL_AT = 0.95f

    private val RARITY_CODES = mapOf(
        "COMMON" to 'f', "UNCOMMON" to 'a', "RARE" to '9', "EPIC" to '5', "LEGENDARY" to '6',
        "MYTHIC" to 'd', "DIVINE" to 'b', "SPECIAL" to 'c', "VERY SPECIAL" to 'c',
    )

    fun rarityColor(rarity: String?): Int =
        RARITY_CODES[rarity]?.let { McFormat.COLORS[it.digitToInt(16)] or 0xFF000000.toInt() } ?: Tokens.Text.PRIMARY

    /** `Large + Medium`, `×2`, `3× stitched`: the line under a sack's name, empty when the sack has none of them. */
    fun sub(sack: OwnedSack): String =
        listOfNotNull(
            sack.sizes.joinToString(" + ").takeIf { it.isNotEmpty() },
            if (sack.copies > 1) "×${sack.copies}" else null,
            if (sack.stitches > 0) "${sack.stitches}× stitched" else null,
        ).joinToString(" · ")

    /**
     * The tiles to draw: [shown] filters a line (search, Hide empty); a sack with no shown line is dropped while a
     * filter is on ([filtering]) and kept (empty) otherwise. Tiles and their rows follow [sort] (`value`, `count`
     * or `name`); the "Other items" tile always goes last.
     */
    fun tiles(
        grouping: SackGrouping,
        shown: (SackLine) -> Boolean,
        filtering: Boolean,
        sort: String,
        name: (String) -> String,
        price: (String) -> Long,
    ): List<Tile> {
        val rowOrder: Comparator<Row> = when (sort) {
            "count" -> compareByDescending<Row> { it.count }.thenBy { it.name.lowercase(Locale.ROOT) }
            "name" -> compareBy { it.name.lowercase(Locale.ROOT) }
            else -> compareByDescending<Row> { it.value }.thenBy { it.name.lowercase(Locale.ROOT) }
        }
        fun build(group: SackGroup): Tile? {
            val cap = group.owned?.capacity ?: 0L
            val gemSack = isGemSack(group)
            // A Gemstone Sack's capacity holds per gemstone in Rough equivalents, so it is no tier's own limit.
            val rows = group.lines.filter(shown).map {
                Row(it.id, name(it.id), it.count, if (gemSack && GEM_ID.matches(it.id)) 0L else cap, price(it.id), it.fromSoul)
            }.sortedWith(rowOrder)
            if (rows.isEmpty() && filtering) return null
            val owned = group.owned
            return Tile(
                group.key, group.name, rarityColor(owned?.rarity),
                if (owned != null) sub(owned) else "Not in a known sack", owned, rows,
                if (gemSack) gems(rows, sort, cap) else null,
            )
        }
        val tiles = grouping.groups.mapNotNull(::build)
        val ordered = when (sort) {
            "count" -> tiles.sortedWith(compareByDescending<Tile> { it.count }.thenBy { it.name })
            "name" -> tiles.sortedBy { it.name.lowercase(Locale.ROOT) }
            else -> tiles.sortedWith(compareByDescending<Tile> { it.value }.thenBy { it.name })
        }
        return ordered + listOfNotNull(grouping.other?.let(::build))
    }

    /**
     * The Gemstone Sack holds every gemstone in three tiers (`ROUGH_/FLAWED_/FINE_<TYPE>_GEM`, 36 rows); its drawer
     * shows one entry per type instead. Like the game's sack, a type counts in Rough: 80 Rough = 1 Flawed, 80 Flawed
     * = 1 Fine, and the sack's capacity is per type in those Rough equivalents.
     */
    private const val GEMSTONE_SACK = "GEMSTONE_SACK"
    private val GEM_ID = Regex("""^(ROUGH|FLAWED|FINE)_([A-Z]+)_GEM$""")
    private val GEM_TIERS = listOf("ROUGH", "FLAWED", "FINE")
    private const val GEM_STEP = 80L

    /** One shown tier of a [Gem]: `Rough`/`Flawed`/`Fine`, its row and how many Rough one of it is worth. */
    class GemTier(val label: String, val row: Row, val rough: Long) {
        val roughEq: Long get() = row.count * rough
    }

    /** One gemstone type with its shown tiers; [roughEq] = the type's total in Rough, [cap] = the sack capacity (0 = unknown). */
    class Gem(val type: String, val name: String, rough: Row?, flawed: Row?, fine: Row?, val cap: Long) {
        val tiers: List<GemTier> = listOfNotNull(
            rough?.let { GemTier("Rough", it, 1L) },
            flawed?.let { GemTier("Flawed", it, GEM_STEP) },
            fine?.let { GemTier("Fine", it, GEM_STEP * GEM_STEP) },
        )
        val value: Long = tiers.sumOf { it.row.value }
        val roughEq: Long = tiers.sumOf { it.roughEq }
        val soul: Boolean = tiers.any { it.row.soul }
        val full: Boolean = cap > 0 && roughEq > 0 && roughEq.toFloat() / cap >= FULL_AT
    }

    fun isGemSack(group: SackGroup): Boolean =
        group.key == GEMSTONE_SACK || (group.lines.isNotEmpty() && group.lines.all { GEM_ID.matches(it.id) })

    /**
     * [rows] grouped per gemstone type, tiers Rough/Flawed/Fine; rows of other ids are left out (see [Tile.loose]).
     * A type exists when at least one of its tiers is in [rows], so a filter hides a type only with all its tiers.
     * Order: [sort] `value` = summed tier value, `count` = [Gem.roughEq], `name` = type name.
     */
    fun gems(rows: List<Row>, sort: String, cap: Long): List<Gem> {
        val byType = LinkedHashMap<String, Array<Row?>>()
        for (r in rows) {
            val m = GEM_ID.matchEntire(r.id) ?: continue
            byType.getOrPut(m.groupValues[2]) { arrayOfNulls(3) }[GEM_TIERS.indexOf(m.groupValues[1])] = r
        }
        val gems = byType.map { (type, t) -> Gem(type, type.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }, t[0], t[1], t[2], cap) }
        return when (sort) {
            "count" -> gems.sortedWith(compareByDescending<Gem> { it.roughEq }.thenBy { it.name })
            "name" -> gems.sortedBy { it.name }
            else -> gems.sortedWith(compareByDescending<Gem> { it.value }.thenBy { it.name })
        }
    }

    /** The game's tooltip lines for a type: `Rough: 1 (1)` per shown tier (count, Rough equivalent), then `Stored: 1,917,681 / 18.6M`. */
    fun gemStored(g: Gem): List<String> =
        g.tiers.map { "§7${it.label}: §f${Format.num(it.row.count)} §8(${Format.num(it.roughEq)})" } +
            ("§7Stored: §e${Format.num(g.roughEq)}" + if (g.cap > 0) "§7 / ${Format.short(g.cap)}" else "")

    /**
     * A summary tile's click ("Top sack", "Most valuable"): select [tile], highlight [row] (an item id; for a gemstone
     * tier the drawer highlights its gemstone entry) and scroll there. [at] = the click's clock, for the pulse.
     */
    class Jump(val tile: String, val row: String?, val at: Long) {
        fun encode(): String = "$tile|${row.orEmpty()}|$at"
    }

    fun parseJump(s: String): Jump? {
        val p = s.split('|')
        if (p.size != 3 || p[0].isEmpty()) return null
        return Jump(p[0], p[1].ifEmpty { null }, p[2].toLongOrNull() ?: return null)
    }

    /**
     * "Most valuable": the first tile in [tiles] (unfiltered, in the current order) that lists [id], so of several
     * owned sacks the one shown first; an item in no owned sack is under Other items, which is last.
     */
    fun jumpToItem(tiles: List<Tile>, id: String, at: Long): Jump? =
        tiles.firstOrNull { t -> t.rows.any { it.id == id } }?.let { Jump(it.key, id, at) }

    /**
     * Whether the filtered [shown] tiles lack the jump's tile or row. A jump clears the search then; Hide empty
     * never hides a target (both summary tiles point at items with a count), so it stays as the player set it.
     */
    fun hides(shown: List<Tile>, jump: Jump): Boolean {
        val tile = shown.firstOrNull { it.key == jump.tile } ?: return true
        return jump.row != null && tile.rows.none { it.id == jump.row }
    }

    /** The jump highlight's strength [elapsed] ms after the click: full for 300 ms, then fading out until 1.5 s. */
    fun pulse(elapsed: Long): Float = when {
        elapsed < 0 || elapsed >= 1500 -> 0f
        elapsed < 300 -> 1f
        else -> 1f - (elapsed - 300).toFloat() / 1200f
    }
}

internal fun KitBuilder.sackSummary(
    title: String,
    value: String,
    detail: String,
    tint: Int = Tokens.Tint.CYAN,
    tip: String? = null,
    action: (() -> Unit)? = null,
) {
    val card = tile(tint, icon("box"), title, value, compact = true, arrow = false, onClick = action) {
        text(detail, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
    }.fixedHeight(AUTO).pad(10)
    card.tooltip {
        title(title)
        line(value, tint)
        line(detail)
        if (tip != null) line(tip)
    }
}

internal fun KitBuilder.sackTiles(ctx: ProfileContext, tiles: List<SackView.Tile>, stack: (SackView.Tile) -> ItemStack?) {
    val state = ctx.state
    val selected = state.get("inventories.sackSel")
    val active = if (selected == "") null else tiles.firstOrNull { it.key == selected } ?: tiles.first()
    val jump = SackView.parseJump(state.text("inventories.sackJump"))?.takeIf {
        it.tile == active?.key && SackView.pulse(System.currentTimeMillis() - it.at) > 0f
    }
    val cols = ((ctx.width + 8) / 210).coerceIn(1, 3)
    val width = (ctx.width + 8) / cols - 8
    for (start in tiles.indices step cols) {
        val end = min(start + cols, tiles.size)
        grid(Track.repeat(cols), gap = 8) {
            for (index in start until end) {
                val sack = tiles[index]
                val on = sack === active
                flash(if (on) jump?.at else null, Tokens.Radius.TILE) {
                    tile(
                        sack.color, icon("box"), sack.name, coins(sack.value),
                        subDot = if (sack.soul) Tokens.Tint.CYAN else 0,
                        compact = true, selected = on, arrow = false,
                        onClick = {
                            state.set("inventories.sackSel", if (on) "" else sack.key)
                            state.set("inventories.sackJump", "")
                            ctx.refresh()
                        },
                    ) {
                        row(gap = 5) {
                            stack(sack)?.takeUnless { it.isEmpty }?.let { itemIcon(it, 16) }
                            text(sack.sub, Tokens.Type.DETAIL, Tokens.Text.SECONDARY).grow()
                            if (sack.full > 0) chip("${sack.full} FULL", Tokens.Tint.AMBER)
                        }
                        val n = min(sack.rows.size, ((width - 54) / 54).coerceIn(1, 4))
                        row(gap = 5) {
                            if (n == 0) text("Empty", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                            for (i in 0 until n) {
                                val item = sack.rows[i]
                                row(gap = 2) {
                                    sackIcon(item.id)
                                    text(Format.short(item.count), Tokens.Type.SMALL).shrinks()
                                }.tooltip(rowTip(item, sack)).shrinks()
                            }
                            if (sack.rows.size > n) text("+${sack.rows.size - n}", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                        }
                    }.fixedHeight(AUTO).pad(10).tooltip {
                        title(sack.name)
                        if (sack.sub.isNotEmpty()) line(sack.sub)
                        line("${coins(sack.value)} coins", Tokens.Tint.AMBER)
                        if (sack.soul) line("Includes newer counts from your sack menus", Tokens.Tint.CYAN)
                    }
                }.key(sack.key)
            }
        }.key("sackGroup:$start")
        if (active != null && (start until end).any { tiles[it] === active }) sackDrawer(active, jump)
    }
}

private fun KitBuilder.sackDrawer(sack: SackView.Tile, jump: SackView.Jump?) {
    profileCard(sack.name) {
        val cap = sack.owned?.capacity ?: 0L
        val gems = sack.gems
        val info = buildString {
            if (sack.owned != null && cap > 0) {
                append("holds ${Format.num(cap)} of each")
                if (sack.owned.copies > 1) append(" (${sack.owned.copies} sacks summed)")
                append(" · ")
            }
            val n = gems?.size ?: sack.rows.size
            append("$n ${if (gems != null) "gemstone" else "item"}${if (n == 1) "" else "s"} · ")
            append(if (sack.value > 0) "${coins(sack.value)} coins" else "—")
        }
        text(info, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
        if (sack.rows.isEmpty()) text("Nothing stored in this sack.", color = Tokens.Text.SECONDARY)
        if (!gems.isNullOrEmpty()) text("Stored in Rough equivalents", Tokens.Type.LABEL)
        for (gem in gems.orEmpty()) {
            val target = jump?.takeIf { j -> gem.tiers.any { it.row.id == j.row } }
            flash(target?.at, Tokens.Radius.ROW) {
                column {
                    listRow(gem.name, leading = { sackIcon(gem.tiers.last().row.id) }, trailing = {
                        sackAmount(gem.roughEq, gem.value, gem.full, gem.soul)
                    }).tooltip {
                        title("${gem.name} Gemstones")
                        for (line in SackView.gemStored(gem)) line(McFormat.strip(line))
                        itemValue(gem.value, sack.name, gem.soul)
                    }
                    flow(gap = 10) {
                        for (tier in gem.tiers) {
                            text("${tier.label} ${Format.num(tier.row.count)}", Tokens.Type.DETAIL,
                                if (tier.row.soul) Tokens.Tint.CYAN else Tokens.Text.SECONDARY).tooltip(rowTip(tier.row, sack))
                        }
                    }.pad(12, 0, 12, 4)
                }
            }.key("gem:${gem.type}")
        }
        for (item in sack.loose) {
            flash(jump?.takeIf { it.row == item.id }?.at, Tokens.Radius.ROW) {
                listRow(item.name, leading = { sackIcon(item.id) }, trailing = {
                    sackAmount(item.count, item.value, item.full, item.soul, item.fraction.takeIf { item.cap > 0 })
                }, wrap = true).tooltip(rowTip(item, sack))
            }.key(item.id)
        }
    }
}

private fun KitBuilder.sackIcon(id: String) {
    val stack = try { ItemIcons.icon(id) } catch (_: LinkageError) { null }
    if (stack != null) itemIcon(stack, 16) else icon(icon("gem"), 16, Tokens.Text.SECONDARY)
}

private fun KitBuilder.sackAmount(count: Long, value: Long, full: Boolean, soul: Boolean, fraction: Float? = null) {
    row(gap = 6) {
        if (soul) dot(Tokens.Tint.CYAN, pulse = false)
        text(Format.num(count), Tokens.Type.LABEL, when {
            full -> Tokens.Tint.AMBER
            soul -> Tokens.Tint.CYAN
            else -> Tokens.Text.PRIMARY
        })
        if (fraction != null) progressBar(fraction, tint = if (full) Tokens.Tint.AMBER else Tokens.Tint.CYAN, thickness = 3).fixedWidth(34)
        text(if (value > 0 || count == 0L) coins(value) else "—", Tokens.Type.DETAIL, Tokens.Tint.AMBER)
    }
}

private fun rowTip(item: SackView.Row, sack: SackView.Tile) = kitTooltip {
    title(item.name)
    line("Stored: ${Format.num(item.count)}" + if (item.cap > 0) " / ${Format.num(item.cap)}" else "")
    if (item.price > 0) line("Each: ${coins(item.price)} coins")
    itemValue(item.value, sack.owned?.name ?: "Not in a known sack", item.soul, item.price > 0)
}

private fun TooltipBuilder.itemValue(value: Long, sack: String, soul: Boolean, known: Boolean = value > 0) {
    line(if (known) "Value: ${coins(value)} coins" else "No price known", Tokens.Tint.AMBER)
    line(sack)
    if (soul) line("Read from your sack menu, newer than Hypixel's", Tokens.Tint.CYAN)
}

private fun coins(v: Long): String = if (v >= 10_000) Format.short(v) else Format.num(v)
