package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.render.KitSprite
import com.soulreturns.soulkit.render.KitSprites
import com.soulreturns.soulkit.render.NineSlice
import com.soulreturns.soulkit.render.SliceFill
import com.soulreturns.soulkit.scale.PixelRounding
import com.soulreturns.soulkit.scale.PixelScale
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.text.VanillaTextStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sprite
import com.soulreturns.soulkit.ui.spriteBox
import com.soulreturns.soulkit.ui.vanillaText
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

// Vanilla textures every client has: the demo stays the same without any pack.
private fun mc(path: String): Identifier = Identifier.withDefaultNamespace(path)

private val BUTTON = KitSprite(mc("textures/gui/sprites/widget/button.png"), slice = NineSlice.all(3))
private val BUTTON_HOVER = KitSprite(mc("textures/gui/sprites/widget/button_highlighted.png"), slice = NineSlice.all(3))
private val BUTTON_OFF = KitSprite(mc("textures/gui/sprites/widget/button_disabled.png"), slice = NineSlice.all(3))
private val EFFECT = KitSprite(mc("textures/gui/sprites/container/inventory/effect_background.png"), slice = NineSlice.all(4))
private val EFFECT_TILED = EFFECT.sliced(NineSlice.all(4, edges = SliceFill.TILE, center = SliceFill.TILE))
private val HEART = KitSprite(mc("textures/gui/sprites/hud/heart/full.png"))
private val HEART_HALF = KitSprite(mc("textures/gui/sprites/hud/heart/full.png"), width = 5)
private val MENU_BG = KitSprite(mc("textures/gui/menu_background.png"), slice = NineSlice.TILED)
private val MISSING = KitSprite(Identifier.fromNamespaceAndPath("soulkit", "textures/gui/not_in_any_pack.png"), width = 16, height = 16)

private val SHADOW = VanillaTextStyle(shadow = true)

/** Gallery page: sprites, nine-slices, Minecraft's font and the whole-pixel scale. */
internal val PIXEL_ART_PAGE: Page = Page("pixelart", "Sprites and pixel text", "camera", "Minecraft") { g ->
    section("Sprites: a texture region at its size times scale, tinted") {
        row(gap = 16, align = Align.END) {
            for (s in intArrayOf(1, 2, 3, 4)) specimen("sprite(heart, ${s}f)", Align.CENTER) { sprite(HEART, s.toFloat()) }
            specimen("width = 5 (a sub-region)", Align.CENTER) { sprite(HEART_HALF, 4f) }
            specimen("tint = gold", Align.CENTER) { sprite(HEART, 4f, tint = Tokens.Tint.AMBER) }
        }
    }
    section("Nine-slice: corners keep their size, edges and centre stretch or tile") {
        grid(Track.repeat(3), gap = 14) {
            specimen("sprite(button).sized(120, 20)") { sprite(BUTTON).sized(120, 20) }
            specimen("sprite(panel).sized(150, 60)") { sprite(EFFECT).sized(150, 60) }
            specimen("TILE edges and centre, scale 2") { sprite(EFFECT_TILED, 2f).sized(150, 60) }
            specimen("NineSlice.TILED background") { sprite(MENU_BG, 2f).sized(150, 60) }
            specimen("borders shrink in a small box") { sprite(EFFECT, 4f).sized(20, 20) }
        }
    }
    section("spriteBox: children on a sprite, hover and pressed sprites (a vanilla-style button)") {
        row(gap = 12) {
            spriteBox(BUTTON, hover = BUTTON_HOVER, pressed = BUTTON_OFF) {
                vanillaText("Click me", SHADOW)
            }.pad(14, 6, 14, 5).onClick { g.tree.alert("Pixel button", "spriteBox(button, hover = …, pressed = …)") }
            spriteBox(EFFECT, gap = 4) {
                vanillaText("A panel", SHADOW, color = 0xFFFFD866.toInt())
                vanillaText("Nine-sliced, padded by its 4 px border.", wrap = true).fixedWidth(110)
            }.pad(8)
        }
    }
    section("A missing texture draws nothing; exists() picks a fallback") {
        row(gap = 14, align = Align.CENTER) {
            specimen("sprite(missing)", Align.CENTER) { sprite(MISSING, 2f) }
            text("exists: " + KitSprites.exists(MISSING.texture) + " · heart exists: " + KitSprites.exists(HEART.texture), Tokens.Type.SMALL)
            specimen("d.sprite(…) returns false", Align.CENTER) {
                custom(32, 32, Redraw.ON_CHANGE) { d, n ->
                    if (!d.sprite(MISSING, n.x.toFloat(), n.y.toFloat(), n.x + 32f, n.y + 32f)) d.panel(n.x, n.y, n.x + 32, n.y + 32, 6f, Tokens.Tint.PINK)
                }
            }
        }
    }
    section("Minecraft's font: resource-pack fonts, scale, shadow, wrapping") {
        grid(Track.repeat(2), gap = 14) {
            specimen("vanillaText(\"…\")") { vanillaText("Minecraft's default font") }
            specimen("VanillaTextStyle(scale = 2f, shadow = true)") { vanillaText("Twice the size", VanillaTextStyle(scale = 2f, shadow = true), 0xFFFFD866.toInt()) }
            specimen("font = minecraft:uniform") { vanillaText("The Unicode font, uniform", VanillaTextStyle(mc("uniform"))) }
            specimen("font = minecraft:alt") { vanillaText("enchanting table glyphs", VanillaTextStyle(mc("alt"))) }
            specimen("§ codes and components") {
                vanillaText(Component.literal("§aGreen §lbold §r§cred ").append(Component.literal("component").withStyle { it.withUnderlined(true) }), SHADOW)
            }
            specimen("wrap = true, maxLines = 2") {
                vanillaText("Minecraft's own word wrap breaks this line where the font says it no longer fits.", wrap = true, maxLines = 2).fixedWidth(180)
            }
            specimen("one line: an ellipsis") { vanillaText("A line far too long for its box").fixedWidth(110) }
        }
    }
    section("Whole-pixel scale") {
        val s = SoulUi.scale
        text(
            "UI scale ${Gallery.fmt(s)}: a pixel-snapped screen draws at ${PixelScale.uiScale()} (NEAREST), " +
                "${PixelScale.uiScale(PixelRounding.DOWN)} (DOWN) or ${PixelScale.uiScale(PixelRounding.UP)} (UP). " +
                "This page is not snapped; the example is.",
            Tokens.Type.SMALL, wrap = true,
        )
        button("Open the pixel-art example") { Minecraft.getInstance().setScreenAndShow(PixelExample(g)) }
    }
}

/**
 * The pixel-art example (`/soulkit pixel`): a screen drawn at the UI scale snapped to whole pixels, built from vanilla
 * textures (a nine-sliced panel, tiled background, buttons with a hover sprite) and Minecraft's font.
 */
internal class PixelExample(back: Screen?) : ExampleScreen(back, "SoulKit pixel art") {
    override val pixelScale: PixelRounding get() = PixelRounding.NEAREST

    override val backdrop: Boolean get() = false

    override fun KitBuilder.build() {
        stack {
            sprite(MENU_BG, 2f)
            center {
                spriteBox(EFFECT, gap = 6) {
                    vanillaText("Pixel art", VanillaTextStyle(scale = 2f, shadow = true))
                    row(gap = 2) {
                        for (i in 0 until 5) sprite(HEART)
                        sprite(HEART_HALF)
                    }
                    vanillaText("Every logical px here is ${PixelScale.uiScale()} screen pixels.", wrap = true).fixedWidth(160)
                    spriteBox(BUTTON, hover = BUTTON_HOVER, pressed = BUTTON_OFF) {
                        vanillaText("Done", SHADOW)
                    }.pad(14, 6, 14, 5).onClick { onClose() }
                }.pad(10)
            }
        }
    }
}
