package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.companion.HeadChainSpec
import com.soulreturns.features.cosmetics.name.BadgeFont
import com.soulreturns.features.cosmetics.name.BadgeGlyphs
import com.soulreturns.features.cosmetics.name.GlintParams
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.text.VanillaText
import com.soulreturns.soulkit.text.VanillaTextStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Keep one decorated sequence for the tag and tab row. A badge can finish loading after the screen opens. */
internal class PreviewName(
    private val name: String,
    private val display: Component,
    look: Map<String, Cosmetic>,
) {
    private val glint = GlintParams.of(look[CosmeticSlots.NAME_EFFECT])
    private val badge = look[CosmeticSlots.BADGE]
    private var font: BadgeFont? = null
    private val chat = Component.empty().append(display).append(Component.literal(": Scatha grind?").withStyle(ChatFormatting.WHITE))
    private var tagLine = decorate(display)
    private var chatLine = decorate(chat)

    private fun decorate(component: Component) = WardrobeRender.decorated(component, name, glint, font)

    fun line(inChat: Boolean = false): FormattedCharSequence {
        val loaded = BadgeGlyphs.font(badge)
        if (font !== loaded) {
            font = loaded
            tagLine = decorate(display)
            chatLine = decorate(chat)
        }
        return if (inChat) chatLine else tagLine
    }
}

/** A fitted game-font line. The decoration changes color at draw time; its advance stays constant. */
private class FittedLine(shadow: Boolean) {
    private var style = VanillaTextStyle(shadow = shadow)
    private var last: FormattedCharSequence? = null
    private var advance = 0f

    fun draw(d: KitDraw, line: FormattedCharSequence, x: Float, y: Float, w: Int, scale: Float, centered: Boolean, tag: Boolean = false) {
        if (w <= 0) return
        if (last !== line) {
            last = line
            advance = VanillaText.width(line, VanillaTextStyle.DEFAULT).coerceAtLeast(1f)
        }
        val k = min(scale, w / advance)
        if (style.scale != k) style = style.withScale(k)
        val left = if (centered) x - advance * k / 2 else x
        val top = y - (if (tag) 9f else 4f) * k
        if (tag) d.panel(left.toInt() - 3, top.toInt() - 2, (left + advance * k).roundToInt() + 3, y.roundToInt() + 1, 2f, Tokens.Surface.SCRIM)
        d.vanillaText(line, left, top, style, -1)
    }
}

internal class PlayerStage(
    private val view: WardrobeTurntable,
    private val display: PreviewName,
    look: Map<String, Cosmetic>,
) : Node() {
    private val tag = FittedLine(shadow = false)
    private val companionSpec = WardrobeRender.companion(look[CosmeticSlots.COMPANION])
    private val cape = look[CosmeticSlots.CAPE]

    override val focusable = true
    override val pressable = true
    override val radius: Float get() = Tokens.Radius.TILE
    override fun dynamic(now: Long) = true

    override fun drawSelf(d: KitDraw) {
        if (h <= 0 || w <= 0) return
        d.surface(x, y, x + w, y + h, radius, Tokens.Surface.FIELD, Tokens.Border.TILE,
            tint = d.theme.tintViolet, light = 0.65f, lightX = w * 0.5f, lightY = h * 0.45f)
        val player = Minecraft.getInstance().player ?: return
        view.advance(d.now, Motion.reduced)
        val feet = h - max(14f, h * 0.09f)
        val block = min(h * 0.5f, w * 0.42f) / 1.8f
        WardrobeRender.figure(d, this, player, block / h, feet / h, view.yaw, view.tilt, companionSpec, cape)
        val scale = ((block / 18f).roundToInt() / 2f).coerceIn(1f, 2f)
        val tagY = y + feet - block * (1.85f * cos(view.tilt * (PI / 180).toFloat()) + 0.12f)
        tag.draw(d, display.line(), x + w * 0.5f, tagY, w - 16, scale, centered = true, tag = true)
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        view.press(px, py, Motion.now())
        return true
    }

    override fun pointerDrag(px: Float, py: Float) = view.drag(px, py)
    override fun pointerUp(px: Float, py: Float) = view.release()

    override fun key(key: Int, modifiers: Int): Boolean {
        when (key) {
            Keys.LEFT -> view.turn(15f, 0f)
            Keys.RIGHT -> view.turn(-15f, 0f)
            Keys.UP -> view.turn(0f, -3f)
            Keys.DOWN -> view.turn(0f, 3f)
            Keys.ENTER, Keys.KP_ENTER, Keys.SPACE, Keys.HOME -> view.reset()
            Keys.ESCAPE -> return view.cancel()
            else -> return false
        }
        return true
    }
}

private class GameLine(
    private val scale: Float,
    private val centered: Boolean,
    shadow: Boolean,
    private val content: () -> FormattedCharSequence?,
) : Node() {
    private val line = FittedLine(shadow)
    override fun dynamic(now: Long) = true
    override fun drawSelf(d: KitDraw) {
        val text = content() ?: return
        line.draw(d, text, if (centered) x + w * 0.5f else x.toFloat(), y + h * 0.5f, if (centered) w - 8 else w - 2, scale, centered)
    }
}

internal fun KitBuilder.nameSamples(display: PreviewName, showTab: Boolean) {
    column(gap = 4) {
        caption("In chat")
        surface(SurfaceStyle.FIELD) {
            add(GameLine(1.5f, false, true) { display.line(inChat = true) }).fixedHeight(16)
        }.pad(8, 5, 8, 5)
    }
    if (showTab) column(gap = 4) {
        caption("In the tab list")
        surface(SurfaceStyle.FIELD, gap = 2) {
            val style = VanillaTextStyle(scale = 1.5f, shadow = true)
            vanillaText(Component.literal("Minikloon").withStyle(ChatFormatting.GRAY), style)
            add(GameLine(1.5f, false, true) { display.line() }).fixedHeight(16)
            vanillaText(Component.literal("xMagmaCube").withStyle(ChatFormatting.GRAY), style)
        }.pad(8, 6, 8, 6)
    }
}

private class CapeBack(private val cosmetic: Cosmetic) : Node() {
    override fun dynamic(now: Long) = true
    override fun drawSelf(d: KitDraw) {
        val height = if (h <= 28) 24f else 34f
        WardrobeRender.capeBack(d, cosmetic, x + w / 2f - height * 10 / 32, y + (h - height) / 2, height)
    }
}

private class BobbingHead(private val spec: HeadChainSpec, private val segment: Int) : Flex(horizontal = true) {
    override fun dynamic(now: Long) = !Motion.reduced
    override fun lift(now: Long): Float = if (Motion.reduced) 0f else
        -2.5f * sin(Motion.loop(spec.periodMs, now) * 2 * PI - segment * spec.phasePerSegment).toFloat()
}

internal fun KitBuilder.cosmeticSample(cosmetic: Cosmetic, small: Boolean, dim: Boolean) {
    stack {
        surface(SurfaceStyle.FIELD) {
            when (cosmetic.kind) {
                CosmeticKinds.NAME_GLINT -> {
                    val mc = Minecraft.getInstance()
                    val name = if (small) "Aa" else mc.player?.gameProfile?.name() ?: mc.user.name
                    val sample = WardrobeRender.decorated(Component.literal(name), name, GlintParams.of(cosmetic), null)
                    add(GameLine(if (small) 1.25f else 1.5f, true, true) { sample }).grow()
                }
                CosmeticKinds.BADGE -> {
                    var last: BadgeFont? = null
                    var glyph: FormattedCharSequence? = null
                    add(GameLine(if (small) 2f else 3f, true, false) {
                        val font = BadgeGlyphs.font(cosmetic)
                        if (font !== last) {
                            last = font
                            glyph = font?.let(WardrobeRender::badgeGlyph)
                        }
                        glyph
                    }).grow()
                }
                CosmeticKinds.CAPE_TEXTURE -> add(CapeBack(cosmetic)).grow()
                else -> center {
                    val spec = WardrobeRender.companion(cosmetic)
                    if (spec == null) {
                        caption(CosmeticSlots.label(cosmetic.slot).take(1))
                    } else if (small) {
                        itemIcon(WardrobeRender.head(spec.head), 18)
                    } else row(gap = 1) {
                        for (segment in 3 downTo 0) {
                            add(BobbingHead(spec, segment)) {
                                itemIcon(WardrobeRender.head(if (segment == 0) spec.head else spec.body), if (segment == 0) 18 else 17 - segment * 2)
                            }
                        }
                    }
                }.grow()
            }
        }.pad(0)
        if (dim) box(Tokens.Radius.CONTROL, Tokens.Surface.SCRIM) {}
    }.sized(if (small) 28 else 72, if (small) 28 else 40)
}
