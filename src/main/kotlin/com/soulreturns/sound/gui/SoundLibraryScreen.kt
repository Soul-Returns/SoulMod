package com.soulreturns.sound.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.sound.CustomSound
import com.soulreturns.sound.RecentSounds
import com.soulreturns.sound.SoundLibrary
import com.soulreturns.sound.SoundRef
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import java.nio.file.Path

class SoundLibraryScreen(
    private val parent: Screen?,
    private val pick: SoundPick? = null,
    start: SoundRef? = pick?.current,
) : KitScreen(Component.literal("Sound library")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(SoundLibraryScreen(parent)) }
        }
    }

    override val minLayoutWidth = 950
    override val minLayoutHeight = 450
    private val browser = SoundBrowser(this, start, accept = ::accept)
    private val model get() = browser.model
    private val folder = state(initialFolder())
    private val heardVersion = state(RecentSounds.version)
    private val waveform = SoundWaveform()

    private fun initialFolder(): String {
        val current = browser.selected.peek()
        return when {
            current != null -> when {
                SoundLibrary.isFavorite(current.ref) -> SoundBrowserModel.FAVORITES
                current.custom != null -> SoundBrowserModel.MINE
                else -> SoundBrowserModel.GROUP + current.tag
            }
            SoundLibrary.favorites().isNotEmpty() -> SoundBrowserModel.FAVORITES
            SoundLibrary.entries().isNotEmpty() -> SoundBrowserModel.MINE
            else -> model.groups.firstOrNull { it.title == "Entity" }?.id ?: model.groups.firstOrNull()?.id ?: SoundBrowserModel.FAVORITES
        }
    }

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW) {
                row(align = Align.STRETCH) {
                    folders()
                    column(gap = 12) {
                        row(gap = 14) {
                            column(gap = 3) {
                                if (pick != null) caption("Pick a sound for ${pick.purpose}").tooltip(pick.purpose)
                                text(pick?.title ?: "Browse sounds", Tokens.Type.PAGE_TITLE)
                            }.grow()
                            browser.search(this, 270)
                        }
                        row(gap = 12, align = Align.STRETCH) {
                            scope(gap = 6) { results() }.grow()
                            surface(SurfaceStyle.TILE) {
                                scope { inspector() }.grow()
                            }.fixedWidth(280)
                        }.grow()
                        separator()
                        footer()
                    }.pad(16).grow()
                }.grow()
            }.sized(minOf(tree.width - 24, 1080), minOf(tree.height - 24, 660)).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.folders() {
        windowRail(207) {
            column(gap = 10) {
                row(gap = 8) {
                    icon(icon("music"), 17, Tokens.Accent.LIGHT)
                    text("Sound library", Tokens.Type.TITLE)
                }.pad(8, 6, 8, 4)
                scroll {
                    scope(gap = 2) {
                        browser.libraryVersion.value
                        val active = if (browser.query.select { it.isBlank() }) folder.value else null
                        fun KitBuilder.folderRow(id: String, symbol: String? = null) {
                            val title = model.folderTitle(id)
                            railItem(title, symbol?.let { icon(it) }, id == active, trailing = {
                                scope {
                                    if (id == SoundBrowserModel.HEARD) heardVersion.value
                                    text(model.count(id).toString(), Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                                }
                            }) { openFolder(id) }.key(id).tooltip(title)
                        }
                        folderRow(SoundBrowserModel.FAVORITES, "heart")
                        folderRow(SoundBrowserModel.RECENT, "clock")
                        folderRow(SoundBrowserModel.HEARD, "sound")
                        folderRow(SoundBrowserModel.MINE, "music")
                        caption("Minecraft").pad(8, 14, 8, 6)
                        for (group in model.groups) folderRow(group.id)
                    }.pad(10, 4, 8, 5)
                }.grow()
                separator()
                button("Import files", icon("upload")) { importOptions() }
                text("Or drop .ogg, .wav or .mp3 files here.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).pad(4, 0, 4, 0)
            }.pad(10, 12, 10, 14)
        }
    }

    private fun openFolder(id: String) {
        folder.value = id
        browser.resetSearch()
    }

    private fun KitBuilder.results() {
        browser.libraryVersion.value
        val id = folder.value
        val query = browser.query.value.trim()
        if (id == SoundBrowserModel.HEARD && query.isEmpty()) heardVersion.value
        val items = model.rows(id, query)
        row(gap = 7) {
            caption(if (query.isEmpty()) model.folderTitle(id) else "Search results")
            text(items.size.toString(), Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
        }.pad(10, 6, 10, 4)
        browser.sounds(this, items, showTag = query.isNotEmpty() || !id.startsWith(SoundBrowserModel.GROUP)) {
            when {
                query.isNotEmpty() -> emptyState(icon("search"), "No matching sounds", "Try another name or sound ID.")
                id == SoundBrowserModel.FAVORITES -> emptyState(icon("heart"), "No favorites yet", "Click the heart on any sound to keep it here.")
                id == SoundBrowserModel.RECENT -> emptyState(icon("clock"), "Nothing used yet", "Sounds you preview or choose appear here.")
                id == SoundBrowserModel.HEARD -> emptyState(icon("sound"), "Nothing heard yet", "Game sounds appear here, newest first.")
                id == SoundBrowserModel.MINE -> emptyState(icon("music"), "No imported sounds", "Drop .ogg, .wav or .mp3 files onto this window.")
                else -> emptyState(icon("sound"), "This folder is empty")
            }
        }
    }

    private fun KitBuilder.inspector() {
        val item = browser.selected.value
        if (item == null) {
            emptyState(icon("sliders"), "Select a sound", "Tune its volume and pitch, then test how it sounds.").grow()
            return
        }
        scroll {
            column(gap = 12) {
                column(gap = 5) {
                    val custom = item.custom
                    caption(if (custom == null) "Minecraft · ${item.tag}" else "My sound · ${custom.format} · ${durationText(custom.durationMs)}")
                    text(item.title, Tokens.Type.TITLE, wrap = true, maxLines = 2).tooltip(item.title).breakAnywhere = true
                    text(item.idLine, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true, maxLines = 2).tooltip(item.idLine).breakAnywhere = true
                }
                waveform.strip(this, item.custom)
                browser.tuning(this, item.ref, horizontal = false)
                row(gap = 6) {
                    browser.preview.button(this, item.ref, item.title) { browser.tuned(item.ref) }
                    button("Reset", variant = ButtonVariant.GHOST, onClick = browser::resetTuning).tooltip("Reset volume and pitch")
                    spacer()
                    scope {
                        browser.libraryVersion.value
                        browser.favorite(this, item.ref)
                    }
                }
                item.custom?.let { custom ->
                    separator()
                    row(gap = 8) {
                        button("Rename") { rename(custom) }
                        spacer()
                        tintButton("Delete", Tokens.State.DANGER, icon("trash")) { delete(custom) }
                    }
                }
            }.pad(14)
        }.grow().key(item.ref)
    }

    private fun rename(custom: CustomSound) {
        val name = state(custom.name)
        val error = state<String?>(null)
        tree.dialog(
            "Rename sound", "Settings that use this sound keep working.",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Rename", DialogRole.PRIMARY, enabled = { name.value.isNotBlank() }) {
                    val renamed = SoundLibrary.rename(custom.id, name.peek())
                    if (renamed) browser.selected.value = model.itemFor(SoundRef.custom(custom.id))
                    else error.value = "Enter a valid sound name."
                    renamed
                },
            ),
        ) {
            textField(name, "Sound name") { error.value = null }.label("Sound name").also {
                it.maxLength = SoundLibrary.MAX_NAME_LENGTH
                it.allow = { code -> code != '§'.code }
                it.error = error.value
            }
        }
    }

    private fun delete(custom: CustomSound) {
        tree.confirm(
            "Delete \"${custom.name}\"?",
            "This removes the file from the library. Settings that use it go quiet until you choose another sound.",
            confirm = "Delete", danger = true,
        ) {
            browser.preview.stop()
            SoundLibrary.delete(custom.id)
            waveform.remove(custom.id)
            browser.selected.value = null
        }
    }

    private fun KitBuilder.footer() {
        row(gap = 8) {
            if (pick == null) {
                text("Double-click a sound to preview it.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                spacer()
                button("Sound replacer", icon("sliders"), ButtonVariant.GHOST) {
                    if (parent is SoundReplacerScreen) onClose()
                    else minecraft.setScreenAndShow(SoundReplacerScreen(this@SoundLibraryScreen))
                }
                button("Done", variant = ButtonVariant.ACCENT, onClick = ::onClose)
            } else {
                if (pick.allowNone) button("No sound", icon("mute"), ButtonVariant.GHOST) {
                    pick.onPick(null)
                    onClose()
                }
                spacer()
                button("Cancel", onClick = ::onClose)
                scope {
                    button("Use this sound", icon("check"), ButtonVariant.ACCENT, ::accept).enabled(browser.selected.value != null)
                }
            }
        }
    }

    private fun accept() {
        val item = browser.selected.peek() ?: return
        val ref = browser.tuned(item.ref)
        if (pick == null) {
            browser.preview.play(ref)
        } else {
            SoundLibrary.markUsed(ref)
            pick.onPick(ref)
            onClose()
        }
    }

    override fun onFilesDrop(paths: List<Path>) {
        importSounds(paths) { first ->
            openFolder(SoundBrowserModel.MINE)
            model.itemFor(SoundRef.custom(first.id))?.let { browser.select(it, revealSelection = true) }
        }
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    override fun beforeFrame() {
        browser.update()
        if (heardVersion.peek() != RecentSounds.version) heardVersion.value = RecentSounds.version
    }

    override fun keyPressed(event: KeyEvent): Boolean = browser.key(event) || super.keyPressed(event)

    override fun charTyped(event: CharacterEvent): Boolean = browser.type(event) || super.charTyped(event)

    override fun removed() {
        browser.preview.stop()
        super.removed()
    }

    override fun onClose() {
        if (parent == null) super.onClose() else minecraft.setScreenAndShow(parent)
    }
}
