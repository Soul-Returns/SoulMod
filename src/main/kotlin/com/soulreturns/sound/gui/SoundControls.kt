package com.soulreturns.sound.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.ListRow
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.VirtualList
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.sound.SoulSounds
import com.soulreturns.sound.SoundLibrary
import com.soulreturns.sound.SoundRef
import com.soulreturns.util.WindowSystem
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import java.util.Locale
import kotlin.math.roundToInt

const val PITCH_MIN = 0.5f
const val PITCH_MAX = 2f

internal fun volumeText(volume: Float) = "${(volume * 100).roundToInt()}%"
internal fun pitchText(pitch: Float) = String.format(Locale.ROOT, "%.2f", pitch)
internal fun durationText(ms: Long) = String.format(Locale.ROOT, "%.1f s", ms / 1000.0)

internal class SoundPreview {
    private val playing = state<SoundRef?>(null)

    fun update() {
        if (playing.peek() != null && !SoulSounds.isPreviewing()) playing.value = null
    }

    fun play(ref: SoundRef) {
        playing.value = if (SoulSounds.preview(ref) != null) ref else null
    }

    fun stop() {
        SoulSounds.stopPreview()
        playing.value = null
    }

    fun button(ui: KitBuilder, ref: SoundRef, title: String, tuned: (() -> SoundRef)? = null) {
        ui.scope {
            val active = playing.select { it?.sameSound(ref) == true }
            val label = if (active) "Stop preview" else "Preview $title"
            val action = { if (active) stop() else play(tuned?.invoke() ?: ref) }
            if (tuned != null) {
                button(if (active) "Stop" else "Test", icon(if (active) "close" else "play"), ButtonVariant.ACCENT, action)
                    .label(label).tooltip(label)
            } else {
                iconButton(icon(if (active) "close" else "play"), label, onClick = action).filled = active
            }
        }
    }
}

/** Shared selection, search and tuning for the compact picker and the full library. */
internal class SoundBrowser(
    private val screen: KitScreen,
    private val start: SoundRef?,
    allowNone: Boolean = false,
    private val accept: () -> Unit,
) {
    val model = SoundBrowserModel()
    val preview = SoundPreview()
    val libraryVersion = state(SoundLibrary.version)
    val query = state("")
    val selected = state(start?.let(model::itemFor))
    val none = state(allowNone && start == null)
    private val volume = state(start?.volume?.toDouble() ?: 1.0)
    private val pitch = state(start?.pitch?.toDouble() ?: 1.0)
    private val tree get() = screen.tree
    private var field: TextField? = null
    private var list: VirtualList? = null
    private var rows: List<SoundItem> = emptyList()
    private var firstItem = 0
    private var reveal = start != null
    private var lastClick: String? = null
    private var lastClickTime = 0L

    fun update() {
        preview.update()
        if (libraryVersion.peek() != SoundLibrary.version) libraryVersion.value = SoundLibrary.version
        // SDL stops delivering characters when KitHost blurs a field. Here typing starts a search even from a row.
        if (!tree.hasOverlay && tree.focused?.takesText != true) WindowSystem.startTextInput(screen)
        val view = list ?: return
        if (reveal) {
            val index = selectedIndex()
            if (index >= 0) {
                val scroll = view.state as ScrollState
                scroll.jumpTo((view.rowTop(index) + (40 - scroll.view) / 2).toFloat())
                reveal = false
            }
        }
    }

    fun search(ui: KitBuilder, width: Int, minecraftOnly: Boolean = false) {
        ui.scope {
            val count = model.vanilla.size + if (minecraftOnly) 0 else {
                libraryVersion.value
                SoundLibrary.entries().size
            }
            val total = String.format(Locale.ROOT, "%,d", count)
            field = textField(query, "Search $total sounds…", icon("search")) { scrollToTop() }
                .label("Search sounds").tooltip("Type to search. Use Up and Down to select a sound.")
                .also { input ->
                    input.onKey = { key, _ ->
                        if (key == Keys.ESCAPE) tree.setFocus(null, false)
                        key == Keys.ESCAPE
                    }
                }
        }.fixedWidth(width)
    }

    fun type(event: CharacterEvent): Boolean {
        val input = field ?: return false
        if (tree.hasOverlay || tree.focused === input || !event.isAllowedChatCharacter() || event.codepoint() == ' '.code) return false
        tree.setFocus(input, false)
        return tree.char(event.codepoint())
    }

    fun key(event: KeyEvent): Boolean {
        if (tree.hasOverlay) return false
        val key = KitInput.key(event.key())
        if (key == Keys.A + ('f' - 'a') && KitInput.mods(event.modifiers()) and (Keys.CTRL or Keys.SUPER) != 0) {
            tree.setFocus(field, true)
            return true
        }
        val focused = tree.focused
        val row = focused is ListRow && focused.parent?.parent?.parent === list
        if (focused != null && focused !== field && !row && tree.focusVisible) return false
        when (key) {
            Keys.ENTER, Keys.KP_ENTER -> {
                if (row && tree.focusVisible) {
                    focused.activate()
                } else {
                    accept()
                }
            }
            Keys.UP, Keys.DOWN -> {
                val view = list ?: return false
                if (view.count == 0) return true
                val at = selectedIndex()
                val next = if (at < 0) 0 else (at + if (key == Keys.UP) -1 else 1).coerceIn(0, view.count - 1)
                select(rows.getOrNull(next - firstItem))
                if (focused === field) {
                    val top = view.contentY + view.rowTop(next)
                    view.reveal(top, view.contentY + view.rowTop(next + 1))
                } else {
                    view.focusRow(next)
                }
            }
            else -> return false
        }
        return true
    }

    fun resetSearch() {
        query.value = ""
        scrollToTop()
    }

    private fun scrollToTop() {
        reveal = false
        list?.let { (it.state as ScrollState).jumpTo(0f) }
    }

    private fun selectedIndex(): Int {
        val ref = selected.peek()?.ref ?: return if (none.peek() && firstItem == 1) 0 else -1
        val index = rows.indexOfFirst { it.ref.sameSound(ref) }
        return if (index < 0) -1 else index + firstItem
    }

    fun select(item: SoundItem?, revealSelection: Boolean = false) {
        if (item != null && selected.peek()?.ref?.sameSound(item.ref) != true) {
            val saved = start?.takeIf { it.sameSound(item.ref) }
            volume.value = saved?.volume?.toDouble() ?: 1.0
            pitch.value = saved?.pitch?.toDouble() ?: 1.0
        }
        selected.value = item
        none.value = item == null
        reveal = revealSelection
    }

    fun resetTuning() {
        volume.value = 1.0
        pitch.value = 1.0
    }

    fun tuned(ref: SoundRef): SoundRef = ref.copy(volume = volume.peek().toFloat(), pitch = pitch.peek().toFloat())

    fun tuning(ui: KitBuilder, ref: SoundRef, horizontal: Boolean) {
        fun KitBuilder.control(isVolume: Boolean) {
            val title = if (isVolume) "Volume" else "Pitch"
            row(gap = 8) {
                text(title, Tokens.Type.BODY, Tokens.Text.SECONDARY).fixedWidth(54)
                slider(
                    if (isVolume) volume else pitch,
                    if (isVolume) 0.0 else PITCH_MIN.toDouble(),
                    if (isVolume) 1.0 else PITCH_MAX.toDouble(),
                    step = 0.05, label = title, applyOnRelease = true,
                    format = { if (isVolume) volumeText(it.toFloat()) else pitchText(it.toFloat()) },
                ) { preview.play(tuned(ref)) }.grow()
            }.also { if (horizontal) it.grow() }
        }
        if (horizontal) ui.row(gap = 24) { control(true); control(false) }
        else ui.column(gap = 6) { control(true); control(false) }
    }

    fun favorite(ui: KitBuilder, ref: SoundRef) {
        val favorite = SoundLibrary.isFavorite(ref)
        val label = if (favorite) "Remove from favorites" else "Add to favorites"
        ui.button("", icon("heart"), if (favorite) ButtonVariant.ACCENT else ButtonVariant.GHOST) {
            SoundLibrary.toggleFavorite(ref)
        }.tooltip(label).label(label)
    }

    fun sounds(
        ui: KitBuilder,
        items: List<SoundItem>,
        showTag: Boolean = false,
        offerNone: Boolean = false,
        headings: Map<Int, String> = emptyMap(),
        empty: KitBuilder.() -> Unit,
    ) {
        rows = items
        firstItem = if (offerNone) 1 else 0
        val offset = firstItem
        list = ui.virtualList(
            items.size + offset, estimate = 40,
            key = { i -> items.getOrNull(i - offset)?.ref ?: "none" },
            focusEntry = selectedIndex(), empty = empty,
        ) { i ->
            val index = i - offset
            headings[index]?.let { caption(it).pad(8, 10, 8, 4) }
            val item = items.getOrNull(index)
            scope {
                if (item == null) {
                    listRow("None", "No sound plays", icon("mute"), selected = none.value) { click(null) }
                } else {
                    val ref = item.ref
                    listRow(
                        item.title, item.idLine, selected = selected.select { it?.ref?.sameSound(ref) == true },
                        leading = { preview.button(this, ref, item.title) },
                        trailing = {
                            if (item.heardCount > 0) text("${item.heardCount}×", Tokens.Type.SMALL, Tokens.Text.DIM)
                            if (showTag || item.custom != null) {
                                chip(item.tag, if (item.custom == null) Tokens.Text.SECONDARY else Tokens.Tint.AMBER, style = ChipStyle.STATUS)
                            }
                            item.custom?.let { text(durationText(it.durationMs), Tokens.Type.SMALL, Tokens.Text.DIM) }
                            favorite(this, ref)
                        },
                    ) { click(item) }.tooltip("${item.title}\n${item.idLine}")
                }
            }
        }.pad(3, 0, 9, 0).grow()
    }

    private fun click(item: SoundItem?) {
        select(item)
        val key = item?.ref?.key ?: "none"
        val now = System.nanoTime()
        val use = tree.focusVisible || (lastClick == key && now - lastClickTime <= 350_000_000L)
        lastClick = if (use) null else key
        lastClickTime = now
        if (use) accept()
    }
}
