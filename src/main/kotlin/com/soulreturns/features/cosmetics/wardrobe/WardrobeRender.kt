package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.companion.HeadChainCompanion
import com.soulreturns.features.cosmetics.companion.HeadChainSpec
import com.soulreturns.features.cosmetics.name.BadgeFont
import com.soulreturns.features.cosmetics.name.DecoratedText
import com.soulreturns.features.cosmetics.name.GlintParams
import com.soulreturns.features.cosmetics.name.NameMatcher
import com.soulreturns.features.cosmetics.name.NameSpan
import com.soulreturns.features.cosmetics.name.StyledChars
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The wardrobe's live samples, drawn with the real renderers: the own player model through vanilla's entity-in-GUI
 * path (as the inventory does) with the previewed companion on its render state, name text through
 * [DecoratedText] (glint + badge glyph), companion heads as player-head items. Every previewed cosmetic is handed in
 * directly, so nothing here touches the store: the preview never leaks into the world or to the backend.
 * Render thread only.
 */
internal object WardrobeRender {
    private val heads = HashMap<String, ItemStack>()

    /**
     * [entity] in the GUI box [x0]..[x1] × [y0]..[y1] (GUI px), [scale] GUI px per block, feet [feetY] GUI px below the
     * box top, standing still and turned [yaw] degrees from facing the viewer (a turntable: the body turns, the head
     * keeps looking straight ahead), seen [tilt] degrees from above. [companion] replaces whatever the world renderer
     * would give it (null = none), so the preview shows the previewed loadout; it turns with the body.
     */
    fun figure(
        g: GuiGraphicsExtractor, entity: LivingEntity, x0: Int, y0: Int, x1: Int, y1: Int,
        scale: Float, feetY: Float, yaw: Float, tilt: Float, companion: HeadChainSpec?,
    ) {
        val renderer = Minecraft.getInstance().entityRenderDispatcher.getRenderer(entity)
        val state = renderer.createRenderState(entity, 1f)
        state.shadowPieces.clear()
        state.outlineColor = 0
        // Drawn by the screen above the model instead (and vanilla never shows the own nametag).
        state.nameTag = null
        state.scoreText = null
        state.isInvisible = false
        state.setData(HeadChainCompanion.KEY, companion)
        val rotation = Quaternionf().rotateZ(Math.PI.toFloat())
        val camera = Quaternionf().rotateX(-tilt * DEG)
        rotation.mul(camera)
        if (state is LivingEntityRenderState) {
            // Positive yaw turns the face toward the viewer's left.
            state.bodyRot = 180f + yaw
            state.yRot = 0f
            state.xRot = 0f
            state.boundingBoxWidth /= state.scale
            state.boundingBoxHeight /= state.scale
            state.scale = 1f
        }
        val translation = Vector3f(0f, (feetY - (y1 - y0) / 2f) / scale, 0f)
        g.entity(state, scale, translation, rotation, camera, x0, y0, x1, y1)
    }

    /**
     * [text] with the name cosmetics on [name]'s first word-bounded occurrence, exactly as the nametag, tab list and
     * chat hooks build it; [text]'s own order text when there is nothing to add or the name is not in it.
     */
    fun decorated(text: Component, name: String, glint: GlintParams?, badge: BadgeFont?): FormattedCharSequence {
        val seq = text.visualOrderText
        if (glint == null && badge == null) return seq
        val chars = StyledChars.of(seq)
        val at = NameMatcher.find(chars.cps, name)
        if (at < 0) return seq
        return DecoratedText.build(chars, listOf(NameSpan(at, name.codePointCount(0, name.length), glint, badge)))
    }

    /** One badge glyph alone (8 units square plus its 1-unit gap). */
    fun badgeGlyph(font: BadgeFont): FormattedCharSequence =
        FormattedCharSequence.forward(String(Character.toChars(DecoratedText.BADGE_CHAR)), Style.EMPTY.withFont(font))

    /** A player head wearing texture [hash] (the item the companion's segments are drawn as in the world). */
    fun head(hash: String): ItemStack = heads.getOrPut(hash) {
        ItemStack(Items.PLAYER_HEAD).also { it.set(DataComponents.PROFILE, HeadChainCompanion.profile(hash)) }
    }

    /** The companion spec of [cosmetic], null for any other kind. */
    fun companion(cosmetic: Cosmetic?): HeadChainSpec? = HeadChainCompanion.specOf(cosmetic)

    /** Draws [seq] in the vanilla font with its top-left at ([x], [y]) in the current pose, [k] times its size. */
    fun text(g: GuiGraphicsExtractor, seq: FormattedCharSequence, x: Float, y: Float, k: Float, shadow: Boolean = true) {
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().scale(k, k)
        g.text(Minecraft.getInstance().font, seq, 0, 0, -1, shadow)
        g.pose().popMatrix()
    }

    fun width(seq: FormattedCharSequence): Int = Minecraft.getInstance().font.width(seq)

    private const val DEG = (Math.PI / 180.0).toFloat()
}
