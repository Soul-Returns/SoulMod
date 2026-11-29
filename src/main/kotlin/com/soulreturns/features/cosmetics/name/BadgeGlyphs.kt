package com.soulreturns.features.cosmetics.name

import com.mojang.blaze3d.font.GlyphInfo
import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.GpuTextureView
import com.mojang.blaze3d.vertex.VertexConsumer
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.util.SoulLogger
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GlyphSource
import net.minecraft.client.gui.font.GlyphRenderTypes
import net.minecraft.client.gui.font.PlainTextRenderable
import net.minecraft.client.gui.font.SingleSpriteSource
import net.minecraft.client.gui.font.TextRenderable
import net.minecraft.client.gui.font.glyphs.BakedGlyph
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Matrix4fc
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * A badge image as a font: text styled with this description draws the badge for every character
 * (`NameCosmeticFontMixin` hands Minecraft's font provider [BadgeGlyphs.source] for it). The image is
 * a registered texture, [texture]; equality by hash, so the font provider's one-entry cache hits.
 */
data class BadgeFont(val sha256: String, val texture: Identifier) : FontDescription

/**
 * The badge glyph: [SIZE] units square (the font's 8 px line, like vanilla's player-head glyphs) on the
 * baseline, then a one-unit gap ([ADVANCE]). It is a vanilla [PlainTextRenderable], so the text's own
 * passes draw it: GUI text, in-world normal/see-through/polygon-offset nametag passes, the drop shadow
 * and the nametag background. It is tinted white at the text's alpha (never the text's color), so it is
 * exactly as see-through as the name in each pass; the shadow is the vanilla shadow of white text.
 *
 * The texture is the image resampled ([BadgeBake]) to the glyph's exact on-screen size, [SIZE] x GUI scale
 * pixels, and re-baked when the GUI scale changes, so GUI text samples it 1:1 at any scale. World nametags
 * sample the same texture (they are drawn at every size anyway).
 */
object BadgeGlyphs {
    private val logger = SoulLogger("Soul/NameCosmetics")
    private const val SIZE = 8f
    private const val ADVANCE = SIZE + 1f
    private val INFO = GlyphInfo.simple(ADVANCE)

    private class Source(val argb: IntArray, val width: Int, val height: Int, var bakedScale: Int = 0)

    private val fonts = ConcurrentHashMap<String, BadgeFont>()
    private val sources = ConcurrentHashMap<BadgeFont, GlyphSource>()
    private val images = ConcurrentHashMap<Identifier, Source>()
    /** Hashes whose image failed to load, with the revision at the failure: retried after the next bump. */
    private val failed = ConcurrentHashMap<String, Int>()

    /**
     * The font for a badge cosmetic, or null while its image is not downloaded (draw no badge and no gap
     * then) or not a usable PNG. Loads the image into a texture on first use; render thread only.
     */
    fun font(cosmetic: Cosmetic?): BadgeFont? {
        if (cosmetic == null || cosmetic.kind != CosmeticKinds.BADGE) return null
        val key = (cosmetic.params["image"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "image"
        val asset = cosmetic.assets[key] ?: return null
        fonts[asset.sha256]?.let { return it }
        if (failed[asset.sha256] == Cosmetics.revision) return null
        if (!RenderSystem.isOnRenderThread()) return null
        val path = Cosmetics.assetFile(cosmetic, key) ?: return null
        return try {
            val image = Files.newInputStream(path).use { NativeImage.read(it) }
            val source = image.use { img ->
                require(img.width in 1..MAX_SOURCE && img.height in 1..MAX_SOURCE) { "${img.width}x${img.height}" }
                Source(IntArray(img.width * img.height) { img.getPixel(it % img.width, it / img.width) }, img.width, img.height)
            }
            val id = Identifier.fromNamespaceAndPath("soul", "cosmetics/badge/${asset.sha256}")
            images[id] = source
            bake(id, source)
            BadgeFont(asset.sha256, id).also { fonts[asset.sha256] = it }
        } catch (e: Exception) {
            failed[asset.sha256] = Cosmetics.revision
            logger.warn("Badge image ${asset.sha256} of ${cosmetic.id} is not a usable PNG: ${e.message}")
            null
        }
    }

    private const val MAX_SOURCE = 256

    private fun guiScale(): Int = Minecraft.getInstance().window.guiScale.coerceAtLeast(1)

    /** (Re)uploads [id] at the current GUI scale; the texture manager closes the previous one. */
    private fun bake(id: Identifier, source: Source) {
        val scale = guiScale()
        val size = SIZE.toInt() * scale
        val pixels = BadgeBake.resample(source.argb, source.width, source.height, size, size)
        val image = NativeImage(size, size, false)
        for (i in pixels.indices) image.setPixel(i % size, i / size, pixels[i])
        Minecraft.getInstance().textureManager.register(id, DynamicTexture({ "Soul badge $id" }, image))
        source.bakedScale = scale
    }

    /** The texture to draw [id] with, re-baked first when the GUI scale changed since the last bake. */
    private fun textureView(id: Identifier): GpuTextureView {
        val source = images[id]
        if (source != null && source.bakedScale != guiScale()) bake(id, source)
        return Minecraft.getInstance().textureManager.getTexture(id).textureView
    }

    /** Glyph source for a [BadgeFont]: one glyph for every codepoint. */
    @JvmStatic
    fun source(font: BadgeFont): GlyphSource = sources.computeIfAbsent(font) {
        val types = GlyphRenderTypes.createForColorTexture(font.texture)
        SingleSpriteSource(object : BakedGlyph {
            override fun info(): GlyphInfo = INFO

            override fun createGlyph(
                x: Float, y: Float, color: Int, shadowColor: Int, style: Style, boldOffset: Float, shadowOffset: Float,
            ): TextRenderable.Styled = Instance(
                font.texture, types, x, y,
                ARGB.color(ARGB.alpha(color), 0xFFFFFF),
                if (shadowColor == 0) 0 else ARGB.color(ARGB.alpha(shadowColor), 0x3F3F3F),
                shadowOffset, style,
            )
        })
    }

    private class Instance(
        private val texture: Identifier,
        private val types: GlyphRenderTypes,
        private val x: Float,
        private val y: Float,
        private val color: Int,
        private val shadowColor: Int,
        private val shadowOffset: Float,
        private val style: Style,
    ) : PlainTextRenderable {
        override fun x(): Float = x
        override fun y(): Float = y
        override fun color(): Int = color
        override fun shadowColor(): Int = shadowColor
        override fun shadowOffset(): Float = shadowOffset
        override fun style(): Style = style
        override fun width(): Float = SIZE
        override fun height(): Float = SIZE
        override fun ascent(): Float = SIZE

        override fun renderSprite(
            pose: Matrix4fc, buffer: VertexConsumer, light: Int, offsetX: Float, offsetY: Float, z: Float, color: Int,
        ) {
            val x0 = offsetX + left()
            val x1 = offsetX + right()
            val y0 = offsetY + top()
            val y1 = offsetY + bottom()
            buffer.addVertex(pose, x0, y0, z).setUv(0f, 0f).setColor(color).setLight(light)
            buffer.addVertex(pose, x0, y1, z).setUv(0f, 1f).setColor(color).setLight(light)
            buffer.addVertex(pose, x1, y1, z).setUv(1f, 1f).setColor(color).setLight(light)
            buffer.addVertex(pose, x1, y0, z).setUv(1f, 0f).setColor(color).setLight(light)
        }

        override fun renderType(displayMode: Font.DisplayMode): RenderType = types.select(displayMode)
        override fun guiPipeline(): RenderPipeline = types.guiPipeline()
        override fun textureView(): GpuTextureView = BadgeGlyphs.textureView(texture)
    }
}
