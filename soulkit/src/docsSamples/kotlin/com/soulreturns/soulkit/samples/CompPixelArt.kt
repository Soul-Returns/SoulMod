package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.render.KitSprite
import com.soulreturns.soulkit.render.KitSprites
import com.soulreturns.soulkit.render.NineSlice
import com.soulreturns.soulkit.render.SliceFill
import com.soulreturns.soulkit.scale.PixelRounding
import com.soulreturns.soulkit.scale.PixelScale
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.text.VanillaText
import com.soulreturns.soulkit.text.VanillaTextStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sprite
import com.soulreturns.soulkit.ui.spriteBox
import com.soulreturns.soulkit.ui.vanillaText
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

// The samples of pixel-art.md, for a mod with the id "mymod".

// region sprites
// Make sprites once. A sheet's regions share its texture; give the sheet's size when the coordinates are written for it.
private val SHEET = KitSprite(Identifier.fromNamespaceAndPath("mymod", "textures/gui/sheet.png"), textureWidth = 256, textureHeight = 256)
private val COIN = SHEET.region(0, 0, 16, 16)
private val PANEL = SHEET.region(16, 0, 48, 48, NineSlice.all(6))
private val FRAME = SHEET.region(64, 0, 24, 24, NineSlice.all(8, edges = SliceFill.TILE, center = SliceFill.TILE))

fun KitBuilder.pixelSprites() {
    row(gap = 8) {
        sprite(COIN) // 16 x 16 px: the region at its own size
        sprite(COIN, scale = 2f) // 32 x 32 px
        sprite(PANEL).sized(160, 48) // nine-sliced: 6 px corners, stretched edges and centre
        sprite(FRAME).sized(120, 72) // edges and centre tiled
        sprite(COIN, tint = 0xFF7FD0FF.toInt()) // tinted
    }
}
// endregion

// region spriteBox
private val BUTTON = KitSprite(Identifier.fromNamespaceAndPath("mymod", "textures/gui/button.png"), slice = NineSlice.all(3))
private val BUTTON_HOVER = KitSprite(Identifier.fromNamespaceAndPath("mymod", "textures/gui/button_hover.png"), slice = NineSlice.all(3))

fun KitBuilder.pixelButton(label: String, onClick: () -> Unit) {
    spriteBox(BUTTON, hover = BUTTON_HOVER) {
        vanillaText(label, VanillaTextStyle(shadow = true))
    }.pad(6).onClick(onClick)
}
// endregion

// region fallback
// A texture from a server resource pack is there only while the pack is: check, and draw your own look without it.
private val SERVER_PANEL = KitSprite(Identifier.fromNamespaceAndPath("somepack", "textures/ui/panel.png"), slice = NineSlice.all(4))

fun KitBuilder.panelOrFallback(block: KitBuilder.() -> Unit) {
    if (KitSprites.exists(SERVER_PANEL.texture)) {
        spriteBox(SERVER_PANEL, block = block).pad(8)
    } else {
        surface(gap = 0, block = block).pad(8)
    }
}
// endregion

// region customDraw
fun KitBuilder.coinCounter(coins: Int) {
    custom(64, 16, Redraw.ON_CHANGE) { d, n ->
        // false: the texture is missing and nothing was drawn.
        if (!d.sprite(COIN, n.x.toFloat(), n.y.toFloat(), n.x + 16f, n.y + 16f)) d.panel(n.x, n.y, n.x + 16, n.y + 16, 8f, Tokens.Tint.AMBER)
        d.vanillaText(Component.literal("x$coins"), n.x + 20f, n.y + 4f, VanillaTextStyle(shadow = true), 0xFFFFD866.toInt())
    }
}
// endregion

// region vanillaText
private val TITLE = VanillaTextStyle(scale = 2f, shadow = true)
private val GLYPHS = VanillaTextStyle(Identifier.fromNamespaceAndPath("minecraft", "alt")) // the enchanting table's glyphs

fun KitBuilder.pixelText() {
    column(gap = 6) {
        vanillaText("Minecraft's own font") // 9 px line, white
        vanillaText("Twice the size, shadowed", TITLE, color = 0xFFFFD866.toInt())
        vanillaText("§aColor codes §rand components work", VanillaTextStyle(shadow = true))
        vanillaText("A pack's font by its id", GLYPHS)
        vanillaText("Wraps at Minecraft's word breaks when it does not fit the width it gets.", wrap = true).sized(140)
    }
}
// endregion

// region pixelScreen
class PixelShopScreen : KitScreen(Component.literal("Shop")) {
    // The whole screen at a whole number of screen pixels per logical px: UI scale 1.5 draws at 2, 2.25 at 2.
    override val pixelScale: PixelRounding get() = PixelRounding.NEAREST

    // A pixel-art screen draws its own background.
    override val backdrop: Boolean get() = false

    override fun KitBuilder.build() {
        center {
            spriteBox(PANEL, gap = 6) {
                vanillaText("Shop", TITLE)
                row(gap = 4) {
                    sprite(COIN)
                    vanillaText("120")
                }
                pixelButton("Buy") { onClose() }
            }.pad(10)
        }
    }
}
// endregion

// region pixelHud
object CoinHud : MovableHud("mymod", "coins", "Coins", "general") {
    private val TEXT = VanillaTextStyle(shadow = true)

    override fun configuredOn(): Boolean = true

    override fun isEnabled(): Boolean = true

    override fun defaultTransform(): HudTransform = HudTransform(offsetX = 8f, offsetY = 40f)

    // The box grows by what snapping multiplies the content by, so the editor's box matches what is drawn.
    override fun contentSize(preview: Boolean): Pair<Int, Int> {
        val k = PixelScale.ratio(SoulUi.scale * readTransform().scale)
        return (ART_W * k).toInt() to (ART_H * k).toInt()
    }

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        PixelScale.push(g) // a whole number of screen pixels per art pixel, origin on a pixel
        KitSprites.draw(g, COIN, 0f, 0f, 16f, 16f)
        VanillaText.draw(g, Component.literal("120"), 20f, 4f, TEXT, -1)
        g.pose().popMatrix()
    }

    private const val ART_W = 44
    private const val ART_H = 16
}
// endregion
