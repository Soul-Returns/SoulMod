package com.soulreturns.features.experiments

import com.soulreturns.features.experiments.ExpMenus.Kind
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.TextColor

internal fun KitBuilder.experimentMenu(view: ExperimentView) {
    val menu = view.menu
    surface(gap = 14) {
        when (menu.kind) {
            Kind.TABLE -> table(view, checkNotNull(menu.table()))
            Kind.STAKES -> stakes(view, checkNotNull(menu.stakes()))
            Kind.OVER -> {
                val result = checkNotNull(menu.over())
                results(view, result.slot, result.game, result.reason, result.rewards, result.decline) {
                    stat("Stakes", result.stakes)
                    result.chain?.let { stat(it.substringBefore(':'), it.substringAfter(':').trim()) }
                }
            }
            Kind.REWARDS -> {
                val result = checkNotNull(menu.rewards())
                results(view, result.slot, "sp", "Experiment over", result.rewards, null) {
                    stat("Stakes", result.stakes)
                    stat("Clicks used", result.used)
                    stat("Pairs found", result.pairs)
                }
            }
            else -> error("Not an experiment menu: ${menu.kind}")
        }
    }.pad(18).fixedWidth(view.minWidth - 24)
}

private fun KitBuilder.slotAction(
    view: ExperimentView,
    slot: Int,
    practice: Boolean = false,
    content: KitBuilder.() -> Node,
): Stack {
    val id = view.pressKey(slot, practice)
    return stack {
        val control = content().onPress(allowRight = practice) { view.menuPress(slot, practice) }
        scope {
            if (view.pressed.value == id) box(control.radius, 0x30FFFFFF) {}.grow()
        }
    }.key(id)
}

private fun KitBuilder.action(
    view: ExperimentView,
    slot: Int,
    title: String,
    primary: Boolean = false,
    practice: Boolean = false,
    icon: String? = null,
): Stack = slotAction(view, slot, practice) {
    val variant = if (primary) ButtonVariant.ACCENT else ButtonVariant.DEFAULT
    add(Button(title, icon?.let { KitIcons[it] }, variant)).apply { wrap = true }
}

private fun KitBuilder.table(view: ExperimentView, table: ExpMenus.Table) {
    row(gap = 10) {
        icon(KitIcons["flask"], 20, Tokens.Tint.VIOLET)
        text("Experimentation Table", Tokens.Type.PAGE_TITLE)
        spacer()
        table.close?.let { action(view, it, "Close", icon = "close") }
    }
    grid(Track.repeat(3), gap = 12) {
        addon(view, "chrono", table.chrono)
        gameCard(view, "sp", table.sp.slot) {
            val sp = table.sp
            row(gap = 5) {
                repeat(sp.max) { dot(if (it < (sp.charges ?: 0)) Tokens.Tint.PINK else Tokens.Text.FAINT, pulse = false) }
                text("${sp.charges ?: "?"}/${sp.max} charges", Tokens.Type.BODY)
            }
            if (sp.next.isNotEmpty()) text("Next charge in ${sp.next}", Tokens.Type.DETAIL)
            text("Match pairs to earn Enchanting XP and enchanted books every day.", wrap = true)
            spacer()
            play(view, sp.slot, sp.status)
        }
        addon(view, "ultra", table.ultra)
    }
    table.renew?.let { renew ->
        box(Tokens.Radius.TILE, Tokens.Surface.TILE, Tokens.Border.TILE, gap = 10) {
            itemIcon(view.stacks[renew.slot], 28)
            column(gap = 2) {
                text("Renew Experiments", Tokens.Type.TOOL_TITLE, Tokens.Tint.GREEN)
                text("Buy one more charge · ${renew.renewed}/3 renewed today", Tokens.Type.DETAIL)
            }.grow()
            column(gap = 2, align = Align.END) {
                caption("Costs", Tokens.Text.DIM)
                text(listOfNotNull(renew.levels, renew.bits).joinToString(" · "), Tokens.Type.BODY, Tokens.Tint.CYAN)
            }
            action(view, renew.slot, "Purchase", primary = true)
        }.pad(12)
    }
    if (table.rng != null || table.bottles != null) row(gap = 12) {
        table.rng?.let { rng ->
            slotAction(view, rng.slot) {
                box(Tokens.Radius.CONTROL, Tokens.Surface.CONTROL, hoverFill = Tokens.Surface.CONTROL_HOVER, gap = 8) {
                    text("RNG Meter", Tokens.Type.TOOL_TITLE, Tokens.Tint.PINK)
                    if (rng.drop.isNotEmpty()) text(rng.drop, Tokens.Type.BODY, Tokens.Tint.GREEN)
                    progressBar((rng.pct.toFloatOrNull() ?: 0f) / 100f, tint = Tokens.Tint.PINK, thickness = 5).grow()
                    if (rng.pct.isNotEmpty()) text("${rng.pct}% · ${rng.amount}", Tokens.Type.DETAIL)
                    icon(KitIcons["right"], 13)
                }.padHV(12, 9).label("RNG Meter, ${rng.drop}, ${rng.pct}%")
            }.grow()
        }
        table.bottles?.let { action(view, it, "Experience Bottles", icon = "flask") }
    }
}

private fun KitBuilder.gameCard(view: ExperimentView, game: String, slot: Int, body: KitBuilder.() -> Unit) {
    box(Tokens.Radius.TILE, Tokens.Surface.TILE, Tokens.Border.TILE, Tokens.Surface.TILE_HOVER, Tokens.Border.TILE_HOVER,
        horizontal = false, gap = 8) {
        row(gap = 9) {
            itemIcon(view.stacks[slot], 28)
            column(gap = 1) {
                text(ExpMenus.GAME_NAME.getValue(game), Tokens.Type.TITLE)
                text(if (game == "sp") "Main experiment" else "Add-on experiment", Tokens.Type.DETAIL)
            }.grow()
        }
        body()
    }.pad(12).limits(minH = 190)
}

private fun KitBuilder.addon(view: ExperimentView, game: String, addon: ExpMenus.Addon) {
    gameCard(view, game, addon.slot) {
        if (addon.done) chip("Completed · +${addon.bonus} clicks", Tokens.State.OK).alignSelf(Align.START)
        else chip("Pending", Tokens.Text.DIM).alignSelf(Align.START)
        val rule = if (game == "chrono") "Repeat the musical pattern to build a chain." else "When the numbers disappear, click them in order."
        text("$rule Earn extra Enchanting XP and Superpairs clicks.", wrap = true)
        spacer()
        row(gap = 6) {
            play(view, addon.slot, addon.status).grow()
            if (addon.practice && addon.status != PLAY) action(view, addon.slot, "Practice", practice = true)
        }
    }
}

private const val PLAY = "Click to play!"

private fun KitBuilder.play(view: ExperimentView, slot: Int, status: String): Stack {
    val title = if (status == PLAY) "Play" else status.removeSuffix("!").ifBlank { "Play" }
    return action(view, slot, title, primary = status == PLAY)
}

private fun KitBuilder.stakes(view: ExperimentView, stakes: ExpMenus.Stakes) {
    row(gap = 10) {
        text(ExpMenus.GAME_NAME.getValue(stakes.game), Tokens.Type.PAGE_TITLE)
        chip("Stakes", Tokens.Tint.VIOLET)
    }
    val captured = if (stakes.game == "sp") "Transcendent" else "Metaphysical"
    scroll {
        column(gap = 6) {
            for (tier in stakes.tiers) slotAction(view, tier.slot) {
                val tint = ChatFormatting.getByCode(tier.color)?.let { TextColor.fromLegacyFormat(it)?.value } ?: Tokens.Text.PRIMARY
                val facts = when (stakes.game) {
                    "chrono" -> "${tier.colors ?: "?"} colors · ${tier.xp ?: "?"} XP per note in your longest chain"
                    "ultra" -> "Grid ${tier.grid ?: "?"} · ${tier.xp ?: "?"} XP per number in your highest series"
                    else -> "Grid ${tier.grid ?: "?"} · ${tier.clicks ?: "?"} clicks (${tier.clickParts.joinToString(" ")})"
                }
                val details = if (stakes.game == "sp") {
                    tier.pairs.take(3).joinToString(" · ") + if (tier.pairs.size > 3) " · +${tier.pairs.size - 3} more" else ""
                } else "Superpairs clicks: ${tier.rewards.joinToString(" · ")}"
                val req = "Enchanting ${tier.requires?.removePrefix("Enchanting ") ?: "?"}" + (tier.cost?.let { " · $it XP Levels" } ?: "")
                val status = if (tier.playable) "Play ›" else tier.status
                box(Tokens.Radius.TILE, if (tier.playable) Tokens.Surface.TILE else Tokens.Surface.FIELD,
                    Tokens.Border.TILE, hoverFill = Tokens.Surface.TILE_HOVER, gap = 10) {
                    itemIcon(view.stacks[tier.slot], 26)
                    column(gap = 3) {
                        text(tier.tier, Tokens.Type.TOOL_TITLE, tint or 0xFF000000.toInt())
                        if (tier.tier != captured) text("Vanilla board", Tokens.Type.DETAIL)
                    }.fixedWidth(112)
                    column(gap = 4) {
                        text(facts, Tokens.Type.BODY)
                        text(details, Tokens.Type.DETAIL)
                    }.grow()
                    column(gap = 4, align = Align.END) {
                        text(req, Tokens.Type.DETAIL)
                        text(status, Tokens.Type.TOOL_TITLE, if (tier.playable) Tokens.State.OK else Tokens.State.DANGER)
                    }.fixedWidth(168)
                }.padHV(12, 10).label("${tier.tier}, $req, $status").tooltip {
                    title(tier.item.plain)
                    for (detail in tier.item.plainLore) if (detail.isNotBlank()) line(detail)
                }
            }
        }.pad(4, 4, 12, 4)
    }.limits(maxH = 402)
    row(gap = 12) {
        stakes.back?.let { action(view, it, "Go Back", icon = "left") }
        spacer()
        stakes.close?.let { action(view, it, "Close", icon = "close") }
    }
}

private fun KitBuilder.results(
    view: ExperimentView,
    slot: Int,
    game: String,
    reason: String,
    rewards: List<String>,
    decline: Int?,
    stats: KitBuilder.() -> Unit,
) {
    row(gap = 10) {
        itemIcon(view.stacks[slot], 32)
        column(gap = 2) {
            text(ExpMenus.GAME_NAME.getValue(game), Tokens.Type.TITLE)
            text(reason, Tokens.Type.BODY, if (game == "sp") Tokens.Text.DIM else Tokens.State.DANGER)
        }.grow()
    }
    column(gap = 5, block = stats)
    surface(SurfaceStyle.TILE, gap = 6) {
        caption("Rewards", Tokens.Text.DIM)
        scroll {
            column(gap = 4) {
                for (line in rewards) {
                    val tint = when {
                        line.contains("Enchanting Exp") -> Tokens.Tint.CYAN
                        line.contains("click", ignoreCase = true) -> Tokens.Tint.PINK
                        else -> Tokens.Accent.LIGHT
                    }
                    text(line, Tokens.Type.BODY, tint, wrap = true)
                }
            }.pad(0, 0, 10, 0)
        }.limits(maxH = 120)
    }.pad(12)
    row(gap = 10) {
        action(view, slot, "Claim rewards", primary = true, icon = "check").grow()
        if (decline != null) slotAction(view, decline) {
            box(Tokens.Radius.CONTROL, 0x1FF87171, 0x66F87171, 0x38F87171) {
                text("Decline", Tokens.Type.TOOL_TITLE, Tokens.State.DANGER)
            }.padHV(16, 6).label("Decline rewards")
        }
    }
    if (decline != null) column(gap = 2) {
        text("Decline your rewards to play one more time today.", Tokens.Type.DETAIL)
        text("Subsequent attempts today will cost XP levels.", Tokens.Type.DETAIL, Tokens.State.WARN)
    }
}

private fun KitBuilder.stat(name: String, value: String) {
    row(gap = 12) {
        text(name, Tokens.Type.BODY, Tokens.Text.DIM).fixedWidth(115)
        text(value, Tokens.Type.BODY, Tokens.Text.PRIMARY).grow()
    }
}
