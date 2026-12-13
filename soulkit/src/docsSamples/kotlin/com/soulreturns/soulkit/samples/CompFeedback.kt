package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TickerLine
import com.soulreturns.soulkit.ui.TimeFormat
import com.soulreturns.soulkit.ui.TimeStyle
import com.soulreturns.soulkit.ui.ToastAction
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.countNumber
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.elapsedTime
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.progressBar
import com.soulreturns.soulkit.ui.progressRing
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.skeletonCircle
import com.soulreturns.soulkit.ui.skeletonLines
import com.soulreturns.soulkit.ui.spinner
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.ticker
import com.soulreturns.soulkit.ui.toastCard
import com.soulreturns.soulkit.ui.toastStack

// The samples of components-feedback.md (tooltips, menus, popovers, dialogs and the palette are in CompOverlays.kt).

// region toastScreen
private val screenToasts = KitToasts(maxVisible = 3)

fun KitBuilder.withToasts(content: KitBuilder.() -> Unit) {
    stack {
        column { content() }
        // Last in the stack: it fills it and lets input through except over a card.
        toastStack(screenToasts, ToastCorner.TOP_RIGHT)
    }
}

fun announceSaved() {
    screenToasts.push("Saved", "Your layout is stored on this computer.", icon("check"), Tokens.State.OK)
}
// endregion

// region toastHud
fun announceFriend(name: String, openChat: () -> Unit) {
    // Any thread; shows over the world, outside any screen, placed like a HUD (soulkit:toasts).
    KitHud.toasts.push(
        "Friend online", "$name joined Dungeon Hub.", icon("users"), Tokens.Tint.GREEN,
        durationMs = 6000, action = ToastAction("Message", openChat),
    )
}
// endregion

// region toastCard
fun KitBuilder.toastSpecimens() {
    toastCard("Friend online", "Kibo_ joined Dungeon Hub.", icon("users"), Tokens.Tint.GREEN)
    toastCard("Lost the connection", "Retrying in 12 s.", icon("offline"), Tokens.State.WARN, action = "Retry", remaining = 0.8f)
}
// endregion

// region banner
private val bannerShown = state(true)

fun KitBuilder.offlineBanner(retry: () -> Unit) {
    scope {
        if (bannerShown.value) {
            banner(
                "Could not reach the server", "Features work as usual · retrying in 12 s", icon("offline"),
                Tokens.State.WARN, Tokens.Tint.PINK, onDismiss = { bannerShown.value = false },
            ) {
                button("Retry now", onClick = retry)
            }
        }
    }
}
// endregion

// region ticker
private val NEWS = listOf(
    TickerLine("Ghost Vision", ": see the invisible ghosts in The Mist"),
    TickerLine("Dark Mist", ": the bright floor of The Mist turns black"),
)

fun KitBuilder.newsLine(openNews: () -> Unit) {
    row(gap = 12) {
        chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
        ticker(NEWS, turnMs = 4500, onClick = openNews).grow()
    }.fixedWidth(460)
}
// endregion

// region progress
private val done = state(0.24f)

fun KitBuilder.progressParts() {
    scope {
        progressBar(done.value, "Nucleus runs · 12 of 50")
        progressRing(done.value, 44, 4f)
    }
    progressBar(0.62f, tint = Tokens.Tint.AMBER, thickness = 4)
    // null: indeterminate (a sweeping segment, a spinning arc).
    progressBar(null)
    progressRing(null, 20, tint = Tokens.Tint.GREEN)
}

fun finishRun() {
    done.update { (it + 0.02f).coerceAtMost(1f) }
}
// endregion

// region loading
fun KitBuilder.profileCard(name: String?) {
    surface(SurfaceStyle.TILE, gap = 12) {
        if (name == null) {
            row(gap = 12, align = Align.START) {
                skeletonCircle(32)
                column(gap = 9) {
                    skeleton(h = 11, fraction = 0.5f).alignSelf(Align.START)
                    skeletonLines(2)
                }.grow()
            }
            row(gap = 8) {
                spinner(14, Tokens.Tint.AMBER)
                text("Loading the profile…", Tokens.Type.DETAIL)
            }
        } else {
            text(name, Tokens.Type.TITLE)
        }
    }.pad(14)
}
// endregion

// region emptyState
fun KitBuilder.noContest(start: () -> Unit) {
    surface(SurfaceStyle.TILE) {
        emptyState(
            icon("trophy"), "No contest running.", "Race your friends for the most loot from Nucleus runs.",
            Tokens.Tint.AMBER, "New contest", icon("plus"), onAction = start,
        ).grow()
    }.pad(14).fixedHeight(210)
}
// endregion

// region timers
fun KitBuilder.timers(endsAtMs: Long, startedAtMs: Long) {
    countdown(endsAtMs, style = Tokens.Type.TITLE)
    countdown(endsAtMs, TimeStyle.CLOCK)
    elapsedTime(startedAtMs, TimeStyle.WORDS)
    // The same formats as plain text: "1:05:09" here, "1h 5m" with TimeStyle.WORDS.
    text(TimeFormat.format(3909, TimeStyle.COMPACT), Tokens.Type.BODY)
}
// endregion

// region counters
private val coins = state(212L)

fun KitBuilder.coinCounters() {
    scope {
        countNumber(coins.value)
        countNumber(coins.value * 3500, Tokens.Type.TITLE, format = KitNumbers::compact)
    }
    button("+1,000", variant = ButtonVariant.GHOST) { coins.update { it + 1000 } }
}
// endregion

// region keyHint
fun KitBuilder.footerHints() {
    row(gap = 14) {
        keyHint("Shift", "Tab", action = "back")
        keyHint("Enter", action = "open")
        keyHint("Ctrl", "K", action = "search")
        keyHint("G", "G", joiner = null)
    }
}
// endregion
