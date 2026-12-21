package com.soulreturns.features.dashboard

import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.features.contests.gui.ContestsNavState
import com.soulreturns.features.contests.gui.ContestsScreen
import com.soulreturns.features.messages.DmCommands
import com.soulreturns.features.messages.MessagesScreen
import com.soulreturns.features.messages.SoulMessages
import com.soulreturns.features.profileviewer.gui.ProfileViewerScreen
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.skeletonCircle
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import net.minecraft.client.Minecraft
import net.minecraft.world.item.component.ResolvableProfile
import java.util.Locale

private const val CARD_PAD = 12
private const val STRIP_GAP = 6
private val friendColumns = List(FRIEND_SLOTS) { Track.fr() }

internal fun KitBuilder.friendsTile(
    parent: DashboardScreen,
    friends: FriendsView,
    profile: (String?, String) -> ResolvableProfile,
) {
    tile(Tokens.Tint.GREEN, icon("users"), "Friends", friends.sub, arrow = false, chip = {
        row(gap = 8) {
            val request = friends.request
            if (!friends.stale && friends.requests > 0 && request != null) {
                val caption = if (friends.requests == 1) "request" else "requests"
                box(Tokens.Radius.CONTROL, fill = 0, hoverFill = Tokens.Surface.ROW_HOVER, gap = 6) {
                    badge(friends.requests, Tokens.Tint.GREEN)
                    text(caption, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                }.padHV(8, 0).fixedHeight(28).key("request")
                    .label("${friends.requests} friend $caption")
                    .onClick { parent.showRequest(request.uuid, profile) }
            }
            val adding = friends.kind == TileKind.EMPTY && !friends.stale && friends.requests == 0
            button(if (adding) "Add friend" else "All friends") { parent.openFriends() }.key("all-friends")
        }
    }) {
        gap(h = 4)
        when (friends.kind) {
            TileKind.READY, TileKind.LOADING -> grid(friendColumns, gap = STRIP_GAP) {
                if (friends.kind == TileKind.LOADING) {
                    repeat(FRIEND_SLOTS) {
                        column(gap = 4, align = Align.CENTER, justify = Justify.CENTER) {
                            skeletonCircle(32)
                            skeleton(48, 8)
                            skeleton(60, 7)
                        }
                    }
                } else {
                    for (person in friends.faces) {
                        box(Tokens.Radius.ROW, fill = 0, hoverFill = Tokens.Surface.ROW_HOVER, horizontal = false, gap = 3) {
                            face(profile(person.uuid, person.name), 32, presence = person.presence(friends.stale))
                            text(person.name, Tokens.Type.LABEL)
                            text(person.status, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                        }.apply {
                            align = Align.CENTER
                            justify = Justify.CENTER
                        }.padHV(6, 5).key(person.uuid)
                            .label("${person.name}, ${person.statusLabel(friends.stale)}")
                            .onClick { parent.showFriend(person.uuid, profile) }
                    }
                }
            }.grow()
            else -> {
                val title = when (friends.kind) {
                    TileKind.ERROR -> "Couldn't load friends"
                    TileKind.AWAY -> "Waiting for Soul"
                    else -> if (friends.requests > 0) "Friend requests" else "Play together"
                }
                column(gap = 4, align = Align.CENTER, justify = Justify.CENTER) {
                    text(title, Tokens.Type.LABEL)
                    text(friends.message, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true, maxLines = 2)
                }.grow()
            }
        }
    }.pad(CARD_PAD, CARD_PAD, CARD_PAD, STRIP_GAP).grow()
}

internal fun KitBuilder.messagesTile(
    parent: DashboardScreen,
    messages: MessagesView,
    profile: (String?, String) -> ResolvableProfile,
) {
    val compose = messages.state == null && messages.kind == TileKind.EMPTY && !messages.offline
    val action = when (messages.state) {
        MessagesView.OFF -> "Message settings"
        MessagesView.LOCKED -> "Unlock"
        else -> if (compose) "New message" else "All messages"
    }
    tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", messages.sub, arrow = false, chip = {
        button(action) {
            if (compose) parent.composeMessage() else parent.openMessages()
        }.key("all-messages")
    }) {
        gap(h = STRIP_GAP)
        when {
            messages.state == MessagesView.OFF -> emptyState(icon("chat"), "Messages are off", messages.message)
                .grow()
            messages.state == MessagesView.LOCKED -> emptyState(icon("lock"), "Messages are locked", messages.message)
                .grow()
            messages.kind == TileKind.LOADING -> column(gap = 2) {
                repeat(CHAT_SLOTS) {
                    row(gap = 10) {
                        skeleton(28, 28)
                        column(gap = 4) {
                            skeleton(60, 9)
                            skeleton(122, 8)
                        }
                    }.padHV(8, 0).fixedHeight(40)
                }
            }
            messages.kind == TileKind.READY -> column(gap = 2) {
                for (chat in messages.rows) {
                    val id = chat.identity()
                    box(Tokens.Radius.ROW, fill = 0, hoverFill = Tokens.Surface.ROW_HOVER, gap = 10) {
                        face(profile(chat.uuid, chat.name), 28)
                        column(gap = 1) {
                            text(chat.name, Tokens.Type.LABEL, if (chat.unread > 0) Tokens.Text.STRONG else Tokens.Text.BODY)
                            text(chat.preview, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                        }.grow()
                        row(justify = Justify.END) {
                            if (chat.unread > 0) badge(chat.unread, Tokens.Tint.VIOLET)
                        }.limits(minW = 18)
                        row(justify = Justify.END) {
                            text(chat.ago, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                        }.fixedWidth(48)
                    }.padHV(8, 0).fixedHeight(if (messages.offline) 36 else 40)
                        .key(id).label(chat.narration()).onClick { parent.showConversation(chat, profile) }
                }
                if (messages.offline) text("Soul messages are paused.", Tokens.Type.SMALL, Tokens.Text.SECONDARY).pad(8, 3, 8, 0)
            }
            else -> {
                val title = when (messages.kind) {
                    TileKind.AWAY -> "Soul messages are paused"
                    TileKind.ERROR -> "Couldn't load messages"
                    else -> "No conversations yet"
                }
                emptyState(icon("chat"), title, messages.message, Tokens.Tint.VIOLET).grow()
            }
        }
    }.pad(CARD_PAD).grow()
}

private fun FriendFace.presence(stale: Boolean): Presence? = when {
    stale -> null
    online -> Presence.ONLINE
    else -> Presence.OFFLINE
}

private fun FriendFace.statusLabel(stale: Boolean): String = if (stale) "Last known: $status" else status

private fun ChatRow.identity(): String = uuid?.let { "uuid:$it" } ?: "name:${name.lowercase(Locale.ROOT)}"

private fun ChatRow.narration(): String = buildString {
    append(name)
    if (unread > 0) append(", $unread unread")
    if (ago.isNotEmpty()) append(", $ago")
    if (preview.isNotEmpty()) append(": $preview")
}

private fun DashboardScreen.openFriends() = ContestsScreen.open(ContestsNavState.FRIENDS, parent = this)

private fun DashboardScreen.openMessages(name: String? = null) {
    when {
        !cfg.messages.window -> Minecraft.getInstance().setScreenAndShow(SoulConfigScreen.forFeature(this, "messages"))
        SoulMessages.locked() -> MessagesScreen.openUnlock(this)
        else -> MessagesScreen.open(name, this)
    }
}

private fun DashboardScreen.composeMessage() {
    if (!cfg.messages.window || SoulMessages.locked()) {
        openMessages()
        return
    }
    val name = state("")
    tree.dialog("New message", icon = icon("chat"), tint = Tokens.Tint.VIOLET, key = "dashboard-compose", actions = listOf(
        DialogAction("Cancel", DialogRole.CANCEL),
        DialogAction("Open conversation", DialogRole.PRIMARY, enabled = { DmCommands.validName(name.value.trim()) }) {
            openMessages(name.peek().trim())
            true
        },
    )) {
        textField(name, placeholder = "Minecraft name").label("Minecraft name")
    }
}

private fun DashboardScreen.showRequest(id: String, profile: (String?, String) -> ResolvableProfile) {
    fun request(view: FriendsView) = view.request?.takeIf { !view.stale && it.uuid == id }
    if (request(snapshot.peek().friends) == null) return
    tree.dialog("Friend request", icon = icon("users"), tint = Tokens.Tint.GREEN, key = "dashboard-request", actions = listOf(
        DialogAction("Later", DialogRole.CANCEL),
        DialogAction("Review in Friends", DialogRole.PRIMARY) { openFriends(); true },
    )) {
        val current = snapshot.select { request(it.friends) }
        if (current == null) {
            text("This request is no longer available here.", wrap = true)
        } else {
            row(gap = 10) {
                face(profile(current.uuid, current.name), 34)
                text("${current.name} wants to be your friend.", wrap = true).grow()
            }
        }
    }
}

private fun DashboardScreen.showFriend(id: String, profile: (String?, String) -> ResolvableProfile) {
    val initial = snapshot.peek().friends.faces.firstOrNull { it.uuid == id } ?: return
    tree.dialog(initial.name, key = "dashboard-friend", actions = listOf(
        DialogAction("Close", DialogRole.CANCEL),
        DialogAction("Profile") { ProfileViewerScreen.lookup(initial.name, this); true },
        DialogAction("Message", DialogRole.PRIMARY) {
            SoulMessages.remember(id, initial.name)
            openMessages(initial.name)
            true
        },
    )) {
        val current = snapshot.select { snap ->
            val view = snap.friends
            view.faces.firstOrNull { it.uuid == id }?.let { it to view.stale }
        }
        row(gap = 12) {
            val person = current?.first ?: initial
            val stale = current?.second ?: true
            face(profile(person.uuid, person.name), 40, presence = person.presence(stale))
            text(if (current == null) "Friend status unavailable" else person.statusLabel(stale), wrap = true).grow()
        }
    }
}

private fun DashboardScreen.showConversation(target: ChatRow, profile: (String?, String) -> ResolvableProfile) {
    fun rowOf(view: MessagesView): ChatRow? = if (view.state == null && view.kind == TileKind.READY) {
        view.rows.firstOrNull { row ->
            if (target.uuid != null && row.uuid != null) target.uuid == row.uuid else target.name.equals(row.name, ignoreCase = true)
        }
    } else null
    // The store's current lock also guards clicks between a lock change and the next dashboard snapshot.
    fun canPreview() = cfg.messages.window && !SoulMessages.locked()
    fun current() = if (canPreview()) rowOf(snapshot.peek().messages) else null
    previewed(current() ?: return)
    tree.dialog("Conversation preview", icon = icon("chat"), tint = Tokens.Tint.VIOLET, key = "dashboard-conversation", width = 392, actions = listOf(
        DialogAction("Close", DialogRole.CANCEL),
        DialogAction("Open conversation", DialogRole.PRIMARY, enabled = {
            snapshot.select { rowOf(it.messages) != null } && canPreview()
        }) {
            val chat = current() ?: return@DialogAction false
            openMessages(chat.name)
            true
        },
    )) {
        val selected = snapshot.select { rowOf(it.messages) }
        val chat = if (canPreview()) selected else null
        if (chat == null) {
            text("This conversation is no longer available to preview.", wrap = true)
        } else {
            row(gap = 12) {
                face(profile(chat.uuid, chat.name), 32)
                column(gap = 2) {
                    text(chat.name, Tokens.Type.LABEL)
                    text(chat.source, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                }.grow()
                if (chat.ago.isNotEmpty()) text(chat.ago, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
            }
            text(chat.preview, wrap = true).breakAnywhere = true
        }
    }
}
