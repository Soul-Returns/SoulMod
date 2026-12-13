package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.settings.SoulFont
import com.soulreturns.soulkit.text.MsdfFont
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.Wrap
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.shrinks
import kotlin.math.ceil
import net.minecraft.client.gui.GuiGraphicsExtractor

// region levels
fun KitBuilder.typeScale() {
    column(gap = 6) {
        text("Display", Tokens.Type.DISPLAY)
        text("Page title", Tokens.Type.PAGE_TITLE)
        text("Heading", Tokens.Type.HEADING)
        text("Title", Tokens.Type.TITLE)
        text("Tool title", Tokens.Type.TOOL_TITLE)
        text("Label", Tokens.Type.LABEL)
        text("Body (the default)")
        text("Detail", Tokens.Type.DETAIL)
        text("Small", Tokens.Type.SMALL)
        caption("Caption")
    }
}
// endregion

// region wrap
fun KitBuilder.paragraphs(long: String) {
    column(gap = 8) {
        // One line, cut with an ellipsis when the column is narrower.
        text(long)
        // A paragraph wrapped at spaces, at most three lines (the last one ends in an ellipsis).
        text(long, wrap = true, maxLines = 3)
        // A color of your own instead of the level's.
        text("Saved", color = Tokens.State.OK)
        row(gap = 8) {
            text("Name").shrinks() // gives up width in a tight row
            text(long, Tokens.Type.DETAIL).grow()
        }
    }
}
// endregion

// region rich
fun KitBuilder.richLine(player: String, coins: Long) {
    rich(
        listOf(
            Run(player, bold = true),
            Run(" sent you "),
            Run("$coins coins", color = Tokens.Tint.AMBER, bold = true),
            Run("."),
        ),
    )
}
// endregion

// region measure
/** Your own node measures and draws text through KitText (the menu font) and Wrap. */
class Price(private val amount: String) : Node() {
    private var shown = amount

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(amount, Tokens.Type.LABEL)).toInt(), 15)

    override fun layoutContent(ctx: LayoutContext) {
        shown = Wrap.ellipsize(amount, contentW, Tokens.Type.LABEL, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        d.text(shown, contentX.toFloat(), contentY.toFloat(), Tokens.Type.LABEL, d.theme.textPrimary)
    }
}

fun labelWidth(text: String): Float = KitText.width(text, Tokens.Type.LABEL)
// endregion

// region fonts
fun fontsInUse(): String {
    val s = SoulKitSettings.current
    // Menus and screens draw in menuFont (Minecraft's font draws as Inter there); HUDs in hudFont.
    return "menus: ${s.menuFont.label}, HUDs: ${s.hudFont.label}"
}

fun useInterEverywhere() {
    SoulKitSettings.update { it.copy(menuFont = SoulFont.INTER, hudFont = SoulFont.INTER) }
}

/** HUD text: SoulText draws in the player's HUD font (Minecraft's own font when they chose it), with a shadow. */
fun drawHudLine(g: GuiGraphicsExtractor, text: String, x: Int, y: Int) {
    SoulText.draw(g, text, x, y, size = 8f, color = 0xFFFFFFFF.toInt())
}

/** The vector font a HUD measures with when it needs the MsdfFont itself (Minecraft's font resolves to Inter). */
fun hudFontNow(): MsdfFont = MsdfFonts.regular
// endregion
