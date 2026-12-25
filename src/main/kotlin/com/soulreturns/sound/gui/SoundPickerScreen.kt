package com.soulreturns.sound.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.sound.SoundLibrary
import com.soulreturns.sound.SoundRef
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import java.nio.file.Path

/** What a picker is choosing for, and where the choice goes. */
class SoundPick(
    val purpose: String,
    val title: String,
    val current: SoundRef?,
    val allowNone: Boolean,
    val onPick: (SoundRef?) -> Unit,
    /** Replacer matches must be game sounds, not custom files. */
    val minecraftOnly: Boolean = false,
)

class SoundPickerScreen(
    private val parent: Screen,
    private val pick: SoundPick,
) : KitScreen(Component.literal("Pick a sound")) {
    private val browser = SoundBrowser(this, pick.current, pick.allowNone, ::use)
    private val model get() = browser.model
    override val minLayoutWidth = 620
    override val minLayoutHeight = 380
    override val underlay get() = parent

    override fun init() {
        super.init()
        parent.init(width, height)
    }

    override fun isPauseScreen(): Boolean = parent.isPauseScreen

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.POPUP, gap = 10) {
                row(gap = 16) {
                    column(gap = 3) {
                        caption(pick.purpose).tooltip(pick.purpose)
                        text(pick.title, Tokens.Type.TITLE).tooltip(pick.title)
                    }.grow()
                    browser.search(this, 250, pick.minecraftOnly)
                }
                separator()
                scope { options() }.grow()
                separator()
                scope { tuning() }
                row(gap = 8) {
                    if (!pick.minecraftOnly) button("Open full library", icon("music"), ButtonVariant.GHOST, ::openFull)
                    spacer()
                    button("Cancel", onClick = ::onClose)
                    scope {
                        button("Use", icon("check"), ButtonVariant.ACCENT, ::use)
                            .enabled(browser.selected.value != null || browser.none.value)
                    }
                }
            }.pad(16).sized(minOf(tree.width - 24, 620), minOf(tree.height - 24, 534)).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.options() {
        browser.libraryVersion.value
        val query = browser.query.value.trim()
        val gameOnly = pick.minecraftOnly
        if (query.isNotEmpty()) {
            val matches = model.search(query)
            val hits = if (gameOnly) matches.filter { it.custom == null } else matches
            caption("${hits.size} ${if (hits.size == 1) "sound" else "sounds"}").pad(8, 2, 8, 6)
            browser.sounds(this, hits) {
                emptyState(icon("search"), "No matching sounds", "Try another name or sound ID.")
            }
            return
        }
        val items = ArrayList<SoundItem>()
        val headings = HashMap<Int, String>()
        val seen = HashSet<SoundRef>()
        fun section(title: String, candidates: List<SoundItem>) {
            val first = items.size
            for (item in candidates) {
                if (gameOnly && item.custom != null) continue
                if (seen.add(item.ref)) items.add(item)
            }
            if (first < items.size) headings[first] = title
        }
        pick.current?.let(model::itemFor)?.let { section("Current", listOf(it)) }
        if (gameOnly) section("Heard just now", model.heard().take(12))
        section("Favorites", model.favorites())
        section("Recently used", model.recents())
        if (!gameOnly) section("My sounds", model.custom())
        section("Suggested", model.suggested())
        browser.sounds(this, items, offerNone = pick.allowNone, headings = headings) {
            emptyState(icon("sound"), "Search by name or sound ID")
        }
    }

    private fun KitBuilder.tuning() {
        val selected = browser.selected.value
        if (selected == null) {
            text(if (browser.none.value) "No sound will play" else "Choose a sound above", color = Tokens.Text.SECONDARY)
        } else if (pick.minecraftOnly) {
            val rule = "Rule for: ${selected.title} · ${selected.idLine}"
            text(rule, color = Tokens.Text.SECONDARY).tooltip(rule)
        } else {
            column(gap = 6) {
                text(selected.title, Tokens.Type.TOOL_TITLE).tooltip(selected.idLine)
                browser.tuning(this, selected.ref, horizontal = true)
            }
        }
    }

    private fun use() {
        val ref = browser.selected.peek()?.let { browser.tuned(it.ref) }
        if (ref == null && !browser.none.peek()) return
        if (ref != null) SoundLibrary.markUsed(ref)
        pick.onPick(ref)
        onClose()
    }

    private fun openFull() {
        val start = browser.selected.peek()?.let { browser.tuned(it.ref) } ?: pick.current
        minecraft.setScreenAndShow(SoundLibraryScreen(parent, pick, start))
    }

    override fun onFilesDrop(paths: List<Path>) {
        if (pick.minecraftOnly) return
        importSounds(paths) { first ->
            browser.resetSearch()
            model.itemFor(SoundRef.custom(first.id))?.let { browser.select(it, revealSelection = true) }
        }
    }

    override fun beforeFrame() = browser.update()

    override fun keyPressed(event: KeyEvent): Boolean = browser.key(event) || super.keyPressed(event)

    override fun charTyped(event: CharacterEvent): Boolean = browser.type(event) || super.charTyped(event)

    override fun removed() {
        browser.preview.stop()
        super.removed()
    }

    override fun onClose() {
        minecraft.setScreenAndShow(parent)
    }
}
