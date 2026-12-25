package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.ContestErrors
import com.soulreturns.features.contests.gui.ContestsFormat.clock
import com.soulreturns.features.contests.gui.ContestsFormat.coins
import com.soulreturns.features.contests.gui.ContestsFormat.ord
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.ContestSummary
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.overviewPage(h: ContestsHost) {
    val remote = h.src.contests()
    val all = remote.value
    if (all == null) {
        if (remote.loading) text("Loading contests…")
        else emptyState(KitIcons["offline"], "Couldn't load contests", ContestErrors.describe(remote.error),
            actionLabel = "Try again", onAction = { h.src.refreshContests() })
        return
    }
    if (all.active.isEmpty() && all.invitations.isEmpty() && all.history.isEmpty()) {
        emptyState(KitIcons["trophy"], "No contests yet", "Create a lobby now and invite friends when you're ready.",
            actionLabel = "Find friends", onAction = { h.go(N.FRIENDS) })
        return
    }
    val stale = remote.stale || h.src.connection().stale
    val (upcoming, active) = all.active.partition { it.state != ContestView.RUNNING && it.startsAt != null }
    for (s in active) {
        if (s.state == ContestView.RUNNING) runningTile(h, s, if (stale) remote.fetchedAt else null)
        else tile(Tint.VIOLET, KitIcons["users"], s.name,
            "${if (s.me.role == ContestView.OWNER) "Your" else ContestsFormat.possessive(s.owner.name)} lobby · ${s.typeTitle} · ${s.goal.label} · ${s.players} playing",
            onClick = { h.go(N.CONTEST, s.id) }).key(s.id)
    }
    grid(Track.repeat(if (h.mainW >= 616) 2 else 1), gap = 12) {
        surface(SurfaceStyle.TILE, 10) {
            caption("Invitations")
            if (all.invitations.isEmpty()) text("No open invitations.")
            for (s in all.invitations) invitation(h, s, !stale && !h.nav.busy)
        }.pad(14)
        surface(SurfaceStyle.TILE, 6) {
            caption("Upcoming")
            if (upcoming.isEmpty()) text("Nothing scheduled.")
            for (s in upcoming) {
                val role = if (s.me.role == ContestView.SPECTATOR) "Watching" else "Playing"
                listRow(s.name, "${s.startsAt?.let(ContestsFormat::dayClock)} · $role · ${s.typeTitle} · ${s.goal.label}", KitIcons["clock"],
                    wrap = true, trailing = { icon(KitIcons["right"], 12) }, onClick = { h.go(N.CONTEST, s.id) }).key(s.id)
                row(8) {
                    socialFace(s.owner.uuid, s.owner.name, 18)
                    text("${s.players} playing · Hosted by ${s.owner.name}", Type.DETAIL, wrap = true).grow()
                }.padHV(8, 0)
            }
        }.pad(14)
    }
    sectionHeader("Past contests") { link("All history") { h.go(N.HISTORY) } }
    if (all.history.isEmpty()) text("No past contests yet.", Type.DETAIL)
    else pastList(h, all.history.take(3))
}

private fun KitBuilder.invitation(h: ContestsHost, s: ContestSummary, enabled: Boolean) {
    val by = s.invitedBy ?: s.owner
    val starts = when {
        s.state == ContestView.RUNNING -> "Running since ${clock(s.startedAt)}"
        s.startsAt != null -> ContestsFormat.dayClock(s.startsAt)
        else -> "Starts when ${s.owner.name} presses Start"
    }
    val whenInvited = s.invitedAt?.let { " ${ContestsFormat.ago(it, h.nowMs)}" } ?: ""
    row(10) {
        socialFace(by.uuid, by.name, 26)
        column(2) {
            text(s.name, Type.TITLE, wrap = true)
            text("${by.name} invited you$whenInvited · $starts · ${s.typeTitle} · ${s.goal.label} · ${s.players} playing", Type.DETAIL, wrap = true)
        }.grow()
    }
    fun join(role: String) = h.act({ h.src.join(s.id, role, it) }) { h.go(N.CONTEST, s.id) }
    row(6) {
        button("Join", variant = ButtonVariant.ACCENT) { join(ContestView.PARTICIPANT) }.enabled(enabled).tooltip("Join as a participant")
        button("Watch") { join(ContestView.SPECTATOR) }.enabled(enabled).tooltip("Watch live without competing")
        button("Decline", variant = ButtonVariant.GHOST) { h.act({ h.src.declineInvite(s.id, it) }) }.enabled(enabled)
    }
}

private fun KitBuilder.runningTile(h: ContestsHost, s: ContestSummary, asOf: Long?) {
    val me = s.me
    val type = h.src.types().firstOrNull { it.id == s.type }
    fun value(total: Long) = if (type != null) ContestsFormat.metric(type, total) else coins(total)
    val started = s.startedAt?.let { " · Started at ${clock(it)}" } ?: ""
    val role = when (me.role) {
        ContestView.OWNER -> " · Owner"
        ContestView.MANAGER -> " · Manager"
        else -> ""
    }
    tile(Tint.VIOLET, KitIcons["gem"], s.name, "${s.typeTitle} · ${s.goal.label}$started$role",
        chip = { if (asOf == null) chip("Running", Tint.GREEN, dot = true) else chip("As of ${clock(asOf)}", Tint.AMBER) },
        onClick = { h.go(N.CONTEST, s.id) }) {
        val lead = s.top.firstOrNull { it.rank == 1 }
        val ranks = s.top.filter { it.rank != null }.take(4)
        grid(Track.repeat(if (h.mainW >= 580 && ranks.isNotEmpty()) 2 else 1), gap = 16) {
            column(9, justify = Justify.CENTER) {
                when {
                    me.role == ContestView.SPECTATOR -> {
                        text("You're watching", Type.PAGE_TITLE)
                        if (lead != null) text("${lead.name} leads with ${value(lead.total)}", wrap = true)
                    }
                    me.status == ContestView.DISQUALIFIED -> text("Disqualified", Type.TITLE)
                    else -> {
                        row(8) {
                            text(me.rank?.let { "You're ${ord(it)}" } ?: "Unranked", Type.PAGE_TITLE).grow()
                            if (type == null || type.metric.format == "coins") icon(KitIcons["coins"], color = Tint.AMBER)
                            text(value(me.total), Type.TITLE, Tint.AMBER)
                        }
                        val goal = s.goal.units?.takeIf { it > 0 }
                        if (goal != null) progressBar((me.units.toFloat() / goal).coerceIn(0f, 1f), tint = Tint.VIOLET)
                        val units = type?.unit?.plural ?: "runs"
                        row(8) {
                            text(if (goal == null) "${me.units} $units" else "${me.units} / $goal $units")
                            spacer()
                            if (lead != null && lead.total > me.total && me.rank != 1) {
                                text("${value(lead.total - me.total)} behind ${lead.name}", color = Tokens.Text.SECONDARY, wrap = true).shrinks()
                            } else if (me.shared) text("Shared rank", Type.DETAIL)
                        }
                    }
                }
            }.padHV(6, 0)
            if (ranks.isNotEmpty()) column(2) {
                val max = ranks.maxOf { it.total }.coerceAtLeast(1L)
                for ((i, player) in ranks.withIndex()) {
                    val self = player.uuid == h.src.selfUuid
                    rankRow(i, player.rank ?: continue, socialProfile(player.uuid, player.name), player.name, player.total,
                        (player.total.toFloat() / max).coerceIn(0f, 1f), self, if (self) Tint.VIOLET else Tint.AMBER, ::value)
                }
            }
        }
    }.key(s.id)
}

private val HISTORY_FILTERS = listOf("All", "Finished", "Canceled")
private const val FILTER_KEY = "history.filter"

internal fun KitBuilder.historyPage(h: ContestsHost) {
    val history = h.src.history()
    val all = history.contests.ifEmpty { h.src.contests().value?.history.orEmpty() }
    if (all.isNotEmpty()) {
        val filter = HISTORY_FILTERS.indexOf(h.field(FILTER_KEY)).coerceAtLeast(0)
        text("Contest history", Type.TITLE)
        segmented(HISTORY_FILTERS, filter, "Contest history") { h.setField(FILTER_KEY, HISTORY_FILTERS[it]) }.alignSelf(Align.START)
        val rows = when (filter) {
            1 -> all.filter { it.state == ContestView.FINISHED }
            2 -> all.filter { it.state == ContestView.CANCELED }
            else -> all
        }
        if (rows.isEmpty()) text("No matching contests in the loaded history.", Type.DETAIL)
        else pastList(h, rows)
    } else if (!history.loading && history.error == null) {
        emptyState(KitIcons["clock"], "No past contests", "Finished and canceled contests will appear here.")
    }
    when {
        history.loading -> text("Loading…")
        history.error != null -> banner("Couldn't load history", ContestErrors.describe(history.error), KitIcons["info"], Tint.AMBER) {
            button("Try again") { h.src.loadHistory(false) }
        }
        !history.exhausted && all.isNotEmpty() -> button("Load older") { h.src.loadHistory(false) }.alignSelf(Align.START)
    }
}

private fun KitBuilder.pastList(h: ContestsHost, rows: List<ContestSummary>) = surface(SurfaceStyle.TILE, 3) {
    for (s in rows) {
        val canceled = s.state == ContestView.CANCELED
        val winners = if (canceled) emptyList() else s.top.filter { it.rank == 1 }
        val date = (s.endedAt ?: s.startedAt ?: s.startsAt)?.let { ContestsFormat.date(it) + " · " } ?: ""
        val place = when {
            canceled -> "Canceled"
            s.me.status == ContestView.DISQUALIFIED -> "You · DQ"
            s.me.role == ContestView.SPECTATOR -> "Watched"
            s.me.rank != null -> "You · ${ord(s.me.rank)}" + if (s.me.shared) " (shared)" else ""
            else -> "Unranked"
        }
        val winner = winners.singleOrNull()?.takeIf { h.mainW >= 560 }
        val result = if (winner == null && winners.isNotEmpty()) {
            " · Won by ${winners.joinToString { it.name }} · ${coins(winners.first().total)}"
        } else ""
        listRow(s.name, "$date${s.typeTitle} · ${s.goal.label} · ${s.players} players$result", KitIcons["trophy"], wrap = true,
            trailing = {
                row(10) {
                    if (winner != null) {
                        socialFace(winner.uuid, winner.name, 16)
                        text(winner.name)
                        text(coins(winner.total), color = Tint.AMBER)
                    }
                    chip(place, if (canceled) Tokens.Text.SECONDARY else Tokens.Accent.BASE)
                    icon(KitIcons["right"], 12)
                }
            }, onClick = { h.go(N.PAST, s.id, fromHistory = true) }).key(s.id)
    }
}.pad(8)

internal fun KitBuilder.checksPage(h: ContestsHost) {
    val type = h.nav.contestId?.let { h.src.snapshot(it).value?.type } ?: h.src.types().firstOrNull { it.enabled }
    val unit = type?.unit?.singular ?: "run"
    val units = type?.unit?.plural ?: "runs"
    text("How results are checked", Type.TITLE)
    surface(SurfaceStyle.TILE, 14) {
        fun step(n: Int, title: String, description: String) {
            listRow(title, description, wrap = true, leading = { chip("$n", Tint.CYAN) })
        }
        val rules = type?.rules.orEmpty()
        val pricing = rules.drop(1).joinToString(" ").ifBlank { "Everyone uses the same prices, frozen at the start." }
        val verification = type?.verification ?: "Soul compares Hypixel's counters with reported $units."
        step(1, "Your game reports each $unit", "${rules.firstOrNull().orEmpty()} Soul sends the loot and time for each $unit. Alpha never counts.".trimStart())
        step(2, "The server prices the loot", pricing)
        step(3, "Hypixel confirms the count", "$verification Hypixel can take a few minutes to update.")
        step(4, "People review flagged $units", "Duplicate, unusually fast or unmatched $units get flagged. They still count until the owner or a manager voids them. Everyone sees the reason.")
    }.pad(14)
    banner("What the check proves", "Hypixel can confirm that a $unit happened, not what dropped. Loot is still a matter of trust between friends.", KitIcons["shield"], Tint.AMBER)
    surface(SurfaceStyle.TILE, 4) {
        caption("Check status")
        for (state in listOf("verified", "pending", "flagged", "voided", "queued", "unconfirmed")) {
            val check = Checks.of(state)
            listRow(check.label, check.text, wrap = true)
        }
    }.pad(14)
}
