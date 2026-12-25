package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.ContestErrors
import com.soulreturns.features.contests.gui.ContestsNavState as N
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.MojangUuid
import net.minecraft.world.item.component.ResolvableProfile

internal fun windowWidth(width: Int) = minOf(940, width - 24)

internal fun socialProfile(uuid: String, name: String): ResolvableProfile =
    MojangUuid.parse(uuid)?.let { ResolvableProfile.createUnresolved(it) } ?: ResolvableProfile.createUnresolved(name)

internal fun KitBuilder.socialFace(uuid: String, name: String, size: Int = 24) =
    face(socialProfile(uuid, name), size).label(name)

internal fun KitBuilder.socialWindow(h: ContestsHost, width: Int, height: Int, close: () -> Unit) {
    val nav = h.nav
    val friends = nav.page == N.FRIENDS
    val conn = h.src.connection()
    val invites = h.src.contests().value?.invitations?.size ?: 0
    val view = nav.contestId?.let { id ->
        h.src.snapshot(id).value?.let { ContestView(it, h.src.selfUuid, h.src.queued(id)) }
    }
    center {
        surface(gap = 10) {
            row(gap = 10) {
                icon(icon(if (friends) "users" else "trophy"), 17)
                text(if (friends) "Friends" else "Contests", Tokens.Type.TITLE, Tokens.Text.STRONG)
                spacer()
                if (friends) {
                    if (conn.stale) chip(if (conn.state == Connection.OFFLINE) "Offline" else "Reconnecting", Tokens.Tint.AMBER)
                    else chip("Connected", Tokens.Tint.GREEN, dot = true)
                    button(if (invites > 0) "Contests · $invites" else "Contests", icon("trophy")) { h.go(N.HOME) }.key("contests")
                } else {
                    button("Friends", icon("left"), ButtonVariant.GHOST) { h.go(N.FRIENDS) }.key("friends")
                    if (nav.page == N.HOME) {
                        button("New contest", icon("plus"), ButtonVariant.ACCENT) {
                            h.resetCreate()
                            h.go(N.CREATE)
                        }.enabled(!conn.stale).key("new-contest")
                    }
                }
                iconButton(icon("close"), "Close", spin = true, onClick = close)
            }.fixedHeight(34)
            if (!friends) {
                val selected = when (nav.page) {
                    N.HISTORY, N.PAST -> 1
                    N.PLAYER -> if (nav.fromHistory) 1 else 0
                    N.CHECKS -> 2
                    else -> 0
                }
                tabs(listOf(
                    StripItem("Overview", icon("trophy"), invites.takeIf { it > 0 }),
                    StripItem("History", icon("clock")),
                    StripItem("Result checks", icon("shield")),
                ), selected, "Contests") { h.go(N.tabs[it]) }.key("contest-tabs")
            }
            connectionBanner(h, conn, view)
            scroll {
                column(gap = 12) {
                    when (nav.page) {
                        N.FRIENDS -> friendsPage(h)
                        N.HOME -> overviewPage(h)
                        N.HISTORY -> historyPage(h)
                        N.CHECKS -> checksPage(h)
                        N.CREATE -> createPage(h)
                        else -> when {
                            view == null -> {
                                val error = nav.contestId?.let { h.src.snapshot(it).error }
                                if (error == null) text("Loading…")
                                else banner("This contest couldn't be loaded.", ContestErrors.describe(error), icon("warn"), Tokens.Tint.AMBER) {
                                    button("Try again") { nav.contestId?.let(h.src::refreshContest) }
                                }
                            }
                            nav.page == N.PLAYER -> playerPage(h, view)
                            else -> contestPage(h, view)
                        }
                    }
                }.pad(3, 3, 7, 6)
            }.grow().key("${nav.page}:${nav.contestId}:${nav.player}")
        }.sized(windowWidth(width), minOf(612, height - 24)).padHV(18, 14).enter(Enter.WINDOW)
    }
}

private fun KitBuilder.connectionBanner(h: ContestsHost, c: Connection, view: ContestView?) {
    when (c.state) {
        Connection.RECONNECTING -> banner("Live updates paused.", c.since?.let {
            "Reconnecting to Soul's server. Showing data as of ${ContestsFormat.clock(it)}."
        } ?: "Reconnecting to Soul's server. Showing the last data.", icon("refresh"), Tokens.Tint.AMBER)
        Connection.BACK -> banner("Back online.", "Reloaded at ${ContestsFormat.clock(c.since)}.", icon("check"), Tokens.Tint.GREEN)
        Connection.OFFLINE -> {
            val text = buildString {
                append(c.dataAt?.let { "Showing data as of ${ContestsFormat.clock(it)}." } ?: "Soul's server is unreachable.")
                if (view != null && view.queued.isNotEmpty()) {
                    append(" ${ContestsFormat.units(view.type, view.queued.size)} saved on this computer will be sent when Soul reconnects.")
                }
            }
            banner("You're offline.", text, icon("offline"), Tokens.Tint.AMBER) { button("Try again") { h.src.retryNow() } }
        }
    }
}
