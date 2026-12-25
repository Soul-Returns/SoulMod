package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.features.cosmetics.CosmeticsSync
import com.soulreturns.features.cosmetics.Loadout
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.devaccess.DevAccess
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.PlayerModelPart

/** The wardrobe previews a look locally. Only an explicit Equip or Unequip asks the backend to change it. */
class WardrobeScreen(private val parent: Screen?) : KitScreen(Component.literal("Cosmetics")) {
    companion object {
        /** Defer until after the command's chat screen has closed. */
        fun open(parent: Screen? = null, slot: String? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(WardrobeScreen(parent).also { it.requestedSlot = slot }) }
        }

        private val filters = listOf(WardrobeModel.FILTER_ALL, WardrobeModel.FILTER_OWNED, WardrobeModel.FILTER_LOCKED)
    }

    private enum class Connection(val title: String, val note: String, val color: Int) {
        OFF("Off", "Nothing is requested from the Soul backend.", Tokens.Text.SECONDARY),
        ALPHA("Not available", "Cosmetics are unavailable on Hypixel Alpha.", Tokens.State.WARN),
        CONNECTING("Connecting", "Asking the Soul backend for your cosmetics.", Tokens.State.WARN),
        CONNECTED("Connected", "Other Soul users see changes instantly.", Tokens.State.OK),
        SIGNED_OUT("Signed out", "Sign in to the Soul backend to equip cosmetics.", Tokens.State.WARN),
        OFFLINE("Not connected", "Equipping is unavailable until you reconnect.", Tokens.State.DANGER);

        val canPreview get() = this != OFF && this != ALPHA
    }

    private class CollectionSlot(val id: String, val items: List<Cosmetic>, val owned: Int)

    override val minLayoutWidth = 964
    override val minLayoutHeight = 564
    private val toasts = KitToasts()
    private val view = WardrobeTurntable()
    private val lab = WardrobeLab(toasts)
    private val developer = state(false)
    private val connection = state(Connection.CONNECTING)
    private val retrySeconds = state(0L)
    private val catalogFailed = state(false)
    private val catalogLoaded = state(false)
    private var revision: Int? = null
    private var catalog = emptyList<Cosmetic>()
    private var grants = emptyList<String>()
    private val owned = state(emptySet<String>())
    private val slots = state(emptyList<CollectionSlot>())
    private val worn = state<Loadout>(emptyMap())
    private var requestedSlot: String? = null
    private val current = state<CollectionSlot?>(null)
    private val selected = state<Cosmetic?>(null)
    private val search = state("")
    private val filter = state(WardrobeModel.FILTER_ALL)
    private val pending = state<Map<String, String?>>(emptyMap())
    private val failure = state<Pair<String, String>?>(null)
    private val username = state("")
    private val display = state<Component?>(null)
    private val capePart = state(true)
    private var playerTick = Int.MIN_VALUE

    init {
        tree.onEscape = {
            if (tree.focused is TextField) tree.setFocus(null, false) else onClose()
        }
    }

    override fun init() {
        super.init()
        refresh("wardrobe")
    }

    override fun isPauseScreen() = parent?.isPauseScreen ?: false

    override fun onClose() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }

    override fun removed() {
        lab.close()
        view.release()
        super.removed()
    }

    private fun refresh(reason: String) {
        if (!cfg.cosmetics.enabled || HypixelNetwork.isAlpha || !CosmeticsSync.active) return
        CosmeticsSync.scheduleMe(0)
        if (Cosmetics.store.catalogEntries().isEmpty()) CosmeticsSync.scheduleCatalog(reason, 0)
    }

    private fun status() = when {
        !cfg.cosmetics.enabled -> Connection.OFF
        HypixelNetwork.isAlpha -> Connection.ALPHA
        !CosmeticsSync.active -> Connection.CONNECTING
        else -> when (CosmeticsSync.meState) {
            "ok" -> Connection.CONNECTED
            "unknown" -> Connection.CONNECTING
            "signed_out" -> Connection.SIGNED_OUT
            else -> Connection.OFFLINE
        }
    }

    private fun <T> KitState<T>.sync(next: T) {
        if (peek() != next) value = next
    }

    override fun beforeFrame() {
        val status = status()
        connection.sync(status)
        if (status == Connection.SIGNED_OUT || status == Connection.OFFLINE) {
            retrySeconds.sync(((CosmeticsSync.meRetryAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0))
        }
        catalogFailed.sync(CosmeticsSync.catalogError != null)
        catalogLoaded.sync(CosmeticsSync.catalogLastSuccess != 0L)
        developer.sync(DevAccess.unlocked)
        val nextRevision = Cosmetics.revision
        val nextGrants = CosmeticsSync.owned
        if (revision != nextRevision || grants !== nextGrants) {
            val nextCatalog = if (revision != nextRevision) Cosmetics.store.catalogEntries() else catalog
            if (nextCatalog != catalog || nextGrants != grants) {
                catalog = nextCatalog
                val ids = nextGrants.toSet()
                owned.sync(ids)
                slots.value = WardrobeModel.slots(catalog).map { slot ->
                    val items = WardrobeModel.entries(catalog, slot, ids)
                    CollectionSlot(slot, items, items.count { it.id in ids })
                }
                chooseSlot()
                selected.peek()?.let { old ->
                    selected.sync(Cosmetics.store.cosmetic(old.id)?.takeIf { WardrobeModel.listed(it, ids) })
                }
            }
            grants = nextGrants
            revision = nextRevision
        }
        worn.sync(CosmeticsSync.selfUuid()?.let { Cosmetics.store.loadout(it) } ?: emptyMap())
        val mc = Minecraft.getInstance()
        val player = mc.player
        val tick = player?.tickCount ?: -1
        if (tick != playerTick) {
            playerTick = tick
            username.sync(player?.gameProfile?.name() ?: mc.user.name)
            display.sync(player?.displayName)
            capePart.sync(player?.isModelPartShown(PlayerModelPart.CAPE) != false)
        }
        lab.sync()
    }

    private fun chooseSlot() {
        val options = slots.peek()
        val next = options.firstOrNull { it.id == requestedSlot } ?: options.firstOrNull()
        val changed = current.peek()?.id != next?.id
        current.sync(next)
        if (changed) view.open(next?.id)
        if (changed || !WardrobeModel.showTools(next?.items?.size ?: 0)) {
            search.sync("")
            filter.sync(WardrobeModel.FILTER_ALL)
        }
    }

    private fun setShow(on: Boolean) {
        ConfigManager.update { copy(cosmetics = cosmetics.copy(enabled = on)) }
    }

    override fun KitBuilder.build() {
        val width = (tree.width - 24).coerceIn(1, 1120)
        val height = (tree.height - 24).coerceIn(1, 640)
        stack {
            center {
                surface {
                    row(align = Align.STRETCH) {
                        windowRail(208) { rail() }
                        column(gap = 12) {
                            row(gap = 10) {
                                text("Choose how other Soul users see your name, badge, cape and companion.", color = Tokens.Text.SECONDARY, wrap = true).grow()
                                scope {
                                    val status = connection.value
                                    chip(status.title, status.color, dot = status == Connection.CONNECTED).tooltip(status.note)
                                }
                                iconButton(icon("close"), "Close wardrobe", spin = true, onClick = ::onClose)
                            }
                            row(gap = 16, align = Align.STRETCH) {
                                scope(gap = 8) { preview(height) }.grow(0.47f)
                                scope(gap = 8) { collection() }.grow(0.53f)
                            }.grow()
                        }.pad(16).grow()
                    }.grow()
                }.pad(0).sized(width, height).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    private fun KitBuilder.rail() {
        column(gap = 12) {
            row(gap = 9) {
                icon(icon("cape"), 20, Tokens.Tint.VIOLET)
                text("Wardrobe", Tokens.Type.HEADING)
            }.pad(16, 16, 10, 4)
            caption("Your loadout").pad(16, 0, 10, 0)
            scroll {
                scope(gap = 4) {
                    val show = connection.value.canPreview
                    val loadout = worn.value
                    val active = current.value
                    for (slot in slots.value) {
                        val equipped = if (show) loadout[slot.id]?.let(Cosmetics.store::cosmetic) else null
                        val sample = equipped ?: slot.items.firstOrNull().takeIf { show }
                        val label = CosmeticSlots.label(slot.id)
                        val sub = equipped?.name ?: "Nothing worn"
                        railItem(label, null, selected = slot === active, sub = sub, leading = {
                            if (sample != null) cosmeticSample(sample, small = true, dim = equipped == null)
                            else center { icon(icon(if (slot.id == CosmeticSlots.CAPE) "cape" else "spark"), 16) }.sized(28, 28)
                        }, trailing = {
                            if (slot.items.isNotEmpty()) text("${slot.owned}/${slot.items.size}", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                        }) {
                            requestedSlot = slot.id
                            chooseSlot()
                        }.key(slot.id).tooltip("$label · $sub")
                    }
                }.pad(12, 4, 10, 6)
            }.grow()
            separator()
            scope {
                row(gap = 8) {
                    toggle(connection.value != Connection.OFF, "Show cosmetics", ::setShow)
                    text("Show cosmetics").grow()
                }.pad(16, 0, 12, 16).tooltip("Yours and other Soul users’ · Same switch as Everyday › Camera & view in /soul")
            }
        }
    }

    private fun showLab() = current.value?.id == CosmeticSlots.CAPE && developer.value && connection.value.canPreview && lab.open.value

    private fun look(): Map<String, Cosmetic> {
        // Catalog changes can replace a worn entry without changing its id.
        slots.value
        return WardrobeModel.look(WardrobeModel.wornWithPending(worn.value, pending.value), selected.value,
            connection.value.canPreview, Cosmetics.store::cosmetic)
    }

    private fun KitBuilder.preview(windowHeight: Int) {
        val status = connection.value
        val choosing = selected.value?.takeIf { status.canPreview && WardrobeModel.previewing(worn.value, it) }
        val look = look()
        val labShown = showLab()
        val name = username.value
        val displayName = display.value
        val samples = PreviewName(name, displayName ?: Component.literal(name), look)
        row(gap = 8) {
            if (choosing != null) {
                val mine = choosing.id in owned.value
                column(gap = 1) {
                    text("Previewing ${choosing.name}", Tokens.Type.TOOL_TITLE, Tokens.Accent.LIGHT).tooltip(choosing.name)
                    if (!mine || status != Connection.CONNECTED) {
                        text(if (mine) "Not worn" else "Preview only · Not owned", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                    }
                }.grow()
                if (mine && status == Connection.CONNECTED) equipButton(choosing, wearing = false)
                link("Show what I wear") { selected.value = null }
            } else {
                text(if (status.canPreview) "What other Soul users see on you" else "Your player", Tokens.Type.TITLE).grow()
            }
        }.fixedHeight(32)
        if (displayName == null) {
            emptyState(icon("eye"), "Player preview", "Your preview appears once you’re in a world.").grow()
        } else {
            stack {
                add(PlayerStage(view, samples, look)).key("player").label("Player preview. Drag or use arrow keys to turn, double-click or press Home to reset.")
                stack(Align.END, Align.START) {
                    iconButton(icon("refresh"), "Reset view · Double-click the preview or press Home", onClick = view::reset)
                        .sized(28, 28).filled = true
                }.pad(6)
            }.grow()
            if (look[CosmeticSlots.CAPE] != null && !capePart.value) {
                text("Your Cape skin part is off: nobody sees a cape on you.", Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true)
            } else if (!labShown) {
                text("Drag or use arrow keys to turn · Double-click to reset", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            }
        }
        if (developer.value) scope { lab.tuningNotice(this) }
        if (labShown) scope { lab.motionPicker(this) }
        nameSamples(samples, showTab = !labShown || windowHeight >= 624)
    }

    private fun KitBuilder.collection() {
        val status = connection.value
        if (status == Connection.OFF) {
            emptyState(icon("eye"), "Cosmetics are off",
                "You won’t see cosmetics and Soul won’t request them from the backend. Other Soul users still see what you wear.",
                actionLabel = "Turn on", onAction = { setShow(true) }).grow()
            return
        }
        if (showLab()) {
            lab.controls(this, look()[CosmeticSlots.CAPE])
            return
        }
        val slot = current.value
        if (slot != null) row(gap = 8) {
            text(CosmeticSlots.label(slot.id), Tokens.Type.TITLE).grow()
            if (slot.id == CosmeticSlots.CAPE && developer.value && status.canPreview) {
                button("Tune", icon("sliders")) { lab.show() }
            }
        }.fixedHeight(32)
        when (status) {
            Connection.ALPHA -> banner("Cosmetics are unavailable on Hypixel Alpha.", "Soul doesn’t request or send cosmetics there.", tint = Tokens.State.WARN)
            Connection.SIGNED_OUT, Connection.OFFLINE -> scope {
                val secs = retrySeconds.value
                val retry = if (secs > 0) "Retrying in $secs s." else "Retrying…"
                banner(if (status == Connection.SIGNED_OUT) "Not signed in to the Soul backend." else "Not connected to the Soul backend.",
                    "Showing your last known loadout. Equipping needs a connection. $retry", tint = Tokens.State.WARN) {
                    button("Retry now") { refresh("wardrobe retry") }
                }
            }
            else -> Unit
        }
        if (slot == null) {
            when {
                !status.canPreview || status == Connection.OFFLINE || status == Connection.SIGNED_OUT ->
                    emptyState(icon("cape"), "No cosmetics to show", "The list loads when the Soul backend is available.").grow()
                catalogFailed.value -> emptyState(icon("cloud"), "Couldn’t load cosmetics", "Try loading the catalog again.",
                    actionLabel = "Retry now", onAction = { refresh("wardrobe retry") }).grow()
                catalogLoaded.value -> emptyState(icon("cape"), "No cosmetics to show", "There are no cosmetics in the catalog yet.").grow()
                else -> center {
                    row(gap = 8) { spinner(); text("Loading cosmetics…") }
                }.grow()
            }
            return
        }
        if (WardrobeModel.showTools(slot.items.size)) {
            textField(search, "Search ${slot.items.size} cosmetics", icon("search")).key("search:${slot.id}").label("Search cosmetics")
            scope {
                segmented(listOf("All", "Owned ${slot.owned}", "Locked"), filters.indexOf(filter.value), "Filter cosmetics") {
                    filter.value = filters[it]
                }
            }
        }
        scope { results(slot) }.grow()
    }

    private fun KitBuilder.results(slot: CollectionSlot) {
        val query = search.value
        val mode = filter.value
        val ids = owned.value
        val items = if (query.isBlank() && mode == WardrobeModel.FILTER_ALL) slot.items else WardrobeModel.filter(slot.items, ids, query, mode)
        scroll {
            column(gap = 8) {
                if (items.isEmpty() && (query.isNotBlank() || mode != WardrobeModel.FILTER_ALL)) {
                    emptyState(icon("search"), "No cosmetic matches.", actionLabel = "Clear filters", onAction = {
                        search.value = ""
                        filter.value = WardrobeModel.FILTER_ALL
                    })
                } else if (slot.owned == 0) {
                    if (ids.isEmpty()) emptyState(icon("cape"), "No cosmetics yet",
                        "The Soul team grants cosmetics for now. Everything you own shows up here, ready to wear.")
                    else emptyState(icon("cape"), "Nothing here yet", "You don’t own a ${CosmeticSlots.label(slot.id).lowercase()} yet. Everything you own shows up here, ready to wear.")
                    if (items.isNotEmpty()) caption("You can get")
                }
                for (item in items) scope { card(item, item.id in ids) }.key(item.id)
            }.pad(4, 4, 10, 6)
        }.key("cards:${slot.id}:$mode:$query").grow()
    }

    private fun KitBuilder.card(item: Cosmetic, mine: Boolean) {
        val wearing = worn.select { it[item.slot] == item.id }
        val preview = connection.value.canPreview
        val chosen = preview && selected.select { it?.id == item.id }
        val error = failure.select { it?.takeIf { failed -> failed.first == item.id }?.second }
        val status = when {
            wearing -> "Wearing"
            mine -> "Owned"
            else -> "Not owned"
        }
        val card = box(Tokens.Radius.TILE, if (wearing) Tokens.Surface.CONTROL else Tokens.Surface.TILE,
            ring = if (chosen) Tokens.Accent.BASE else Tokens.Border.TILE,
            hoverFill = Tokens.Surface.TILE_HOVER, hoverRing = if (chosen) Tokens.Accent.BASE else Tokens.Border.TILE_HOVER, gap = 10) {
            cosmeticSample(item, small = false, dim = !mine)
            column(gap = 4) {
                text(item.name, Tokens.Type.TOOL_TITLE, if (mine) Tokens.Text.STRONG else Tokens.Text.SECONDARY)
                when {
                    error != null -> text(error, Tokens.Type.DETAIL, Tokens.State.DANGER, wrap = true)
                    mine -> text(status, Tokens.Type.DETAIL, if (wearing) Tokens.State.OK else Tokens.Text.SECONDARY)
                    else -> row(gap = 4) {
                        icon(icon("lock"), 11)
                        text(item.unlock ?: status, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).grow()
                    }
                }
            }.grow()
            if (mine) equipButton(item, wearing)
        }.pad(8).label("${item.name}, $status").tooltip {
            title(item.name)
            line(status)
            if (!mine && !item.unlock.isNullOrBlank()) line("How to get it: ${item.unlock}")
            if (item.description.isNotBlank()) line(item.description)
            if (error != null) line(error, Tokens.State.DANGER)
            if (preview) line(if (mine) "Click to preview, Equip to wear" else "Click to preview")
        }
        if (preview) card.onClick {
            selected.value = item
            failure.value = null
        }
    }

    private fun KitBuilder.equipButton(item: Cosmetic, wearing: Boolean) {
        val busy = item.slot in pending.value
        val label = when {
            busy && pending.value[item.slot] == item.id -> "Equipping…"
            busy && wearing -> "Removing…"
            wearing -> "Unequip"
            else -> "Equip"
        }
        val status = connection.value
        val button = button(label, variant = if (wearing) ButtonVariant.DEFAULT else ButtonVariant.ACCENT) {
            equip(item, wearing)
        }.enabled(status == Connection.CONNECTED && !busy).label("$label ${item.name}")
        if (status != Connection.CONNECTED) button.tooltip(status.note)
    }

    private fun equip(item: Cosmetic, remove: Boolean) {
        val slot = item.slot
        if (slot in pending.peek() || status() != Connection.CONNECTED || item.id !in CosmeticsSync.owned) return
        val id = if (remove) null else item.id
        pending.update { it + (slot to id) }
        selected.value = null
        failure.value = null
        val mc = Minecraft.getInstance()
        SoulScope.io.launch {
            val outcome = CosmeticsSync.equip(slot, id)
            mc.execute {
                pending.update { it - slot }
                if (!outcome.ok) {
                    failure.value = item.id to outcome.message
                    if (mc.gui.screen() === this@WardrobeScreen) toasts.push(item.name, outcome.message, tint = Tokens.State.DANGER)
                    if (cfg.cosmetics.enabled && !HypixelNetwork.isAlpha && CosmeticsSync.active) CosmeticsSync.scheduleMe(0)
                }
            }
        }
    }
}
