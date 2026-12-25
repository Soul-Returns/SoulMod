package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.CreateContestRequest
import com.soulreturns.features.contests.model.GoalInput
import com.soulreturns.features.contests.model.InviteSpec
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.time.Instant
import java.time.LocalTime

private const val NAME = "create.name"
private const val START = "create.start"
private const val END = "create.end"

internal fun goalStep(units: Int, up: Boolean): Int =
    if (up) (units / 5 + 1) * 5 else if (units <= 5) 1 else (units - 1) / 5 * 5

/** Next occurrence of a local clock time, including a deadline after midnight. */
internal fun parseTime(text: String, now: Long): Long? {
    val s = text.trim()
    if (s.length !in 4..5 || s[s.length - 3] != ':' || s.first() !in '0'..'9' || s[s.length - 2] !in '0'..'9') return null
    val hour = s.dropLast(3).toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    val minute = s.takeLast(2).toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    val time = LocalTime.of(hour, minute)
    val zone = ContestsFormat.zone
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var at = today.atTime(time).atZone(zone)
    if (at.toInstant().toEpochMilli() <= now) at = today.plusDays(1).atTime(time).atZone(zone)
    return at.toInstant().toEpochMilli()
}

internal fun playAgain(h: ContestsHost, v: ContestView) {
    h.resetCreate()
    h.nav.createType = v.type.id
    h.nav.createUnits = v.goal
    h.nav.createLateJoin = v.c.allowLateJoin
    for (m in v.members) {
        if (v.isMe(m.uuid) || m.status == ContestView.DECLINED || m.status == ContestView.INVITED) continue
        h.nav.createInvites[m.uuid] = if (m.role == ContestView.OWNER) ContestView.MANAGER else m.role
        h.setField("create.player.${m.uuid}", m.name)
    }
    h.setField(NAME, v.c.name.take(30).let { if (it.endsWith(" 2")) it else "$it 2" })
    h.go(N.CREATE)
}

private val playerRoles = listOf(
    DropdownOption(ContestView.PARTICIPANT, "Participant"),
    DropdownOption(ContestView.SPECTATOR, "Spectator"),
)
private val allRoles = playerRoles + DropdownOption(ContestView.MANAGER, "Manager")

internal fun KitBuilder.contestRole(name: String, role: String, appoint: Boolean, change: (String) -> Unit) =
    dropdown(role, if (appoint) allRoles else playerRoles, "$name role", change)

internal fun KitBuilder.createPage(h: ContestsHost) {
    row(gap = 8) {
        button("Contests", icon("left"), ButtonVariant.GHOST) { h.go(N.HOME) }
        text("New contest", Tokens.Type.TITLE)
    }
    val types = h.src.types()
    val nav = h.nav
    val t = types.firstOrNull { it.enabled && it.id == nav.createType } ?: types.firstOrNull { it.enabled }
    if (t == null) {
        text(if (types.isEmpty()) "Loading contest types…" else "No contest type is available right now.", wrap = true)
        return
    }
    val goal = t.goalKinds.firstOrNull { it.kind == "units" }
    val min = goal?.min ?: 1
    val max = goal?.max ?: 200
    val units = (nav.createUnits ?: goal?.defaultUnits ?: 50).coerceIn(min, max)
    val defaultName = "${t.title} with friends".take(32)
    val title = h.field(NAME).trim().ifEmpty { defaultName }
    val start = h.field(START)
    val end = h.field(END)
    val startsAt = parseTime(start, h.nowMs)
    val endsAt = parseTime(end, startsAt ?: h.nowMs)
    val valid = (start.isBlank() || startsAt != null) && (end.isBlank() || endsAt != null)
    val wide = h.mainW >= 672
    fun KitBuilder.setup() = surface(SurfaceStyle.TILE, gap = 12) {
        caption("Contest")
        if (types.size > 1) {
            dropdown(t.id, types.map { DropdownOption(it.id, it.title, enabled = it.enabled) }, "Contest type") {
                nav.createType = it
                nav.createUnits = null
                h.refresh()
            }
        }
        listRow(t.title, "Highest ${t.metric.label.lowercase()} wins. Prices freeze at the start.", icon("gem"), wrap = true)
            .tooltip(t.description)
        textField(h.field(NAME), defaultName) { h.setField(NAME, it) }.maxLength(32).label("Contest name").key(NAME)
        row(gap = 10) {
            text("${ContestsFormat.unitsTitle(t)} each", wrap = true).grow()
            button("-") { nav.createUnits = maxOf(min, goalStep(units, false)); h.refresh() }.label("Decrease goal").enabled(units > min)
            text("$units", Tokens.Type.TITLE)
            button("+") { nav.createUnits = minOf(max, goalStep(units, true)); h.refresh() }.label("Increase goal").enabled(units < max)
        }
        separator()
        scheduleField(h, START, "Start", "Manual start")
        scheduleField(h, END, "Deadline", "None")
        text(
            if (valid) "Use local time (HH:MM), or leave blank for a manual start and no deadline." else "Enter a time like 21:00, or leave it blank.",
            Tokens.Type.DETAIL, if (valid) null else Tokens.Tint.AMBER, wrap = true,
        )
        listRow("Allow late joins", "You or a manager must approve each request.", wrap = true, trailing = {
            toggle(nav.createLateJoin, "Allow late joins") { nav.createLateJoin = it; h.refresh() }
        })
    }.pad(14)
    fun KitBuilder.invites() = surface(SurfaceStyle.TILE, gap = 8) {
        caption("Invite Soul friends")
        val available = inviteList(h)
        text("Spectators watch. Managers play and can invite, remove players, void ${t.unit.plural} and end the contest.", Tokens.Type.DETAIL, wrap = true)
        separator()
        text(title, Tokens.Type.TOOL_TITLE, wrap = true).breakAnywhere = true
        val watching = nav.createInvites.values.count { it == ContestView.SPECTATOR }
        val playing = 1 + nav.createInvites.size - watching
        val tooMany = playing > ContestsLayout.MAX_PARTICIPANTS
        text("${ContestsFormat.units(t, units)} each · $playing playing including you · $watching watching", wrap = true)
        if (startsAt != null) text("Starts ${ContestsFormat.dayClock(startsAt)}", Tokens.Type.DETAIL)
        if (endsAt != null) text("Deadline ${ContestsFormat.dayClock(endsAt)}", Tokens.Type.DETAIL)
        if (tooMany) text("At most ${ContestsLayout.MAX_PARTICIPANTS} people can play.", color = Tokens.Tint.AMBER, wrap = true)
        button(if (nav.createInvites.isEmpty()) "Create lobby" else "Create and invite", variant = ButtonVariant.ACCENT) {
            val request = CreateContestRequest(
                type = t.id, name = title, goal = GoalInput("units", units),
                startsAt = startsAt, endsAt = endsAt, allowLateJoin = nav.createLateJoin, draft = false, profileId = null,
                invites = nav.createInvites.map { (uuid, role) -> InviteSpec(uuid, role) },
            )
            h.act({ h.src.createContest(request, it) }) {
                h.resetCreate()
                h.go(N.CONTEST, it.contestId)
            }
        }.enabled(valid && available && !tooMany && !nav.busy && !h.src.connection().stale)
    }.pad(14)
    if (wide) row(gap = 12, align = Align.START) { setup().grow(); invites().grow() }
    else { setup(); invites() }
}

private fun KitBuilder.scheduleField(h: ContestsHost, key: String, label: String, placeholder: String) {
    row(gap = 6) {
        text(label).grow()
        textField(h.field(key), placeholder) { h.setField(key, it) }.key(key).label("$label time").fixedWidth(128)
    }
}

private fun KitBuilder.inviteList(h: ContestsHost): Boolean {
    val body = h.src.friends().value
    val friends = body?.friends.orEmpty()
    val selected = h.nav.createInvites
    if (body == null && selected.isNotEmpty()) text("Waiting for your friends list…", wrap = true)
    else if (friends.isEmpty()) text("You can add friends later from the lobby.", wrap = true)
    else scroll {
        column(gap = 4) {
            for (f in friends) row(gap = 7) {
                val role = selected[f.uuid]
                socialFace(f.uuid, f.name, 18)
                fun select(checked: Boolean) {
                    if (checked) selected[f.uuid] = ContestView.PARTICIPANT else selected.remove(f.uuid)
                    h.refresh()
                }
                checkbox(role != null, "", ::select).label(f.name)
                text(f.name).grow().tooltip(f.name).onClick { select(role == null) }
                if (role != null) contestRole(f.name, role, true) { selected[f.uuid] = it; h.refresh() }
            }.fixedHeight(32).key(f.uuid)
        }
    }.pad(4).fixedHeight(minOf(224, 4 + friends.size * 36))
    var available = true
    for (uuid in selected.keys) {
        if (friends.any { it.uuid == uuid }) continue
        available = false
        val name = h.field("create.player.$uuid").ifBlank { "Unavailable friend" }
        listRow(name, if (body == null) null else "Not on your Soul friends list", wrap = true, trailing = {
            button("Remove") { selected.remove(uuid); h.refresh() }
        }).key(uuid)
    }
    return available
}
