package com.soulreturns.features.chat

import com.mojang.blaze3d.platform.cursor.CursorTypes
import com.soulreturns.config.cfg
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onPress
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.floor

/** ChatScreen dispatches primary presses only. Keep the whole strip reachable without wheel, drag or Tab. */
internal class ChatToolbar(private val vanilla: Boolean) {
    val height = if (vanilla) 11 else 19
    private val size = if (vanilla) 8f else 10f
    private val unread = IntArray(ChatChannels.LABELS.size)
    private var selected = -1
    private var font = MsdfFonts.MINECRAFT
    private var background = 1f
    private var opacity = 1f
    private var left = 0f
    private var top = 0f
    private var scale = 0f
    private val tree = KitTree { column { row(gap = 1) { controls() }.fixedHeight(height) } }

    fun forget() {
        scale = 0f
        tree.pointerLeft()
        tree.updateHover()
        tree.invalidate()
    }

    fun click(guiX: Double, guiY: Double): Boolean = scale > 0f &&
        tree.pointerDown(((guiX - left) / scale).toFloat(), ((guiY - top) / scale).toFloat(), Keys.MOUSE_LEFT)

    fun draw(
        g: GuiGraphicsExtractor, x: Int, bottom: Int, width: Int, mouseX: Int, mouseY: Int,
        bg: Float, textOpacity: Float, fontChoice: Int = MsdfFonts.MINECRAFT,
    ) {
        val tab = if (cfg.general.chatTabs) SoulChat.tab else -1
        if (tab != selected || fontChoice != font || bg != background || opacity != textOpacity) {
            selected = tab
            font = fontChoice
            background = bg
            opacity = textOpacity
            tree.invalidate()
        }
        if (tab >= 0) for (i in unread.indices) {
            val count = if (i == tab) 0 else SoulChat.unread(i)
            if (count != unread[i]) {
                unread[i] = count
                tree.invalidate()
            }
        }
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), (bottom - height).toFloat())
        left = pose.m20()
        top = pose.m21()
        scale = pose.m00()
        val room = floor((g.guiWidth() - left) / scale).toInt()
        // A very narrow Minecraft chat may need more room for the four targets than for the messages.
        val extent = if (vanilla && tab >= 0) maxOf(width, 124) else width
        tree.update(minOf(extent, room).coerceAtLeast(1), height + 40)
        tree.pointerMoved((mouseX - left) / scale, (mouseY - top) / scale)
        val now = Motion.now()
        tree.updateHover(now)
        tree.draw(g, now)
        if (tree.hoverNode != null) g.requestCursor(CursorTypes.POINTING_HAND)
        pose.popMatrix()
    }

    private fun width(text: String, px: Float = size): Int = SoulText.width(text, px, MsdfFonts.regularFor(font), fontChoice = font)

    private fun KitBuilder.controls() {
        val gear = if (vanilla) 16 else 24
        val settings = if (vanilla) width(SETTINGS) + 8 else gear
        var showSettings = vanilla && settings <= tree.width
        if (selected >= 0) {
            val labels = ChatChannels.LABELS
            val counts = Array(labels.size) { i ->
                val n = unread[i]
                if (n == 0) "" else if (vanilla) " ($n)" else n.toString()
            }
            val badges = IntArray(labels.size) { i ->
                val count = counts[i]
                if (count.isEmpty()) 0 else if (vanilla) width(count) else width(count, BADGE_SIZE) + 12
            }
            val widths = IntArray(labels.size) { width(labels[it]) }
            val gaps = labels.size + 1
            val minPads = 2 * 4 * labels.size
            val available = tree.width - gaps
            if (widths.sum() + badges.sum() + minPads + settings > available) showSettings = false
            val room = available - if (showSettings) settings else gear
            val compact = widths.sum() + badges.sum() + minPads > room
            if (compact) for (i in widths.indices) widths[i] = width(SHORT[i])
            val dots = widths.sum() + badges.sum() + minPads > room
            if (dots) for (i in badges.indices) if (badges[i] > 0) badges[i] = 8
            val pad = ((room - widths.sum() - badges.sum()) / (2 * labels.size)).coerceIn(0, if (vanilla) 4 else 10)
            for (i in labels.indices) {
                val label = if (compact) SHORT[i] else labels[i]
                val description = if (unread[i] == 0) labels[i] else "${labels[i]}: ${unread[i]} unread"
                val item = custom(widths[i] + badges[i] + pad * 2, height, Redraw.ON_CHANGE) { d, n ->
                    val color = surface(d, n, selected == i)
                    text(d, label, n.x + pad, n.y, color)
                    if (badges[i] > 0) badge(d, n, counts[i], pad, badges[i], dots)
                }.key(i).label(description).onPress { SoulChat.select(Minecraft.getInstance().gui.hud.chat, i) }
                if (compact) item.tooltip(description)
            }
        }
        spacer()
        custom(if (showSettings) settings else gear, height, Redraw.ON_CHANGE) { d, n ->
            val color = surface(d, n, false)
            if (showSettings) text(d, SETTINGS, n.x + 4, n.y, color) else {
                val icon = if (vanilla) 10f else 13f
                d.icon(GEAR, n.x + (n.w - icon) / 2f, n.y + (n.h - icon) / 2f, icon, color, 2f)
            }
        }.key("settings").label("Chat settings").tooltip("Chat settings").onPress { ChatSettingsScreen.open() }
    }

    private fun surface(d: KitDraw, n: Node, active: Boolean): Int =
        d.chatTabSurface(n.x, n.y, n.x + n.w, n.y + n.h, vanilla, active, n.state.hover.value(d.now), background, opacity)

    private fun text(d: KitDraw, label: String, x: Int, y: Int, color: Int) {
        SoulText.drawVCentered(d.g, label, x, y + (height + 1) / 2, size, color, MsdfFonts.regularFor(font),
            shadow = vanilla, fontChoice = font)
    }

    private fun badge(d: KitDraw, n: Node, count: String, pad: Int, w: Int, dot: Boolean) {
        val right = n.x + n.w - pad
        val cy = n.y + (height + 1) / 2
        if (dot) {
            d.panel(right - 5, cy - 2, right, cy + 3, Tokens.Radius.PILL, if (vanilla) d.color(MC_YELLOW, opacity) else d.theme.accentLight)
        } else if (vanilla) {
            text(d, count, right - w, n.y, d.color(MC_YELLOW, opacity))
        } else {
            val x = right - w + 4
            d.panel(x, cy - 6, right, cy + 6, Tokens.Radius.PILL, d.theme.buttonAccent)
            SoulText.drawCenteredOn(d.g, count, (x + right) / 2, cy, BADGE_SIZE, d.theme.textOnAccent,
                MsdfFonts.regularFor(font), shadow = false, fontChoice = font)
        }
    }

    private companion object {
        const val BADGE_SIZE = 9f
        const val MC_YELLOW = 0xFFFFFF55.toInt()
        const val SETTINGS = "Settings"
        val GEAR = KitIcons["gear"]
        val SHORT = listOf("All", "G", "P", "DM")
    }
}

/** Shared with the read-only settings preview. Returns the foreground for the label or settings gear. */
internal fun KitDraw.chatTabSurface(
    x: Int, y: Int, right: Int, bottom: Int, vanilla: Boolean, active: Boolean,
    hover: Float = 0f, background: Float = 1f, opacity: Float = 1f,
): Int {
    if (vanilla) {
        val strength = if (active) 1f else Lerp.float(0.7f, 1.2f, hover)
        panel(x, y, right, bottom, 0f, color(theme.surfaceScrim, strength * background))
        if (active) panel(x, y, right, y + 1, 0f, color(theme.textStrong, opacity))
        return color(if (active) theme.textStrong else Lerp.color(0xFFAAAAAA.toInt(), theme.textStrong, hover), opacity)
    }

    val corners = 0b0011
    val strength = if (active) 1f else Lerp.float(0.7f, 0.94f, hover)
    val fill = color(theme.surfaceWindow, strength * background)
    val ring = if (active) 0 else color(theme.borderTile, background.coerceAtMost(1f))
    SoulPanel.draw(g, x, y, right, if (active) bottom + 1 else bottom, Tokens.Radius.ROW,
        fill, ring, scissor = scissor, corners = corners)
    if (active) SoulPanel.slice(g, x, y, right, bottom + 1, Tokens.Radius.ROW,
        x, y, right, y + 2, color(theme.accent), scissor, corners)
    return if (active) theme.textStrong else Lerp.color(theme.textDim, theme.textStrong, hover)
}
