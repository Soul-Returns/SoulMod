package com.soulreturns.sound.gui

import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.spinner
import com.soulreturns.sound.CustomSound
import com.soulreturns.sound.SoundDecoder
import com.soulreturns.sound.SoundLibrary
import com.soulreturns.util.WindowSystem
import net.minecraft.client.Minecraft
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

internal fun KitScreen.importOptions() {
    tree.dialog(
        "Import your own sounds",
        "Choose a file or drop .ogg, .wav or .mp3 files onto the library. Each can be up to 60 seconds and 16 MB. The library stores a copy.",
        icon("upload"), width = 460,
        actions = listOf(
            DialogAction("Cancel", DialogRole.CANCEL),
            DialogAction("Open sounds folder") {
                try {
                    WindowSystem.openPath(Files.createDirectories(SoundLibrary.dir))
                } catch (e: IOException) {
                    tree.alert("Cannot open sounds folder", e.message ?: SoundLibrary.dir.toString(), key = "folder-error")
                    return@DialogAction false
                }
                true
            },
            DialogAction("Choose file…", DialogRole.PRIMARY) {
                val mc = Minecraft.getInstance()
                WindowSystem.pickFile("Import a sound", mc.gameDirectory.toPath(), SoundDecoder.FORMATS, "Audio files") {
                    if (mc.gui.screen() === this) onFilesDrop(listOf(it))
                }
                true
            },
        ),
    )
}

internal fun KitScreen.importSounds(paths: List<Path>, select: (CustomSound) -> Unit) {
    if (paths.isEmpty() || tree.hasOverlay) return
    val mc = Minecraft.getInstance()
    val busy = tree.dialog(
        "Importing sounds…", paths.singleOrNull()?.fileName?.toString() ?: "${paths.size} files",
        key = "sound-import", actions = emptyList(),
    ) { center { spinner() } }
    val imports = paths.map(SoundLibrary::importAsync)
    CompletableFuture.allOf(*imports.toTypedArray()).thenRun {
        mc.execute {
            if (mc.gui.screen() !== this) return@execute
            busy.close()
            val added = ArrayList<CustomSound>()
            val errors = ArrayList<String>()
            imports.forEachIndexed { index, future ->
                future.join().fold(
                    onSuccess = { added.add(it) },
                    onFailure = { errors.add("${paths[index].fileName}: ${it.message ?: "Could not be read"}") },
                )
            }
            added.firstOrNull()?.let(select)
            val title = when {
                added.isEmpty() -> "Import failed"
                errors.isNotEmpty() -> "${added.size} of ${paths.size} imported"
                added.size == 1 -> "Sound imported"
                else -> "${added.size} sounds imported"
            }
            tree.alert(
                title, (added.map { it.name } + errors).joinToString("\n"),
                icon = icon(if (errors.isEmpty()) "check" else "warn"), key = "sound-import-result",
            )
        }
    }
}
