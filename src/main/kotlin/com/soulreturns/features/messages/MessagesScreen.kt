package com.soulreturns.features.messages

import com.soulreturns.config.cfg
import com.soulreturns.config.gui.Theme
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulRichText
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.profileviewer.gui.ProfileFigure
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.ui.SoulUi
import com.soulreturns.ui.screen.SoulScreenBase
import com.soulreturns.ui.screen.SoulTextField
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.PlayerFaceExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.item.component.ResolvableProfile
import org.joml.Matrix3x2f
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Messages window (`messages.window`, `/soul messages`; spec `mocks/chat/` scenes "Messages window" and "New
 * instance, PIN set", design b): conversations on the left (head, name, last message, unread badge), the thread on
 * the right (bubbles, a header with head, name, where they are when known, and how the conversation travels). Soul
 * conversations can attach screenshots (picker over `.minecraft/screenshots`, chips above the input, sent with the
 * message on Enter); Hypixel ones are plain `/msg`. A locked instance shows the PIN screen instead.
 *
 * [lockOnly]: opened from the chat's lock hint with the window switched off: only the PIN screen, closed once unlocked.
 */
class MessagesScreen private constructor(initialName: String?, private val lockOnly: Boolean) : SoulScreenBase(Component.literal("Messages")) {
    private class Convo(
        val key: String,
        val soul: Boolean,
        val uuid: String?,
        val name: String,
        val display: String,
        val preview: String,
        val unread: Int,
        val lastAt: Long,
    )

    private class Word(val text: String, val url: String?)

    private class Line(val words: List<Pair<Word, Int>>, val w: Int)

    private class Img(val id: String, val w: Int, val h: Int)

    private class Bubble(
        val out: Boolean,
        val lines: List<Line>,
        val images: List<Img>,
        val stamp: String,
        val stampInline: Boolean,
        val w: Int,
        val h: Int,
        var head: Boolean = false,
    )

    private var selectedKey: String? = null
    private var wantName: String? = initialName
    private var markedKey: String? = null
    private val compose = SoulTextField().apply { focused = true }
    private val pin = SoulTextField().apply { masked = true; focused = true }
    private var pinError: String? = null
    private var pinBusy = false
    private val listScroll = ScrollState()
    private val threadScroll = ScrollState()
    private var stickBottom = true
    private var sending = false
    private var sendError: String? = null
    private val attached = ArrayList<Path>()
    private var pickerOpen = false
    private val picked = LinkedHashSet<Path>()
    private val pickerScroll = ScrollState()
    private var shots: List<Path> = emptyList()
    private var mx = 0
    private var my = 0
    private val spanCache = HashMap<String, List<SoulRichText.Span>>()
    private val faces = HashMap<String, ResolvableProfile>()

    private var bubbles: List<Bubble> = emptyList()
    private var bubblesKey = ""
    private var bubblesFirst: Any? = null
    private var bubblesContent = 0
    private var probed: String? = null

    init {
        compose.onChange = { text -> if (text.length > MessagesApi.MAX_TEXT) compose.set(text.take(MessagesApi.MAX_TEXT)) }
        pin.onChange = { text -> if (text.any { !it.isDigit() } || text.length > 8) pin.set(text.filter(Char::isDigit).take(8)) }
    }

    override fun isPauseScreen() = false

    override fun init() {
        super.init()
        SoulMessages.refreshStatus()
        if (!lockOnly) SoulMessages.refreshConversations()
    }

    override fun removed() {
        SoulMessages.viewing = null
        DmImages.releaseAll()
        super.removed()
    }

    private fun showLock(): Boolean = lockOnly || SoulMessages.locked()

    // ---------------------------------------------------------------- model

    private fun convos(): List<Convo> {
        val out = ArrayList<Convo>()
        val soulNames = HashSet<String>()
        for (c in SoulMessages.conversations) {
            val name = c.player.name.ifEmpty { SoulMessages.name(c.player.uuid) ?: "?" }
            soulNames += name.lowercase(Locale.ROOT)
            val last = c.lastMessage
            val preview = if (last == null) "" else last.text?.takeIf { it.isNotBlank() }?.replace('\n', ' ') ?: if (last.attachments.isNotEmpty()) "Image" else ""
            out += Convo("soul:${c.player.uuid}", true, c.player.uuid, name, SoulMessages.display(name), preview, c.unread, last?.let { epoch(it.sentAt) } ?: 0L)
        }
        for (c in SoulMessages.hypixelConversations()) {
            if (c.name.lowercase(Locale.ROOT) in soulNames) continue
            val display = c.display.ifEmpty { SoulMessages.display(c.name) }
            out += Convo("hypixel:${c.name.lowercase(Locale.ROOT)}", false, SoulMessages.uuidOf(c.name), c.name, display, c.messages.lastOrNull()?.text ?: "", c.unread, c.lastAt)
        }
        out.sortByDescending { it.lastAt }
        return out
    }

    private fun epoch(iso: String): Long = try {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (_: Exception) {
        0L
    }

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val dayFormat = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH)

    private fun stamp(at: Long): String {
        if (at <= 0) return ""
        val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        return if (time.toLocalDate() == LocalDate.now()) time.format(timeFormat) else time.format(dayFormat)
    }

    private fun select(key: String) {
        if (selectedKey == key) return
        selectedKey = key
        stickBottom = true
        threadScroll.pos = 0f
        sendError = null
        pickerOpen = false
        attached.clear()
        bubblesKey = ""
        markedKey = null
    }

    // ---------------------------------------------------------------- frame

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        regions.clear()
        scrollTargets.clear()
        val s = SoulUi.factor()
        val uiW = (width / s).toInt()
        val uiH = (height / s).toInt()
        mx = (mouseX / s).roundToInt()
        my = (mouseY / s).roundToInt()
        lastMouseX = mx
        lastMouseY = my
        g.pose().pushMatrix()
        g.pose().scale(s, s)
        g.fill(0, 0, uiW, uiH, Theme.DIM)
        val w = min(WIN_W, uiW - 20)
        val h = min(WIN_H, uiH - 20)
        val x0 = (uiW - w) / 2
        val y0 = (uiH - h) / 2
        val x1 = x0 + w
        val y1 = y0 + h
        panel(g, x0, y0, x1, y1, WIN_BG, WIN_RING, SoulPanel.LARGE)
        if (showLock()) {
            drawLock(g, x0, y0, x1, y1)
        } else {
            val list = convos()
            wantName?.let { name ->
                list.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { select(it.key); wantName = null }
            }
            if (selectedKey == null || list.none { it.key == selectedKey }) {
                val switched = selectedKey?.removePrefix("hypixel:")?.let { n -> list.firstOrNull { it.soul && it.name.equals(n, ignoreCase = true) } }
                (switched ?: list.firstOrNull())?.let { select(it.key) }
            }
            val current = list.firstOrNull { it.key == selectedKey }
            SoulMessages.viewing = current?.key
            if (current != null && markedKey != current.key) {
                markedKey = current.key
                if (current.soul) current.uuid?.let(SoulMessages::markRead) else SoulMessages.markHypixelRead(current.name)
                if (!current.soul && probed != current.name) {
                    probed = current.name
                    SoulMessages.probeSoulUser(current.name)
                }
            } else if (current != null && current.unread > 0) {
                if (current.soul) current.uuid?.let(SoulMessages::markRead) else SoulMessages.markHypixelRead(current.name)
            }
            drawList(g, list, x0, y0, x1, y1)
            drawThread(g, current, x0 + LIST_W + 1, y0, x1, y1)
            if (pickerOpen && current?.soul == true) drawPicker(g, x0, y0, x1, y1)
        }
        drawTooltip(g, uiW, uiH)
        g.pose().popMatrix()
    }

    // ---------------------------------------------------------------- list

    private fun drawList(g: GuiGraphicsExtractor, list: List<Convo>, x0: Int, y0: Int, x1: Int, y1: Int) {
        val lx1 = x0 + LIST_W
        slice(g, x0, y0, x1, y1, SoulPanel.LARGE, x0, y0, lx1, y1, LIST_BG)
        g.fill(lx1, y0 + 1, lx1 + 1, y1 - 1, DIVIDER)
        drawTextV(g, "Messages", x0 + 10, y0, y0 + TITLE_H, TEXT, 14f)
        g.fill(x0 + 1, y0 + TITLE_H, lx1, y0 + TITLE_H + 1, DIVIDER)
        val top = y0 + TITLE_H + 1
        val bottom = y1 - 1
        listScroll.view = bottom - top
        listScroll.content = list.size * ROW_STRIDE + 6
        listScroll.clamp()
        if (list.isEmpty()) {
            val lines = if (!SoulMessages.conversationsLoaded && SoulMessages.status == null) listOf("Loading…") else listOf("No messages yet.", "/msg a player to start.")
            lines.forEachIndexed { i, line -> drawTextCentered(g, line, (x0 + lx1) / 2, top + 20 + i * 14, MUTED, 11f) }
            return
        }
        val viewport = intArrayOf(x0, top, lx1, bottom)
        beginClip(g, x0, top, lx1, bottom)
        val pos = listScroll.pos.roundToInt()
        for ((i, c) in list.withIndex()) {
            val ry = top + 3 + i * ROW_STRIDE - pos
            val ry1 = ry + ROW_H
            if (ry1 < top || ry > bottom) continue
            val rx0 = x0 + 6
            val rx1 = lx1 - 6
            val on = c.key == selectedKey
            val hover = mx in rx0 until rx1 && my in max(ry, top) until min(ry1, bottom)
            if (on) {
                panel(g, rx0, ry, rx1, ry1, SEL_BG, 0, 8f)
                slice(g, rx0, ry, rx1, ry1, 8f, rx0, ry, rx0 + 2, ry1, SEL_STRIPE)
            } else if (hover) {
                panel(g, rx0, ry, rx1, ry1, HOVER_BG, 0, 8f)
            }
            head(g, c.uuid, c.name, rx0 + 10, ry + 6, 28, online(c))
            val tx = rx0 + 10 + 28 + 8
            val badge = if (c.unread > 0 && !on) c.unread.toString() else null
            val badgeW = badge?.let { textWidth(it, 10f) + 10 } ?: 0
            val nameW = rx1 - 6 - tx - (if (badge != null) badgeW + 4 else 0)
            rich(g, c.display, tx, ry + 6, ry + 20, 13f, nameW)
            if (badge != null) {
                val bx = tx + min(nameW, richWidth(c.display, 13f)) + 4
                panel(g, bx, ry + 7, bx + badgeW, ry + 19, UNREAD_BG, 0, SoulPanel.PILL)
                drawTextCentered(g, badge, bx + badgeW / 2, ry + 9, TEXT, 10f)
            }
            drawTextV(g, ellipsize(c.preview, rx1 - 6 - tx, 11f), tx, ry + 21, ry + 34, MUTED, 11f)
            clippedRegion(rx0, ry, rx1, ry1, viewport) { select(c.key) }
        }
        endClip(g)
        if (listScroll.content > listScroll.view) drawScrollbar(g, mx, my, listScroll, x0, top, lx1, bottom)
    }

    private fun online(c: Convo): Boolean? {
        val uuid = c.uuid ?: return null
        val friend = ContestsStore.friends.value?.friends?.firstOrNull { it.uuid == uuid }
        if (friend != null) return friend.presence.online
        return if (SoulMessages.inTabList(uuid)) true else null
    }

    private fun where(c: Convo): Pair<String, Boolean>? {
        val uuid = c.uuid
        val friend = uuid?.let { id -> ContestsStore.friends.value?.friends?.firstOrNull { it.uuid == id } }
        if (friend != null) {
            val p = friend.presence
            if (p.online) {
                val place = listOfNotNull(p.area, p.subLocation).filter(String::isNotBlank).joinToString(" · ")
                return (place.ifEmpty { "Online" }) to true
            }
            val last = p.lastOnlineAt ?: return null
            val minutes = (System.currentTimeMillis() - last) / 60_000
            val ago = if (minutes < 60) "${max(1, minutes)} min" else if (minutes < 48 * 60) "${minutes / 60} h" else "${minutes / 1440} days"
            return "Last seen $ago ago" to false
        }
        if (uuid != null && SoulMessages.inTabList(uuid)) return "Online · in your lobby" to true
        return null
    }

    // ---------------------------------------------------------------- thread

    private fun drawThread(g: GuiGraphicsExtractor, c: Convo?, tx0: Int, y0: Int, tx1: Int, y1: Int) {
        if (c == null) {
            drawTextCentered(g, "Pick a conversation.", (tx0 + tx1) / 2, (y0 + y1) / 2 - 5, MUTED, 11f)
            return
        }
        val soul = c.soul || SoulMessages.soulUserByName(c.name) != null
        // Header: head, name, where; how the conversation travels on the right.
        val hy1 = y0 + HEAD_H
        head(g, c.uuid, c.name, tx0 + 10, y0 + 8, 32, online(c))
        val where = where(c)
        val viaW = if (soul) 8 + 10 + 4 + textWidth("Soul · encrypted", 11f) + 8 else textWidth("via Hypixel /msg", 11f)
        val viaX1 = tx1 - 10
        val viaX0 = viaX1 - viaW
        rich(g, c.display, tx0 + 52, if (where != null) y0 + 9 else y0 + 17, if (where != null) y0 + 24 else y0 + 32, 14f, viaX0 - 8 - (tx0 + 52))
        if (where != null) drawTextV(g, ellipsize(where.first, viaX0 - 8 - (tx0 + 52), 11f), tx0 + 52, y0 + 26, y0 + 38, if (where.second) ONLINE else MUTED, 11f)
        val vy0 = y0 + 16
        val vy1 = vy0 + 16
        if (soul) {
            panel(g, viaX0, vy0, viaX1, vy1, SOUL_PILL_BG, SOUL_PILL_RING, SoulPanel.PILL)
            drawIcon(g, "lock", viaX0 + 8, vy0 + 3, 10, SOUL_GREEN)
            drawTextV(g, "Soul · encrypted", viaX0 + 22, vy0, vy1, SOUL_GREEN, 11f)
            if (mx in viaX0..viaX1 && my in vy0..vy1) {
                tooltip(viaX0, vy0, viaX1, vy1, listOf("§aSoul messaging", "§7Both of you use SoulMod: sent through the Soul backend, stored encrypted.", "§7Links and images work. History follows you to every instance."))
            }
        } else {
            drawTextV(g, "via Hypixel /msg", viaX0, vy0, vy1, HYPIXEL, 11f)
            if (mx in viaX0..viaX1 && my in vy0..vy1) {
                tooltip(viaX0, vy0, viaX1, vy1, listOf("§eHypixel /msg", "§7${c.name} does not use SoulMod.", "§7History is kept only on this instance."))
            }
        }
        g.fill(tx0, hy1, tx1 - 1, hy1 + 1, DIVIDER)

        // Compose row, the attached chips and a status line above it.
        val cy1 = y1 - 8
        val cy0 = cy1 - 24
        var above = cy0 - 6
        if (soul && attached.isNotEmpty()) {
            val chipY1 = above
            val chipY0 = chipY1 - 24
            drawChips(g, tx0 + 10, chipY0, chipY1, tx1 - 10)
            above = chipY0 - 4
        }
        val status = if (sending) "Sending…" else sendError
        if (status != null) {
            drawTextV(g, ellipsize(status, tx1 - tx0 - 20, 11f), tx0 + 10, above - 13, above, if (sending) MUTED else ERROR, 11f)
            above -= 15
        }
        drawMessages(g, c, tx0, hy1 + 1, tx1, above)
        var fx0 = tx0 + 10
        if (soul) {
            val ax0 = tx0 + 10
            val acy = (cy0 + cy1) / 2
            val hovered = mx in ax0..ax0 + 26 && my in acy - 13..acy + 13
            panel(g, ax0, acy - 13, ax0 + 26, acy + 13, if (hovered || pickerOpen) ATTACH_HOVER else ATTACH_BG, 0, SoulPanel.PILL)
            drawIcon(g, "attach", ax0 + 6, acy - 7, 14, TEXT)
            region(ax0, acy - 13, ax0 + 26, acy + 13) { togglePicker() }
            if (hovered) tooltip(ax0, acy - 13, ax0 + 26, acy + 13, "Attach an image")
            fx0 = ax0 + 26 + 8
        }
        drawTextField(g, fx0, cy0, tx1 - 10, cy1, compose, "Message ${c.name}", background = FIELD_BG, border = FIELD_RING)
    }

    private fun drawChips(g: GuiGraphicsExtractor, x0: Int, y0: Int, y1: Int, xMax: Int) {
        var x = x0
        for (path in attached.toList()) {
            val name = path.fileName.toString()
            val label = ellipsize(name, 150, 11f)
            val w = 6 + 32 + 6 + textWidth(label, 11f) + 6 + 8 + 6
            if (x + w > xMax) break
            panel(g, x, y0, x + w, y1, CHIP_BG, 0, 6f)
            val ty = (y0 + y1) / 2 - 9
            g.fill(x + 6, ty, x + 38, ty + 18, SHOT_BG)
            DmImages.draw(g, DmImages.file(path), x + 6, ty, x + 38, ty + 18)
            drawTextV(g, label, x + 44, y0, y1, TEXT_BODY, 11f)
            val cx = x + w - 6 - 8
            val hovered = mx in cx - 2..cx + 10 && my in y0..y1
            drawIcon(g, "close", cx, (y0 + y1) / 2 - 4, 8, if (hovered) TEXT else 0xFFAAAAAA.toInt())
            region(cx - 2, y0, cx + 10, y1) { attached.remove(path) }
            x += w + 6
        }
    }

    // ---------------------------------------------------------------- bubbles

    private fun drawMessages(g: GuiGraphicsExtractor, c: Convo, x0: Int, top: Int, x1: Int, bottom: Int) {
        val areaW = x1 - x0
        val maxBubble = ((areaW - 20 - 26) * 0.7f).toInt()
        val thread = if (c.soul) c.uuid?.let(SoulMessages::thread) else null
        val key = "${c.key}|$areaW|${SoulMessages.revision}"
        if (key != bubblesKey) {
            val first: Any?
            if (thread != null) {
                bubbles = soulBubbles(thread.messages, maxBubble)
                first = thread.messages.firstOrNull()?.id
            } else {
                val local = SoulMessages.hypixelConversations().firstOrNull { it.name.equals(c.name, ignoreCase = true) }?.messages.orEmpty()
                bubbles = local.map { bubble(it.out, it.text, emptyList(), stamp(it.at), maxBubble) }
                first = local.firstOrNull()?.at
            }
            for (i in bubbles.indices) bubbles[i].head = !bubbles[i].out && bubbles.getOrNull(i + 1)?.out != false
            val content = bubbles.sumOf { it.h } + max(0, bubbles.size - 1) * BUBBLE_GAP + 20
            // Older messages came in above: keep the same messages under the pointer.
            if (bubblesFirst != null && first != bubblesFirst && !stickBottom) threadScroll.pos += (content - bubblesContent).toFloat()
            bubblesFirst = first
            bubblesContent = content
            bubblesKey = key
        }
        val view = bottom - top
        threadScroll.view = view
        threadScroll.content = bubblesContent
        if (stickBottom) threadScroll.pos = threadScroll.max.toFloat()
        threadScroll.clamp()
        if (thread != null && !thread.loaded) {
            drawTextCentered(g, thread.error ?: "Loading…", (x0 + x1) / 2, (top + bottom) / 2 - 5, if (thread.error != null) ERROR else MUTED, 11f)
            return
        }
        if (bubbles.isEmpty()) {
            drawTextCentered(g, "No messages yet. Say hi!", (x0 + x1) / 2, (top + bottom) / 2 - 5, MUTED, 11f)
            return
        }
        if (thread != null && thread.hasMore && threadScroll.pos < 4f) SoulMessages.loadOlder(c.uuid!!)
        val viewport = intArrayOf(x0, top, x1, bottom)
        beginClip(g, x0, top, x1, bottom)
        var y = if (bubblesContent <= view) bottom - bubblesContent + 10 else top + 10 - threadScroll.pos.roundToInt()
        for (b in bubbles) {
            val by1 = y + b.h
            if (by1 >= top && y <= bottom) drawBubble(g, c, b, x0, x1, y, viewport)
            y = by1 + BUBBLE_GAP
        }
        endClip(g)
        if (bubblesContent > view) drawScrollbar(g, mx, my, threadScroll, x0, top, x1, bottom)
    }

    private fun drawBubble(g: GuiGraphicsExtractor, c: Convo, b: Bubble, x0: Int, x1: Int, y: Int, viewport: IntArray) {
        val bx0 = if (b.out) x1 - 10 - b.w else x0 + 10 + 26
        val bx1 = bx0 + b.w
        val by1 = y + b.h
        if (b.head) head(g, c.uuid, c.name, x0 + 10, by1 - 20, 20, null)
        bubbleShape(g, bx0, y, bx1, by1, if (b.out) BUBBLE_ME else BUBBLE_THEM, b.out)
        val textColor = if (b.out) TEXT else TEXT_BODY
        var ly = y + 5
        for (line in b.lines) {
            for ((word, wx) in line.words) {
                val x = bx0 + 9 + wx
                if (word.url != null) {
                    drawTextV(g, word.text, x, ly, ly + LINE_H, LINK, 13f)
                    val ww = textWidth(word.text, 13f)
                    g.fill(x, ly + LINE_H - 3, x + ww, ly + LINE_H - 2, LINK)
                    val url = word.url
                    clippedRegion(x, ly, x + ww, ly + LINE_H, viewport) { openLink(url) }
                    if (mx in x..x + ww && my in ly..ly + LINE_H) tooltip(x, ly, x + ww, ly + LINE_H, "Open $url")
                } else {
                    drawTextV(g, word.text, x, ly, ly + LINE_H, textColor, 13f)
                }
            }
            ly += LINE_H
        }
        for (img in b.images) {
            val ix0 = bx0 + 9
            val iy0 = ly + 2
            panel(g, ix0, iy0, ix0 + img.w, iy0 + img.h, SHOT_BG, 0, 6f)
            val entry = DmImages.attachment(img.id)
            if (!DmImages.draw(g, entry, ix0, iy0, ix0 + img.w, iy0 + img.h)) {
                drawTextCentered(g, entry.failed ?: "Loading…", ix0 + img.w / 2, iy0 + img.h / 2 - 5, MUTED, 11f)
            }
            clippedRegion(ix0, iy0, ix0 + img.w, iy0 + img.h, viewport) { ImageViewerScreen.open(this, img.id) }
            ly += img.h + 4
        }
        val stampColor = if (b.out) STAMP_ME else MUTED
        val sw = textWidth(b.stamp, 10f)
        if (b.stampInline) {
            drawTextV(g, b.stamp, bx1 - 9 - sw, ly - LINE_H, ly, stampColor, 10f)
        } else {
            drawTextV(g, b.stamp, bx1 - 9 - sw, ly, ly + STAMP_H, stampColor, 10f)
        }
    }

    /** Rounded 12 with the corner toward the sender at 4 (mock: 12 12 12 4 / 12 12 4 12), as three slices so a translucent fill never overlaps itself. */
    private fun bubbleShape(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, fill: Int, out: Boolean) {
        val r = 12
        slice(g, x0, y0, x1, y1, 12f, x0, y0, x1, y1 - r, fill)
        if (out) {
            slice(g, x0, y0, x1, y1, 12f, x0, y1 - r, x1 - r, y1, fill)
            slice(g, x0, y0, x1, y1, 4f, x1 - r, y1 - r, x1, y1, fill)
        } else {
            slice(g, x0, y0, x1, y1, 12f, x0 + r, y1 - r, x1, y1, fill)
            slice(g, x0, y0, x1, y1, 4f, x0, y1 - r, x0 + r, y1, fill)
        }
    }

    private fun soulBubbles(messages: List<DmMessage>, maxBubble: Int): List<Bubble> {
        val self = SoulMessages.selfUuid()
        val lastOwn = messages.lastOrNull { it.from == self }
        return messages.map { m ->
            val out = m.from == self
            val seen = out && m === lastOwn && m.readAt != null
            val time = stamp(epoch(m.sentAt))
            bubble(out, m.text.orEmpty(), m.attachments, if (seen) "$time · Seen" else time, maxBubble)
        }
    }

    private fun bubble(out: Boolean, text: String, attachments: List<DmAttachment>, stamp: String, maxBubble: Int): Bubble {
        val inner = max(40, maxBubble - 18)
        val lines = wrap(text, inner)
        val images = attachments.map { a ->
            val w = min(200, inner)
            val h = if (a.width > 0 && a.height > 0) (w.toFloat() * a.height / a.width).roundToInt().coerceIn(40, 150) else 112
            Img(a.id, w, h)
        }
        val stampW = textWidth(stamp, 10f)
        val lastW = lines.lastOrNull()?.w ?: 0
        val inline = lines.isNotEmpty() && images.isEmpty() && lastW + 8 + stampW <= inner
        val contentW = maxOf(lines.maxOfOrNull { it.w } ?: 0, images.maxOfOrNull { it.w } ?: 0, if (inline) lastW + 8 + stampW else stampW)
        val h = 5 + lines.size * LINE_H + images.sumOf { it.h + 4 } + (if (inline) 0 else STAMP_H) + 5
        return Bubble(out, lines, images, stamp, inline, contentW + 18, h)
    }

    private fun wrap(text: String, maxW: Int): List<Line> {
        val out = ArrayList<Line>()
        val space = textWidth(" ", 13f)
        for (paragraph in text.split('\n')) {
            if (paragraph.isBlank()) continue
            var words = ArrayList<Pair<Word, Int>>()
            var x = 0
            for (raw in paragraph.split(' ')) {
                if (raw.isEmpty()) continue
                var rest = raw
                while (rest.isNotEmpty()) {
                    val url = if (DmChat.isUrl(raw)) raw else null
                    var piece = rest
                    var w = textWidth(piece, 13f)
                    if (w > maxW) {
                        var end = piece.length
                        while (end > 1 && textWidth(piece.substring(0, end), 13f) > maxW) end--
                        piece = piece.substring(0, end)
                        w = textWidth(piece, 13f)
                    }
                    val at = if (words.isEmpty()) 0 else x + space
                    if (words.isNotEmpty() && at + w > maxW) {
                        out += Line(words, x)
                        words = ArrayList()
                        words += Word(piece, url) to 0
                        x = w
                    } else {
                        words += Word(piece, url) to at
                        x = at + w
                    }
                    rest = rest.substring(piece.length)
                }
            }
            if (words.isNotEmpty()) out += Line(words, x)
        }
        return out
    }

    private fun openLink(url: String) {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return
        }
        Util.getPlatform().openUri(uri)
    }

    // ---------------------------------------------------------------- picker

    private fun shotsDir(): Path = Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots")

    private fun togglePicker() {
        pickerOpen = !pickerOpen
        if (!pickerOpen) return
        picked.clear()
        pickerScroll.pos = 0f
        SoulScope.io.launch {
            val list = try {
                Files.list(shotsDir()).use { stream ->
                    stream.filter { p ->
                        val n = p.fileName.toString().lowercase(Locale.ROOT)
                        Files.isRegularFile(p) && (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg"))
                    }.toList()
                }.sortedByDescending { Files.getLastModifiedTime(it).toMillis() }
            } catch (_: Exception) {
                emptyList()
            }
            Minecraft.getInstance().execute { shots = list }
        }
    }

    private fun drawPicker(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int) {
        // Clicks outside the picker close it (registered first: the picker's own regions win).
        region(x0, y0, x1, y1) { pickerOpen = false }
        // Above the 📎, inside the thread column.
        val px0 = x0 + LIST_W + 10
        val pw = min(370, x1 - 10 - px0)
        val px1 = px0 + pw
        val cellW = (pw - 16 - 12) / 3
        val cellH = 2 + PICK_THUMB_H + 2 + 13 + 2
        val gridH = 2 * cellH + 6
        val ph = 8 + 18 + 6 + gridH + 8 + 24 + 8
        val py1 = y1 - 40
        val py0 = py1 - ph
        panel(g, px0, py0, px1, py1, PICK_BG, PICK_RING, 8f)
        region(px0, py0, px1, py1) {}
        drawTextV(g, ".minecraft/screenshots", px0 + 8, py0 + 8, py0 + 26, TEXT, 13f)
        val nf = "newest first"
        drawTextV(g, nf, px1 - 8 - textWidth(nf, 10f), py0 + 8, py0 + 26, MUTED, 10f)
        val gy0 = py0 + 8 + 18 + 6
        val gy1 = gy0 + gridH
        val rows = (shots.size + 2) / 3
        pickerScroll.view = gridH
        pickerScroll.content = rows * (cellH + 6)
        pickerScroll.clamp()
        if (shots.isEmpty()) {
            drawTextCentered(g, "No screenshots yet (F2 takes one).", (px0 + px1) / 2, (gy0 + gy1) / 2 - 5, MUTED, 11f)
        } else {
            val viewport = intArrayOf(px0, gy0, px1, gy1)
            beginClip(g, px0, gy0, px1, gy1)
            val pos = pickerScroll.pos.roundToInt()
            for ((i, path) in shots.withIndex()) {
                val cx0 = px0 + 8 + (i % 3) * (cellW + 6)
                val cy0 = gy0 + (i / 3) * (cellH + 6) - pos
                if (cy0 + cellH < gy0 || cy0 > gy1) continue
                val on = path in picked
                if (on) panel(g, cx0, cy0, cx0 + cellW, cy0 + cellH, 0, PICK_ON, 6f, 2f)
                val tx0 = cx0 + 4
                val tx1 = cx0 + cellW - 4
                val ty0 = cy0 + 4
                val ty1 = ty0 + PICK_THUMB_H - 4
                panel(g, tx0, ty0, tx1, ty1, SHOT_BG, 0, 4f)
                val entry = DmImages.file(path)
                entry.picture?.let { p ->
                    // Contain: the whole screenshot in the cell, centered.
                    val scale = min((tx1 - tx0).toFloat() / p.width, (ty1 - ty0).toFloat() / p.height)
                    val dw = (p.width * scale).roundToInt()
                    val dh = (p.height * scale).roundToInt()
                    val dx = tx0 + (tx1 - tx0 - dw) / 2
                    val dy = ty0 + (ty1 - ty0 - dh) / 2
                    DmImages.draw(g, entry, dx, dy, dx + dw, dy + dh)
                }
                val label = path.fileName.toString().substringBeforeLast('.')
                drawTextV(g, ellipsize(label, cellW - 8, 10f), cx0 + 4, ty1 + 2, ty1 + 15, MUTED, 10f)
                clippedRegion(cx0, cy0, cx0 + cellW, cy0 + cellH, viewport) {
                    if (!picked.remove(path) && picked.size + attached.size < MessagesApi.MAX_ATTACHMENTS) picked.add(path)
                }
            }
            endClip(g)
            if (pickerScroll.content > pickerScroll.view) drawScrollbar(g, mx, my, pickerScroll, px0, gy0, px1, gy1)
        }
        val fy0 = py1 - 8 - 24
        val fy1 = py1 - 8
        val other = "Other file…"
        val ow = textWidth(other, 11f)
        val otherHover = mx in px0 + 8..px0 + 8 + ow && my in fy0..fy1
        drawTextV(g, other, px0 + 8, fy0, fy1, if (otherHover) TEXT else MUTED, 11f)
        region(px0 + 8, fy0, px0 + 8 + ow, fy1) { otherFile() }
        val n = picked.size
        val label = if (n == 0) "Attach" else if (n == 1) "Attach 1 image" else "Attach $n images"
        val bw = textWidth(label, 11f) + 20
        val bx1 = px1 - 8
        val bx0 = bx1 - bw
        val hover = mx in bx0..bx1 && my in fy0 + 2..fy1 - 2
        panel(g, bx0, fy0 + 2, bx1, fy1 - 2, if (n == 0) 0x663B82F6 else if (hover) 0xFF5B9BFF.toInt() else PICK_ON, 0, 6f)
        drawTextCentered(g, label, (bx0 + bx1) / 2, (fy0 + fy1) / 2 - 5, if (n == 0) 0x99FFFFFF.toInt() else TEXT, 11f)
        if (n > 0) {
            region(bx0, fy0 + 2, bx1, fy1 - 2) {
                attached.addAll(picked.filter { it !in attached }.take(MessagesApi.MAX_ATTACHMENTS - attached.size))
                picked.clear()
                pickerOpen = false
                compose.focused = true
            }
        }
    }

    /** The system file dialog (PNG/JPEG), off the client thread; the chosen file becomes a chip. */
    private fun otherFile() {
        val start = shotsDir().toAbsolutePath().toString() + File.separator
        SoulScope.io.launch {
            val chosen = try {
                MemoryStack.stackPush().use { stack ->
                    val filters = stack.mallocPointer(3)
                    filters.put(stack.UTF8("*.png")).put(stack.UTF8("*.jpg")).put(stack.UTF8("*.jpeg")).flip()
                    TinyFileDialogs.tinyfd_openFileDialog("Attach an image", start, filters, "PNG or JPEG", false)
                }
            } catch (_: Throwable) {
                null
            }
            if (chosen == null) return@launch
            Minecraft.getInstance().execute {
                val path = Path.of(chosen)
                if (path !in attached && attached.size < MessagesApi.MAX_ATTACHMENTS) attached.add(path)
                pickerOpen = false
            }
        }
    }

    // ---------------------------------------------------------------- lock

    private fun drawLock(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int) {
        panel(g, x0, y0, x1, y1, LOCK_BG, 0, SoulPanel.LARGE)
        val cx = (x0 + x1) / 2
        val cy = (y0 + y1) / 2
        val title = "New instance"
        val tw = textWidth(title, 16f) + 22
        drawIcon(g, "lock", cx - tw / 2, cy - 52, 16, TEXT)
        drawTextV(g, title, cx - tw / 2 + 22, cy - 54, cy - 34, TEXT, 16f)
        drawTextCentered(g, "Enter your messages PIN once to load your Soul messages here.", cx, cy - 26, MUTED, 11f)
        drawTextField(g, cx - 70, cy - 8, cx + 70, cy + 16, pin, "PIN", background = FIELD_BG, border = FIELD_RING)
        val note = if (pinBusy) "Checking…" else pinError
        if (note != null) drawTextCentered(g, note, cx, cy + 24, if (pinBusy) MUTED else ERROR, 11f)
        drawTextCentered(g, "Forgot it? Reset from an instance where you're signed in.", cx, cy + 42, MUTED, 11f)
    }

    private fun submitPin() {
        val value = pin.text
        if (pinBusy || value.length !in 4..8) {
            if (value.length !in 4..8) pinError = "The PIN is 4 to 8 digits."
            return
        }
        pinBusy = true
        pinError = null
        SoulMessages.unlock(value) { error ->
            pinBusy = false
            if (error == null) {
                pin.set("")
                if (lockOnly) {
                    onClose()
                    if (!cfg.messages.window) DmChat.info("Soul messages unlocked on this instance.")
                }
                SoulMessages.refreshConversations()
            } else {
                pinError = error
            }
        }
    }

    // ---------------------------------------------------------------- send

    private fun send(c: Convo) {
        if (sending) return
        val text = compose.text.trim()
        val soulUuid = if (c.soul) c.uuid else SoulMessages.soulUserByName(c.name)
        if (soulUuid != null) {
            if (text.isEmpty() && attached.isEmpty()) return
            sending = true
            sendError = null
            val images = attached.map { SoulMessages.Outgoing(it, it.fileName.toString()) }
            SoulMessages.sendThroughSoul(soulUuid, c.name, text, images, null) { error ->
                sending = false
                if (error == null) {
                    compose.set("")
                    attached.clear()
                    stickBottom = true
                    if (!c.soul) select("soul:$soulUuid")
                } else {
                    sendError = error
                }
            }
        } else {
            if (text.isEmpty()) return
            // Hypixel's chat limit: the whole `/msg <name> <text>` line is at most 256 characters.
            val room = 256 - "/msg ${c.name} ".length
            if (text.length > room) {
                sendError = "Hypixel messages are at most $room characters here."
                return
            }
            sendError = null
            SoulMessages.sendHypixel(c.name, text)
            compose.set("")
            stickBottom = true
        }
    }

    private fun currentConvo(): Convo? = convos().firstOrNull { it.key == selectedKey }

    // ---------------------------------------------------------------- input

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = event.key()
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (pickerOpen) pickerOpen = false else onClose()
            return true
        }
        val enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER
        if (showLock()) {
            if (enter) submitPin() else pin.keyPressed(event, minecraft?.keyboardHandler)
            return true
        }
        if (enter) {
            currentConvo()?.let(::send)
            return true
        }
        if (compose.focused && compose.keyPressed(event, minecraft?.keyboardHandler)) return true
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (showLock()) return pin.charTyped(event)
        if (compose.focused) return compose.charTyped(event)
        return super.charTyped(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val s = SoulUi.factor()
        val target = scrollTargetAt((mouseX / s).roundToInt(), (mouseY / s).roundToInt()) ?: return false
        target.state.scrollBy((-scrollY * 30).toFloat())
        if (target.state === threadScroll) stickBottom = threadScroll.pos >= threadScroll.max - 2
        return true
    }

    override fun onEmptyClick() {
        compose.focused = true
    }

    // ---------------------------------------------------------------- drawing helpers

    private fun spans(legacy: String): List<SoulRichText.Span> = spanCache.getOrPut(legacy) { SoulRichText.spans(Component.literal(legacy)) }

    private fun richWidth(legacy: String, size: Float): Int = SoulRichText.width(spans(legacy), size, MsdfFonts.menuChoice())

    /** Legacy-colored text cut at [maxW], also inside an outer clip (the list's): the vanilla scissor stack intersects. */
    private fun rich(g: GuiGraphicsExtractor, legacy: String, x: Int, top: Int, bottom: Int, size: Float, maxW: Int) {
        val y = ((top + bottom) / 2f - size * 7f / 16f).roundToInt()
        val own = ScreenRectangle(x, top, max(1, maxW), bottom - top).transformMaxBounds(Matrix3x2f(g.pose()))
        val scissor = currentClip?.let { it.intersection(own) ?: return } ?: own
        g.enableScissor(x, top, x + max(1, maxW), bottom)
        SoulRichText.draw(g, spans(legacy), x, y, size, TEXT, 255, MsdfFonts.menuChoice(), false, scissor = scissor)
        g.disableScissor()
    }

    private fun head(g: GuiGraphicsExtractor, uuid: String?, name: String, x: Int, y: Int, size: Int, online: Boolean?) {
        if (uuid != null) {
            PlayerFaceExtractor.extractRenderState(g, faces.getOrPut(uuid) { ProfileFigure.profile(uuid) }, x, y, size)
        } else {
            panel(g, x, y, x + size, y + size, 0xFF3A3F55.toInt(), 0, 6f)
            drawTextCentered(g, name.take(1).uppercase(Locale.ROOT), x + size / 2, y + size / 2 - size / 4, TEXT, size / 2f)
        }
        if (online == true) {
            val d = 9
            val ox = x + size - d + 3
            val oy = y + size - d + 3
            panel(g, ox, oy, ox + d, oy + d, ONLINE, 0xFF12131B.toInt(), SoulPanel.PILL, 2f)
        }
    }

    companion object {
        private const val WIN_W = 560
        private const val WIN_H = 360
        private const val LIST_W = 180
        private const val TITLE_H = 32
        private const val HEAD_H = 48
        private const val ROW_H = 40
        private const val ROW_STRIDE = 43
        private const val LINE_H = 16
        private const val STAMP_H = 12
        private const val BUBBLE_GAP = 6
        private const val PICK_THUMB_H = 64

        private val WIN_BG = 0xEB0C0D14.toInt()
        private const val WIN_RING = 0x1AFFFFFF
        private const val LIST_BG = 0x38000000
        private const val DIVIDER = 0x14FFFFFF
        private const val SEL_BG = 0x407C5CFF
        private val SEL_STRIPE = 0xFF9B87FF.toInt()
        private const val HOVER_BG = 0x0DFFFFFF
        private val UNREAD_BG = 0xFFFF5C8A.toInt()
        private val TEXT = 0xFFFFFFFF.toInt()
        private val TEXT_BODY = 0xFFDDDDDD.toInt()
        private val MUTED = 0xFF888888.toInt()
        private val ONLINE = 0xFF3DDC84.toInt()
        private val SOUL_GREEN = 0xFF55FF55.toInt()
        private const val SOUL_PILL_BG = 0x1A55FF55
        private const val SOUL_PILL_RING = 0x4055FF55
        private val HYPIXEL = 0xFFFFB454.toInt()
        private const val BUBBLE_THEM = 0x17FFFFFF
        private val BUBBLE_ME = 0xFF6A5CFF.toInt()
        private val STAMP_ME = 0xB3FFFFFF.toInt()
        private val LINK = 0xFF7CB7FF.toInt()
        private val SHOT_BG = 0xFF33384A.toInt()
        private const val ATTACH_BG = 0x407C5CFF
        private const val ATTACH_HOVER = 0x667C5CFF
        private val PICK_BG = 0xFF171A22.toInt()
        private const val PICK_RING = 0x24FFFFFF
        private val PICK_ON = 0xFF3B82F6.toInt()
        private const val CHIP_BG = 0x14FFFFFF
        private val LOCK_BG = 0xF00E1016.toInt()
        private val ERROR = 0xFFFF6B6B.toInt()
        private const val FIELD_BG = 0x14FFFFFF
        private const val FIELD_RING = 0x24FFFFFF

        /** Opens the window (on [name]'s conversation when given); with the window switched off, says how to turn it on. */
        fun open(name: String?) {
            val mc = Minecraft.getInstance()
            mc.execute {
                if (cfg.messages.window) {
                    mc.setScreenAndShow(MessagesScreen(name, lockOnly = false))
                } else if (SoulMessages.locked()) {
                    mc.setScreenAndShow(MessagesScreen(null, lockOnly = true))
                } else {
                    DmChat.info("The Messages window is off: turn it on in /soul › Everyday › HUD › Messages.")
                }
            }
        }

        /** The PIN screen (the chat's lock hint): in the window when it is on, else on its own. */
        fun openUnlock() {
            val mc = Minecraft.getInstance()
            mc.execute {
                if (SoulMessages.status?.let { !it.pinSet || it.unlocked } == true) {
                    DmChat.info("Your Soul messages are not locked on this instance.")
                    return@execute
                }
                mc.setScreenAndShow(MessagesScreen(null, lockOnly = !cfg.messages.window))
            }
        }
    }
}
