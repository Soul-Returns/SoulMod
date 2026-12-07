package com.soulreturns.util

import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.Window
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import java.io.File
import java.net.URI
import java.nio.file.Path
//? if >=26.3 {
/*import com.mojang.blaze3d.Blaze3D
import org.lwjgl.sdl.SDLDialog
import org.lwjgl.sdl.SDLMouse
import org.lwjgl.sdl.SDL_DialogFileCallback
import org.lwjgl.sdl.SDL_DialogFileFilter
import org.lwjgl.system.MemoryUtil
import org.slf4j.LoggerFactory
import java.net.URISyntaxException
*///?} else {
import com.soulreturns.platform.concurrent.SoulScope
import kotlinx.coroutines.launch
import net.minecraft.util.Util
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs
//?}

/**
 * Everything Soul needs from the window system itself, which is GLFW up to Minecraft 26.2 and SDL3
 * from 26.3. Feature code compares keys and buttons with vanilla's `InputConstants.KEY_*`,
 * `MOUSE_BUTTON_*`, `PRESS`/`RELEASE` names (they exist in both and carry each version's values) and
 * goes through here for the rest, so the version conditions stay in this file:
 *
 * - `isKeyDown` / `isMouseDown`: the physical state of a keyboard key or mouse button right now.
 * - `pollable`: a bound key as something those two can poll, or null when it cannot be (26.2 resolves
 *   layout-specific scancode keys to their key here).
 * - `keyLetter`: the letter a key types in the player's keyboard layout (Ctrl+Z/Y on any layout).
 * - `containerButton`: a mouse button as the container-click protocol numbers it (0 left, 1 right,
 *   2 middle); 26.3 numbers mouse buttons from 1, as SDL does.
 * - `setCursorPos`, `openUri`, `openPath`, and `pickFile`: the system file picker, whose callback runs
 *   on the client thread and only when a file was chosen.
 * - `startTextInput`: typed characters (`charTyped`) for a screen that takes text without vanilla's
 *   EditBox. SDL delivers them only while text input is on; vanilla turns it off on every screen
 *   change. GLFW always delivers them.
 */
object WindowSystem {
    //? if >=26.3 {
    /*fun isKeyDown(window: Window, key: Int): Boolean = InputConstants.isKeyDown(key)

    fun isMouseDown(window: Window, button: Int): Boolean =
        button > 0 && SDLMouse.SDL_GetMouseState(null, null) and (1 shl (button - 1)) != 0

    fun pollable(key: InputConstants.Key): InputConstants.Key? =
        if (key.type == InputConstants.Type.MOUSE) {
            key.takeIf { it.value in InputConstants.MOUSE_BUTTON_LEFT..InputConstants.MOUSE_BUTTON_8 }
        } else {
            // A keyboard key: SDL scancodes from A (4) to Right GUI (231); 222 and 223 are unassigned.
            key.takeIf { it.value in 4..231 && it.value != 222 && it.value != 223 }
        }

    fun keyLetter(event: KeyEvent): Char? {
        // keycode() is the layout's key: for letter keys the lowercase character itself.
        val code = event.keycode()
        if (code in 'a'.code..'z'.code) return code.toChar()
        return when (event.key()) {
            InputConstants.KEY_Z -> 'z'
            InputConstants.KEY_Y -> 'y'
            else -> null
        }
    }

    fun containerButton(mouseButton: Int): Int = when (mouseButton) {
        InputConstants.MOUSE_BUTTON_LEFT -> 0
        InputConstants.MOUSE_BUTTON_RIGHT -> 1
        InputConstants.MOUSE_BUTTON_MIDDLE -> 2
        else -> mouseButton - 1
    }

    fun setCursorPos(window: Window, x: Double, y: Double) {
        SDLMouse.SDL_WarpMouseInWindow(window.handle(), x.toFloat(), y.toFloat())
    }

    fun openUri(uri: String) {
        val parsed = try {
            URI(uri)
        } catch (e: URISyntaxException) {
            LoggerFactory.getLogger("Soul/WindowSystem").error("Couldn't open location '{}'", uri, e)
            return
        }
        Blaze3D.openUri(parsed)
    }

    fun openUri(uri: URI) = Blaze3D.openUri(uri)

    fun openPath(path: Path) = Blaze3D.openPath(path)

    fun pickFile(title: String, start: Path, extensions: List<String>, description: String, onPicked: (Path) -> Unit) {
        // SDL's dialog is asynchronous and opens from the main (client) thread. The filter strings, the
        // start location and the callback stay allocated until SDL calls back.
        val mc = Minecraft.getInstance()
        if (!mc.isSameThread) {
            mc.execute { pickFile(title, start, extensions, description, onPicked) }
            return
        }
        val name = MemoryUtil.memUTF8(description)
        val pattern = MemoryUtil.memUTF8(extensions.joinToString(";"))
        val location = MemoryUtil.memUTF8(start.toAbsolutePath().toString() + File.separator)
        val filters = SDL_DialogFileFilter.calloc(1)
        filters.get(0).set(name, pattern)
        var callback: SDL_DialogFileCallback? = null
        callback = SDL_DialogFileCallback.create { _, fileList, _ ->
            val first = if (fileList == 0L) 0L else MemoryUtil.memGetAddress(fileList)
            val chosen = if (first == 0L) null else MemoryUtil.memUTF8(first)
            mc.execute {
                filters.free()
                MemoryUtil.memFree(name)
                MemoryUtil.memFree(pattern)
                MemoryUtil.memFree(location)
                callback?.free()
                if (chosen != null) onPicked(Path.of(chosen))
            }
        }
        SDLDialog.SDL_ShowOpenFileDialog(callback, 0L, mc.window.handle(), filters, location, false)
    }

    fun startTextInput(owner: Any) = Minecraft.getInstance().textInputManager().startTextInput(owner)
    *///?} else {
    fun isKeyDown(window: Window, key: Int): Boolean = InputConstants.isKeyDown(window, key)

    fun isMouseDown(window: Window, button: Int): Boolean =
        GLFW.glfwGetMouseButton(window.handle(), button) == GLFW.GLFW_PRESS

    fun pollable(key: InputConstants.Key): InputConstants.Key? {
        if (key.type == InputConstants.Type.KEYSYM) return if (keyboardCode(key.value)) key else null
        if (key.type == InputConstants.Type.MOUSE) {
            return if (key.value in GLFW.GLFW_MOUSE_BUTTON_1..GLFW.GLFW_MOUSE_BUTTON_LAST) key else null
        }
        if (key.type == InputConstants.Type.SCANCODE && key.value >= 0) {
            // Polling is keysym-based; resolve layout-specific scancodes once, when parsed.
            for (code in GLFW.GLFW_KEY_SPACE..GLFW.GLFW_KEY_LAST) {
                if (keyboardCode(code) && GLFW.glfwGetKeyScancode(code) == key.value) {
                    return InputConstants.Type.KEYSYM.getOrCreate(code)
                }
            }
        }
        return null
    }

    private fun keyboardCode(code: Int): Boolean =
        code == GLFW.GLFW_KEY_SPACE || code == GLFW.GLFW_KEY_APOSTROPHE ||
            code in GLFW.GLFW_KEY_COMMA..GLFW.GLFW_KEY_9 || code == GLFW.GLFW_KEY_SEMICOLON ||
            code == GLFW.GLFW_KEY_EQUAL || code in GLFW.GLFW_KEY_A..GLFW.GLFW_KEY_RIGHT_BRACKET ||
            code == GLFW.GLFW_KEY_GRAVE_ACCENT || code in GLFW.GLFW_KEY_WORLD_1..GLFW.GLFW_KEY_WORLD_2 ||
            code in GLFW.GLFW_KEY_ESCAPE..GLFW.GLFW_KEY_END || code in GLFW.GLFW_KEY_CAPS_LOCK..GLFW.GLFW_KEY_PAUSE ||
            code in GLFW.GLFW_KEY_F1..GLFW.GLFW_KEY_F25 || code in GLFW.GLFW_KEY_KP_0..GLFW.GLFW_KEY_KP_EQUAL ||
            code in GLFW.GLFW_KEY_LEFT_SHIFT..GLFW.GLFW_KEY_MENU

    fun keyLetter(event: KeyEvent): Char? {
        val name = GLFW.glfwGetKeyName(event.key(), event.scancode())
        if (name != null && name.length == 1) return name[0].lowercaseChar()
        return when (event.key()) {
            InputConstants.KEY_Z -> 'z'
            InputConstants.KEY_Y -> 'y'
            else -> null
        }
    }

    fun containerButton(mouseButton: Int): Int = mouseButton

    fun setCursorPos(window: Window, x: Double, y: Double) {
        GLFW.glfwSetCursorPos(window.handle(), x, y)
    }

    fun openUri(uri: String) = Util.getPlatform().openUri(uri)

    fun openUri(uri: URI) = Util.getPlatform().openUri(uri)

    fun openPath(path: Path) = Util.getPlatform().openPath(path)

    fun pickFile(title: String, start: Path, extensions: List<String>, description: String, onPicked: (Path) -> Unit) {
        val location = start.toAbsolutePath().toString() + File.separator
        SoulScope.io.launch {
            val chosen = try {
                MemoryStack.stackPush().use { stack ->
                    val filters = stack.mallocPointer(extensions.size)
                    for (extension in extensions) filters.put(stack.UTF8("*.$extension"))
                    filters.flip()
                    TinyFileDialogs.tinyfd_openFileDialog(title, location, filters, description, false)
                }
            } catch (_: Throwable) {
                null
            }
            if (chosen == null) return@launch
            Minecraft.getInstance().execute { onPicked(Path.of(chosen)) }
        }
    }

    fun startTextInput(owner: Any) {}
    //?}
}
