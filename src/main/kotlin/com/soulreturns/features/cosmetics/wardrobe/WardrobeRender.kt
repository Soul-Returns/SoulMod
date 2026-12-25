package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.soulkit.render.SoulTextures
import com.soulreturns.soulkit.render.TexturedShapes
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.entityPreview
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.cape.CapeCosmetic
import com.soulreturns.features.cosmetics.cape.CapeTextures
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import com.soulreturns.features.cosmetics.companion.HeadChainCompanion
import com.soulreturns.features.cosmetics.companion.HeadChainSpec
import com.soulreturns.features.cosmetics.name.BadgeFont
import com.soulreturns.features.cosmetics.name.DecoratedText
import com.soulreturns.features.cosmetics.name.GlintParams
import com.soulreturns.features.cosmetics.name.NameMatcher
import com.soulreturns.features.cosmetics.name.NameSpan
import com.soulreturns.features.cosmetics.name.StyledChars
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Util
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.PlayerModelPart
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.joml.Quaternionf

/**
 * The wardrobe's live samples, drawn with the real renderers: the own player model through vanilla's entity-in-GUI
 * path (as the inventory does) with the previewed companion on its render state, name text through
 * [DecoratedText] (glint + badge glyph), companion heads as player-head items. Every previewed cosmetic is handed in
 * directly, so nothing here touches the store: the preview never leaks into the world or to the backend.
 * Render thread only.
 */
internal object WardrobeRender {
    private val heads = HashMap<String, ItemStack>()

    /** Extract a separate state so the turntable never alters the player's pose or equipped cosmetics in the world. */
    fun figure(
        d: KitDraw, node: Node, entity: LivingEntity, scale: Float, feetY: Float,
        yaw: Float, tilt: Float, companion: HeadChainSpec?, cape: Cosmetic?,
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
        if (state is AvatarRenderState) CapeCosmetic.preview(state, cape)
        if (state is LivingEntityRenderState) {
            // Positive yaw turns the face toward the viewer's left.
            state.bodyRot = 180f + yaw
            state.yRot = 0f
            state.xRot = 0f
            state.boundingBoxWidth /= state.scale
            state.boundingBoxHeight /= state.scale
            state.scale = 1f
        }
        if (state is AvatarRenderState) com.soulreturns.features.cosmetics.cape.CapeLab.drive(state)
        val camera = camera(tilt)
        d.entityPreview(node, state, scale, feetY, rotation(camera), camera)
    }

    /** A resting, skin-only loadout portrait. It never extracts the player's live items, pose or animations. */
    class Portrait(private val cape: Cosmetic?) {
        private var shown: AvatarRenderState? = null
        private var refreshAt = 0L

        fun draw(d: KitDraw, node: Node, player: LocalPlayer, scale: Float, feetY: Float) {
            val now = Util.getMillis()
            val old = shown
            val state = if (old != null && now < refreshAt) old else standing(player).also {
                shown = it
                refreshAt = now + 1_000L
            }
            d.entityPreview(node, state, scale, feetY, PORTRAIT_ROTATION, PORTRAIT_CAMERA)
        }

        private fun standing(player: LocalPlayer): AvatarRenderState = AvatarRenderState().apply {
            entityType = player.type
            id = PORTRAIT_ID
            skin = player.skin
            boundingBoxWidth = 0.6f
            boundingBoxHeight = 1.8f
            showHat = player.isModelPartShown(PlayerModelPart.HAT)
            showJacket = player.isModelPartShown(PlayerModelPart.JACKET)
            showLeftSleeve = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE)
            showRightSleeve = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE)
            showLeftPants = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG)
            showRightPants = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG)
            showCape = player.isModelPartShown(PlayerModelPart.CAPE)
            CapeCosmetic.previewStatic(this, cape)
            bodyRot = 180f + 45f
            yRot = -22.5f
        }
    }

    private fun camera(tilt: Float) = Quaternionf().rotateX(-tilt * DEG)

    private fun rotation(camera: Quaternionf) = Quaternionf().rotateZ(Math.PI.toFloat()).mul(camera)

    /** The outer 10×16 pixels of the cape's 64×32 layout, including the live strip's blend into the next frame. */
    fun capeBack(d: KitDraw, cosmetic: Cosmetic, x: Float, y: Float, h: Float) {
        val look = CapeTextures.look(cosmetic) ?: return
        val texture = SoulTextures.view(look.texture.id)
        val frames = look.spec.frames
        val animation = look.spec.animation
        val now = System.currentTimeMillis()
        val frame = animation?.frame(now) ?: 0
        fun face(index: Int, alpha: Float) {
            val top = index.toFloat() / frames
            TexturedShapes.roundRect(
                d.g, texture, x, y, x + h * 10 / 16, y + h, 0f,
                1f / 64f, top + 1f / (32 * frames), 11f / 64f, top + 17f / (32 * frames),
                d.color(-1, alpha), 0f, d.scissor,
            )
        }
        face(frame, 1f)
        val fade = animation?.fade(now) ?: 0f
        if (fade > 0.004f) face((frame + 1) % frames, fade)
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

    private const val DEG = (Math.PI / 180.0).toFloat()
    // A separate GUI mesh, so the portrait cannot reset the wardrobe turntable's cloth.
    private const val PORTRAIT_ID = -0x5_07C0
    private val PORTRAIT_CAMERA = camera(9.98f)
    private val PORTRAIT_ROTATION = rotation(PORTRAIT_CAMERA)
}
