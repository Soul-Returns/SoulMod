package com.soulreturns.features.messages

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.render.SoulTextures
import com.soulreturns.soulkit.render.TexturedQuadRenderState
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Wrap
import com.soulreturns.soulkit.ui.clipBox
import net.minecraft.client.gui.render.TextureSetup
import org.joml.Matrix3x2f

/** A dynamic texture, not a resource-pack sprite. Start its download only when the image first enters the viewport. */
internal class MessageImage(
    private val maxScale: Float = Float.POSITIVE_INFINITY,
    private val load: () -> DmImages.Entry,
) : Node() {
    private var entry: DmImages.Entry? = null
    private var settled = false

    override fun dynamic(now: Long) = !settled

    override fun drawSelf(d: KitDraw) {
        val clip = d.clipBox(x, y, w, h) ?: return
        val source = entry ?: load().also { entry = it }
        val picture = source.picture
        if (picture == null) {
            val error = source.failed
            settled = error != null
            if (w < 40) return
            val style = Tokens.Type.DETAIL
            val label = Wrap.ellipsize(error ?: "Loading…", w, style, d.tree.metrics)
            d.text(label, x + (w - d.textWidth(label, style)) / 2f, y + (h - 13) / 2f, style,
                if (error == null) d.theme.textSecondary else d.theme.stateDanger)
            return
        }
        val scale = minOf(w.toFloat() / picture.width, h.toFloat() / picture.height, maxScale)
        val width = picture.width * scale
        val height = picture.height * scale
        val left = x + (w - width) / 2f
        val top = y + (h - height) / 2f
        val sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
        val texture = TextureSetup.singleTexture(SoulTextures.view(picture.id), sampler)
        d.g.guiRenderState.addGuiElement(TexturedQuadRenderState(
            SoulRenderPipelines.SPRITE, texture, Matrix3x2f(d.g.pose()), left, top, left + width, top + height,
            0f, 0f, 1f, 1f, d.color(-1), clip, d.scissor,
        ))
        settled = true
    }
}
