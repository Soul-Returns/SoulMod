package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.TickerLine
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.iconSquare
import com.soulreturns.soulkit.ui.rankRow
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.ticker
import com.soulreturns.soulkit.ui.tipTicker
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.world.item.component.ResolvableProfile

/** The live demos' last clicked square and ticker clicks (gallery only). */
private val squareClicked = state("nothing yet")
private val tickerClicks = state(0)

private val SQUARES = listOf("skull" to "Dungeons", "pick" to "Mining", "leaf" to "Foraging", "fish" to "Fishing", "sword" to "Combat", "chest" to "Inventory & Items", "sun" to "Everyday")

private val ONE = listOf(TickerLine("Ghost Vision", ": see the invisible ghosts in The Mist as a glowing model"))
private val TWO = ONE + TickerLine("Dark Mist", ": the bright floor of The Mist turns black")
private val THREE = TWO + TickerLine("4 fixes", ": the scoreboard keeps its lines after a server switch, and more")
private val GALLERY_TIPS = listOf(
    "Use Tab to move through controls and Enter to activate the focused control.",
    "Use the filter in the gallery sidebar to jump to a component.",
    "Try Reduce motion in the header to stop automatic rotation. You can still browse the tips yourself.",
)

/** Board names looked up by name (default skins offline). */
private val BOARD = listOf("Kibo_" to 1_200_000L, "Notch" to 742_300L, "Lumiya" to 610_400L, "jeb_" to 288_000L, "Tarnished" to 96_500L)
private val BOARD_FACES: List<ResolvableProfile> by lazy { BOARD.map { ResolvableProfile.createUnresolved(it.first) } }

private fun KitBuilder.sampleSquare() = iconSquare(icon("pick"), "Mining") { }

private fun KitBuilder.sampleRank(highlight: Boolean = false, face: Boolean = true, tint: Int = Tokens.Tint.AMBER) =
    rankRow(0, 2, if (face) BOARD_FACES[1] else null, "You", 742_300L, 0.62f, highlight = highlight, tint = tint).fixedWidth(240)

/** Gallery pages: the dashboard's parts (icon square, rank row, ticker). */
internal val DASH_PARTS_PAGES: List<Page> = listOf(
    Page("iconsquare", "Icon square", "sword", "Structure") { _ ->
        statesRow(
            "iconSquare(icon(\"pick\"), \"Mining\") { … }.force(hover = true) / .force(focus = true) / .enabled(false)",
            "rest" to { sampleSquare() },
            "hover" to { sampleSquare().force(hover = true) },
            "focused" to { sampleSquare().force(focus = true) },
            "disabled" to { sampleSquare().enabled(false) },
        )
        section("Live: hover lifts and lights a square, Tab and arrows walk them, Enter runs one") {
            row(gap = 5) {
                for ((ic, name) in SQUARES) iconSquare(icon(ic), name) { squareClicked.value = name }.tooltip(name)
            }
            scope { text("Last run: " + squareClicked.value, Tokens.Type.DETAIL) }
        }
        section("Sizes: the icon scales with the square (15 px in 28)") {
            row(gap = 14) {
                specimen("iconSquare(…, size = 22)") { iconSquare(icon("leaf"), "Foraging", size = 22) { } }
                specimen("iconSquare(…) · 28 px") { iconSquare(icon("leaf"), "Foraging") { } }
                specimen("iconSquare(…, size = 40)") { iconSquare(icon("leaf"), "Foraging", size = 40) { } }
            }
        }
    },
    Page("rankrow", "Rank row", "arrow_up", "Structure") { _ ->
        statesRow(
            "rankRow(index, rank, profile, name, total, fraction, highlight = …, tint = …)",
            "normal" to { sampleRank() },
            "highlight" to { sampleRank(highlight = true) },
            "no face, violet" to { sampleRank(face = false, tint = Tokens.Tint.VIOLET) },
            "highlight, green" to { sampleRank(highlight = true, tint = Tokens.Tint.GREEN) },
            perRow = 2,
        )
        section("A leaderboard: the bars grow in one after another (replay the entrance in the header)") {
            column(gap = 0) {
                val top = BOARD[0].second.toFloat()
                for ((i, entry) in BOARD.withIndex()) {
                    rankRow(i, i + 1, BOARD_FACES[i], entry.first, entry.second, entry.second / top, highlight = i == 1)
                }
            }.fixedWidth(320)
            text(
                "fraction is the bar's share of the row (0..1, e.g. total / leader's total); index only staggers the entrance " +
                    "(520 ms + 90 ms each, 800 ms long). Reduce motion shows the bars at once.",
                Tokens.Type.SMALL, wrap = true,
            ).fixedWidth(420)
        }
    },
    Page("ticker", "Ticker", "burst", "Feedback") { _ ->
        statesRow(
            "ticker(lines, turnMs = 4500) { … }.force(hover = true) / .force(focus = true)",
            "one line (still)" to { ticker(ONE) { }.fixedWidth(240) },
            "two lines" to { ticker(TWO) { }.fixedWidth(240) },
            "hover" to { ticker(TWO) { }.fixedWidth(240).force(hover = true) },
            "focused" to { ticker(TWO) { }.fixedWidth(240).force(focus = true) },
            perRow = 2,
        )
        section("News link · one action, whichever line is showing") {
            row(gap = 12) {
                chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
                ticker(THREE, turnMs = 2500) { tickerClicks.update { it + 1 } }.grow()
            }.fixedWidth(460)
            scope { text("Clicked ${tickerClicks.value} times", Tokens.Type.DETAIL) }
            text(
                "The next line rises in every 2.5 seconds. Hover, focus or reduced motion keeps the current line still.",
                Tokens.Type.SMALL, wrap = true,
            ).fixedWidth(460)
        }
        section("Manual tips · Previous and Next wrap around") {
            tipTicker(GALLERY_TIPS).fixedWidth(320)
        }
        section("Optional rotation · pause anytime") {
            tipTicker(GALLERY_TIPS, autoAdvanceMs = 4500).fixedWidth(400)
        }
    },
)
