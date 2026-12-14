package com.soulreturns.soulkit.render

import com.soulreturns.soulkit.scale.SoulUi
import net.minecraft.client.Minecraft
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector4f

/**
 * Where a world point shows on the HUD: the camera's view rotation and projection applied to it, in SoulKit px (the
 * [com.soulreturns.soulkit.hud.SoulKitHud] pose), so world-anchored labels can be drawn with SoulKit's text. View bobbing
 * is not part of the camera's matrix: with it on, a label sways slightly against its point. Render thread only.
 */
public object WorldProjection {
    private val matrix = Matrix4f()
    private val point = Vector4f()

    /**
     * Writes the HUD position of world point ([x], [y], [z]) into [out] and returns true; false when the point is
     * behind the camera (nothing written).
     */
    public fun toHud(x: Double, y: Double, z: Double, out: Vector2f): Boolean {
        val mc = Minecraft.getInstance()
        val camera = mc.gameRenderer.mainCamera()
        val eye = camera.position()
        camera.getViewRotationProjectionMatrix(matrix)
        point.set((x - eye.x).toFloat(), (y - eye.y).toFloat(), (z - eye.z).toFloat(), 1f).mul(matrix)
        if (point.w <= 0.05f) return false
        val px = mc.window.guiScaledWidth / SoulUi.factor()
        val py = mc.window.guiScaledHeight / SoulUi.factor()
        out.set((point.x / point.w + 1f) * 0.5f * px, (1f - point.y / point.w) * 0.5f * py)
        return true
    }
}
