package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.CaptureStates
import com.soulreturns.features.contests.gui.ContestsFormat as F
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.StandingRow
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.contestPage(h: ContestsHost, v: ContestView) {
    val past = h.nav.page == N.PAST
    val enabled = !h.src.connection().stale && !h.nav.busy
    flow(8) {
        button(if (past) "History" else "Contests", KitIcons["left"], ButtonVariant.GHOST) { h.go(if (past) N.HISTORY else N.HOME) }
        text(v.c.name, Type.TITLE, wrap = true)
        if (v.lobby) chip("Lobby", Tint.CYAN)
        if (!v.over) {
            button("Rules", KitIcons["book"]) { h.info("${v.c.name} rules", contestRules(v)) }
            if (v.canManage && (v.running || v.lobby)) button("Manage", KitIcons["sliders"]) { manageContest(h, v) }.enabled(enabled)
            if (v.running && v.role != ContestView.OWNER && v.can("leave")) {
                button(if (v.isSpectator) "Stop watching" else "Leave", variant = ButtonVariant.GHOST) { leaveConfirm(h, v) }.enabled(enabled)
            }
        }
    }
    when {
        v.lobby -> lobbyPage(h, v)
        v.over -> finishedPage(h, v)
        else -> {
            liveNotices(h, v, enabled)
            liveProgress(h, v)
            if (h.mainW >= 696) {
                row(12, align = Align.START) {
                    column(12) { liveStandings(h, v) }.grow()
                    column { liveFeed(h, v) }.grow()
                }
            } else {
                liveStandings(h, v)
                liveFeed(h, v)
            }
        }
    }
}

private fun KitBuilder.liveNotices(h: ContestsHost, v: ContestView, enabled: Boolean) {
    val id = v.c.id
    if (v.isSpectator) {
        val pending = v.member(v.selfUuid)?.request != null
        banner("You're watching", if (pending) "Your request to play is awaiting approval." else "Spectators see every ${v.type.unit.singular} live but don't compete.", KitIcons["eye"]) {
            if (v.c.allowLateJoin && v.can("join") && !pending) {
                button("Ask to play") { h.act({ h.src.join(id, ContestView.PARTICIPANT, it) }) }.enabled(enabled)
            }
        }
    }
    if (v.canManage && v.can("approve")) for (m in v.requests) {
        val remaining = v.c.endsAt?.let { " ${F.span(it - h.nowMs)} left." }.orEmpty()
        banner("${m.name} asks to join as a ${m.request?.role ?: ContestView.PARTICIPANT}",
            "Same goal: ${F.units(v.type, v.goal)}. Counting starts when you accept.$remaining") {
            button("Accept", variant = ButtonVariant.ACCENT) { h.act({ h.src.approveJoin(id, m.uuid, it) }) }.enabled(enabled)
            button("Decline", variant = ButtonVariant.GHOST) { h.act({ h.src.rejectJoin(id, m.uuid, it) }) }.enabled(enabled)
        }.key("request:${m.uuid}")
    }
    val status = h.src.capture(id) ?: return
    val message = when (status.state) {
        CaptureStates.WRONG_PROFILE -> "Switch back to the SkyBlock profile you joined with."
        CaptureStates.NO_PROFILE_LOCKED -> "Join with your SkyBlock profile to start counting."
        CaptureStates.UNSUPPORTED_TYPE -> "This Soul version can't record this contest. Update Soul."
        else -> return
    }
    banner("Your ${v.type.unit.plural} aren't counted", message, KitIcons["warn"], Tint.AMBER) {
        if (status.state == CaptureStates.NO_PROFILE_LOCKED && status.currentProfileId != null && v.can("join")) {
            button("Use this profile") { h.act({ h.src.join(id, ContestView.PARTICIPANT, it) }) }.enabled(enabled)
        }
    }
}

private fun KitBuilder.liveProgress(h: ContestsHost, v: ContestView) {
    val done = v.ranked.sumOf { it.units }
    val goal = v.goal * v.ranked.size
    val conn = h.src.connection()
    val title = buildList {
        add("$done / ${F.units(v.type, goal)}")
        if (conn.stale) (conn.dataAt ?: conn.since)?.let { add("As of ${F.clock(it)}") }
        else if (v.c.endsAt != null) add("${F.span(v.c.endsAt - h.nowMs)} left")
        else v.c.startedAt?.let { add("${F.span(h.nowMs - it)} in") }
        add(v.c.pricesFrozenAt?.let { "Prices frozen at ${F.clock(it)}" } ?: "Prices frozen at the start")
    }.joinToString(" · ")
    column(5) {
        text(title, Type.DETAIL, wrap = true)
        progressBar(if (goal > 0) done.toFloat() / goal else 0f, tint = Tint.VIOLET)
    }
}

private fun KitBuilder.liveStandings(h: ContestsHost, v: ContestView) {
    leaderboard(h, v, "Leaderboard")
    val projections = v.projection()
    val first = projections.firstOrNull() ?: return
    val me = projections.firstOrNull { v.isMe(it.row.uuid) }
    fun estimate(p: ContestView.Projection) = F.metric(v.type, p.value)
    surface(SurfaceStyle.TILE, 5) {
        caption("Projected finish · estimate")
        val summary = buildString {
            append("${first.row.name} leads at ${estimate(first)}.")
            if (me != null && me !== first) append(if (me.final) " You finished at ${estimate(me)}." else " You're on pace for ${estimate(me)}.")
        }
        text(summary, wrap = true)
    }.pad(14).onClick {
        val details = projections.joinToString("\n") { p -> "${p.row.name} · ${estimate(p)} · ${if (p.final) "final" else "${p.row.units}/${v.goal}"}" }
        h.info("Projected finish", "Each player's average so far × ${v.goal}. Finished players show their final total. Not a result.\n\n$details")
    }.tooltip("See every estimate")
}

internal fun KitBuilder.leaderboard(h: ContestsHost, v: ContestView, title: String) {
    val average = v.running && h.nav.lbSort == "avg"
    fun inspect(uuid: String) = h.go(N.PLAYER, v.c.id, uuid, fromHistory = h.nav.page == N.PAST)
    surface(SurfaceStyle.TILE, 7) {
        row(8) {
            text(title, Type.TITLE, wrap = true).grow()
            if (v.running) segmented(listOf("Total", "Average"), if (average) 1 else 0, "Sort leaderboard") {
                h.nav.lbSort = if (it == 1) "avg" else "total"
                h.refresh()
            }
        }
        if (v.ranked.isEmpty()) text("No ranked players yet.", Type.DETAIL, wrap = true)
        for (r in if (average) v.byAverage() else v.ranked) {
            val me = v.isMe(r.uuid)
            val detail = buildList {
                add("${r.units} / ${F.units(v.type, v.goal)}")
                if (r.checks.flagged > 0) add("${r.checks.flagged} flagged")
                if (r.voided > 0) add("${r.voided} voided")
                if (me && v.queued.isNotEmpty()) add("${v.queued.size} waiting to send")
                if (r.unpriced > 0) add(F.noPrice(r.unpriced))
                if (r.shared && r.units > 0) add("Shared place")
                else if (v.tieBreakWith(r) != null) add("Best ${v.type.unit.singular} decides")
            }.joinToString(" · ")
            listRow(r.name + if (me) " · You" else "", detail, selected = me, wrap = true,
                leading = { row(9) { text(r.rank.toString()); socialFace(r.uuid, r.name) } },
                trailing = {
                    row(8) {
                        text(F.metric(v.type, if (average) r.avg else r.total), Type.TOOL_TITLE, Tint.AMBER)
                        icon(KitIcons["right"], 12)
                    }
                },
            ) { inspect(r.uuid) }.key(r.uuid).tooltip(standingDetails(h, v, r))
        }
        for (r in v.out) {
            val status = if (r.status == ContestView.DISQUALIFIED) "Disqualified" else "Left"
            val note = listOfNotNull(status, r.dqReason, "${F.units(v.type, r.units)} · ${F.metric(v.type, r.total)} · Not counted").joinToString(" · ")
            listRow(r.name, note, leading = { socialFace(r.uuid, r.name) }, wrap = true) { inspect(r.uuid) }.key(r.uuid)
        }
        for (m in v.never) {
            val note = when (m.status) {
                ContestView.REQUESTED -> "Asked at ${F.clock(m.request?.at)} · waiting for ${if (v.canManage) "you" else v.owner.name} or a manager"
                ContestView.REJECTED -> "Late join declined"
                ContestView.DECLINED -> "Declined invitation"
                else -> "Invited at ${F.clock(m.invitedAt)} · Didn't join" + if (v.c.allowLateJoin) "" else " · Late joins off"
            }
            listRow(m.name, note, leading = { socialFace(m.uuid, m.name) }, wrap = true)
        }
        if (v.spectators.isNotEmpty()) {
            flow { caption("Watching"); for (m in v.spectators) row(5) { socialFace(m.uuid, m.name, 16); text(if (v.isMe(m.uuid)) "You" else m.name) } }
        }
    }.pad(12)
}

private fun standingDetails(h: ContestsHost, v: ContestView, r: StandingRow): String = buildList {
    val presence = v.member(r.uuid)?.presence
    add(F.capitalize(r.role) + if (!v.running || presence == null) "" else if (presence.online) " · Online" else " · Offline")
    add("Total ${F.metric(v.type, r.total)} · Average ${F.metric(v.type, r.avg)} · Best ${F.metric(v.type, r.best)}")
    add("${r.checks.verified} verified · ${r.checks.pending} ${if (v.finished) "unconfirmed" else "pending"} · ${r.checks.flagged} flagged")
    if (r.units >= v.goal && v.goal > 0) add("Done at ${F.clock(r.goalReachedAt ?: r.lastRunAt)}")
    else r.lastRunAt?.let { add("Last ${v.type.unit.singular}: ${F.ago(it, h.nowMs)}") }
    if (v.running) r.rankBefore?.let { before ->
        val delta = before - (r.rank ?: before)
        if (delta != 0) add("${if (delta > 0) "Up $delta" else "Down ${-delta}"} in the last ${ContestsLayout.TREND_MIN} min")
    }
    v.tieBreakWith(r)?.let { add("Same total as ${it.name}. Best ${v.type.unit.singular}: ${F.metric(v.type, r.best)} vs ${F.metric(v.type, it.best)}.") }
    if (r.unpriced > 0) add(F.NO_PRICE_TIP)
}.joinToString("\n")
