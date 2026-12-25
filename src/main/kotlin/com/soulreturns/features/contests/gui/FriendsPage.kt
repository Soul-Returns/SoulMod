package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.features.contests.model.Friend
import com.soulreturns.features.contests.model.FriendsBody
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*

private const val ADD = "friends.add"

internal fun KitBuilder.friendsPage(h: ContestsHost) {
    val remote = h.src.friends()
    val body = remote.value
    val down = remote.error != null || h.src.connection().stale
    if (remote.error != null && !h.src.connection().stale) {
        banner("Can't reach Soul's server", if (body != null) "Friend list from ${ContestsFormat.clock(remote.fetchedAt)}. Presence is unknown." else "Requests and invites need the server.", KitIcons["offline"], Tint.AMBER) {
            button("Try again") { h.src.refreshFriends() }.enabled(!remote.loading)
        }
    }
    val name = h.field(ADD)
    val enabled = !down && !h.nav.busy
    row(8) {
        textField(name, "Add a friend by Minecraft name", KitIcons["user"]) {
            h.nav.addResult = null
            h.setField(ADD, it)
        }.key(ADD).label("Minecraft name").onSubmit { sendRequest(h, it) }.enabled(enabled).grow()
        button("Send request", variant = ButtonVariant.ACCENT) { sendRequest(h, h.field(ADD)) }
            .enabled(enabled && name.isNotBlank())
    }
    h.nav.addResult?.let { result ->
        row(8) {
            icon(KitIcons["info"])
            text(requestNote(h.nav.addName, result), wrap = true).grow()
            iconButton(KitIcons["close"], "Dismiss") { h.nav.addResult = null; h.refresh() }.sized(24, 24)
        }
    }
    if (body == null) {
        if (remote.loading) text("Loading friends…")
        return
    }
    if (!down && h.mainW >= 632) {
        row(12, Align.START) {
            friendList(h, body.friends, false).grow()
            friendSettings(h, body).grow()
        }
    } else {
        friendList(h, body.friends, down)
        if (!down) friendSettings(h, body)
    }
}

private fun sendRequest(h: ContestsHost, value: String) {
    val name = value.trim()
    if (name.isEmpty() || h.nav.busy || h.src.connection().stale || h.src.friends().error != null) return
    h.nav.busy = true
    h.nav.addResult = null
    h.nav.addName = name
    h.refresh()
    h.src.addFriend(name) { result ->
        h.nav.busy = false
        h.nav.addResult = if (result.ok) result.friendResult ?: "sent" else when (result.code) {
            "not_a_user", "already_friends", "already_requested", "you_blocked", "not_found", "invalid_name",
            "self", "friend_limit", "lookup_unavailable" -> result.code
            else -> "error:${result.message ?: "That didn't work."}"
        }
        if (result.ok) h.setField(ADD, "")
        h.refresh()
    }
}

private fun requestNote(name: String, result: String): String = when (result) {
    "sent" -> "Request sent to $name. They can accept in chat or under Friends next time they play."
    "accepted" -> "$name had already asked you. You're friends now."
    "not_a_user" -> "$name doesn't use Soul. Both players need the mod."
    "already_friends" -> "$name is already your friend."
    "already_requested" -> "You already sent $name a request."
    "you_blocked" -> "You blocked $name. Unblock them first under Blocked."
    "not_found" -> "No Minecraft account is called \"$name\"."
    "invalid_name" -> "\"$name\" isn't a Minecraft name."
    "self" -> "That's you."
    "friend_limit" -> "You've reached the limit of 200 friends and requests."
    "lookup_unavailable" -> "Couldn't check whether \"$name\" exists right now. Try again in a minute."
    else -> result.removePrefix("error:")
}

private fun KitBuilder.friendList(h: ContestsHost, friends: List<Friend>, down: Boolean) = surface(SurfaceStyle.TILE, 12) {
    if (friends.isEmpty()) {
        emptyState(KitIcons["users"], "No Soul friends yet", "Soul friends are separate from Hypixel friends. Both players need Soul. Add a friend by name above. They can accept in chat or here.")
    } else if (down) {
        friendGroup(h, "Last known friends", friends, null)
    } else {
        val (online, offline) = friends.partition { it.presence.online }
        if (online.isNotEmpty()) friendGroup(h, "Online", online, Presence.ONLINE)
        if (offline.isNotEmpty()) friendGroup(h, "Offline", offline, Presence.OFFLINE)
    }
}.pad(14)

private fun KitBuilder.friendGroup(h: ContestsHost, title: String, friends: List<Friend>, status: Presence?) = column(4) {
    caption("$title · ${friends.size}")
    for (f in friends) {
        val known = status != null
        listRow(f.name, if (known) friendLocation(f, h.nowMs) else "Presence unknown", wrap = true,
            leading = { face(socialProfile(f.uuid, f.name), 24, presence = status).label(f.name) },
            trailing = {
                row(4) {
                    iconButton(KitIcons["trophy"], "Invite ${f.name} to a contest") { inviteFriend(h, f.uuid) }.sized(28, 28).enabled(known)
                    if (known) iconButton(KitIcons["more"], "More for ${f.name}") { friendMenu(h, f) }.sized(28, 28)
                    else iconButton(KitIcons["user"], "View ${f.name}'s profile") { h.openProfile(f.name) }.sized(28, 28)
                }
            },
        ).key(f.uuid)
    }
}

private fun friendLocation(friend: Friend, now: Long): String {
    val p = friend.presence
    val where = when {
        !p.online -> p.lastOnlineAt?.let { "Last online ${ContestsFormat.ago(it, now)}" } ?: "Offline"
        p.areaHidden -> "Online · location hidden"
        p.area != null -> p.area + (p.subLocation?.let { " · $it" } ?: "")
        p.inGame -> "Online"
        else -> "Online · not in game"
    }
    val shared = friend.contests.firstOrNull { it.state == ContestView.RUNNING } ?: return where
    return "$where · ${if (shared.role == ContestView.SPECTATOR) "Watching" else "Playing in"} ${shared.name}"
}

private fun KitBuilder.friendSettings(h: ContestsHost, body: FriendsBody) = column(12) {
    surface(SurfaceStyle.TILE, 8) {
        caption("Requests")
        for (r in body.incoming) {
            row(9) {
                socialFace(r.uuid, r.name)
                text(r.name, Type.TOOL_TITLE).grow()
                r.at?.let { text(ContestsFormat.ago(it, h.nowMs), Type.DETAIL) }
            }
            row(6) {
                button("Accept", variant = ButtonVariant.ACCENT) { h.act({ h.src.acceptFriend(r.uuid, it) }) }
                button("Decline") { h.act({ h.src.declineFriend(r.uuid, it) }) }
                button("Block…", variant = ButtonVariant.GHOST) { blockFriend(h, r.uuid, r.name) }
            }
        }
        for (r in body.outgoing) {
            listRow(r.name, "Request sent" + (r.at?.let { " ${ContestsFormat.ago(it, h.nowMs)}" } ?: ""), wrap = true,
                leading = { socialFace(r.uuid, r.name) }, trailing = {
                    button("Cancel", variant = ButtonVariant.GHOST) { h.act({ h.src.cancelFriendRequest(r.uuid, it) }) }
                })
        }
        if (body.incoming.isEmpty() && body.outgoing.isEmpty()) text("No open requests.")
    }.pad(14)
    surface(SurfaceStyle.TILE, 9) {
        caption("What friends see")
        val share = body.me.shareArea
        listRow("Share my location", if (share) "Friends see your area and spot, except on Alpha." else "Friends see only whether you're online.", wrap = true, trailing = {
            toggle(share, "Share my location") { value -> h.act({ h.src.setShareArea(value, it) }) }
        })
        separator()
        text("Contest members see runs and loot. Your /sp sharing setting controls who sees your stats.", Type.DETAIL, wrap = true)
    }.pad(14)
    if (body.blocked.isNotEmpty()) surface(SurfaceStyle.TILE, 5) {
        caption("Blocked")
        for (r in body.blocked) listRow(r.name, leading = { socialFace(r.uuid, r.name) }, trailing = {
            button("Unblock", variant = ButtonVariant.GHOST) { h.act({ h.src.unblockPlayer(r.uuid, it) }) }
        })
    }.pad(14)
}

private fun friendMenu(h: ContestsHost, f: Friend) = h.menu(f.name, listOf(
    "Message (/msg)" to { h.openChat("/msg ${f.name} ") },
    "View profile (/sp)" to { h.openProfile(f.name) },
    "Remove friend…" to {
        h.confirm("Remove ${f.name}?", "You stop being Soul friends: no invites, no presence. Contests you share are not affected.", "Remove") {
            h.act({ h.src.removeFriend(f.uuid, it) })
        }
    },
    "Block…" to { blockFriend(h, f.uuid, f.name) },
))

private fun blockFriend(h: ContestsHost, uuid: String, name: String) =
    h.confirm("Block $name?", "They can't send you friend requests or contest invites, and don't see you online. They are not told.", "Block") {
        h.act({ h.src.blockPlayer(uuid, it) })
    }

internal fun inviteFriend(h: ContestsHost, uuid: String) {
    h.resetCreate()
    h.nav.createInvites[uuid] = ContestView.PARTICIPANT
    h.go(N.CREATE)
}
