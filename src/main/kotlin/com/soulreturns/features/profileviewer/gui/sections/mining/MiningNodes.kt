package com.soulreturns.features.profileviewer.gui.sections.mining

import com.soulreturns.data.hypixel.HotmProgress
import com.soulreturns.data.hypixel.HotmTree
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

private const val SLOT = 24
private const val GAP = 6
private const val PITCH = SLOT + GAP

internal fun KitBuilder.hotmLayout(tree: HotmTree, progress: HotmProgress, width: Int, summary: KitBuilder.() -> Unit) {
    val columns = 1 + (tree.nodes.maxOfOrNull { it.col } ?: 1)
    val gridWidth = columns * PITCH - GAP
    val gridHeight = tree.maxTier * PITCH - GAP
    val cells = tree.nodes.associateBy { (tree.maxTier - it.tier) * columns + it.col }
    fun KitBuilder.perks() {
        stack {
            custom(gridWidth, gridHeight, Redraw.ON_CHANGE) { d, n ->
                for (child in tree.nodes) {
                    val parent = child.requires?.let(tree::node) ?: continue
                    val color = if (progress.edgeOn(child)) Tokens.Tint.GREEN else d.theme.surfaceControlHover
                    val x = n.x + minOf(child.col, parent.col) * PITCH
                    val y = n.y + (tree.maxTier - maxOf(child.tier, parent.tier)) * PITCH
                    if (child.tier == parent.tier) {
                        val end = n.x + maxOf(child.col, parent.col) * PITCH
                        d.panel(x + SLOT, y + SLOT / 2 - 1, end, y + SLOT / 2 + 1, 0f, color)
                    } else {
                        val end = n.y + (tree.maxTier - minOf(child.tier, parent.tier)) * PITCH
                        d.panel(x + SLOT / 2 - 1, y + SLOT, x + SLOT / 2 + 1, end, 0f, color)
                    }
                }
            }
            grid(Track.repeat(columns, Track.px(SLOT)), gap = GAP) {
                for (tier in tree.maxTier downTo 1) {
                    val tint = when {
                        tier <= progress.tier -> Tokens.Tint.GREEN
                        tier == progress.tier + 1 -> Tokens.Tint.AMBER
                        else -> Tokens.Text.FAINT
                    }
                    center { text(tier.toString(), Tokens.Type.TOOL_TITLE, tint) }
                        .sized(SLOT, SLOT).tooltip(HotmLore.tierTip(tree, progress, tier).joinToString("\n"))
                    for (col in 1 until columns) {
                        val def = cells[(tree.maxTier - tier) * columns + col]
                        if (def == null) {
                            spacer(0f).sized(SLOT, SLOT)
                            continue
                        }
                        val state = progress.node(def)
                        val spec = HotmLore.item(tree, progress, state)
                        stack {
                            itemSlot(HotmItems.stack(spec), SLOT).selected = state.selected
                            // Keep locked perks hoverable: their lore explains the requirement.
                            if (state.disabled || !state.open) custom(SLOT, SLOT, Redraw.ON_CHANGE) { d, n ->
                                d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 4f, if (state.disabled) 0x99222222.toInt() else 0xAA111216.toInt())
                            }
                        }.key(def.id)
                    }
                }
            }
        }.sized(gridWidth, gridHeight)
    }
    if (width >= gridWidth + 16 + 300) {
        row(gap = 16, align = Align.START) {
            perks()
            column(gap = 6, block = summary).grow().shrinks()
        }
    } else {
        perks()
        column(gap = 6, block = summary)
    }
}

private val legend = listOf(
    HotmLore.Spec("§aMaxed", emptyList(), HotmLore.DIAMOND) to "Maxed",
    HotmLore.Spec("§eLeveling", emptyList(), HotmLore.EMERALD) to "Leveling",
    HotmLore.Spec("§cNot unlocked", emptyList(), HotmLore.COAL) to "Not unlocked",
    HotmLore.Spec("§aAbility", emptyList(), HotmLore.EMERALD_BLOCK) to "Ability",
)

internal fun KitBuilder.hotmLegend() {
    flow(gap = 10, rowGap = 4) {
        for ((spec, label) in legend) row(gap = 4) {
            itemSlot(HotmItems.stack(spec), 18)
            text(label, Tokens.Type.SMALL)
        }
    }
}
