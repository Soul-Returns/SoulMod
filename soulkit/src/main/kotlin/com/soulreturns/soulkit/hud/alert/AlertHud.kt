package com.soulreturns.soulkit.hud.alert

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.hud.HudAnchor
import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudFontMode
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.text.MsdfFont
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.Tokens
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.max

/**
 * Draws the top [Alerts] entry with a warning icon, optional backdrop and a `+N` badge for other active alerts.
 * Register with [com.soulreturns.soulkit.hud.SoulKitHud.add] to share one moveable spot (`soulkit:alert`) across features.
 */
public object AlertHud : MovableHud(SoulKit.MOD_ID, "alert", "Alerts", "general") {
    private const val MIN_WIDTH = 226
    private const val HEIGHT = 58
    private const val PAD_X = 12
    private const val GAP = 7
    private const val LINE_GAP = 2
    private const val ICON_SIZE = 17
    private const val BADGE_PAD = 6
    private const val BADGE_HEIGHT = 18
    private const val BADGE_RADIUS = 9f
    private const val BADGE_FILL = 0x1FFFFFFF
    private const val BACKDROP_OPTION = "backdrop"
    private const val AVOID_CLEARANCE = 8f

    private val titleStyle = Tokens.Type.PAGE_TITLE
    private val subtitleStyle = Tokens.Type.LABEL
    private val badgeSize = Tokens.Type.BODY.size
    private val backdropFill = fade(Tokens.Surface.TOOLTIP, 0.86f)
    private val warningIcon by lazy { KitIcons["warn"] }
    private val sample = AlertQueue.View(
        Alerts.Alert("sample", "Section locked", "2 terminals left", Tokens.State.WARN, 0, 0L, Long.MAX_VALUE),
        more = 1,
    )
    private val sizeWhenEmpty = 0 to 0
    private var measured: Layout? = null

    private val toggles = listOf(HudMenuToggle("Backdrop", ::backdrop) {
        HudPlacements.setOption(modId, placementKey(), BACKDROP_OPTION, if (backdrop()) "false" else null)
    })

    private fun backdrop(): Boolean = HudPlacements.option(modId, placementKey(), BACKDROP_OPTION) != "false"

    override fun menuToggles(): List<HudMenuToggle> = toggles

    override fun isEnabled(): Boolean = Alerts.view().top != null

    override fun configuredOn(): Boolean = Alerts.anyConfiguredOn()

    override fun defaultTransform(): HudTransform = HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.CENTER, offsetY = -65f, scale = 1.5f)

    private fun moved(): Boolean {
        val t = readTransform()
        val d = defaultTransform()
        return t.hAnchor != d.hAnchor || t.vAnchor != d.vAnchor || t.offsetX != d.offsetX || t.offsetY != d.offsetY || t.link != d.link
    }

    /**
     * An alert shown with `avoid` that would cover [Alerts.avoid]'s extent sits above its top, or below it when
     * there is no room above. A position the player set in the editor always wins.
     */
    override fun liveBox(box: HudBox, screenH: Float): HudBox {
        val alert = Alerts.view().top ?: return box
        if (!alert.avoid || moved()) return box
        val extent = Alerts.avoid() ?: return box
        val top = extent[0]
        val bottom = extent[1]
        if (box.y1 <= top - AVOID_CLEARANCE || box.y0 >= bottom + AVOID_CLEARANCE) return box
        val above = top - AVOID_CLEARANCE - box.h
        return box.at(box.x0, if (above >= 0f) above else minOf(bottom + AVOID_CLEARANCE, max(0f, screenH - box.h)))
    }

    private class Layout(
        val alert: Alerts.Alert,
        val more: Int,
        val choice: Int,
        val mode: Int,
        val titleFont: MsdfFont,
        val subtitleFont: MsdfFont,
        val badge: String?,
        val titleWidth: Int,
        val subtitleWidth: Int,
        val badgeWidth: Int,
    ) {
        val rowWidth = ICON_SIZE + GAP + titleWidth + if (badge == null) 0 else GAP + badgeWidth
        val size = max(MIN_WIDTH, max(rowWidth, subtitleWidth) + PAD_X * 2) to HEIGHT
    }

    private fun layout(alert: Alerts.Alert, more: Int): Layout {
        val choice = fontChoiceIndex()
        val mode = readTransform().fontMode
        measured?.let { if (it.alert === alert && it.more == more && it.choice == choice && it.mode == mode) return it }
        val regular = MsdfFonts.regularFor(choice)
        val semibold = MsdfFonts.semiboldFor(choice)
        val titleFont = if (mode == HudFontMode.NORMAL) regular else semibold
        val subFont = if (mode == HudFontMode.BOLD) semibold else regular
        val badge = if (more > 0) "+$more" else null
        return Layout(
            alert, more, choice, mode, titleFont, subFont, badge,
            SoulText.width(alert.title, titleStyle.size, titleFont, fontChoice = choice),
            alert.subtitle?.let { SoulText.width(it, subtitleStyle.size, subFont, fontChoice = choice) } ?: 0,
            badge?.let { SoulText.width(it, badgeSize, titleFont, fontChoice = choice) + BADGE_PAD * 2 } ?: 0,
        ).also { measured = it }
    }

    override fun contentSize(preview: Boolean): Pair<Int, Int> {
        val view = if (preview) sample else Alerts.view()
        val alert = view.top ?: return sizeWhenEmpty
        return layout(alert, view.more).size
    }

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val now = System.currentTimeMillis()
        val view = if (preview) sample else Alerts.view(now)
        val alert = view.top ?: return
        val alpha = view.opacity(now, Motion.reduced)
        if (alpha < 0.05f) return

        val l = layout(alert, view.more)
        val width = l.size.first
        val shadow = textShadow()
        val subtitle = alert.subtitle?.takeIf { it.isNotEmpty() }
        val titleCy = if (subtitle == null) HEIGHT / 2 else ((HEIGHT - subtitleStyle.lineHeight - LINE_GAP) / 2).toInt()
        val iconX = (width - l.rowWidth) / 2
        val titleX = iconX + ICON_SIZE + GAP
        val tint = fade(alert.color, alpha)

        if (backdrop()) SoulPanel.draw(g, 0, 0, width, HEIGHT, Tokens.Radius.TILE, fade(backdropFill, alpha))
        KitIcons.draw(g, warningIcon, iconX.toFloat(), titleCy - ICON_SIZE * 0.5f, ICON_SIZE.toFloat(), tint)
        SoulText.drawVCentered(g, alert.title, titleX, titleCy, titleStyle.size, tint, font = l.titleFont, shadow = shadow, fontChoice = l.choice)
        l.badge?.let { badge ->
            val x = titleX + l.titleWidth + GAP
            val y = titleCy - BADGE_HEIGHT / 2
            SoulPanel.draw(g, x, y, x + l.badgeWidth, y + BADGE_HEIGHT, BADGE_RADIUS, fade(BADGE_FILL, alpha))
            SoulText.drawVCentered(g, badge, x + BADGE_PAD, titleCy, badgeSize, fade(Tokens.Text.STRONG, alpha),
                font = l.titleFont, shadow = shadow, fontChoice = l.choice)
        }
        if (subtitle != null) {
            val cy = ((HEIGHT + titleStyle.lineHeight + LINE_GAP) / 2).toInt()
            SoulText.drawVCentered(g, subtitle, (width - l.subtitleWidth) / 2, cy, subtitleStyle.size, fade(Tokens.Text.STRONG, alpha),
                font = l.subtitleFont, shadow = shadow, fontChoice = l.choice)
        }
    }

    private fun fade(color: Int, alpha: Float): Int {
        val a = ((color ushr 24) * alpha).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0xFFFFFF)
    }
}
