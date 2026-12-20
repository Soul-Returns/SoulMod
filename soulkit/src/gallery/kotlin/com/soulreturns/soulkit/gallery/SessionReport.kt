package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TableColumn
import com.soulreturns.soulkit.ui.TableSort
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.dataSplit
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.itemGrid
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.mcText
import com.soulreturns.soulkit.ui.moved
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.rankRow
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sortableList
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.table
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.window
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile

private const val TRACK_LIMIT = 6
private val VIEWS = listOf("Report", "Tracker")
private val COLUMNS = listOf(
    TableColumn("Drop", minWidth = 144, sortable = true),
    TableColumn("Qty", Track.px(55), align = Align.END, sortable = true),
    TableColumn("Coins", Track.px(84), align = Align.END, sortable = true),
)

private class Gem(val name: String, val item: Item, val price: Long, val fine: Int, val flawed: Int)

private class Drop(gem: Gem, fine: Boolean) {
    val name = "${if (fine) "Fine" else "Flawed"} ${gem.name} Gemstone"
    val amount = if (fine) gem.fine else gem.flawed
    private val price = if (fine) gem.price else (gem.price + 40) / 80
    val value = price * amount
    val coins = KitNumbers.grouped(value)
    val calculation = "$amount × ${KitNumbers.grouped(price)} = §e$coins coins"
    val title = Component.literal(name).withStyle(if (fine) ChatFormatting.AQUA else ChatFormatting.GREEN, ChatFormatting.BOLD)
    val stack = ItemStack(gem.item, amount).also { it.set(DataComponents.ITEM_NAME, title) }
}

private val drops = run {
    val gems = listOf(
        Gem("Ruby", Items.DYE.red(), 24_350, 52, 64),
        Gem("Jade", Items.EMERALD, 26_740, 46, 59),
        Gem("Sapphire", Items.LAPIS_LAZULI, 25_400, 34, 61),
        Gem("Amber", Items.DYE.orange(), 21_150, 21, 42),
        Gem("Topaz", Items.GOLD_NUGGET, 28_200, 32, 37),
        Gem("Jasper", Items.DYE.pink(), 54_600, 8, 5),
        Gem("Amethyst", Items.AMETHYST_SHARD, 23_800, 24, 45),
        Gem("Opal", Items.QUARTZ, 37_900, 7, 19),
        Gem("Peridot", Items.DYE.lime(), 32_200, 18, 23),
        Gem("Aquamarine", Items.DIAMOND, 29_100, 10, 9),
    )
    buildList {
        for (gem in gems) add(Drop(gem, fine = true))
        for (gem in gems) add(Drop(gem, fine = false))
    }
}
private val stacks = drops.map { it.stack }
private val party = listOf(
    "Thistle" to 8_927_500L,
    "SoulReturns" to drops.sumOf { it.value },
    "MeadowFox" to 5_423_200L,
    "Quarry" to 3_814_900L,
    "Nox" to 2_286_500L,
).sortedByDescending { it.second }
private val faces = party.map { ResolvableProfile.createUnresolved(it.first) }

private class DropOrder(val sort: TableSort) {
    val rows: List<Drop>

    init {
        val comparator = when (sort.column) {
            0 -> compareBy(Drop::name)
            1 -> compareBy(Drop::amount)
            else -> compareBy(Drop::value)
        }
        rows = drops.sortedWith(if (sort.ascending) comparator else comparator.reversed())
    }
}

private val view = state(0)
private val paneWidth = state(331)
private val filter = state("")
private val order = state(DropOrder(TableSort(2, false)))
private val selected = state(drops.first())
private val tracked = state(drops.take(4))

internal fun KitBuilder.sessionReport() {
    grid(Track.repeat(1)) {
        window(
            title = "Mining session", icon = icon("pick"), scrolls = false,
            actions = {
                row(gap = 14) {
                    text("Crystal Hollows · 42m 18s", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                    scope { segmented(VIEWS, view.value, "Mining session view") { view.value = it } }
                }
            },
        ) {
            scope {
                val editing = view.value == 1
                dataSplit(
                    "Resize drops pane", paneWidth.value, minFirst = 302, maxFirst = 350,
                    onResize = { paneWidth.value = it },
                    first = { if (editing) trackerOrder() else ledger() },
                    second = {
                        if (editing) inventory() else earnings()
                        spacer()
                        scope {
                            val drop = selected.value
                            // A filter can hide the selection temporarily. Only an explicit pick replaces it.
                            val active = if (editing) drop else {
                                val sorted = order.value.rows
                                filter.select { input ->
                                    val q = input.trim()
                                    if (drop.name.contains(q, ignoreCase = true)) drop
                                    else sorted.firstOrNull { it.name.contains(q, ignoreCase = true) }
                                }
                            }
                            if (active != null) dropDetails(active)
                        }
                    },
                ).grow()
            }.grow()
        }.fixedHeight(396)
    }.limits(maxW = 612)
}

private fun KitBuilder.ledger() {
    scope(gap = 8) {
        val sorted = order.value
        val rows = filter.select { input ->
            val q = input.trim()
            if (q.isEmpty()) sorted.rows else sorted.rows.filter { it.name.contains(q, ignoreCase = true) }
        }
        row(gap = 7) {
            text("Your drops", Tokens.Type.TITLE)
            text(rows.size.toString(), color = Tokens.Text.SECONDARY)
            spacer()
            textField(filter, "Filter drops", icon("search")).fixedWidth(151).label("Filter drops")
        }.fixedHeight(30)
        scope {
            val index = rows.indexOf(selected.value)
            table(
                COLUMNS, rows.size, key = { rows[it].name }, rowHeight = 32,
                sort = sorted.sort, onSort = { order.value = DropOrder(it) },
                selected = if (index < 0 && rows.isNotEmpty()) 0 else index,
                onRowClick = { selected.value = rows[it] },
                empty = {
                    column(gap = 9, align = Align.CENTER) {
                        icon(icon("search"), 22, Tokens.Text.SECONDARY)
                        text("No matching drops", Tokens.Type.TITLE)
                        button("Clear filter") { filter.value = "" }
                    }
                },
            ) { row, col ->
                val drop = rows[row]
                when (col) {
                    0 -> row(gap = 8) {
                        itemIcon(drop.stack, 18)
                        text(drop.name)
                    }
                    1 -> text(drop.amount.toString(), color = Tokens.Text.SECONDARY)
                    else -> text(drop.coins, color = Tokens.Text.STRONG)
                }
            }.grow().label("Collected drops")
        }.grow()
    }.grow()
}

private fun KitBuilder.earnings() {
    column(gap = 7) {
        row {
            text("Party earnings", Tokens.Type.TITLE)
            spacer()
            faceStack(faces, size = 18, overlap = 5)
        }.fixedHeight(30)
        for ((i, player) in party.withIndex()) {
            val (name, coins) = player
            rankRow(
                i, i + 1, faces[i], name, coins, coins.toFloat() / party.first().second,
                highlight = name == "SoulReturns", format = KitNumbers::grouped,
            )
        }
    }.limits(minW = 184)
}

private fun KitBuilder.trackerOrder() {
    scope(gap = 8) {
        val items = tracked.value
        row(gap = 7) {
            text("Tracker order", Tokens.Type.TITLE)
            text("${items.size} / $TRACK_LIMIT", color = Tokens.Text.SECONDARY)
        }.fixedHeight(26)
        if (items.isEmpty()) {
            center {
                column(gap = 6, align = Align.CENTER) {
                    icon(icon("pin"), 22)
                    text("No tracked drops", Tokens.Type.TITLE)
                    text("Select a drop and turn on Show on tracker.", color = Tokens.Text.SECONDARY)
                }
            }.grow()
        } else {
            sortableList(
                items, "Tracker order", height = 38, key = Drop::name, itemLabel = Drop::name,
                onMove = { from, to -> tracked.value = items.moved(from, to) },
            ) { drop ->
                itemIcon(drop.stack, 18)
                text(drop.name)
            }
            spacer()
        }
        text("Drag a handle or use the arrows to move a drop.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
    }.grow()
}

private fun KitBuilder.inventory() {
    column(gap = 8) {
        text("Collected drops", Tokens.Type.TITLE).fixedHeight(26)
        scope {
            val marked = tracked.value
            itemGrid(
                stacks, columns = 5, slotSize = 32, gap = 6,
                selectedIndex = drops.indexOf(selected.value),
                markOf = { if (drops[it] in marked) Tokens.Tint.GREEN else 0 },
            ) { selected.value = drops[it] }.alignSelf(Align.CENTER).label("Choose a drop")
        }
        text("Select a stack to change tracking.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
    }
}

private fun KitBuilder.dropDetails(drop: Drop) {
    surface(SurfaceStyle.TILE, gap = 7) {
        row(gap = 9) {
            itemIcon(drop.stack, 24)
            column(gap = 2) {
                mcText(drop.title, Tokens.Type.DETAIL)
                mcText(drop.calculation, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            }.grow()
        }
        separator()
        row {
            val items = tracked.value
            val checked = drop in items
            val limited = !checked && items.size == TRACK_LIMIT
            if (limited) text("Untrack a drop to add this", Tokens.Type.DETAIL, Tokens.Tint.AMBER).grow()
            else text("Show on tracker", Tokens.Type.DETAIL, Tokens.Text.BODY).grow()
            toggle(checked, "Track ${drop.name}") { on ->
                tracked.value = if (on) items + drop else items - drop
            }.enabled(!limited)
        }.fixedHeight(20)
    }.pad(11)
}
