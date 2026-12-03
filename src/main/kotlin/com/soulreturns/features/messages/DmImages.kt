package com.soulreturns.features.messages

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.AddressMode
import com.mojang.blaze3d.textures.FilterMode
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.util.SoulLogger
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.lwjgl.stb.STBImage
import org.lwjgl.system.MemoryUtil
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Images of Soul messages: attachments downloaded from the backend and screenshots in the picker, decoded with stb
 * (PNG and JPEG; the game's JRE need not ship ImageIO), scaled down off the client thread and uploaded as textures.
 * Textures are released when the screens that drew them close ([releaseAll]).
 */
object DmImages {
    private val logger = SoulLogger("Soul/Messages")

    /** A picture ready to draw: its texture and its size as uploaded. */
    class Picture(val id: Identifier, val width: Int, val height: Int, val texture: DynamicTexture)

    class Entry {
        @Volatile var picture: Picture? = null

        @Volatile var failed: String? = null
        val ready: Boolean get() = picture != null
    }

    private val entries = ConcurrentHashMap<String, Entry>()
    private val counter = AtomicInteger()

    const val THUMB_SIDE = 480
    const val FULL_SIDE = 2560
    private const val MAX_SIDE = 8192

    // ---------------------------------------------------------------- uploads

    class Prepared(val bytes: ByteArray?, val mime: String?, val error: String?)

    /** Reads [path] for an upload (IO thread): PNG or JPEG, at most 8 MB and 8192 px a side, as the backend takes it. */
    fun prepareUpload(path: Path): Prepared {
        val bytes = try {
            if (Files.size(path) > MessagesApi.MAX_ATTACHMENT_BYTES) return Prepared(null, null, "larger than 8 MB")
            Files.readAllBytes(path)
        } catch (e: Exception) {
            return Prepared(null, null, "could not be read")
        }
        val mime = mime(bytes) ?: return Prepared(null, null, "not a PNG or JPEG")
        val size = size(bytes) ?: return Prepared(null, null, "not a readable image")
        if (size.first > MAX_SIDE || size.second > MAX_SIDE) return Prepared(null, null, "larger than 8192 px a side")
        return Prepared(bytes, mime, null)
    }

    /** `image/png` or `image/jpeg` by the file's first bytes, else null. */
    fun mime(bytes: ByteArray): String? =
        if (bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()) {
            "image/png"
        } else if (bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            "image/jpeg"
        } else {
            null
        }

    private fun size(bytes: ByteArray): Pair<Int, Int>? {
        val buffer = MemoryUtil.memAlloc(bytes.size)
        return try {
            buffer.put(bytes).flip()
            val w = IntArray(1)
            val h = IntArray(1)
            val c = IntArray(1)
            if (STBImage.stbi_info_from_memory(buffer, w, h, c)) w[0] to h[0] else null
        } finally {
            MemoryUtil.memFree(buffer)
        }
    }

    // ---------------------------------------------------------------- pictures

    /** The attachment [id], downloaded and scaled to at most [side] px; starts loading on first use. */
    fun attachment(id: String, side: Int = THUMB_SIDE): Entry = entries.computeIfAbsent("a:$id:$side") {
        Entry().also { entry ->
            SoulScope.io.launch {
                val reply = MessagesApi.image(id)
                val bytes = reply.value
                if (bytes == null) {
                    entry.failed = if (reply.status == 404) "Image not available" else SoulMessages.failureText(reply)
                    return@launch
                }
                load(entry, bytes, side, "attachment $id")
            }
        }
    }

    /** A local image file (a screenshot in the picker), scaled to at most [side] px. */
    fun file(path: Path, side: Int = 256): Entry = entries.computeIfAbsent("f:$path:$side") {
        Entry().also { entry ->
            SoulScope.io.launch {
                val bytes = try {
                    Files.readAllBytes(path)
                } catch (e: Exception) {
                    entry.failed = "Could not read the file"
                    return@launch
                }
                load(entry, bytes, side, path.fileName.toString())
            }
        }
    }

    private fun load(entry: Entry, bytes: ByteArray, side: Int, what: String) {
        val image = try {
            decode(bytes, side)
        } catch (t: Throwable) {
            logger.warn("Could not decode $what: ${t.message}")
            null
        }
        if (image == null) {
            entry.failed = "Not a readable PNG or JPEG"
            return
        }
        Minecraft.getInstance().execute {
            // Released meanwhile (the screen closed): drop it instead of leaking a texture nobody holds.
            if (entries.values.none { it === entry }) {
                image.close()
                return@execute
            }
            val id = Identifier.fromNamespaceAndPath("soul", "messages/image_${counter.incrementAndGet()}")
            val texture = DynamicTexture({ "Soul message image" }, image)
            Minecraft.getInstance().textureManager.register(id, texture)
            entry.picture = Picture(id, image.width, image.height, texture)
        }
    }

    /** stb decode to RGBA, scaled down (area average) so the longer side is at most [side]. */
    private fun decode(bytes: ByteArray, side: Int): NativeImage? {
        val input = MemoryUtil.memAlloc(bytes.size)
        try {
            input.put(bytes).flip()
            val w = IntArray(1)
            val h = IntArray(1)
            val c = IntArray(1)
            val pixels = STBImage.stbi_load_from_memory(input, w, h, c, 4) ?: return null
            try {
                val sw = w[0]
                val sh = h[0]
                val scale = minOf(1.0, side.toDouble() / max(sw, sh))
                val tw = max(1, (sw * scale).roundToInt())
                val th = max(1, (sh * scale).roundToInt())
                val src = pixels.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
                val image = NativeImage(NativeImage.Format.RGBA, tw, th, false)
                for (ty in 0 until th) {
                    val y0 = ty * sh / th
                    val y1 = max(y0 + 1, (ty + 1) * sh / th)
                    for (tx in 0 until tw) {
                        val x0 = tx * sw / tw
                        val x1 = max(x0 + 1, (tx + 1) * sw / tw)
                        var r = 0L
                        var g = 0L
                        var b = 0L
                        var a = 0L
                        // At most 4×4 samples per target pixel: enough to smooth a downscale, cheap for 4K images.
                        val stepY = max(1, (y1 - y0) / 4)
                        val stepX = max(1, (x1 - x0) / 4)
                        var n = 0
                        var y = y0
                        while (y < y1) {
                            var x = x0
                            while (x < x1) {
                                val abgr = src.get(y * sw + x)
                                r += abgr and 0xFF
                                g += (abgr ushr 8) and 0xFF
                                b += (abgr ushr 16) and 0xFF
                                a += (abgr ushr 24) and 0xFF
                                n++
                                x += stepX
                            }
                            y += stepY
                        }
                        val abgr = ((a / n).toInt() shl 24) or ((b / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (r / n).toInt()
                        image.setPixelABGR(tx, ty, abgr)
                    }
                }
                return image
            } finally {
                STBImage.stbi_image_free(pixels)
            }
        } finally {
            MemoryUtil.memFree(input)
        }
    }

    /** Draws [entry] into the rect when ready; returns whether it drew. Linear filtering, clipped like `blit`. */
    fun draw(g: GuiGraphicsExtractor, entry: Entry, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        val picture = entry.picture ?: return false
        val sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false)
        g.blit(picture.texture.textureView, sampler, x0, y0, x1, y1, 0f, 1f, 0f, 1f)
        return true
    }

    /** Drops images that failed to load (refused while locked), so they load again after unlocking. */
    fun forgetFailures() {
        entries.values.removeIf { it.failed != null && it.picture == null }
    }

    /** Releases every texture (the Messages window and the viewer closed); they reload on next use. */
    fun releaseAll() {
        val all = entries.values.toList()
        entries.clear()
        val manager = Minecraft.getInstance().textureManager
        for (entry in all) entry.picture?.let { manager.release(it.id) }
    }
}
