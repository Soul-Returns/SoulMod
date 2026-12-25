package com.soulreturns.features.experiments

import com.soulreturns.features.experiments.ExpMenus.Kind
import com.soulreturns.soulkit.ui.*
import net.minecraft.world.item.ItemStack

internal class ExperimentView(
    val menu: ExpFlow.Menu,
    val stacks: Array<ItemStack>,
    val seen: Map<Int, ItemStack>,
    val close: () -> Unit,
    private val send: (Int, Experiments.Click, Boolean) -> Boolean,
) {
    val minWidth = when (menu.kind) {
        Kind.TABLE -> 756
        Kind.STAKES -> 784
        Kind.OVER, Kind.REWARDS -> 484
        else -> GAME_WIDTH + 24
    }
    val minHeight = when (menu.kind) {
        Kind.TABLE -> 432
        Kind.STAKES -> 552
        Kind.CHRONO -> 254 + ((menu.model as? ChronoModel)?.colors?.size ?: 0).let { (it + 4) / 5 * 88 }
        Kind.ULTRA -> 486
        Kind.SUPERPAIRS -> 646
        else -> 424
    }

    var now = 0L
        private set
    val clock = state(0)
    var blocked: ExpFlow.Blocked? = null
        private set
    var warn = false
        private set
    var needMeter = false
        private set
    var banner = false
        private set
    private var confirmed = 0
    private var plings = 0
    private var pending = 0
    private var matched = 0
    private var lostTrack: String? = null
    private var pendingReveals = 0
    private var newReveal = false
    private var pressedUntil = 0L
    val pressed = state(-1)
    private val sentUntil = if (menu.kind == Kind.SUPERPAIRS) LongArray(menu.size) else null

    /** Packets invalidate the tree separately. Echoes, settlement and timeouts can also change the board between packets. */
    fun sync(now: Long, warn: Boolean, needMeter: Boolean): Boolean {
        this.now = now
        if (pressed.peek() != -1 && now >= pressedUntil) pressed.value = -1
        val model = menu.model ?: return false
        val reason = menu.blocked?.takeIf { now - it.at < 1800L }
        var dirty = blocked !== reason || lostTrack != model.off
        blocked = reason
        lostTrack = model.off
        when (model) {
            is ChronoModel -> {
                dirty = dirty || confirmed != model.k || plings != model.plings || pending != model.pending.size
                confirmed = model.k
                plings = model.plings
                pending = model.pending.size
                updateClock(if (model.clockAt != null) model.secondsLeft(now) ?: 0 else model.round + 2)
            }
            is UltraModel -> {
                dirty = dirty || confirmed != model.k || pending != model.pending.size
                confirmed = model.k
                pending = model.pending.size
                updateClock(if (model.phase == UltraModel.Phase.DISPLAY) tenths(model.hideEta(now)) else model.secondsLeft(now) ?: 0)
            }
            is SuperpairsModel -> {
                val show = warn && model.lastRare != null && (now - model.lastRareAt <= 10_000L || model.rareSlots.any { it !in model.matched })
                dirty = dirty || this.warn != warn || this.needMeter != needMeter || banner != show || matched != model.matched.size
                this.warn = warn
                this.needMeter = needMeter
                banner = show
                matched = model.matched.size
                if (model.state == SuperpairsModel.State.MISMATCH) updateClock(tenths(SuperpairsModel.HIDE_MS - (now - model.mmAt)))
                if (pendingReveals > 0) {
                    val sent = checkNotNull(sentUntil)
                    dirty = dirty || newReveal
                    newReveal = false
                    for (slot in sent.indices) {
                        if (sent[slot] != 0L && (slot in model.face || now >= sent[slot])) {
                            sent[slot] = 0L
                            pendingReveals--
                            dirty = true
                        }
                    }
                }
            }
        }
        return dirty
    }

    private fun updateClock(value: Int) {
        if (clock.peek() != value) clock.value = value
    }

    private fun tenths(ms: Long): Int = ((ms.coerceAtLeast(0L) + 50L) / 100L).toInt()

    fun menuPress(slot: Int, practice: Boolean) {
        pressedUntil = System.currentTimeMillis() + 400L
        pressed.value = pressKey(slot, practice)
        send(slot, if (practice) Experiments.PRACTICE_CLICK else Experiments.MENU_CLICK, false)
    }

    fun pressKey(slot: Int, practice: Boolean) = if (practice) slot + menu.size else slot

    fun play(slot: Int, click: Experiments.Click) {
        if (send(slot, click, true) && sentUntil != null) {
            if (sentUntil[slot] == 0L) pendingReveals++
            sentUntil[slot] = System.currentTimeMillis() + 1000L
            newReveal = true
        }
    }

    fun sent(slot: Int) = sentUntil != null && sentUntil[slot] != 0L
}

internal fun KitBuilder.experiment(view: ExperimentView) {
    center {
        val menu = view.menu
        if (menu.state == ExpFlow.State.PENDING) {
            window(menu.title, onClose = view.close, scrolls = false) { text("Loading…") }.sized(410, 110)
        } else if (menu.state == ExpFlow.State.ACTIVE) {
            val game = menu.model
            if (game != null) experimentGame(view, game) else experimentMenu(view)
        }
    }
}
