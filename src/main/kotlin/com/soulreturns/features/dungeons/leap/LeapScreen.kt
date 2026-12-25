package com.soulreturns.features.dungeons.leap

import com.soulreturns.config.cfg
import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.features.dungeons.map.DungeonMapHud
import com.soulreturns.features.dungeons.roles.ArcherRoleDisplay
import com.soulreturns.features.dungeons.roles.ArcherRoleLayout
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onButtonPress
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.util.WindowSystem
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.PlayerSkin
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** The same four places before and after the real menu arrives. Only [LeapSession] can send a press. */
class LeapScreen(private val vanilla: ContainerScreen?, private val session: LeapSession) :
    KitScreen(vanilla?.title ?: Component.literal("Spirit Leap")) {
    private companion object {
        const val PRE_TIMEOUT_MS = 1500L
        const val FLASH_MS = 180L
        const val TILE_W = 256
        const val TILE_H = 92
        const val GAP = 14
        const val FACE = 64
        const val FOOTER_H = ArcherRoleLayout.FOOTER_Y + 16 - TILE_H - GAP
        const val DIM = 0x1A000000
        val FILL = 0xDB101114.toInt()
        val HOT = 0xF01E2026.toInt()
        val DEAD = 0xFFFF6161.toInt()
        val ROUTE = 0xFFA1DBBE.toInt()
        val WAIT = 0xFFFFCF78.toInt()
        val NAME_TYPE = TypeStyle(17.5f, 600, 0f, false, 21f)
        val CLASS_TYPE = TypeStyle(11.5f, 600, 0.08f, true, 16f)
        val LOCATION_TYPE = TypeStyle(14.5f, 600, 0f, false, 18f)

        fun faded(color: Int, alpha: Float): Int = (color and 0xffffff) or (((color ushr 24) * alpha).roundToInt() shl 24)
    }

    private class Card(
        val name: String,
        val cls: DungeonClass,
        val dead: Boolean,
        val skin: PlayerSkin?,
        val location: TeammateLocations.Location?,
        val mapRoom: Boolean,
        val route: String?,
        val keyHint: Boolean,
    ) {
        val highlight = DungeonMapHud.Highlight(name, cls.color)

        fun sameLocation(next: TeammateLocations.Location?): Boolean {
            if (location == null || next == null) return location == next
            return location.label == next.label && location.source == next.source && location.stale == next.stale &&
                location.ageMs / 1000 == next.ageMs / 1000
        }
    }

    val waitingForMenu: Boolean get() = vanilla == null
    private val cards = Array(4) { state<Card?>(null) }
    private val footer = state<String?>(null)
    private val held = BooleanArray(4)
    private var handedBack = false
    private var flashPlace = -1
    private var flashAt = 0L
    private var flashWait = false

    override val backdrop = false
    override val minLayoutWidth = 2 * (TILE_W + GAP + 12)
    override val minLayoutHeight: Int get() = 2 * (TILE_H + GAP + 8 + if (footer.peek() == null) 0 else FOOTER_H)
    override fun isInGameUi() = true

    override fun added() {
        super.added()
        // A held number must not retry a rejected leap when the preview gives way to the real menu.
        val window = minecraft?.window ?: return
        for (i in held.indices) held[i] = WindowSystem.isKeyDown(window, KitInput.minecraftKey(Keys.DIGIT_0 + 1 + i))
    }

    override fun tick() {
        if (waitingForMenu) {
            if (System.currentTimeMillis() - session.openAt > PRE_TIMEOUT_MS) onClose()
        } else poll()
    }

    private fun poll() {
        session.poll()
        if (handedBack || session.state != LeapGate.FAILED) return
        handedBack = true
        tree.invalidate()
        val mc = minecraft ?: return
        mc.execute { if (mc.gui.screen() === this && mc.player?.containerMenu === session.menu) mc.gui.setScreen(vanilla) }
    }

    override fun onClose() {
        val player = minecraft?.player
        if (player != null && player.containerMenu === session.menu) player.closeContainer()
        if (minecraft?.gui?.screen() === this) super.onClose()
    }

    override fun removed() {
        DungeonMapHud.leapHighlight = null
        session.logTiming(if (session.state == LeapGate.SENT) "sent" else "closed")
        super.removed()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (minecraft?.options?.keyInventory?.matches(event) == true) {
            onClose()
            return true
        }
        val place = KitInput.key(event.key()) - Keys.DIGIT_0 - 1
        if (place !in held.indices) {
            super.keyPressed(event)
        } else if (!held[place]) {
            held[place] = true
            if (cfg.dungeons.leap.numberKeys) pick(place, "key ${place + 1}")
        }
        return true
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        val place = KitInput.key(event.key()) - Keys.DIGIT_0 - 1
        if (place in held.indices) held[place] = false else super.keyReleased(event)
        return true
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        // Quadrants exist even in the interval between the menu packet and the first layout.
        if (tree.root == null) {
            val place = LeapSort.quadrant(click.x(), click.y(), width.toDouble(), height.toDouble())
            pick(place, "click (button ${click.button()})")
        } else super.mouseClicked(click, doubleClick)
        return true
    }

    override fun mouseReleased(click: MouseButtonEvent) = true
    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double) = true
    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double) = true

    private fun pick(place: Int, how: String) {
        if (handedBack || minecraft?.gui?.screen() !== this) return
        // Resolve the displayed teammate by name against the current menu, never a new occupant of this corner.
        val name = if (tree.root == null) {
            session.poll()
            LeapMenu.places(session)[place]?.name
        } else cards[place].peek()?.name
        val outcome = session.leap(name ?: return, cfg.dungeons.leap.blockDead, how)
        if (outcome == LeapSession.Outcome.BLOCKED_DEAD || outcome == LeapSession.Outcome.NOT_YET) {
            flashPlace = place
            flashAt = System.currentTimeMillis()
            flashWait = outcome == LeapSession.Outcome.NOT_YET
        }
    }

    override fun beforeFrame() {
        poll()
        DungeonMapHud.leapHighlight = null
        if (handedBack) return
        val now = System.currentTimeMillis()
        if (now - flashAt >= FLASH_MS) flashPlace = -1
        val tiles = LeapMenu.places(session, now)
        session.frame(now, tiles.count { it != null }, tiles.count { it?.ready == true }, tiles.count { it?.skin != null })
        val cue = if (cfg.dungeons.roles.highlightLeap) ArcherRoleDisplay.currentCue() else null
        val route = cue?.let { ArcherRoleLayout.targetIndex(it, tiles) } ?: -1
        if (footer.peek() != cue?.text) footer.value = cue?.text
        val settings = cfg.dungeons.leap
        val keyHints = settings.numberKeys && settings.keyHints
        for (i in cards.indices) {
            val old = cards[i].peek()
            val tile = tiles[i]
            if (tile == null) {
                if (old != null) cards[i].value = null
                continue
            }
            val skin = tile.skin ?: tile.profile?.let { minecraft?.playerSkinRenderCache()?.getOrDefault(it)?.playerSkin() }
            val location = if (settings.showLocations && !tile.dead) tile.location else null
            val badge = if (i != route) null else if (cue?.waiting == true) "WAIT" else "ROUTE"
            if (old != null && old.name == tile.name && old.cls == tile.cls && old.dead == tile.dead && old.skin == skin &&
                old.mapRoom == tile.mapRoom && old.route == badge && old.keyHint == keyHints && old.sameLocation(location)
            ) continue
            cards[i].value = Card(tile.name, tile.cls, tile.dead, skin, location, tile.mapRoom, badge, keyHints)
        }
    }

    override fun KitBuilder.build() {
        if (handedBack) return
        val advice = footer.value
        center {
            column(align = Align.CENTER) {
                if (advice != null) gap(h = FOOTER_H)
                grid(Track.repeat(2, Track.px(TILE_W)), Track.repeat(2, Track.px(TILE_H)), gap = 2 * GAP) {
                    for (i in cards.indices) scope {
                        cards[i].value?.let { card(i, it) }
                    }.key(i)
                }
                if (advice != null) {
                    text("$advice · Manual selection only", Tokens.Type.TITLE, tree.theme.textPrimary)
                        .pad(0, FOOTER_H - 17, 0, 0).fixedHeight(FOOTER_H)
                }
            }
        }
    }

    private fun KitBuilder.card(place: Int, card: Card) {
        val theme = tree.theme
        val ink = if (card.dead) faded(theme.textStrong, 0.65f) else theme.textStrong
        val role = if (card.dead) "Dead" else card.cls.displayName
        add(Quadrant(place, card)) {
            if (card.skin != null) {
                face(card.skin, FACE, tint = if (card.dead) 0xA08C8C8C.toInt() else -1).label(card.name)
            } else {
                box(Tokens.Radius.TILE, theme.surfaceControl) {
                    center { icon(KitIcons["user"], 30, theme.textDim) }.grow()
                }.sized(FACE, FACE)
            }
            column(gap = 4) {
                row(gap = 5) {
                    text(card.name, NAME_TYPE, ink).grow()
                    if (card.keyHint) kbd("${place + 1}")
                }
                row(gap = 8) {
                    text(role, CLASS_TYPE, if (card.dead) DEAD else card.cls.color)
                    if (card.route != null) chip(card.route, if (card.route == "WAIT") WAIT else ROUTE)
                }.fixedHeight(18)
                card.location?.let { location(it, card.mapRoom) }
            }.grow()
        }.pad(14, 0, 12, 0).grow().label("${place + 1}, ${card.name}, $role, ${card.location?.label.orEmpty()}")
            .onButtonPress(allowAny = true) { button -> pick(place, "click (button ${KitInput.minecraftButton(button)})") }
    }

    private fun KitBuilder.location(loc: TeammateLocations.Location, room: Boolean) {
        val theme = tree.theme
        val source = when (loc.source) {
            TeammateLocations.Source.SEEN -> if (room) "map" else "eye"
            TeammateLocations.Source.LAST_SEEN -> "clock"
            TeammateLocations.Source.CHAT -> "chat"
            TeammateLocations.Source.NONE -> null
        }
        val alpha = if (loc.stale) 0.55f else 1f
        val seen = loc.source == TeammateLocations.Source.SEEN
        row(gap = 5) {
            if (source != null) icon(KitIcons[source], 15, faded(if (seen) theme.stateOk else theme.textSecondary, alpha))
            text(loc.label, LOCATION_TYPE, if (source == null) WAIT else faded(theme.textPrimary, alpha)).shrinks()
            if (!seen && source != null) {
                val age = if (loc.ageMs < 60_000) "${loc.ageMs / 1000}s" else "${loc.ageMs / 60_000}m"
                text("· $age", Tokens.Type.LABEL, faded(theme.textSecondary, alpha))
            }
        }.fixedHeight(18)
    }

    private inner class Quadrant(private val place: Int, private val card: Card) : Flex(true, 12) {
        override fun contains(px: Float, py: Float): Boolean {
            val factor = layoutFactor
            return LeapSort.quadrant(px.toDouble(), py.toDouble(), (this@LeapScreen.width / factor).toDouble(), (this@LeapScreen.height / factor).toDouble()) == place
        }

        override fun drawScale(now: Long) = if (Motion.reduced) 1f else 1f + 0.04f * state.hover.value(now)

        override fun drawSelf(d: KitDraw) {
            val edge = when {
                card.route != null -> ROUTE
                !state.hovered -> d.theme.borderWindow
                card.dead -> DEAD
                else -> card.cls.color
            }
            val fill = if (state.hovered) HOT else FILL
            val stroke = if (state.hovered || card.route != null) 1.5f else 1f
            d.panel(x, y, x + w, y + h, Tokens.Radius.TILE, if (card.dead) faded(fill, 0.76f) else fill, edge, stroke)
        }

        override fun drawChildren(d: KitDraw) {
            if (state.hovered && !handedBack) DungeonMapHud.leapHighlight = card.highlight
            super.drawChildren(d)
        }

        override fun dynamic(now: Long) = place == flashPlace

        override fun drawOver(d: KitDraw) {
            if (place != flashPlace) return
            val amount = if (Motion.reduced) 1f else (1f - (System.currentTimeMillis() - flashAt).toFloat() / FLASH_MS).coerceIn(0f, 1f)
            val tint = if (flashWait) WAIT else DEAD
            d.panel(x, y, x + w, y + h, Tokens.Radius.TILE, faded(tint, amount * 0.16f), faded(tint, amount), 2f)
        }
    }

    // The map lives at the HUD scale, independent of the fitted scale of the cards.
    override fun extractTransparentBackground(g: GuiGraphicsExtractor) {
        val rect = DungeonMapHud.liveRect()
        fun dim(l: Int, t: Int, r: Int, b: Int) {
            if (l < r && t < b) SoulPanel.draw(g, l, t, r, b, 0f, DIM)
        }
        if (rect == null) {
            dim(0, 0, width, height)
            return
        }
        val factor = SoulUi.factor()
        val left = floor(rect[0] * factor).toInt().coerceIn(0, width)
        val right = ceil(rect[2] * factor).toInt().coerceIn(left, width)
        val top = floor(rect[1] * factor).toInt().coerceIn(0, height)
        val bottom = ceil(rect[3] * factor).toInt().coerceIn(top, height)
        dim(0, 0, width, top)
        dim(0, bottom, width, height)
        dim(0, top, left, bottom)
        dim(right, top, width, bottom)
    }
}
