package com.soulreturns.features.messages

import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens.Radius
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.WindowSystem
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

internal const val IMAGE_PICKER = "message-images"
private val formats = listOf("png", "jpg", "jpeg")

internal fun openImagePicker(tree: KitTree, anchor: Node, attached: List<Path>, onClose: () -> Unit, onAttach: (List<Path>) -> Unit) {
    val mc = Minecraft.getInstance()
    val screen = mc.gui.screen()
    val dir = mc.gameDirectory.toPath().resolve("screenshots")
    val pictures = state<List<Path>?>(null)
    val selection = state(emptyList<Path>())
    val capacity = MessagesApi.MAX_ATTACHMENTS - attached.size
    lateinit var picker: KitOverlay

    fun attach(paths: List<Path>) {
        if (mc.gui.screen() !== screen || picker !in tree.openOverlays) return
        onAttach(attached + paths)
        tree.close(IMAGE_PICKER)
    }

    picker = KitOverlay(IMAGE_PICKER, placement = Placement.ABOVE, anchor = anchor, onClose = onClose) {
        val theme = tree.theme
        val chosen = selection.value
        val shots = pictures.value
        surface(SurfaceStyle.POPUP, gap = 9) {
            row(gap = 8) {
                icon(KitIcons["camera"], 16, theme.accentLight)
                text("Screenshots", Type.TITLE, theme.textStrong).tooltip(dir.toString())
                spacer()
                text("${attached.size + chosen.size} / ${MessagesApi.MAX_ATTACHMENTS}", Type.DETAIL, theme.textSecondary)
                iconButton(KitIcons["close"], "Cancel") { tree.close(IMAGE_PICKER) }
            }
            when {
                shots == null -> center { text("Loading…", color = theme.textSecondary) }.grow()
                shots.isEmpty() -> center { emptyState(KitIcons["camera"], "No screenshots yet", "Press F2 in game to take one.") }.grow()
                else -> virtualList((shots.size + 2) / 3, estimate = 88, gap = 6) { index ->
                    row(gap = 6) {
                        repeat(3) { column ->
                            val path = shots.getOrNull(index * 3 + column)
                            if (path == null) {
                                spacer()
                            } else {
                                val selected = path in chosen
                                val existing = path in attached
                                val checked = existing || selected
                                val name = path.fileName.toString()
                                box(Radius.CONTROL, if (checked) theme.surfaceControlHover else theme.surfaceTile,
                                    ring = if (checked) theme.accent else theme.borderTile, hoverFill = theme.surfaceControl,
                                    hoverRing = theme.accentLight, horizontal = false, gap = 4) {
                                    add(MessageImage { DmImages.file(path) }).fixedHeight(60).alignSelf(Align.STRETCH)
                                    row(gap = 3) {
                                        if (checked) icon(KitIcons["check"], 12, theme.accentLight)
                                        text(name.substringBeforeLast('.'), Type.SMALL, theme.textPrimary).grow()
                                    }
                                }.grow().pad(5).key(path).label(if (checked) "Selected: $name" else name).tooltip(name)
                                    .enabled(!existing && (selected || chosen.size < capacity)).onClick {
                                        selection.update { files ->
                                            when {
                                                path in files -> files.filterNot { it == path }
                                                files.size < capacity -> files + listOf(path)
                                                else -> files
                                            }
                                        }
                                    }
                            }
                        }
                    }
                }.grow()
            }
            row(gap = 6) {
                button("Other file…", KitIcons["attach"]) {
                    WindowSystem.pickFile("Attach an image", dir, formats, "PNG or JPEG") { path ->
                        val selected = selection.peek()
                        if (path !in attached && path !in selected && selected.size < capacity) attach(selected + listOf(path))
                    }
                }.enabled(chosen.size < capacity)
                spacer()
                val label = when (chosen.size) {
                    0 -> "Attach"
                    1 -> "Attach image"
                    else -> "Attach ${chosen.size} images"
                }
                button(label, variant = ButtonVariant.ACCENT) { attach(selection.peek()) }.enabled(chosen.isNotEmpty())
            }
        }.pad(12).sized(410, 292)
    }
    tree.open(picker)
    SoulScope.io.launch { pictures.value = screenshots(dir) }
}

private fun screenshots(dir: Path): List<Path> {
    val found = ArrayList<Pair<Path, Long>>()
    try {
        Files.newDirectoryStream(dir).use { entries ->
            for (file in entries) {
                if (file.fileName.toString().substringAfterLast('.', "").lowercase(Locale.ROOT) !in formats) continue
                if (!Files.isRegularFile(file)) continue
                val time = try { Files.getLastModifiedTime(file).toMillis() } catch (_: IOException) { continue }
                found.add(file to time)
            }
        }
    } catch (_: IOException) {
        return emptyList()
    } catch (_: DirectoryIteratorException) {
        return emptyList()
    }
    found.sortByDescending { it.second }
    return found.map { it.first }
}
