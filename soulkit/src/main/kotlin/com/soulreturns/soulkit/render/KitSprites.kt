package com.soulreturns.soulkit.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.soulreturns.soulkit.color.Chroma
import com.soulreturns.soulkit.ui.KitCapture
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.resources.Identifier
import org.joml.Matrix3x2f
import org.slf4j.LoggerFactory
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A picture cut from a texture: the region [u], [v], [width] x [height] (texture pixels) of [texture], optionally
 * nine-sliced ([slice]). [texture] is a full texture path in any namespace, e.g. `mymod:textures/gui/panel.png`,
 * including one that only a server resource pack provides; ask [KitSprites.exists] before relying on it.
 *
 * [width]/[height] 0 run the region to the texture's right/bottom edge. [textureWidth]/[textureHeight] are the size
 * the coordinates are written for; 0 takes the size from the texture's PNG (read once, cached until the next resource
 * reload). Giving it keeps the region right when a pack ships the texture at a higher resolution (a 512 px sheet for
 * coordinates written against 256 px). Immutable: make sprites once (a constant), not in every build.
 */
public class KitSprite(
    /** The texture, e.g. `mymod:textures/gui/panel.png`. */
    public val texture: Identifier,
    /** Left edge of the region in texture pixels. */
    public val u: Int = 0,
    /** Top edge of the region in texture pixels. */
    public val v: Int = 0,
    /** Region width in texture pixels; 0 = to the texture's right edge. */
    public val width: Int = 0,
    /** Region height in texture pixels; 0 = to the texture's bottom edge. */
    public val height: Int = 0,
    /** The texture's width in pixels; 0 = read it from the texture. */
    public val textureWidth: Int = 0,
    /** The texture's height in pixels; 0 = read it from the texture. */
    public val textureHeight: Int = 0,
    /** Nine-slice borders and fill modes, or null to stretch the region as one picture. */
    public val slice: NineSlice? = null,
) {
    init {
        require(u >= 0 && v >= 0 && width >= 0 && height >= 0 && textureWidth >= 0 && textureHeight >= 0) { "negative sprite region" }
    }

    /** This sprite with [slice] instead of its own. */
    public fun sliced(slice: NineSlice?): KitSprite = KitSprite(texture, u, v, width, height, textureWidth, textureHeight, slice)

    /** Another region of the same texture (same texture size, no slice unless given): one sheet, many sprites. */
    public fun region(u: Int, v: Int, width: Int, height: Int, slice: NineSlice? = null): KitSprite =
        KitSprite(texture, u, v, width, height, textureWidth, textureHeight, slice)

    /** The region's width in texture pixels ([width], or what is left of the texture right of [u]); 0 when unknown. */
    public fun regionWidth(): Int = if (width > 0) width else ((textureWidth.takeIf { it > 0 } ?: KitSprites.size(texture)?.width ?: 0) - u).coerceAtLeast(0)

    /** The region's height in texture pixels ([height], or what is left below [v]); 0 when unknown. */
    public fun regionHeight(): Int = if (height > 0) height else ((textureHeight.takeIf { it > 0 } ?: KitSprites.size(texture)?.height ?: 0) - v).coerceAtLeast(0)
}

/** A texture's size in pixels ([KitSprites.size]). */
public class TextureSize(
    /** Width in pixels. */
    public val width: Int,
    /** Height in pixels. */
    public val height: Int,
)

/**
 * Draws [KitSprite]s: texture regions, nine-sliced or tiled, tinted, sampled NEAREST so texture pixels stay hard-edged.
 * Any texture [Identifier] works, also one only a server resource pack provides; a missing texture draws nothing (no
 * magenta checkerboard) and [exists] tells a mod to draw its own fallback instead. Presence and sizes are cached and
 * re-read after every resource reload (F3+T, a pack applied or removed). Render thread only.
 *
 * Crisp pixel art also needs whole physical pixels per texture pixel: draw under a pixel-snapped pose
 * ([com.soulreturns.soulkit.scale.PixelScale]).
 *
 * Every draw, tinted, faded or chroma (flattened to the rainbow's color at the box's center) alike, goes through
 * [SoulRenderPipelines.SPRITE], SoulKit's own shaders, never vanilla's `position_tex_color`: server packs override that
 * one (Hypixel's re-places quads whose texture has a marker texel at (0, 0)), and their textures are what sprites draw.
 */
public object KitSprites {
    private val logger = LoggerFactory.getLogger("SoulKit/Sprites")
    private val sizes = HashMap<Identifier, TextureSize>()
    private val missing = HashSet<Identifier>()
    private var generation = -1
    private val quads = QuadList()

    /** Opaque white: draws the texture as it is. */
    public const val WHITE: Int = -1

    /** Whether [texture] is available from the loaded resource packs (and a readable PNG). */
    public fun exists(texture: Identifier): Boolean = size(texture) != null

    /** [texture]'s size in pixels as its PNG states it, or null when it is missing or not a PNG. */
    public fun size(texture: Identifier): TextureSize? {
        val gen = KitCapture.generation
        if (gen != generation) {
            generation = gen
            sizes.clear()
            missing.clear()
        }
        sizes[texture]?.let { return it }
        if (texture in missing) return null
        val read = readSize(texture)
        if (read == null) missing.add(texture) else sizes[texture] = read
        return read
    }

    private fun readSize(texture: Identifier): TextureSize? {
        val resource = Minecraft.getInstance().resourceManager.getResource(texture).orElse(null) ?: return null
        return try {
            val header = resource.open().use { it.readNBytes(PNG_HEADER) }
            val packed = pngSize(header)
            if (packed == null) {
                logger.warn("[SoulKit/Sprites] {} is not a PNG; drawn as missing", texture)
                null
            } else {
                TextureSize((packed ushr 32).toInt(), packed.toInt())
            }
        } catch (e: java.io.IOException) {
            logger.warn("[SoulKit/Sprites] cannot read {}; drawn as missing", texture, e)
            null
        }
    }

    /**
     * Draws [sprite] over ([x0], [y0])-([x1], [y1]) of the current pose, tinted by [tint] (ARGB multiplied with the
     * texture; [WHITE] = as is; a chroma tint takes the rainbow's color at the box's center). [scale] is draw units per
     * texture pixel: the drawn size of nine-slice borders and of each tile (1 = one texture pixel per logical px).
     * Returns false, drawing nothing, when the texture is missing.
     */
    public fun draw(
        g: GuiGraphicsExtractor,
        sprite: KitSprite,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        tint: Int = WHITE,
        scale: Float = 1f,
        scissor: ScreenRectangle? = null,
    ): Boolean {
        val read = size(sprite.texture) ?: return false
        if (x1 <= x0 || y1 <= y0 || (tint ushr 24) == 0) return true
        val tw = if (sprite.textureWidth > 0) sprite.textureWidth else read.width
        val th = if (sprite.textureHeight > 0) sprite.textureHeight else read.height
        val rw = if (sprite.width > 0) sprite.width else tw - sprite.u
        val rh = if (sprite.height > 0) sprite.height else th - sprite.v
        val q = quads
        SpriteQuads.build(x0, y0, x1, y1, sprite.u.toFloat(), sprite.v.toFloat(), rw.toFloat(), rh.toFloat(), sprite.slice, scale, q)
        if (q.count == 0) return true
        val pose = Matrix3x2f(g.pose())
        val color = Chroma.flatten(tint, pose, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f)
        val n = q.count * 4
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val us = FloatArray(n)
        val vs = FloatArray(n)
        val cs = IntArray(n) { color }
        val d = q.data
        val iu = 1f / tw
        val iv = 1f / th
        for (i in 0 until q.count) {
            val s = i * 8
            val k = i * 4
            val qx0 = d[s]; val qy0 = d[s + 1]; val qx1 = d[s + 2]; val qy1 = d[s + 3]
            val u0 = d[s + 4] * iu; val v0 = d[s + 5] * iv; val u1 = d[s + 6] * iu; val v1 = d[s + 7] * iv
            // Vanilla's quad winding: top-left, bottom-left, bottom-right, top-right.
            xs[k] = qx0; ys[k] = qy0; us[k] = u0; vs[k] = v0
            xs[k + 1] = qx0; ys[k + 1] = qy1; us[k + 1] = u0; vs[k + 1] = v1
            xs[k + 2] = qx1; ys[k + 2] = qy1; us[k + 2] = u1; vs[k + 2] = v1
            xs[k + 3] = qx1; ys[k + 3] = qy0; us[k + 3] = u1; vs[k + 3] = v0
        }
        val bx = floor(x0).toInt()
        val by = floor(y0).toInt()
        val bounds = ScreenRectangle(bx, by, ceil(x1).toInt() - bx, ceil(y1).toInt() - by).transformMaxBounds(pose)
        val setup = TextureSetup.singleTexture(SoulTextures.view(sprite.texture), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
        g.guiRenderState.addGuiElement(TexturedPolygonRenderState(pose, xs, ys, us, vs, cs, n, setup, bounds, scissor, SoulRenderPipelines.SPRITE))
        return true
    }

    /** Bytes [pngSize] needs: the signature and the IHDR chunk's width and height. */
    internal const val PNG_HEADER: Int = 24

    /** Width and height from a PNG's first [PNG_HEADER] bytes, packed `width shl 32 or height`; null when not a PNG. */
    internal fun pngSize(header: ByteArray): Long? {
        if (header.size < PNG_HEADER) return null
        for (i in SIGNATURE.indices) if (header[i] != SIGNATURE[i]) return null
        // Bytes 12..15 name the first chunk, which must be IHDR.
        if (header[12] != 'I'.code.toByte() || header[13] != 'H'.code.toByte() || header[14] != 'D'.code.toByte() || header[15] != 'R'.code.toByte()) return null
        val w = int(header, 16)
        val h = int(header, 20)
        if (w <= 0 || h <= 0) return null
        return (w.toLong() shl 32) or h.toLong()
    }

    private fun int(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF shl 24) or (b[at + 1].toInt() and 0xFF shl 16) or (b[at + 2].toInt() and 0xFF shl 8) or (b[at + 3].toInt() and 0xFF)

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
}
