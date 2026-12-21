package com.soulreturns.soulkit.ui

import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals

internal class EntityPreviewTest {
    @Test
    fun compositedPreviewFadesWithoutBrightEdgesOrAJumpNearTheEnd() {
        val frame = PreviewTints()
        val state = EntityRenderState()
        fun preview() = GuiEntityRenderState(state, Vector3f(), Quaternionf(), null, 0, 0, 80, 100, 44f, null)
        val picture = preview()
        val other = preview()
        frame.put(picture, 0.5f)
        assertEquals(0x80808080.toInt(), frame.apply(picture, -1))
        assertEquals(0x80402010.toInt(), frame.apply(picture, 0xFF804020.toInt()))
        assertEquals(-1, frame.apply(other, -1))

        for (step in 0..255) {
            frame.put(picture, step / 255f)
            assertEquals(step, frame.apply(picture, -1) ushr 24)
        }
    }
}
