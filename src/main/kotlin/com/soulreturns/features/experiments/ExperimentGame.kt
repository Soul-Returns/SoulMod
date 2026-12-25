package com.soulreturns.features.experiments

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.*

internal const val GAME_WIDTH = 544
internal const val TURN = 0xFF4ADE80.toInt()
internal const val RARE = 0xFFE879F9.toInt()
internal val CARD_TYPE = TypeStyle(9f, 600, 0f, false, 12f)
private const val WATCH = 0xFFFACC15.toInt()
private const val WAIT = Tokens.Tint.VIOLET

internal fun KitBuilder.experimentGame(view: ExperimentView, game: GameModel) {
    val pairs = if (game is SuperpairsModel) KnownPairs(game) else null
    column {
        if (game is SuperpairsModel) {
            // Reserve the warning's space. A reveal or a wrapping row of known pairs must not move any hit target.
            center {
                if (view.banner) {
                    val name = SuperpairsModel.cardLabel(checkNotNull(game.lastRare))
                    val info = if (game.rareSlots.all { it in game.matched }) "Matched!" else "Match it before your clicks run out."
                    box(Tokens.Radius.CONTROL, 0xFF240F2A.toInt(), RARE, gap = 8) {
                        dot(RARE)
                        text("Rare reward: $name", Tokens.Type.TOOL_TITLE, RARE).shrinks()
                        text(info, Tokens.Type.DETAIL)
                    }.padHV(12, 6).tooltip("Rare reward: $name. $info")
                }
            }.fixedHeight(38)
        }
        surface(gap = 12) {
            row(gap = 8) {
                text(ExpMenus.GAME_NAME.getValue(checkNotNull(view.menu.rec.game)), Tokens.Type.PAGE_TITLE)
                chip(view.menu.rec.tier.orEmpty(), if (game is SuperpairsModel) Tokens.State.DANGER else RARE)
                spacer()
                when (game) {
                    is ChronoModel -> value("Round", game.round.toString())
                    is UltraModel -> value("Round", game.round.toString())
                    is SuperpairsModel -> {
                        value("Clicks", game.remaining.toString(), if (game.remaining <= 3) Tokens.State.WARN else Tokens.Text.STRONG)
                        value("Timer", "${game.timer}s")
                    }
                }
            }.fixedHeight(28)
            phase(view, game, pairs)
            when (game) {
                is ChronoModel -> {
                    chronoBoard(view, game)
                    pattern(game, game.round, game.k, game.pending.size, game.phase == ChronoModel.Phase.DISPLAY)
                }
                is UltraModel -> {
                    ultraBoard(view, game)
                    pattern(game, game.round, game.k, game.pending.size, game.phase == UltraModel.Phase.DISPLAY)
                }
                is SuperpairsModel -> {
                    pairsBoard(view, game, checkNotNull(pairs))
                    known(game, pairs)
                }
            }
            row(gap = 10) {
                val hint = when {
                    view.needMeter -> "Open /rng → Experimentation Table once to enable rare-card warnings."
                    game is SuperpairsModel -> "Esc closes the game and opens Superpairs Rewards."
                    else -> "Esc closes the game and opens Experiment Over."
                }
                text(hint, Tokens.Type.DETAIL, wrap = true, maxLines = 2).grow()
                add(Button("Close · Esc", null, ButtonVariant.DEFAULT)).onPress { view.close() }
            }.fixedHeight(30)
        }.pad(16)
    }.fixedWidth(GAME_WIDTH).apply {
        if (game is SuperpairsModel) fixedHeight(view.minHeight - 24)
    }
}

private fun KitBuilder.value(label: String, value: String, color: Int = Tokens.Text.STRONG) {
    row(gap = 5) {
        text(label, Tokens.Type.DETAIL)
        text(value, Tokens.Type.TITLE, color)
    }
}

private fun KitBuilder.phase(view: ExperimentView, game: GameModel, pairs: KnownPairs?) {
    val off = game.off
    if (off != null) {
        phaseBox(view, Tokens.Text.DIM, "Solver off", "Lost track ($off). Clicks are no longer judged.")
        return
    }
    when (game) {
        is ChronoModel -> {
            val n = game.round
            if (game.phase == ChronoModel.Phase.DISPLAY) {
                val total = (ChronoModel.FIRST_NOTE + ChronoModel.NOTE_GAP * (n - 1) - 1) * 50f
                val sub = if (game.plings == 0) "Round $n: the pattern is about to play." else "Note ${game.plings} of $n · your turn starts on the last note."
                phaseBox(view, WATCH, "Watch", sub, { (it - game.roundAt) / total }) {
                    row(gap = 4) {
                        val start = (game.plings - 15).coerceAtLeast(0)
                        for (i in start until minOf(start + 15, n)) {
                            val color = game.notes.getOrNull(i)?.let { game.dye(it) } ?: if (i < game.plings) WATCH else Tokens.Surface.CONTROL_HOVER
                            dot(color, pulse = false)
                        }
                    }
                }
            } else {
                val clock = game.clockAt != null
                val next = "${game.next() ?: "?"}" + if (!clock) " · answers count already" else ""
                val sub = turnText(game.k, game.pending.size, n, next)
                phaseBox(view, TURN, "Your turn", sub, { timer(game.timer, game.timerAt, game.timerMax, it, clock) }) {
                    timerLabel(view, clock)
                }
            }
        }
        is UltraModel -> {
            val n = game.round
            if (game.phase == UltraModel.Phase.DISPLAY) {
                val total = (UltraModel.SHOW_BASE + UltraModel.SHOW_STEP * (n - 1).coerceAtLeast(0)) * 50f
                val sub = "$n number${if (n == 1) "" else "s"} · your turn starts when they hide."
                phaseBox(view, WATCH, "Memorize", sub, { game.hideEta(it) / total }) { hideLabel(view) }
            } else {
                val sub = turnText(game.k, game.pending.size, n, "${game.k + game.pending.size + 1}")
                phaseBox(view, TURN, "Your turn", sub, { timer(game.timer, game.timerAt, game.timerMax, it) }) { timerLabel(view) }
            }
        }
        is SuperpairsModel -> when {
            game.final -> phaseBox(view, WAIT, "Board revealed", "Every card is face-up. Click any card for your rewards.")
            game.ending -> phaseBox(view, WAIT, "Out of clicks", "Click any card to reveal the whole board.")
            game.state == SuperpairsModel.State.MISMATCH -> {
                phaseBox(view, WAIT, "No match", "Both are remembered. Wait for them to hide or click to hide them now for free.",
                    { 1f - (it - game.mmAt).toFloat() / SuperpairsModel.HIDE_MS }) { hideLabel(view) }
            }
            game.state == SuperpairsModel.State.INSTANT -> phaseBox(view, TURN, "Instant Find", "The next card is revealed together with its pair.")
            game.state == SuperpairsModel.State.FIRST -> {
                val name = game.open?.let { game.mem[it]?.item }?.let(SuperpairsModel::cardLabel) ?: "?"
                val tip = if (pairs?.partner != null) "Its partner is ringed." else "Partner not seen yet. Try any unknown card."
                phaseBox(view, TURN, "Find its match", "Open: $name · $tip")
            }
            else -> {
                val n = checkNotNull(pairs).cards.size
                val tip = if (n == 0) "Pick any hidden card. Soul remembers every face it sees." else "$n known pair${if (n == 1) "" else "s"} marked with letters · any card is fine."
                phaseBox(view, TURN, "Pick a card", tip)
            }
        }
    }
}

private fun turnText(confirmed: Int, pending: Int, total: Int, next: String): String {
    val sent = if (pending > 0) " · $pending sent" else ""
    val tip = if (confirmed + pending >= total) "all sent, waiting for Hypixel" else "next $next"
    return "$confirmed of $total confirmed$sent · $tip"
}

private fun timer(value: Int?, at: Long, max: Int, now: Long, active: Boolean = true): Float =
    if (active && max > 0) ((value ?: 0) - (now - at) / 1000f) / max else 1f

private fun KitBuilder.timerLabel(view: ExperimentView, active: Boolean = true) {
    scope {
        val secs = view.clock.value
        val tint = if (!active) Tokens.Text.DIM else if (secs <= 2) Tokens.State.DANGER else Tokens.Text.STRONG
        value(if (active) "Timer" else "Clock follows", "${secs}s", tint)
    }
}

private fun KitBuilder.hideLabel(view: ExperimentView) {
    scope {
        val t = view.clock.value
        value("Hide in", "${t / 10}.${t % 10}s")
    }
}

private fun KitBuilder.phaseBox(
    view: ExperimentView,
    tint: Int,
    title: String,
    sub: String,
    progress: ((Long) -> Float)? = null,
    right: (KitBuilder.() -> Unit)? = null,
) {
    add(PhaseBox(view, tint, progress)) {
        row(gap = 8) {
            text(title, Tokens.Type.PAGE_TITLE, tint)
            spacer()
            right?.invoke(this)
        }
        val reason = view.blocked
        if (reason != null) row(gap = 6) {
            icon(KitIcons["close"], 13, Tokens.State.DANGER)
            text("Blocked · ${reason.text}", Tokens.Type.BODY, 0xFFFFAAAA.toInt(), wrap = true, maxLines = 2).grow()
        } else text(sub, Tokens.Type.BODY, wrap = true, maxLines = 2)
    }.fixedHeight(72).pad(14, 6, 12, 8)
}

/** The progress edge follows server time exactly, without tweening the transition to input. */
private class PhaseBox(val view: ExperimentView, val tint: Int, val progress: ((Long) -> Float)?) : Flex(false, 2) {
    override fun dynamic(now: Long) = progress != null || view.flash() > 0f

    override fun drawSelf(d: KitDraw) {
        val edge = view.flash()
        val ring = if (edge > 0f) wash(Tokens.State.DANGER, (255 * edge).toInt()) else wash(tint, 76)
        d.panel(x, y, x + w, y + h, radius, wash(tint, 26), ring, if (edge > 0f) 2f else 1f)
        SoulPanel.slice(d.g, x, y, x + w, y + h, radius, x, y, x + 4, y + h, d.color(tint), d.scissor)
        val fraction = progress?.invoke(view.now)?.coerceIn(0f, 1f) ?: return
        SoulPanel.slice(d.g, x, y, x + w, y + h, radius, x + 4, y + h - 3, x + w, y + h, d.color(Tokens.Surface.CONTROL), d.scissor)
        SoulPanel.slice(d.g, x, y, x + w, y + h, radius, x + 4, y + h - 3, x + 4 + ((w - 4) * fraction).toInt(), y + h, d.color(tint), d.scissor)
    }
}

internal fun ExperimentView.flash(): Float = blocked?.let { (1f - (now - it.at) / 180f).coerceIn(0f, 1f) } ?: 0f

private fun KitBuilder.pattern(game: GameModel, n: Int, confirmed: Int, pending: Int, display: Boolean) {
    row(gap = 8) {
        caption("Pattern", Tokens.Text.DIM)
        val side = minOf(18, 320 / n.coerceAtLeast(1) - 2).coerceAtLeast(6)
        row(gap = 2) {
            for (i in 0 until n) {
                val note = (game as? ChronoModel)?.expected(i)
                val live = game is ChronoModel && display && note != null && i == game.notes.lastIndex && game.litColor(note)
                val color = if (game is ChronoModel) note?.let { game.dye(it) } else 0xFF59677C.toInt()
                val done = !display && i < confirmed
                val sent = !display && !done && i < confirmed + pending
                val next = game.off == null && !display && i == confirmed + pending
                val fill = when {
                    color == null -> 0
                    done -> wash(color, 0x50)
                    sent || (!display && !next) -> wash(color, 0x90)
                    else -> color
                }
                val ring = when {
                    next -> TURN
                    live -> Tokens.Text.STRONG
                    sent -> Tokens.Text.SECONDARY
                    color == null -> 0x40FFFFFF
                    else -> 0
                }
                box(Tokens.Radius.KBD, fill, ring) {
                    if (done) icon(KitIcons["check"], minOf(side, 11), TURN, 2.5f)
                    else if ((next || color == null || sent) && side >= if (i < 9 || sent) 9 else 13) {
                        val light = color != null && (((color shr 8) and 255) > 160 || (color and 0xFFFFFF) == 0xF9801D)
                        text(if (sent) "…" else (i + 1).toString(), CARD_TYPE, if (light && !sent) Tokens.Text.ON_BADGE else Tokens.Text.STRONG)
                    }
                }.sized(side, side).apply { justify = Justify.CENTER }
            }
        }
        spacer()
        val stats = when {
            !display -> "$confirmed confirmed" + if (pending > 0) " · $pending sent" else ""
            game is ChronoModel -> "${game.notes.size}/$n seen"
            else -> "$n to remember"
        }
        text(stats, Tokens.Type.DETAIL)
    }.fixedHeight(24)
}

internal fun wash(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha shl 24)
