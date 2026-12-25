package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.model.Member
import com.soulreturns.features.contests.model.Presence
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.lobbyPage(h: ContestsHost, v: ContestView) {
    val me = v.member(v.selfUuid)
    val invited = me?.status == ContestView.INVITED
    val manage = v.canManage && !invited
    val active = !h.nav.busy && !h.src.connection().stale
    val ready = v.members.count { it.status == ContestView.JOINED && it.role != ContestView.SPECTATOR && it.ready }
    surface(SurfaceStyle.TILE, gap = 12) {
        text(buildString {
            append("${v.type.title} · ${ContestsFormat.units(v.type, v.goal)} each · ")
            append(v.c.startsAt?.let { "Starts ${ContestsFormat.dayClock(it)}" } ?: "Manual start")
            v.c.endsAt?.let { append(" · Deadline ${ContestsFormat.dayClock(it)}") }
        }, wrap = true)
        row(gap = 8) {
            caption("People")
            spacer()
            text("$ready ready · max ${v.c.maxPlayers}", Tokens.Type.DETAIL)
        }
        for (m in v.members) {
            if (m.status == ContestView.LEFT || m.status == ContestView.REMOVED) continue
            val editable = manage && !v.isMe(m.uuid) && m.role != ContestView.OWNER &&
                (v.role == ContestView.OWNER || m.role != ContestView.MANAGER)
            lobbyMember(h, v, m, editable, active)
        }
        if (manage && v.can("invite")) {
            flow(gap = 10) {
                button("Invite friends") { inviteFriends(h, v) }.enabled(active)
                text(if (v.role == ContestView.OWNER) "Only you can make managers." else "Only the owner can make managers.", Tokens.Type.DETAIL, wrap = true)
            }
        }
    }.pad(16)
    val id = v.c.id
    if (me?.status == ContestView.INVITED) {
        text("${v.owner.name} invited you as a ${me.role}.", wrap = true)
        flow(gap = 8) {
            button("Decline", variant = ButtonVariant.GHOST) {
                h.act({ h.src.declineInvite(id, it) }) { h.go(ContestsNavState.HOME) }
            }.enabled(active)
            if (me.role != ContestView.SPECTATOR) {
                button("Watch") { h.act({ h.src.join(id, ContestView.SPECTATOR, it) }) }.enabled(active)
            }
            button(if (me.role == ContestView.SPECTATOR) "Watch" else "Join", variant = ButtonVariant.ACCENT) {
                val role = if (me.role == ContestView.SPECTATOR) ContestView.SPECTATOR else ContestView.PARTICIPANT
                h.act({ h.src.join(id, role, it) })
            }.enabled(active)
        }
        return
    }
    if (v.isSpectator) text("You're watching. You'll see everything live once it starts.", wrap = true)
    else if (!manage && v.c.startsAt == null) text("Waiting for ${v.owner.name} to start.", wrap = true)
    fun KitBuilder.actions(wide: Boolean) {
        if (manage && v.can("cancel")) button("Cancel contest…") { cancelPrompt(h, v) }.enabled(active)
        if (v.role != ContestView.OWNER && v.can("leave")) {
            button(if (v.isSpectator) "Stop watching" else "Leave", variant = ButtonVariant.GHOST) {
                leaveConfirm(h, v)
            }.enabled(active)
        }
        if (wide) spacer()
        if (manage && v.can("edit")) button("Edit setup") { editSetup(h, v) }.enabled(active)
        if (me?.profileLocked == false && !v.isSpectator && v.can("join")) {
            button("Lock my profile") { h.act({ h.src.join(id, ContestView.PARTICIPANT, it) }) }
                .tooltip("Lock your current SkyBlock profile for this contest.").enabled(active)
        }
        if (me != null && !v.isSpectator && v.can("ready")) {
            button(if (me.ready) "Ready" else "I'm ready", if (me.ready) icon("check") else null, ButtonVariant.ACCENT) {
                h.act({ h.src.setReady(id, !me.ready, it) })
            }.enabled(active)
        }
        if (manage && v.can("start")) {
            button("Start now", variant = ButtonVariant.ACCENT) { confirmLobbyStart(h, v, ready) }.enabled(active)
        }
    }
    if (h.mainW >= 620 || !manage) row(gap = 8) { actions(true) } else flow(gap = 8) { actions(false) }
}

private fun KitBuilder.lobbyMember(h: ContestsHost, v: ContestView, m: Member, editable: Boolean, active: Boolean) {
    val status = when {
        m.status != ContestView.JOINED -> ContestsFormat.capitalize(m.status)
        m.role == ContestView.SPECTATOR -> "Watching"
        m.ready -> "Ready"
        else -> "Not ready"
    }
    val sub = ContestsFormat.capitalize(m.role)
    val presence = lobbyPresence(m.presence, h.nowMs)
    val narrow = editable && h.mainW < 540
    fun KitBuilder.controls() {
        contestRole(m.name, m.role, v.role == ContestView.OWNER) { role ->
            h.act({ h.src.setRole(v.c.id, m.uuid, role, it) })
        }.enabled(active)
        if (v.can("remove")) {
            val withdraw = m.status == ContestView.INVITED
            iconButton(icon("close"), if (withdraw) "Take back the invite to ${m.name}" else "Remove ${m.name}") {
                h.confirm(if (withdraw) "Take back the invite to ${m.name}?" else "Remove ${m.name}?",
                    "They leave the lobby. You can invite them again.", if (withdraw) "Take back invite" else "Remove") {
                    h.act({ h.src.removeMember(v.c.id, m.uuid, "", it) })
                }
            }.enabled(active)
        }
    }
    column(gap = 4) {
        listRow(
            if (v.isMe(m.uuid)) "${m.name} · You" else m.name,
            if (editable && !narrow) presence else sub,
            leading = { socialFace(m.uuid, m.name) },
            trailing = {
                row(gap = 8) {
                    chip(status)
                    if (editable && !narrow) controls()
                }
            },
        ).tooltip("${m.name} · $sub · $presence")
        if (narrow) row(gap = 8) { spacer(); controls() }
    }.key(m.uuid)
}

private fun lobbyPresence(p: Presence, now: Long) = when {
    !p.online -> p.lastOnlineAt?.let { "Last online ${ContestsFormat.ago(it, now)}" } ?: "Offline"
    p.areaHidden -> "Online · location hidden"
    p.area != null -> p.area + (p.subLocation?.let { " · $it" } ?: "")
    p.inGame -> "Online"
    else -> "Online · not in game"
}

private fun confirmLobbyStart(h: ContestsHost, v: ContestView, ready: Int) {
    val waiting = v.members.filter { it.status == ContestView.JOINED && it.role != ContestView.SPECTATOR && !it.ready }
    val unanswered = v.members.filter { it.status == ContestView.INVITED }
    val message = buildString {
        append("$ready ${if (ready == 1) "player is" else "players are"} ready.")
        if (waiting.isNotEmpty()) append(" Not ready: ${waiting.joinToString { it.name }}.")
        if (unanswered.isNotEmpty()) {
            append(" No answer from ${unanswered.joinToString { it.name }}.")
            append(if (v.c.allowLateJoin) " They can ask to join late." else " They will miss the contest because late joining is off.")
        }
        append(" Prices freeze and ${v.type.unit.plural} start counting now.")
    }
    h.confirm("Start ${v.c.name} now?", message, "Start") { h.act({ h.src.start(v.c.id, it) }) }
}
