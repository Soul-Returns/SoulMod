package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.ContestErrors
import com.soulreturns.features.contests.gui.ContestsFormat as F
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.Presence
import com.soulreturns.features.contests.model.Run
import com.soulreturns.features.contests.model.RunItem
import com.soulreturns.features.contests.model.StandingRow
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.playerPage(h: ContestsHost, v: ContestView) {
    val id = v.c.id
    val uuid = h.nav.player ?: return
    val past = h.nav.fromHistory
    val t = v.type
    val standing = v.snap.standings.firstOrNull { it.uuid == uuid }
    val member = v.member(uuid)
    val name = standing?.name ?: member?.name ?: "Player"
    val me = v.isMe(uuid)
    val role = standing?.role ?: member?.role
    val status = standing?.status ?: member?.status
    val manage = v.canManage && v.running
    val online = !h.src.connection().stale && !h.nav.busy
    val remote = h.src.runs(id, uuid)
    val runs = remote.value?.runs
    val queued = if (me && !v.over) v.queued else emptyList()
    val sent = runs?.size ?: standing?.let { it.units + it.extra + it.voided } ?: 0
    val summary = standing?.let { "${it.units} / ${F.units(t, v.goal)} · ${F.metric(t, it.total)}" }
    row(gap = 8) {
        button("Contest", KitIcons["left"], ButtonVariant.GHOST) {
            h.go(if (past) N.PAST else N.CONTEST, id, fromHistory = past)
        }.tooltip(v.c.name)
        socialFace(uuid, name)
        text(name, Tokens.Type.TITLE).grow().tooltip(name)
        if (summary != null && h.mainW >= 560) text(summary)
    }
    if (summary != null && h.mainW < 560) text(summary, wrap = true)
    flow(gap = 8) {
        if (me) chip("You", Tokens.Tint.CYAN)
        if (!role.isNullOrBlank()) chip(F.capitalize(role))
        if (status == ContestView.DISQUALIFIED) chip("Disqualified", Tokens.State.DANGER)
        if (!v.over && member != null) text(playerLocation(member.presence, h.nowMs), Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
        else text(v.c.name + v.c.endedAt?.let { " · ${F.date(it)}" }.orEmpty(), Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
        if (manage && v.can("disqualify") && !me && role != ContestView.OWNER && standing?.rank != null) {
            button("Remove from contest…") { removePrompt(h, v, uuid, name) }.enabled(online)
        }
    }
    (standing?.dqReason ?: member?.dqReason)?.takeIf { it.isNotBlank() }?.let { text(it, wrap = true) }
    if (standing != null) playerStats(v, standing)
    surface(SurfaceStyle.TILE, gap = 8) {
        caption("Recent ${t.unit.plural}")
        val counts = buildList {
            add("$sent sent")
            standing?.let { r ->
                if (r.checks.verified > 0) add("${r.checks.verified} confirmed")
                if (r.checks.pending > 0) add("${r.checks.pending} ${if (v.finished) "not confirmed" else "pending"}")
                if (r.checks.flagged > 0) add("${r.checks.flagged} flagged")
                if (r.voided > 0) add("${r.voided} voided")
                if (r.unpriced > 0) add(F.noPrice(r.unpriced))
            }
            if (queued.isNotEmpty()) add("${queued.size} not sent yet")
        }
        text(counts.joinToString(" · "), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).apply {
            if ((standing?.unpriced ?: 0) > 0) tooltip(F.NO_PRICE_TIP)
        }
        when {
            runs == null && remote.loading -> text("Loading ${t.unit.plural}…")
            remote.error != null -> banner(if (runs == null) "Couldn't load ${t.unit.plural}" else "Couldn't refresh ${t.unit.plural}", ContestErrors.describe(remote.error), KitIcons["info"], Tokens.Tint.AMBER) {
                button("Try again") { h.src.loadRuns(id, uuid) }.enabled(!remote.loading)
            }
            runs.isNullOrEmpty() && queued.isEmpty() -> text("No ${t.unit.plural} yet.")
        }
        for (q in queued) {
            val loot = if (t.runFields.items) q.items.joinToString(", ") { lootName(it.name, it.count) } else ""
            val detail = buildList {
                add("Not sent yet · ${runTime(v, q.finishedAt, q.durationMs)}")
                add("Saved on this computer. Soul sends it when it reconnects. It counts if its bundle came before the end.")
                if (loot.isNotEmpty()) add(loot)
                powderLines(q.powder)
            }
            listRow(F.unitTitle(t), detail.joinToString(" · "), icon = KitIcons["offline"], wrap = true).key("queued:${q.runId}")
        }
        val canVoid = manage && v.can("void")
        for (run in runs.orEmpty().asReversed()) {
            playerRun(h, v, run, name, uuid, canVoid, online && remote.error == null && !remote.loading)
        }
    }.pad(14)
}

private fun playerLocation(p: Presence, now: Long) = when {
    !p.online -> p.lastOnlineAt?.let { "Last online ${F.ago(it, now)}" } ?: "Offline"
    p.areaHidden -> "Online · location hidden"
    p.area != null -> p.area + p.subLocation?.let { " · $it" }.orEmpty()
    p.inGame -> "Online"
    else -> "Online · not in game"
}

private fun KitBuilder.playerStats(v: ContestView, r: StandingRow) {
    val t = v.type
    val rank = when {
        r.status == ContestView.DISQUALIFIED -> "DQ"
        r.rank == null -> "–"
        r.shared -> "${F.ord(r.rank)} (shared)"
        v.tieBreakWith(r) != null -> "${F.ord(r.rank)} (tiebreak)"
        else -> F.ord(r.rank)
    }
    val stats = buildList {
        add("Rank $rank")
        add("Avg/${t.unit.singular} ${F.metric(t, r.avg.takeIf { r.units > 0 })}")
        add("Best ${t.unit.singular} ${F.metric(t, r.best.takeIf { r.units > 0 })}")
        if (t.runFields.duration) {
            add("Median time ${F.mmss(r.medianDurationMs)}")
            if (r.untimed > 0) add("${r.untimed} untimed")
        }
        if (v.running && r.units in 1 until v.goal) add("Projected ${F.metric(t, r.avg?.times(v.goal))}")
    }
    text(stats.joinToString(" · "), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).apply {
        if (r.untimed > 0) tooltip("${F.unitsTitle(t)} with no time count but are left out of the median.")
    }
}

private fun KitBuilder.playerRun(h: ContestsHost, v: ContestView, r: Run, name: String, uuid: String, manage: Boolean, enabled: Boolean) {
    val t = v.type
    val state = when {
        r.voided != null || r.check.state == "voided" -> "voided"
        r.check.state == "pending" && v.finished -> "unconfirmed"
        else -> r.check.state
    }
    val check = Checks.of(state)
    val key = "run:${v.c.id}:$uuid:${r.runId}"
    val expanded = h.field(key) == "open"
    val loot = if (t.runFields.items) F.splitLoot(r.items) else null
    val best = loot?.priced?.maxByOrNull { it.value }
    val title = buildString {
        append(F.unitTitle(t)).append(' ').append(r.n ?: if (r.counted) "?" else "–")
        if (best != null) append(" · ").append(lootName(best.name, best.count))
    }
    val value = F.signedMetric(t, r.value)
    val sub = buildList {
        add(check.label)
        when (state) {
            "voided" -> {
                add("Not counted ($value) · Voided by ${r.voided?.by?.name ?: "an owner or manager"}")
                r.voided?.reason?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            "flagged", "pending" -> if (r.check.reason != "waiting") Checks.reason(r.check.reason)?.let { add(it) }
            "unconfirmed" -> if (!r.late) add(check.text)
        }
        if (!r.counted && state != "voided") add("Not counted")
        if (r.late) add("Saved offline before the end and sent afterwards." + if (r.counted) " It counts, and the standings were updated." else "")
        add(runTime(v, r.finishedAt, r.durationMs))
        if (loot != null && loot.unpriced.isNotEmpty()) add(F.noPrice(loot.unpriced.size))
        if (loot != null && loot.ignored.isNotEmpty()) add(F.ignored(loot.ignored.size))
        if (r.powder.values.any { it > 0 }) add("Powder")
    }
    val narrow = h.mainW < 480
    val voided = state == "voided"
    listRow(title, sub.joinToString(" · "), icon = KitIcons[if (state == "flagged" || voided) "info" else "gem"], wrap = true,
        trailing = {
            column(gap = 4, align = Align.END) {
                row(gap = 8) {
                    text(if (voided) "Not counted" else value, Tokens.Type.TOOL_TITLE, when {
                        voided -> Tokens.Text.SECONDARY
                        r.value < 0 -> Tokens.State.DANGER
                        else -> Tokens.Tint.AMBER
                    })
                    if (manage && !narrow) moderateRun(h, v, r, name, uuid, voided, enabled)
                    icon(KitIcons[if (expanded) "arrow_down" else "right"], 12)
                }
                if (manage && narrow) moderateRun(h, v, r, name, uuid, voided, enabled)
            }
        },
    ) { h.setField(key, if (expanded) "" else "open") }.key(key).tooltip(check.text)
    if (expanded) surface(SurfaceStyle.FIELD, gap = 6) {
        text(check.text, Tokens.Type.DETAIL, check.color, wrap = true)
        if (t.runFields.duration && r.durationMs == null) {
            val why = if (r.partial) "The first ${t.unit.singular} after entering, a server change or a restart has no start time." else "No start time."
            text("$why Untimed ${t.unit.plural} are left out of the median.", Tokens.Type.DETAIL, wrap = true)
        }
        if (loot != null) {
            for (item in loot.priced.sortedByDescending { it.value }) {
                val notable = (item.unitPrice ?: 0) >= (t.notableUnitValue ?: Long.MAX_VALUE)
                text("${lootName(item.name, item.count)} · ${F.metric(t, item.value)}", color = if (notable) Tokens.Tint.AMBER else null, wrap = true)
            }
            if (loot.unpriced.isNotEmpty()) lootGroup("No price · counts as 0 coins:", loot.unpriced)
            if (loot.ignored.isNotEmpty()) lootGroup(F.IGNORED_TIP, loot.ignored)
        }
        if (r.powder.values.any { it > 0 }) text(buildList { powderLines(r.powder) }.joinToString(" · "), Tokens.Type.DETAIL, wrap = true)
    }.pad(12).key("details:$key")
}

private fun runTime(v: ContestView, at: Long, duration: Long?): String = F.clock(at) +
    if (v.type.runFields.duration) " · ${duration?.let(F::mmss) ?: "untimed"}" else ""

private fun lootName(name: String, count: Long) = if (count > 1) "$name x${KitNumbers.grouped(count)}" else name

private fun KitBuilder.lootGroup(label: String, items: List<RunItem>) {
    text("$label ${items.joinToString(", ") { lootName(it.name, it.count) }}", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
}

private fun MutableList<String>.powderLines(powder: Map<String, Long>) {
    if (powder.values.none { it > 0 }) return
    for ((kind, count) in powder) if (count > 0) add("${F.capitalize(kind)} Powder x${KitNumbers.grouped(count)}")
    add("Powder has no coin value.")
}

private fun KitBuilder.moderateRun(h: ContestsHost, v: ContestView, r: Run, name: String, uuid: String, voided: Boolean, enabled: Boolean) {
    val id = v.c.id
    val unit = v.type.unit.singular
    val label = "$unit ${r.n ?: r.seq ?: ""}".trimEnd()
    if (voided) button("Restore") {
        h.confirm("Restore $label?", "It counts again. Everyone sees that you restored it.", "Restore") {
            h.act({ h.src.restoreRun(id, r.runId, it) }) { h.src.loadRuns(id, uuid) }
        }
    }.enabled(enabled)
    else button("Void…", variant = if (r.check.state == "flagged") ButtonVariant.DEFAULT else ButtonVariant.GHOST) {
        val initial = if (r.check.state == "flagged") "Flagged" + Checks.reason(r.check.reason)?.let { ": $it" }.orEmpty() else ""
        val effect = if (r.counted) "It stops counting (${F.signedMetric(v.type, r.value)}) and $name needs one more $unit to reach ${v.goal}. " else ""
        h.prompt("Void $label of $name?", "${effect}Everyone sees that you voided it and why.", "Void $unit", initial.take(120)) { reason ->
            h.act({ h.src.voidRun(id, r.runId, reason.take(120), it) }) { h.src.loadRuns(id, uuid) }
        }
    }.enabled(enabled)
}
