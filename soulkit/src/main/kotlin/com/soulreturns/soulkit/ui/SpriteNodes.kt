package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.render.KitSprite
import com.soulreturns.soulkit.render.KitSprites
import kotlin.math.ceil

/**
 * A [sprite] drawn over the node's content box, [tint]ed. Its natural size is the sprite's region at [scale] logical px
 * per texture pixel; give it another size ([sized], [grow]) to stretch it, or to fill it nine-sliced or tiled
 * ([KitSprite.slice]). A missing texture draws nothing and keeps the size (when the sprite states its region).
 */
public class SpriteNode(
    /** The sprite. */
    public val sprite: KitSprite,
    /** ARGB multiplied with the texture ([KitSprites.WHITE]: as it is). */
    public val tint: Int,
    /** Logical px per texture pixel: the natural size, the nine-slice borders and the tiles. */
    public val scale: Float,
) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(sprite.regionWidth() * scale).toInt(), ceil(sprite.regionHeight() * scale).toInt())

    override fun drawSelf(d: KitDraw) {
        val x0 = contentX.toFloat()
        val y0 = contentY.toFloat()
        d.sprite(sprite, x0, y0, x0 + contentW, y0 + contentH, tint, scale)
    }
}

/**
 * A row (or column) of children on a [sprite] background stretched or nine-sliced over the whole box (padding
 * included: pad it by the sprite's borders so the content sits inside them). [hover] and [pressed], when given, take
 * its place while the pointer is on it or presses it (a pixel-art button: give it an `onClick`).
 */
public class SpriteBox(
    horizontal: Boolean,
    gap: Int,
    /** The background. */
    public val sprite: KitSprite,
    /** ARGB multiplied with the texture ([KitSprites.WHITE]: as it is). */
    public val tint: Int = KitSprites.WHITE,
    /** Logical px per texture pixel for the nine-slice borders and tiles. */
    public val scale: Float = 1f,
    /** The background while hovered, or null to keep [sprite]. */
    public val hover: KitSprite? = null,
    /** The background while pressed, or null to keep the hovered one. */
    public val pressed: KitSprite? = null,
) : Flex(horizontal, gap) {
    override val hoverable: Boolean get() = super.hoverable || hover != null

    override fun drawSelf(d: KitDraw) {
        val st = state
        val bg = if (pressed != null && st.press.value(d.now) > 0.5f) {
            pressed
        } else if (hover != null && st.hover.value(d.now) > 0.5f) {
            hover
        } else {
            sprite
        }
        d.sprite(bg, x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), tint, scale)
    }
}

/**
 * [sprite] at its region's size times [scale] (logical px per texture pixel), [tint]ed; size it to stretch it or to
 * fill a nine-sliced or tiled sprite. See [SpriteNode].
 */
public fun KitBuilder.sprite(sprite: KitSprite, scale: Float = 1f, tint: Int = KitSprites.WHITE): SpriteNode =
    add(SpriteNode(sprite, tint, scale))

/**
 * A column (or row, [horizontal]) of children on [sprite], [hover] and [pressed] swapping in while hovered or pressed;
 * see [SpriteBox].
 */
public fun KitBuilder.spriteBox(
    sprite: KitSprite,
    scale: Float = 1f,
    tint: Int = KitSprites.WHITE,
    hover: KitSprite? = null,
    pressed: KitSprite? = null,
    horizontal: Boolean = false,
    gap: Int = 0,
    block: KitBuilder.() -> Unit,
): SpriteBox = add(SpriteBox(horizontal, gap, sprite, tint, scale, hover, pressed), block)
