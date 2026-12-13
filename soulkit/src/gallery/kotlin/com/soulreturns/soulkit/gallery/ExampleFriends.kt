package com.soulreturns.soulkit.gallery

import com.mojang.authlib.GameProfile
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.ToastAction
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.contextMenu
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.invalid
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.maxLength
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tabs
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.soulkit.ui.window
import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.item.component.ResolvableProfile
import java.util.Locale
import java.util.UUID

// Three real players (their skins load through Minecraft's lookup) and invented ones (default skins, no lookup).
private val REAL = listOf("Notch", "jeb_", "Dinnerbone")
private val FIRST = listOf("Ash", "Bram", "Cinder", "Dusk", "Ember", "Fern", "Gale", "Hollow", "Iris", "Jade", "Kestrel", "Lark", "Moss", "Nova", "Onyx", "Pike", "Quill", "Rune", "Sable", "Thorn")
private val LAST = listOf("", "_", "wick")
private val PLACES = listOf("Dungeon Hub", "Crystal Hollows", "The Park", "Dwarven Mines", "Hub", "Crimson Isle", "The End", "Private Island")
private val REQUESTS = listOf("Kibo_", "Lumiya", "Tarnished", "Aurelia")
private val PRESENCE_ORDER = listOf(Presence.ONLINE, Presence.AWAY, Presence.BUSY, Presence.OFFLINE)

/** A friend (or a request): name, status dot, the line under the name and the face's profile. */
private class Friend(val name: String, val presence: Presence, val sub: String, val profile: ResolvableProfile) {
    val lower: String = name.lowercase(Locale.ROOT)
}

private fun presenceOf(i: Int): Presence {
    val k = i % 7
    return if (k <= 1) Presence.ONLINE else if (k == 2) Presence.AWAY else if (k == 3) Presence.BUSY else Presence.OFFLINE
}

private fun subOf(i: Int, p: Presence): String {
    val place = PLACES[i % PLACES.size]
    return if (p == Presence.ONLINE) {
        "In $place"
    } else if (p == Presence.AWAY) {
        "Away · $place"
    } else if (p == Presence.BUSY) {
        "Busy · do not disturb"
    } else if (i % 3 == 0) {
        "Last seen ${i % 23 + 1} h ago"
    } else {
        "Last seen ${i % 6 + 1} d ago"
    }
}

/** A real player's profile is looked up by name; an invented one is resolved here (default skin for its id). */
private fun profileFor(name: String): ResolvableProfile =
    if (name in REAL) {
        ResolvableProfile.createUnresolved(name)
    } else {
        ResolvableProfile.createResolved(GameProfile(UUID.nameUUIDFromBytes(("soulkit-example:$name").toByteArray()), name))
    }

/**
 * The friends example: a search field, tabs (All, Online, Requests) with counts, ~60 friends in a virtual list with
 * faces, status dots, sub lines and actions at the right, a context menu per row (Message, Party invite, Copy name,
 * Remove), and an empty state when the search finds nobody. Add friend opens a prompt.
 */
internal class FriendsExample(back: Screen?) : ExampleScreen(back, "SoulKit friends") {
    private val query = state("")
    private val tab = state(0)
    private val removed = state(emptySet<String>())
    private val accepted = state(emptySet<String>())
    private val declined = state(emptySet<String>())
    private val selected = state("")
    private val addName = state("")

    private val friends: List<Friend> = buildList {
        for (n in REAL) add(n)
        for (i in 0 until 57) add(FIRST[i % FIRST.size] + LAST[i / FIRST.size])
    }.mapIndexed { i, n ->
        val p = presenceOf(i)
        Friend(n, p, subOf(i, p), profileFor(n))
    }

    private val requests: List<Friend> = REQUESTS.mapIndexed { i, n ->
        Friend(n, Presence.ONLINE, "Wants to be friends · ${i * 3 + 2} h ago", profileFor(n))
    }

    override fun KitBuilder.build() {
        val q = query.value.trim().lowercase(Locale.ROOT)
        val gone = removed.value
        val acc = accepted.value
        val dec = declined.value
        val all = (friends + requests.filter { it.name in acc })
            .filter { it.name !in gone }
            .sortedWith(compareBy<Friend> { PRESENCE_ORDER.indexOf(it.presence) }.thenBy { it.lower })
        val online = all.filter { it.presence != Presence.OFFLINE }
        val open = requests.filter { it.name !in acc && it.name !in dec }
        val t = tab.value
        val source = if (t == 0) all else if (t == 1) online else open
        val shown = if (q.isEmpty()) source else source.filter { it.lower.contains(q) }
        frame(560, 620) { w, h ->
            window(
                title = "Friends",
                icon = icon("users"),
                actions = { button("Add friend", icon("plus")) { addFriend() } },
                onClose = { onClose() },
                scrolls = false,
                footer = {
                    text("${online.size} of ${all.size} online", Tokens.Type.DETAIL)
                    spacer()
                    text("Right-click a friend for more", Tokens.Type.DETAIL)
                    kbd("Esc")
                    text("close", Tokens.Type.DETAIL)
                },
            ) {
                textField(query.value, "Search friends", icon("search")) { query.value = it }.also { it.autoFocus = true }.key("search")
                tabs(
                    listOf(StripItem("All", count = all.size), StripItem("Online", count = online.size), StripItem("Requests", count = open.size)),
                    t, "Friends",
                ) { tab.value = it }
                if (shown.isEmpty()) {
                    emptyFor(q, t)
                } else if (t == 2) {
                    virtualList(shown.size, estimate = 40, gap = 2, key = { "req-" + shown[it].name }) { i -> requestRow(shown[i]) }.grow().key("requests")
                } else {
                    virtualList(shown.size, estimate = 40, gap = 2, key = { shown[it].name }) { i -> friendRow(shown[i]) }.grow().key("list-$t")
                }
            }.sized(w, h).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.emptyFor(q: String, t: Int) {
        if (q.isNotEmpty()) {
            emptyState(
                icon("search"), "Nobody called \"${query.value.trim()}\"", "Check the spelling, or look in another tab.", actionLabel = "Clear search",
                onAction = { query.value = "" },
            ).grow()
        } else if (t == 2) {
            emptyState(icon("users"), "No requests", "Requests you get show up here.", Tokens.Tint.GREEN).grow()
        } else {
            emptyState(icon("offline"), "Nobody online", "Friends who come online show up here.").grow()
        }
    }

    private fun KitBuilder.friendRow(f: Friend) {
        val off = f.presence == Presence.OFFLINE
        listRow(
            f.name, f.sub,
            selected = selected.value == f.name,
            leading = { face(f.profile, 26, presence = f.presence).key("face") },
            trailing = {
                iconButton(icon("chat"), "Message ${f.name}") { message(f) }
                iconButton(icon("users"), if (off) "${f.name} is offline" else "Invite ${f.name} to your party") { invite(f) }.enabled(!off)
            },
        ) { selected.value = f.name }.contextMenu {
            item("Message", icon("chat")) { message(f) }
            item("Party invite", icon("users"), enabled = !off) { invite(f) }
            item("Copy name", icon("copy")) {
                KitClipboard.write(f.name)
                toasts.push("Copied \"${f.name}\"", null, icon("copy"))
            }
            separator()
            item("Remove", icon("trash"), danger = true) { remove(f) }
        }
    }

    private fun KitBuilder.requestRow(f: Friend) {
        listRow(
            f.name, f.sub,
            leading = { face(f.profile, 26).key("face") },
            trailing = {
                button("Accept", icon("check"), ButtonVariant.ACCENT) {
                    accepted.update { it + f.name }
                    toasts.push("${f.name} is your friend now", null, icon("users"), Tokens.State.OK)
                }
                iconButton(icon("close"), "Decline") {
                    declined.update { it + f.name }
                    toasts.push("Declined ${f.name}", null, icon("close"), action = ToastAction("Undo") { declined.update { it - f.name } })
                }
            },
        )
    }

    private fun message(f: Friend) {
        toasts.push("Message to ${f.name}", "Your chat with them opens here (an example: nothing is sent).", icon("chat"), Tokens.Tint.VIOLET)
    }

    private fun invite(f: Friend) {
        toasts.push("Party invite sent", "${f.name} has 60 s to accept.", icon("users"), Tokens.Tint.GREEN)
    }

    private fun remove(f: Friend) {
        tree.confirm("Remove ${f.name}?", "They leave your friends list; you can add them again later.", "Remove", danger = true) {
            removed.update { it + f.name }
            if (selected.peek() == f.name) selected.value = ""
            toasts.push("Removed ${f.name}", null, icon("trash"), Tokens.State.DANGER, action = ToastAction("Undo") { removed.update { it - f.name } })
        }
    }

    /** The prompt: one text field, Add enabled once it holds a valid name, Enter adds, Esc cancels. */
    private fun addFriend() {
        addName.value = ""
        tree.dialog(
            "Add a friend", "They get a request and show up under Requests on their side.", icon("plus"), width = 320, key = "add-friend",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Send request", DialogRole.PRIMARY, enabled = { nameProblem(addName.value) == null }) {
                    toasts.push("Request sent to ${addName.peek().trim()}", null, icon("plus"), Tokens.State.OK)
                    true
                },
            ),
        ) {
            val v = addName.value
            textField(v, "Player name", icon("user")) { addName.value = it }
                .maxLength(16)
                .invalid(if (v.isEmpty()) null else nameProblem(v))
        }
    }

    private fun nameProblem(name: String): String? {
        val n = name.trim()
        if (n.length < 3) return "Names have 3 to 16 characters"
        if (!n.all { it.isLetterOrDigit() || it == '_' }) return "Letters, digits and _ only"
        if (friends.any { it.name.equals(n, ignoreCase = true) }) return "$n is already your friend"
        return null
    }
}
