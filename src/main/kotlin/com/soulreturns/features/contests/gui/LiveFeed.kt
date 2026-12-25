package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.gui.ContestsFormat as F
import com.soulreturns.features.contests.model.FeedEntry
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*

private val feedFilters = listOf("all", "drops", "checks")

internal fun KitBuilder.liveFeed(h: ContestsHost, v: ContestView) {
    val source = h.src.feed(v.c.id).ifEmpty { v.snap.feed }
    val filter = h.nav.feedFilter
    val entries = v.feed(filter, h.nowMs, source)
    val updates = buildList {
        if (filter != "drops") for (q in v.queued) {
            add(ContestUpdate(q.finishedAt, v.selfUuid, h.src.selfName, F.unitTitle(v.type), "Waiting to send", Tint.AMBER))
        }
        for (entry in entries) add(entry.update(v, source))
    }.sortedByDescending { it.at }
    surface(SurfaceStyle.TILE, 9) {
        row(8) {
            text(if (h.src.connection().stale) "Last updates" else "Live feed", Type.TITLE, wrap = true).grow()
            segmented(listOf("All", "Drops", "Checks"), feedFilters.indexOf(filter), "Feed") {
                h.nav.feedFilter = feedFilters[it]
                h.refresh()
            }
        }
        if (updates.isEmpty()) text("No updates yet.", Type.DETAIL)
        for (i in 0 until minOf(40, updates.size)) {
            val update = updates[i]
            val uuid = update.uuid
            val player = uuid?.let { id -> v.snap.standings.firstOrNull { it.uuid == id } }
            listRow(update.name, "${F.clock(update.at)} · ${update.detail}", wrap = true,
                leading = { if (uuid != null) socialFace(uuid, update.name) },
                trailing = { if (update.value != null) text(update.value, Type.DETAIL, update.tint) },
                onClick = if (player == null) null else ({ h.go(ContestsNavState.PLAYER, v.c.id, player.uuid) }),
            )
        }
        text("Choose a player to inspect their ${v.type.unit.plural} and loot, including older entries.", Type.DETAIL, wrap = true)
    }.pad(12)
}

private class ContestUpdate(
    val at: Long,
    val uuid: String?,
    val name: String,
    val detail: String,
    val value: String? = null,
    val tint: Int = Tint.GREEN,
)

private fun FeedEntry.update(v: ContestView, source: List<FeedEntry>): ContestUpdate {
    val type = v.type
    fun line(detail: String, value: String? = null, tint: Int = Tint.GREEN) =
        ContestUpdate(at, player?.uuid, player?.name ?: v.c.name, detail, value, tint)
    fun unit(): String {
        val number = int("n") ?: str("runId")?.let { id ->
            source.firstOrNull { it.kind == "run" && it.str("runId") == id }?.int("n")
                ?: v.snap.feed.firstOrNull { it.kind == "run" && it.str("runId") == id }?.int("n")
        }
        return F.unitTitle(type) + (number?.let { " $it" } ?: "")
    }
    fun reason(text: String?) = if (text.isNullOrBlank()) "" else ": $text"
    return when (kind) {
        "run" -> {
            val value = long("value") ?: 0L
            val detail = buildString {
                append(unit())
                if (type.runFields.duration) append(" · ${long("durationMs")?.let(F::mmss) ?: "untimed"}")
                int("unpriced")?.takeIf { it > 0 }?.let { append(" · ${F.noPrice(it)}") }
            }
            line(detail, F.signedMetric(type, value), if (value < 0) Tint.AMBER else Tint.GREEN)
        }
        "drop" -> {
            val count = long("count") ?: 1L
            line((str("name") ?: "Drop") + if (count > 1) " ×$count" else "", F.metric(type, long("value")))
        }
        "pass" -> line("Passed ${ref("passed")?.name ?: "another player"}" + (int("rank")?.let { " for ${F.ord(it)}" } ?: ""))
        "goal" -> line("Finished all ${F.units(type, int("units") ?: v.goal)}", F.metric(type, long("total")))
        "flag" -> line(unit() + reason(Checks.reason(str("reason"))), "Flagged", Tint.AMBER)
        "void" -> line(unit() + reason(str("reason")), "Voided", Tint.AMBER)
        "restore" -> line(unit(), "Restored")
        "dq" -> line("Disqualified" + reason(str("reason")))
        "request" -> line("Asked to join")
        "approve" -> line("Joined late" + (actor?.let { ", accepted by ${it.name}" } ?: ""))
        "reject" -> line("Join request declined")
        "join" -> line("Joined")
        "leave" -> line("Left")
        "start" -> line("Contest started")
        "end" -> line("Contest ended")
        "cancel" -> line("Contest canceled")
        "invite" -> line("Invited")
        "decline" -> line("Declined invitation")
        "remove" -> line("Removed from the contest")
        "role" -> line("Role changed")
        "created" -> line("Contest created")
        else -> line("Contest updated")
    }
}
