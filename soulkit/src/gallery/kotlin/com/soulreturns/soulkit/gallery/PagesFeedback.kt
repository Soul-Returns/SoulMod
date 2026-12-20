package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.FaceFallback
import com.soulreturns.soulkit.ui.FaceShape
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.FrameSync
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.SlotMark
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TimeFormat
import com.soulreturns.soulkit.ui.TimeStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.countNumber
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.elapsedTime
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.itemGrid
import com.soulreturns.soulkit.ui.itemSlot
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.KeyCapsLook
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.keyCaps
import com.soulreturns.soulkit.ui.mcText
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.profileOf
import com.soulreturns.soulkit.ui.progressBar
import com.soulreturns.soulkit.ui.progressRing
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.skeletonCircle
import com.soulreturns.soulkit.ui.skeletonLines
import com.soulreturns.soulkit.ui.spinner
import com.soulreturns.soulkit.ui.state
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile

/** The live demos' values (gallery only; they outlive a page switch on purpose). */
private val progressValue = state(0.4f)
private val counted = state(212L)
private val marked = state(setOf(1, 4))

private val timerStart by lazy { state(System.currentTimeMillis()) }

private const val DEMO_TOTAL = 24
private const val RETRY_MS = 2500L
private const val STEP_MS = 900L

private enum class DemoPhase { OFFLINE, RETRYING, CANCELED, RUNNING, PAUSED, COMPLETE }

private data class DemoProgress(val done: Int = 8, val phase: DemoPhase = DemoPhase.OFFLINE, val nextMs: Long = 0L)

private val retryProgress = state(DemoProgress())

private class RetryProgressClock : Flex(horizontal = false), FrameSync {
    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val demo = retryProgress.peek()
        if (demo.nextMs == 0L) return
        val time = System.currentTimeMillis()
        if (time < demo.nextMs) return
        retryProgress.value = when (demo.phase) {
            DemoPhase.RETRYING -> demo.copy(phase = DemoPhase.RUNNING, nextMs = time + STEP_MS)
            DemoPhase.RUNNING -> {
                val done = minOf(demo.done + 2, DEMO_TOTAL)
                if (done == DEMO_TOTAL) DemoProgress(done, DemoPhase.COMPLETE)
                else demo.copy(done = done, nextMs = time + STEP_MS)
            }
            else -> return
        }
    }
}

private fun KitBuilder.retryDemo() {
    surface(SurfaceStyle.TILE) {
        add(RetryProgressClock()) {
            scope(gap = 8) {
                val demo = retryProgress.value
                val status = when (demo.phase) {
                    DemoPhase.OFFLINE -> "Connection lost"
                    DemoPhase.RETRYING -> "Reconnecting"
                    DemoPhase.CANCELED -> "Retry canceled"
                    DemoPhase.RUNNING -> "Preparing items"
                    DemoPhase.PAUSED -> "Preparation paused"
                    DemoPhase.COMPLETE -> "Preparation complete"
                }
                val action = when (demo.phase) {
                    DemoPhase.OFFLINE, DemoPhase.CANCELED -> "Retry now"
                    DemoPhase.RETRYING -> "Cancel retry"
                    DemoPhase.RUNNING -> "Pause"
                    DemoPhase.PAUSED -> "Resume"
                    DemoPhase.COMPLETE -> "Replay demo"
                }
                row(gap = 8) {
                    when (demo.phase) {
                        DemoPhase.OFFLINE -> icon(icon("offline"), 16, Tokens.State.WARN)
                        DemoPhase.RETRYING -> spinner(16).label("Reconnecting")
                        DemoPhase.COMPLETE -> icon(icon("check"), 16, Tokens.State.OK)
                        else -> Unit
                    }
                    text(status, Tokens.Type.TOOL_TITLE, wrap = true).grow()
                    button(action, variant = if (demo.phase == DemoPhase.RETRYING) ButtonVariant.DEFAULT else ButtonVariant.ACCENT) {
                        val time = System.currentTimeMillis()
                        retryProgress.update { current ->
                            val done = current.done
                            when (demo.phase) {
                                DemoPhase.OFFLINE, DemoPhase.CANCELED -> DemoProgress(done, DemoPhase.RETRYING, time + RETRY_MS)
                                DemoPhase.RETRYING -> DemoProgress(done, DemoPhase.CANCELED)
                                DemoPhase.RUNNING -> DemoProgress(done, DemoPhase.PAUSED)
                                DemoPhase.PAUSED -> DemoProgress(done, DemoPhase.RUNNING, time + STEP_MS)
                                DemoPhase.COMPLETE -> DemoProgress()
                            }
                        }
                    }.key("retry-action").label("$action, $status, ${demo.done} of $DEMO_TOTAL items prepared")
                }
                progressBar(demo.done.toFloat() / DEMO_TOTAL, "${demo.done} of $DEMO_TOTAL items prepared")
                    .key("prepared").label("Prepared items")
                val detail = when (demo.phase) {
                    DemoPhase.RUNNING -> "Resumed from the last prepared item."
                    DemoPhase.COMPLETE -> "All items were prepared."
                    else -> "Prepared items are kept."
                }
                text(detail, Tokens.Type.DETAIL, wrap = true)
            }
        }
    }.pad(12)
}

/** Two fixed names for faces looked up by name (default skins offline). */
private val NAMES = listOf("Notch", "jeb_")

/** Gallery pages: progress, skeleton, spinner, empty state, timers, tooltips, kbd, Minecraft parts. */
internal val FEEDBACK_PAGES: List<Page> = listOf(
    Page("progress", "Progress", "chart", "Feedback") { _ ->
        section("Retry keeps partial progress") { retryDemo() }
        statesRow(
            "progressBar(0.4f) · progressBar(null) · progressRing(0.4f) · progressRing(null)",
            "bar 0 %" to { progressBar(0f).fixedWidth(110) },
            "bar 40 %" to { progressBar(0.4f).fixedWidth(110) },
            "bar 100 %" to { progressBar(1f).fixedWidth(110) },
            "bar, indeterminate" to { progressBar(null).fixedWidth(110) },
            "ring 0 %" to { progressRing(0f) },
            "ring 40 %" to { progressRing(0.4f) },
            "ring 100 %" to { progressRing(1f) },
            "ring, indeterminate" to { progressRing(null) },
            perRow = 4,
        )
        section("Live: the fill glides to each new value") {
            row(gap = 8) {
                button("-10 %") { progressValue.update { (it - 0.1f).coerceAtLeast(0f) } }
                button("+10 %") { progressValue.update { (it + 0.1f).coerceAtMost(1f) } }
                button("Random", variant = ButtonVariant.ACCENT) { progressValue.value = (Math.random() * 100).toInt() / 100f }
            }
            grid(listOf(Track.fr(), Track.px(150)), gap = 18) {
                specimen("progressBar(value, \"Prepared fraction\")") {
                    progressBar(progressValue.value, "Prepared fraction")
                }
                specimen("progressRing(value, 44)", Align.CENTER) {
                    progressRing(progressValue.value, 44, 4f).label("Prepared fraction")
                }
            }
        }
        section("Tints, thickness, no title") {
            grid(Track.repeat(3), gap = 14) {
                specimen("progressBar(0.62f, tint = AMBER)") { progressBar(0.62f, "Contest", Tokens.Tint.AMBER) }
                specimen("progressBar(0.85f, tint = GREEN, thickness = 4)") { progressBar(0.85f, "Collection", Tokens.Tint.GREEN, thickness = 4) }
                specimen("progressBar(0.3f, tint = PINK, showValue = false)") { progressBar(0.3f, tint = Tokens.Tint.PINK) }
            }
            row(gap = 18) {
                specimen("progressRing(0.75f, 24, tint = CYAN)", Align.CENTER) { progressRing(0.75f, 24, tint = Tokens.Tint.CYAN) }
                specimen("progressRing(0.5f, 32, 2f, VIOLET)", Align.CENTER) { progressRing(0.5f, 32, 2f, Tokens.Tint.VIOLET) }
                specimen("progressRing(null, 20, tint = GREEN)", Align.CENTER) { progressRing(null, 20, tint = Tokens.Tint.GREEN) }
            }
        }
    },
    Page("loading", "Skeleton and spinner", "cloud", "Feedback") { _ ->
        section("Skeleton: one shimmer wave across every block") {
            text("Loading results…", Tokens.Type.DETAIL)
            grid(Track.repeat(2), gap = 14) {
                specimen("skeletonCircle(32) · skeleton(h = 11, fraction = .5f) · skeletonLines(2)") {
                    surface(SurfaceStyle.TILE, gap = 0) {
                        row(gap = 12, align = Align.START) {
                            skeletonCircle(32)
                            column(gap = 9) {
                                skeleton(h = 11, fraction = 0.5f).also { it.alignSelf = Align.START }
                                skeletonLines(2)
                            }.also { it.grow = 1f }
                        }
                    }.pad(14)
                }
                specimen("skeletonLines(4) · skeleton(96, 26, CONTROL)") {
                    surface(SurfaceStyle.TILE, gap = 12) {
                        skeletonLines(4)
                        skeleton(96, 26, Tokens.Radius.CONTROL)
                    }.pad(14)
                }
            }
        }
        section("Spinner") {
            row(gap = 22) {
                specimen("spinner(14)", Align.CENTER) { spinner(14) }
                specimen("spinner()", Align.CENTER) { spinner() }
                specimen("spinner(28, GREEN)", Align.CENTER) { spinner(28, Tokens.Tint.GREEN) }
                specimen("spinner(14, AMBER) + text", Align.START) {
                    row(gap = 8) {
                        spinner(14, Tokens.Tint.AMBER).label("Connecting")
                        text("Connecting…", Tokens.Type.DETAIL)
                    }
                }
            }
            text("Reduce motion stops the shimmer and the spinner; the blocks and dots stay.", Tokens.Type.DETAIL, wrap = true)
        }
    },
    Page("empty", "Empty state", "flask", "Feedback") { _ ->
        statesRow(
            "emptyState(…, actionLabel, onAction = …) — its button holds the states",
            "with action" to { emptyState(icon("trophy"), "No contest", tint = Tokens.Tint.AMBER, actionLabel = "New contest", actionIcon = icon("plus")) {} },
            "action hovered" to {
                emptyState(icon("trophy"), "No contest", tint = Tokens.Tint.AMBER, actionLabel = "New contest", actionIcon = icon("plus")) {}
                    .also { it.kids.last().force(hover = true) }
            },
            "action focused" to {
                emptyState(icon("trophy"), "No contest", tint = Tokens.Tint.AMBER, actionLabel = "New contest", actionIcon = icon("plus")) {}
                    .also { it.kids.last().force(focus = true) }
            },
            "no action" to { emptyState(icon("chat"), "No messages yet", tint = Tokens.Tint.VIOLET) },
            perRow = 4,
        )
        section("In a tile (the dashboard's first start)") {
            grid(Track.repeat(2), gap = 12) {
                specimen("emptyState(icon(\"trophy\"), \"No contest running.\", text, AMBER, \"New contest\", icon(\"plus\")) { … }") {
                    surface(SurfaceStyle.TILE) {
                        emptyState(
                            icon("trophy"), "No contest running.", "Race your friends for the most loot value from Crystal Nucleus runs.",
                            Tokens.Tint.AMBER, "New contest", icon("plus"),
                        ) {}.also { it.grow = 1f }
                    }.pad(14).fixedHeight(210)
                }
                specimen("emptyState(icon(\"offline\"), \"Can't reach Soul\", text, WARN)") {
                    surface(SurfaceStyle.TILE) {
                        emptyState(icon("offline"), "Can't reach Soul", "Contests come back by themselves. Retrying in 12 s.", Tokens.State.WARN).also { it.grow = 1f }
                    }.pad(14).fixedHeight(210)
                }
            }
        }
    },
    Page("timers", "Countdown and count-up", "clock", "Feedback") { _ ->
        section("Live: real time, even with reduce motion") {
            row { button("Restart timers") { timerStart.value = System.currentTimeMillis() } }
            grid(Track.repeat(3), gap = 14) {
                specimen("countdown(end)") { countdown(timerStart.value + (2 * 3600 + 14 * 60 + 7) * 1000L, style = Tokens.Type.TITLE) }
                specimen("countdown(end) · under an hour") { countdown(timerStart.value + 309_000L, style = Tokens.Type.TITLE) }
                specimen("countdown(end) · stops at 0s") { countdown(timerStart.value + 15_000L, style = Tokens.Type.TITLE) }
                specimen("countdown(end, TimeStyle.CLOCK)") { countdown(timerStart.value + 49_000L, TimeStyle.CLOCK, Tokens.Type.TITLE) }
                specimen("countdown(end, TimeStyle.WORDS)") { countdown(timerStart.value + (2 * 86400 + 4 * 3600) * 1000L, TimeStyle.WORDS, Tokens.Type.TITLE) }
                specimen("elapsedTime(start) · counting up") { elapsedTime(timerStart.value - 65_000L, style = Tokens.Type.TITLE) }
            }
        }
        section("Formats (TimeFormat.format(seconds, style), Locale.ROOT)") {
            grid(listOf(Track.px(110), Track.fr(), Track.fr(), Track.fr()), gap = 10) {
                text("", Tokens.Type.SMALL)
                for (s in listOf(3909L, 309L, 9L)) text("$s s", Tokens.Type.SMALL)
                for (style in TimeStyle.entries) {
                    text(style.name, Tokens.Type.LABEL)
                    for (s in listOf(3909L, 309L, 9L)) text(TimeFormat.format(s, style), Tokens.Type.BODY, Tokens.Text.STRONG)
                }
            }
        }
    },
    Page("counters", "Counting numbers", "coins", "Feedback") { _ ->
        section("countNumber: counts up when it first shows, then glides to each new value") {
            row(gap = 8) {
                button("+1,000") { counted.update { it + 1000 } }
                button("Double") { counted.update { it * 2 } }
                button("Reset", variant = ButtonVariant.GHOST) { counted.value = 212L }
            }
            grid(Track.repeat(2), gap = 14) {
                specimen("countNumber(value)") { countNumber(counted.value) }
                specimen("countNumber(value, format = KitNumbers::compact)") { countNumber(counted.value * 3500, format = KitNumbers::compact) }
            }
        }
        section("Number formats (KitNumbers)") {
            grid(Track.repeat(4), gap = 10) {
                for (n in listOf(999L, 742_300L, 1_234_567L, 3_400_000_000L)) {
                    specimen("compact($n)") { text(KitNumbers.compact(n), Tokens.Type.TITLE) }
                }
            }
        }
    },
    Page("keyhint", "Key hint", "play", "Feedback") { _ ->
        section("Joined keycaps") {
            row(gap = 22) {
                specimen("keyHint(\"Ctrl\", \"K\")") { keyHint("Ctrl", "K") }
                specimen("keyHint(\"Ctrl\", \"Shift\", \"P\")") { keyHint("Ctrl", "Shift", "P") }
                specimen("keyHint(\"G\", \"G\", joiner = null)") { keyHint("G", "G", joiner = null) }
                specimen("keyHint(\"Esc\", action = \"close\")") { keyHint("Esc", action = "close") }
            }
        }
        section("In a footer") {
            row(gap = 14) {
                keyHint("Shift", "Tab", action = "back")
                keyHint("Enter", action = "open")
                keyHint("Ctrl", "K", action = "search")
            }
        }
        statesRow(
            "keyCaps(parts, look, large, dim) { onClick } — a binding as keycaps; the caller owns capture",
            "bound" to { keyCaps(listOf("LCtrl", "K")) {} },
            "hover" to { keyCaps(listOf("LCtrl", "K")) {}.force(hover = true) },
            "off (dim)" to { keyCaps(listOf("Mouse 5"), dim = true) },
            "unbound" to { keyCaps(emptyList(), KeyCapsLook.UNBOUND) {} },
            "waiting" to { keyCaps(listOf("…"), KeyCapsLook.WAITING) },
            "live" to { keyCaps(listOf("LAlt", "P"), KeyCapsLook.LIVE) },
            "conflict" to { keyCaps(listOf("K"), KeyCapsLook.WARN) },
            "large" to { keyCaps(listOf("LAlt", "W"), large = true) {} },
            perRow = 4,
        )
    },
    Page("face", "Player face", "user", "Minecraft") { _ ->
        val you = profileOf(Minecraft.getInstance().gameProfile)
        val named = NAMES.map { ResolvableProfile.createUnresolved(it) }
        statesRow(
            "face(profile).also { it.holdLoading = true } holds the loading look",
            "loading, silhouette" to { face(named[0], 32, fallback = FaceFallback.SILHOUETTE).also { it.holdLoading = true } },
            "loading, default skin" to { face(named[0], 32).also { it.holdLoading = true } },
            "loaded (you)" to { face(you, 32) },
            "loaded, by name" to { face(named[1], 32) },
            "with status" to { face(you, 32, presence = Presence.ONLINE) },
            perRow = 5,
        )
        section("Sizes: crisp texels at any size") {
            row(gap = 16, align = Align.END) {
                for (s in intArrayOf(12, 16, 24, 32, 48, 64)) specimen("face(you, $s)", Align.CENTER) { face(you, s) }
            }
        }
        section("Shapes and status") {
            row(gap = 18, align = Align.END) {
                specimen("ROUNDED", Align.CENTER) { face(you, 36) }
                specimen("SQUARE", Align.CENTER) { face(you, 36, FaceShape.SQUARE) }
                specimen("CIRCLE", Align.CENTER) { face(you, 36, FaceShape.CIRCLE) }
                specimen("ONLINE", Align.CENTER) { face(named[0], 36, presence = Presence.ONLINE) }
                specimen("AWAY", Align.CENTER) { face(named[1], 36, presence = Presence.AWAY) }
                specimen("BUSY", Align.CENTER) { face(you, 36, FaceShape.CIRCLE, Presence.BUSY) }
                specimen("OFFLINE", Align.CENTER) { face(named[0], 36, presence = Presence.OFFLINE) }
            }
        }
        section("Face stack: ring cuts and +N") {
            row(gap = 28) {
                val six = listOf(you, named[0], named[1], you, named[0], named[1])
                specimen("faceStack(six, max = 4)") { faceStack(six, presenceOf = { if (it < 2) Presence.ONLINE else null }) }
                specimen("faceStack(three)") { faceStack(listOf(you, named[0], named[1])) }
                specimen("faceStack(six, 20, max = 6, CIRCLE)") { faceStack(six, 20, 6, 5, FaceShape.CIRCLE) }
            }
        }
    },
    Page("item", "Item slot", "shield", "Minecraft") { _ ->
        statesRow(
            "itemSlot(stack).force(hover = true) · force(press = true) · force(focus = true) · markTint · enabled(false)",
            "rest" to { itemSlot(ItemStack(Items.DIAMOND, 64)) },
            "hover" to { itemSlot(ItemStack(Items.DIAMOND, 64)).force(hover = true) },
            "pressed" to { itemSlot(ItemStack(Items.DIAMOND, 64)).force(hover = true, press = true) },
            "focused" to { itemSlot(ItemStack(Items.DIAMOND, 64)).force(focus = true) },
            "marked, check" to { itemSlot(ItemStack(Items.DIAMOND, 64), markTint = Tokens.State.OK) },
            "marked, dot" to { itemSlot(ItemStack(Items.DIAMOND, 64), markTint = Tokens.Tint.AMBER, mark = SlotMark.DOT) },
            "disabled" to { itemSlot(ItemStack(Items.DIAMOND, 64)).enabled(false) },
            "empty" to { itemSlot(ItemStack.EMPTY) },
            perRow = 8,
        )
        section("Sizes, counts, glint, durability (hover for the item's tooltip)") {
            row(gap = 14, align = Align.END) {
                specimen("itemSlot(sword, 18)", Align.CENTER) { itemSlot(glinting(ItemStack(Items.DIAMOND_SWORD)), 18) }
                specimen("itemSlot(stack)", Align.CENTER) { itemSlot(ItemStack(Items.GOLDEN_APPLE, 12)) }
                specimen("itemSlot(stack, 32)", Align.CENTER) { itemSlot(ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 3), 32) }
                specimen("itemSlot(stack, 40)", Align.CENTER) { itemSlot(damaged(ItemStack(Items.DIAMOND_PICKAXE)), 40) }
                specimen("itemSlot(book, 48)", Align.CENTER) { itemSlot(ItemStack(Items.ENCHANTED_BOOK), 48) }
            }
        }
        section("Bare items: itemIcon(stack, size), no slot behind (a row's or a heading's icon)") {
            row(gap = 14, align = Align.CENTER) {
                specimen("itemIcon(chest)", Align.CENTER) { itemIcon(ItemStack(Items.CHEST)) }
                specimen("itemIcon(compass, 32)", Align.CENTER) { itemIcon(ItemStack(Items.COMPASS), 32) }
            }
        }
        section("Item grid: arrows walk it, click marks a slot") {
            val stacks = gridStacks()
            val set = marked.value
            specimen("itemGrid(stacks, 9, markOf = { … }) { i -> … }") {
                itemGrid(stacks, 9, markOf = { if (it in set) Tokens.State.OK else 0 }) { i ->
                    marked.update { if (i in it) it - i else it + i }
                }
            }
        }
        section("Live item models: time, compass and glint keep updating while the slot surface replays") {
            row(gap = 14) {
                itemSlot(ItemStack(Items.CLOCK), 32)
                itemSlot(ItemStack(Items.COMPASS), 32)
                itemSlot(glinting(ItemStack(Items.DIAMOND_SWORD)), 32)
            }
            text("Item models and cooldown decorations are extracted each frame: model selection can depend on the world, owner or item use. The slot surface, count and mark use idle replay.", Tokens.Type.SMALL, wrap = true)
        }
    },
    Page("mctext", "Minecraft text", "heart", "Minecraft") { _ ->
        section("§ codes: colors, formats, reset") {
            grid(Track.repeat(2), gap = 14) {
                specimen("mcText(\"§6§lLEGENDARY §r§7Hyperion\")") { mcText("§6§lLEGENDARY §r§7Hyperion") }
                specimen("mcText(\"§aGreen §oitalic §nunder§r §mstruck\")") { mcText("§aGreen §oitalic §nunderlined§r §mstruck") }
                specimen("mcText(\"§dObf: §kSecret§r done\") — still") { mcText("§dObf: §kSecret§r done") }
                specimen("mcText(\"§x§f§f§7§7§a§aHex color\")") { mcText("§x§f§f§7§7§a§aHex color §r§bthen aqua") }
            }
        }
        section("Components and wrapping") {
            grid(Track.repeat(2), gap = 14) {
                specimen("mcText(component)") {
                    mcText(
                        Component.literal("RARE DROP! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                            .append(Component.literal("Enchanted Book").withStyle(ChatFormatting.BLUE))
                            .append(Component.literal(" (+1,512 Magic Find)").withStyle(ChatFormatting.AQUA)),
                    )
                }
                specimen("mcText(lore, wrap = true).fixedWidth(240)") {
                    mcText(
                        "§7Gain §a+20 §7strength for every §c1% §7of health you are missing.\n§8This item can be reforged!\n§5§lEPIC SWORD",
                    ).fixedWidth(240)
                }
                specimen("mcText(\"§eShadowed\", shadow = true)") { mcText("§eShadowed §fwhite §cred", Tokens.Type.TITLE, shadow = true) }
                specimen("mcText(\"§0dark codes stay dark\")") { mcText("§0black §1dark blue §8dark gray §fwhite") }
            }
        }
    },
    PIXEL_ART_PAGE,
)

private fun glinting(stack: ItemStack): ItemStack = stack.also { it.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true) }

private fun damaged(stack: ItemStack): ItemStack = stack.also { it.damageValue = 900 }

private fun gridStacks(): List<ItemStack> = listOf(
    glinting(ItemStack(Items.DIAMOND_SWORD)), ItemStack(Items.BOW), ItemStack(Items.ENDER_PEARL, 16), ItemStack(Items.GOLDEN_APPLE, 5),
    ItemStack(Items.EXPERIENCE_BOTTLE, 32), ItemStack(Items.COBBLESTONE, 64), ItemStack(Items.OAK_LOG, 48), ItemStack(Items.BREAD, 20),
    damaged(ItemStack(Items.DIAMOND_PICKAXE)), ItemStack(Items.NETHER_STAR), ItemStack(Items.EMERALD, 9), ItemStack(Items.REDSTONE, 64),
    ItemStack(Items.TOTEM_OF_UNDYING), ItemStack(Items.ELYTRA), ItemStack.EMPTY, ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2),
    ItemStack(Items.ENCHANTED_BOOK), ItemStack(Items.DIAMOND, 7),
)
