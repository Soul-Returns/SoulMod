package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.gui.ContestsFormat as F
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.ContestEdit
import com.soulreturns.features.contests.model.GoalInput
import com.soulreturns.features.contests.model.InviteSpec

internal fun contestRules(v: ContestView): String = buildList {
    val t = v.type
    val c = v.c
    add("${t.title} · ${F.units(t, v.goal)} each. Highest ${t.metric.label.lowercase()} wins. Ties go to the best single ${t.unit.singular}, then a shared place.")
    addAll(t.rules)
    if (v.lobby) add(c.startsAt?.let { "Starts ${F.dayClock(it)}." } ?: "The owner starts the contest manually.")
    else c.startedAt?.let { add("Started ${F.dayClock(it)}.") }
    add("Ends when everyone reaches the goal" + (c.endsAt?.let { " or at ${F.dayClock(it)}, whichever comes first." } ?: "."))
    add((c.pricesFrozenAt?.let { "Prices froze at ${F.clock(it)}." } ?: "Prices freeze at the start.") + " Soul uses one price list for every drop.")
    t.verification?.let { add("$it Flagged ${t.unit.plural} count until the owner or a manager voids them.") }
    add("Results are final at the end. Unconfirmed ${t.unit.plural} count as they are. Offline ${t.unit.plural} finished before the end count even if they arrive later.")
    add(if (c.allowLateJoin) "The owner or a manager must approve late joins. Late players have the same goal and start counting on approval." else "Only players in the lobby at the start can play.")
    add("${F.unitsTitle(t)} on Hypixel's Alpha network never count.")
}.joinToString("\n\n")

internal fun leaveConfirm(h: ContestsHost, v: ContestView) {
    val label = if (v.isSpectator) "Stop watching" else "Leave"
    val message = when {
        v.isSpectator -> "You can watch again if someone invites you."
        v.lobby -> "You’ll need another invitation to return."
        else -> "Your ${v.type.unit.plural} stay visible but no longer count, and you can't rejoin."
    }
    h.confirm("$label ${v.c.name}?", message, label) { h.act({ h.src.leave(v.c.id, it) }) { h.go(N.HOME) } }
}

internal fun cancelPrompt(h: ContestsHost, v: ContestView) {
    h.prompt("Cancel the contest?", "Nobody wins and nothing counts. It stays in History as canceled. Everyone sees your reason.", "Cancel contest", "Canceled by ${h.src.selfName}.") { reason ->
        h.act({ h.src.cancel(v.c.id, reason.take(120), it) })
    }
}

internal fun removePrompt(h: ContestsHost, v: ContestView, uuid: String, name: String) {
    h.prompt("Remove $name from the contest?", "$name is listed as disqualified with your reason. Their ${v.type.unit.plural} stay visible but don't count. This can't be undone.", "Remove player", "Disqualified by ${h.src.selfName}.") { reason ->
        h.act({ h.src.removeMember(v.c.id, uuid, reason.take(120), it) })
    }
}

internal fun inviteFriends(h: ContestsHost, v: ContestView) {
    val friends = h.src.friends().value?.friends ?: return h.info("Invite friends", "Your Soul friends haven't loaded yet.")
    val choices = friends.filter { f ->
        val member = v.member(f.uuid)
        member == null || member.status == ContestView.LEFT || member.status == ContestView.REMOVED || member.status == ContestView.DECLINED
    }.map { f ->
        (if (f.presence.online) "${f.name} · online" else f.name) to {
            h.act({ h.src.invite(v.c.id, listOf(InviteSpec(f.uuid, ContestView.PARTICIPANT)), it) })
        }
    }
    if (choices.isEmpty()) h.info("Invite friends", "No other Soul friends are available to invite.")
    else h.menu("Invite as participant", choices)
}

internal fun editSetup(h: ContestsHost, v: ContestView) {
    val c = v.c
    fun save(edit: ContestEdit) = h.act({ h.src.edit(c.id, edit, it) })
    h.menu("Edit setup", listOf(
        "Change the goal…" to {
            val kind = v.type.goalKinds.firstOrNull { it.kind == "units" }
            val bounds = (kind?.min ?: 1)..(kind?.max ?: 200)
            h.prompt("Change the goal", "${F.unitsTitle(v.type)} each (${bounds.first} to ${bounds.last}).", "Save", v.goal.toString()) { text ->
                val n = text.trim().toIntOrNull()
                if (n == null || n !in bounds) h.info("Invalid goal", "Enter a whole number between ${bounds.first} and ${bounds.last}.")
                else save(ContestEdit(goal = GoalInput("units", n)))
            }
        },
        (if (c.endsAt == null) "Set a deadline…" else "Change the deadline…") to {
            h.prompt("Deadline", "Enter local time like 23:30, or “none” for no deadline.", "Save", c.endsAt?.let(F::clock).orEmpty()) { text ->
                if (text.trim().equals("none", true)) save(ContestEdit(clearEndsAt = true))
                else {
                    val at = parseTime(text, maxOf(h.nowMs, c.startsAt ?: 0L))
                    if (at == null) h.info("Invalid time", "Enter a time like 23:30.") else save(ContestEdit(endsAt = at))
                }
            }
        },
        (if (c.allowLateJoin) "Turn off joining late" else "Allow joining late") to { save(ContestEdit(allowLateJoin = !c.allowLateJoin)) },
    ))
}

internal fun manageContest(h: ContestsHost, v: ContestView) {
    val choices = buildList<Pair<String, () -> Unit>> {
        if (v.lobby && v.can("edit")) add("Edit setup" to { editSetup(h, v) })
        if (v.running) {
            val flags = v.ranked.sumOf { it.checks.flagged }
            if (flags > 0) add("Review flagged ${v.type.unit.plural} ($flags)" to {
                h.go(N.PLAYER, v.c.id, v.ranked.maxBy { it.checks.flagged }.uuid)
            })
        }
        if (v.can("invite")) add("Invite friends" to { inviteFriends(h, v) })
        if (v.running && v.can("disqualify")) add("Remove a player…" to {
            val players = v.ranked.filter { !v.isMe(it.uuid) && it.role != ContestView.OWNER }
            if (players.isEmpty()) h.info("Remove a player", "Nobody to remove.")
            else h.menu("Remove a player", players.map { r -> r.name to { removePrompt(h, v, r.uuid, r.name) } })
        })
        if (v.running && v.can("end")) add("End contest now…" to {
            h.confirm("End the contest now?", "Results are final immediately. Everyone ranks by their total so far, even below ${F.units(v.type, v.goal)}. Unconfirmed ${v.type.unit.plural} count as they are. Those already saved offline still count when they arrive.", "End now") {
                h.act({ h.src.endEarly(v.c.id, it) })
            }
        })
        if (v.can("cancel")) add("Cancel contest…" to { cancelPrompt(h, v) })
    }
    if (choices.isEmpty()) h.info("Manage contest", "No actions available.") else h.menu("Manage contest", choices)
}
