package com.soulreturns.soulkit.ui

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState
import net.minecraft.util.ARGB
import net.minecraft.util.LightCoordsUtil
import org.joml.Quaternionfc
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/**
 * Draws a full-bright [state] in [node], following its translation, scale, clip and opacity. [scale] is the fraction
 * of the node's height per block, [originY] the fraction from its top to the entity's feet. [rotation] turns the
 * model; [camera] overrides the view for camera-facing layers. Use a dedicated GUI state, not a world render state.
 */
public fun KitDraw.entityPreview(
    node: Node, state: EntityRenderState, scale: Float, originY: Float, rotation: Quaternionfc, camera: Quaternionfc? = null,
) {
    if (alpha <= 0f || scale <= 0f) return
    // Vanilla pictures ignore the extractor pose. Keep their viewport stable when only the clip changes.
    val pose = g.pose()
    val left = (node.x * pose.m00() + pose.m20()).roundToInt()
    val top = (node.y * pose.m11() + pose.m21()).roundToInt()
    val right = ((node.x + node.w) * pose.m00() + pose.m20()).roundToInt()
    val bottom = ((node.y + node.h) * pose.m11() + pose.m21()).roundToInt()
    val box = ScreenRectangle(left, top, right - left, bottom - top)
    val clipped = visibleClip(scissor, box) ?: return
    val clip = visibleClip(g.scissorStack.peek(), clipped) ?: return
    state.lightCoords = LightCoordsUtil.FULL_BRIGHT
    val offset = Vector3f(0f, (originY - 0.5f) / scale, 0f)
    val picture = GuiEntityRenderState(state, offset, rotation, camera, left, top, right, bottom, box.height * scale, clip, clip)
    val frame = g.guiRenderState
    if (alpha < 1f) {
        val tints = frame.getData(PreviewTints.KEY) ?: PreviewTints().also { frame.setData(PreviewTints.KEY, it) }
        tints.put(picture, alpha)
    }
    frame.addPicturesInPictureState(picture)
}

// Fabric clears the frame's data on reset. Equal pictures can share cached entity state but have different opacity.
internal class PreviewTints {
    private val byPicture = IdentityHashMap<GuiEntityRenderState, Int>(1)

    fun put(picture: GuiEntityRenderState, opacity: Float) {
        // The entity texture is premultiplied: dim RGB with alpha, after all model layers have rendered.
        byPicture[picture] = (opacity * 255f).roundToInt() * 0x01010101
    }

    fun apply(picture: GuiEntityRenderState, color: Int): Int {
        val tint = byPicture[picture] ?: return color
        return ARGB.multiply(color, tint)
    }

    companion object {
        @JvmField val KEY: RenderStateDataKey<PreviewTints> = RenderStateDataKey.create { "soulkit:entity_preview_tints" }
    }
}
