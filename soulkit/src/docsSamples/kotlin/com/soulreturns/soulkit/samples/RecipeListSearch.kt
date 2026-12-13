package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.virtualList
import net.minecraft.network.chat.Component

// region recipe
class FriendEntry(val name: String, val island: String, val online: Boolean)

class FriendListScreen(private val friends: List<FriendEntry>, private val message: (FriendEntry) -> Unit) :
    KitScreen(Component.literal("Friends")) {
    private val query = state("")

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW, gap = 12) {
                text("Friends", Tokens.Type.TITLE)
                // Bound to the state: typing redraws the field and rebuilds only the scope below.
                textField(query, "Search friends or islands", icon("search")).key("search").also { it.autoFocus = true }
                scope { results() }
            }.pad(22).fixedWidth(420)
        }
    }

    private fun KitBuilder.results() {
        val q = query.value.trim()
        val shown = if (q.isEmpty()) {
            friends
        } else {
            friends.filter { it.name.contains(q, ignoreCase = true) || it.island.contains(q, ignoreCase = true) }
        }
        if (shown.isEmpty()) {
            emptyState(
                icon("search"), "No friend matches \u201c$q\u201d", "Check the spelling, or clear the search.",
                actionLabel = "Clear search", onAction = { query.value = "" },
            ).fixedHeight(300)
            return
        }
        text("${shown.size} of ${friends.size}", Tokens.Type.DETAIL)
        // Only the rows in view are built, however long the list; keys keep each row's state with its friend.
        virtualList(shown.size, estimate = 40, key = { shown[it].name }) { i ->
            val f = shown[i]
            listRow(
                f.name, f.island,
                leading = { face(f.name, 24, presence = if (f.online) Presence.ONLINE else Presence.OFFLINE) },
                trailing = { if (f.online) chip("ONLINE", Tokens.Tint.GREEN) },
            ) { message(f) }
        }.fixedHeight(300)
    }
}
// endregion
