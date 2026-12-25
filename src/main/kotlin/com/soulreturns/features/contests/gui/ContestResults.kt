package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.gui.ContestsFormat as F
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.finishedPage(h: ContestsHost, v: ContestView) {
    val c = v.c
    val t = v.type
    val past = h.nav.page == N.PAST || h.nav.fromHistory
    if (v.canceled) {
        val by = c.canceledBy?.name?.let { " by $it" }.orEmpty()
        val reason = c.canceledReason?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        banner("Contest canceled", "Canceled$by at ${F.clock(c.canceledAt)}$reason\nNothing counts and there is no winner.", KitIcons["info"], Tokens.Tint.AMBER)
        if (v.ranked.any { it.units > 0 }) leaderboard(h, v, "Standings when it was canceled")
        return
    }

    surface(SurfaceStyle.TILE, gap = 12) {
        caption("Final standings · ${F.units(t, v.goal)} each")
        val winners = v.ranked.filter { it.rank == 1 }
        if (winners.isEmpty()) text("No winner", Tokens.Type.TITLE)
        for (winner in winners) {
            val score = F.metric(t, winner.total) + if (t.metric.format == "coins") " coins" else ""
            row(gap = 12) {
                socialFace(winner.uuid, winner.name, 32)
                text(winner.name + if (winner.shared) " shared first place" else " won", Tokens.Type.PAGE_TITLE, wrap = true).grow()
                if (h.mainW >= 520) text(score, Tokens.Type.TITLE, Tokens.Tint.AMBER)
            }
            if (h.mainW < 520) text(score, Tokens.Type.TITLE, Tokens.Tint.AMBER)
        }
        v.me?.let { me ->
            if (me.status == ContestView.DISQUALIFIED) text("You were disqualified.")
            else me.rank?.let { text("You finished ${F.ord(it)}${if (me.shared) " (shared)" else ""}.") }
        }
        val reason = when (c.endReason) {
            "all_finished" -> "Everyone reached ${F.units(t, v.goal)}."
            "ended_early" -> "The contest ended early."
            "deadline" -> "The deadline was reached."
            else -> ""
        }
        val date = c.endedAt?.let { F.date(it) + " · " }.orEmpty()
        val count = v.unconfirmed
        val checks = if (count > 0) " ${F.units(t, count)} not confirmed by Hypixel still count." else ""
        text("$date${F.clock(c.startedAt)}–${F.clock(c.endedAt)} · ${v.ranked.size} players. $reason Results were final at once.$checks", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
        button("Play again with the same people", variant = ButtonVariant.ACCENT) { playAgain(h, v) }
            .tooltip("Open a new contest with the same people, roles and rules.")
        if (!past) button("Open in History", variant = ButtonVariant.GHOST) { h.go(N.HISTORY) }
    }.pad(18)
    resultTies(v)
    val end = c.endedAt
    val late = v.snap.feed.asSequence().filter { it.kind == "run" && it.bool("late") == true }.maxByOrNull { it.at }
    if (end != null && late != null) {
        val who = if (late.player?.uuid?.let(v::isMe) == true) "Your" else F.possessive(late.player?.name ?: "A player")
        val rank = v.me?.rank?.let { " You're ${F.ord(it)} now." }.orEmpty()
        banner("Standings updated at ${F.clock(late.at)}", "$who ${t.unit.singular} ${late.int("n") ?: ""} finished before ${F.clock(end)} but arrived after the end because it was saved offline. It counts.$rank Everyone got this update.", KitIcons["info"], Tokens.Tint.GREEN)
    }
    leaderboard(h, v, "Final standings")
    if (v.snap.standings.isNotEmpty()) surface(SurfaceStyle.TILE, gap = 8) {
        caption("Per player · Select a player for every ${t.unit.singular}")
        for (r in v.snap.standings) {
            val details = buildList {
                r.dqReason?.takeIf { it.isNotBlank() }?.let { add(it) }
                add("${r.units}/${F.units(t, v.goal)}")
                add("Average ${F.metric(t, r.avg)}")
                add("Best ${F.metric(t, r.best.takeIf { r.units > 0 })}")
                if (t.runFields.duration) add("Median ${F.mmss(r.medianDurationMs)}")
                if (r.unpriced > 0) add(F.noPrice(r.unpriced))
            }
            val place = r.rank?.let(F::ord) ?: F.capitalize(r.status)
            listRow("$place · ${r.name}", details.joinToString(" · "), selected = v.isMe(r.uuid), wrap = true,
                leading = { socialFace(r.uuid, r.name) },
                trailing = { text(F.metric(t, r.total), Tokens.Type.TOOL_TITLE, Tokens.Tint.AMBER); icon(KitIcons["right"], 12) },
            ) { h.go(N.PLAYER, c.id, r.uuid, fromHistory = past) }.key(r.uuid)
        }
    }.pad(14)
}

private fun KitBuilder.resultTies(v: ContestView) {
    for ((total, group) in v.ranked.filter { it.units > 0 }.groupBy { it.total }) {
        if (group.size < 2) continue
        val shared = group.all { it.rank == group.first().rank }
        val title = if (shared) "Shared place" else "Tie decided by the best ${v.type.unit.singular}"
        val places = group.groupBy { it.rank }.values.joinToString(" ") { tied ->
            val first = tied.first()
            val names = tied.joinToString(" and ") { it.name }
            val verb = if (tied.size > 1) "share" else "takes"
            "$names $verb ${F.ord(requireNotNull(first.rank))} with a best ${v.type.unit.singular} of ${F.metric(v.type, first.best)}."
        }
        banner(title, "Equal totals of ${KitNumbers.grouped(total)}. $places", KitIcons["info"], Tokens.Tint.AMBER)
    }
}
