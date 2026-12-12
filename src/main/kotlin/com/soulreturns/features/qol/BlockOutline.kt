package com.soulreturns.features.qol

import com.soulreturns.config.cfg
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.phys.Vec3

/**
 * "Block outline": the outline of the block under the crosshair in the player's color (chroma through
 * [com.soulreturns.soulkit.color.ChromaColor.flat]), line width and depth choice, in place of vanilla's thin black one.
 * Vanilla still decides whether and what to outline (hidden GUI, spectator, adventure rules, Hide foliage, the
 * block's shape): `LevelExtractorMixin` hands over the outline state vanilla extracted this frame and
 * `BlockOutlineMixin` cancels vanilla's draw; this frame's gizmo pass draws the same shape's edges as gizmo lines
 * (the same `lines` render type vanilla uses), always on top when the depth check is off.
 */
object BlockOutline {
    /** A state older than this is no longer drawn (vanilla stopped submitting, e.g. no level render). */
    private const val STALE_NANOS = 250_000_000L

    private var state: BlockOutlineRenderState? = null
    private var seenAt = 0L

    @JvmStatic
    fun replaces(): Boolean = cfg.general.blockOutline

    /** The outline vanilla extracted this frame (null: none). */
    @JvmStatic
    fun submitted(outline: BlockOutlineRenderState?) {
        state = outline
        seenAt = System.nanoTime()
    }

    fun register() {
        LevelRenderEvents.BEFORE_GIZMOS.register { render() }
    }

    private fun render() {
        val general = cfg.general
        if (!general.blockOutline) return
        val outline = state ?: return
        if (System.nanoTime() - seenAt > STALE_NANOS) return
        val color = general.blockOutlineColor.flat()
        val width = general.blockOutlineWidth
        val onTop = !general.blockOutlineDepth
        val x = outline.pos().x.toDouble()
        val y = outline.pos().y.toDouble()
        val z = outline.pos().z.toDouble()
        outline.shape().forAllEdges { x0, y0, z0, x1, y1, z1 ->
            val line = Gizmos.line(Vec3(x + x0, y + y0, z + z0), Vec3(x + x1, y + y1, z + z1), color, width)
            if (onTop) line.setAlwaysOnTop()
        }
    }
}
