package com.soulreturns.features.chat

import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.features.party.PartyManager
import com.soulreturns.soulkit.hud.HudElement
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Shapes
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.Surfaces
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.util.MessageDetector
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Auto meow (S-70, spec `mocks/meow/`): when someone writes exactly "meow" in a chat the player picked,
 * Soul answers "meow" there (rules in [MeowResponder]). Always the bare word: no outgoing `[Soul]`
 * prefix. A secret card: it exists nowhere in the menu until found by typing "meow" into the `/soul`
 * search ([unlockBySearch], the menu plays the reveal) or with `/soul meow` ([node]; the reveal plays
 * over the game, and every later use replays it).
 */
object AutoMeow {
    private const val PREFIX = "§9§lSoul §8» "
    private const val UNLOCK_LINE = "${PREFIX}§7Meow! Secret found: §bAuto meow§7. It's in §e/soul§7 now."
    private const val REPLAY_LINE = "${PREFIX}§7Meow again! §8(/soul meow replays the reveal)"

    private val responder = MeowResponder(System::currentTimeMillis)

    fun register() {
        Events.subscribe<ChatMessage> { onChat(it.raw) }
        SoulKitHud.add(MeowOverlay)
        // Until found, the `meow` node requires the unlock, so no tab completion, usage or "unknown argument"
        // hint lists it. Typed in full it still opens the door: this runs before Fabric's client commands
        // (message API HEAD 800 < command API 1000, rule://mc-api) and swallows the command.
        ClientSendMessageEvents.ALLOW_COMMAND.register { command ->
            if (cfg.meow.unlocked || command.trim().split(WHITESPACE) != listOf("soul", "meow")) return@register true
            reveal()
            false
        }
    }

    private val WHITESPACE = Regex("\\s+")

    private fun onChat(raw: String) {
        val c = cfg.meow
        if (!c.unlocked || !c.enabled) return
        val player = Minecraft.getInstance().player ?: return
        val channel = responder.answer(
            MessageDetector.stripColorCodes(raw),
            player.gameProfile.name,
            { ch -> enabled(ch) },
            PartyManager.isInParty(),
        ) ?: return
        player.connection.sendCommand("${channel.command} meow")
    }

    private fun enabled(ch: MeowChannel): Boolean {
        val c = cfg.meow
        return when (ch.name) {
            "COOP" -> c.coop
            "PARTY" -> c.party
            "PRIVATE" -> c.privateMessages
            "GUILD" -> c.guild
            else -> c.all
        }
    }

    private fun unlock() = ConfigManager.update { copy(meow = meow.copy(unlocked = true, enabled = true)) }

    /** The `/soul` search: exactly "meow" (any case, spaces trimmed) unlocks the card. True = just unlocked, play the reveal. */
    fun unlockBySearch(query: String): Boolean {
        if (cfg.meow.unlocked || !query.trim().equals("meow", ignoreCase = true)) return false
        unlock()
        return true
    }

    /** `/soul meow` once found (suggested from then on); [register] handles it while still secret. */
    fun node(): LiteralArgumentBuilder<FabricClientCommandSource> =
        ClientCommands.literal("meow").requires { cfg.meow.unlocked }.executes {
            reveal()
            1
        }

    /** The second door: unlocks on first use; always plays the reveal over the game with its chat line. */
    private fun reveal() {
        val first = !cfg.meow.unlocked
        if (first) unlock()
        val mc = Minecraft.getInstance()
        mc.execute {
            mc.player?.sendSystemMessage(Component.literal(if (first) UNLOCK_LINE else REPLAY_LINE))
            MeowOverlay.play(first)
        }
    }
}

/**
 * The reveal over the game (mock scenes "/soul meow"): a small card near the top center at 1.3×, the
 * prints walking up to it and the cat peeking from behind; the card fades last. Starts once no screen
 * is open (the chat the command was typed in has closed), hides while one is, never takes input.
 */
object MeowOverlay : HudElement("soul", "meow_reveal") {
    /** Mock frame: the card's center line and the scale origin's height. */
    private const val ORIGIN_Y = 150f
    private const val SCALE = 1.3f
    private const val CARD_W = 220
    private const val CARD_H = 44
    private const val CARD_Y = 128
    private val chipFill = SoulPanel.over(fade(Tokens.Accent.BASE, 0.16f), Tokens.Surface.POPUP)
    private val iconFill = fade(Tokens.Accent.BASE, 0.16f)

    private var pending: Boolean? = null
    private var playing = false
    private var first = true
    private var startedAt = 0L

    override val foreground: Boolean get() = true

    fun play(first: Boolean) {
        pending = first
    }

    private fun t(): Double = (Motion.now() - startedAt) / 1000.0

    override fun isEnabled(): Boolean {
        if (Minecraft.getInstance().gui.screen() != null) return false
        pending?.let {
            first = it
            startedAt = Motion.now()
            playing = true
            pending = null
        }
        if (playing && t() >= MeowReveal.FADE_AT + MeowReveal.FADE_LEN) playing = false
        return playing
    }

    override fun extract(g: GuiGraphicsExtractor) {
        val f = SoulUi.factor()
        val width = g.guiWidth() / f
        val height = g.guiHeight() / f
        if (width <= 0f || height <= 0f) return
        val t = t()
        val reduced = Motion.reduced
        val alpha = if (reduced) 1f else MeowReveal.fadeAlpha(t)
        val sub = if (first) "Secret found. It is in /soul now." else "Meow again!"
        val cardWidth = maxOf(CARD_W, 62 + ceil(KitText.width(sub, Tokens.Type.DETAIL)).toInt())
        val scale = minOf(SCALE, width / (cardWidth * 1.1f), height / 150f)
        val feather = 1f / (SoulUi.scale * scale)
        val origin = minOf(ORIGIN_Y, height / 2f)
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(width / 2f, origin + if (reduced) 0f else MeowReveal.fadeLift(t))
        pose.scale(scale, scale)
        pose.translate(0f, -ORIGIN_Y)
        if (!reduced) {
            val trailX = maxOf(-310f, 16f - width / (2f * scale))
            val trailY = minOf(380f, ORIGIN_Y + (height - origin) / scale - 16f)
            MeowReveal.trail(g, t, trailX, trailY, -40f, 178f, 9, feather, alpha)
            MeowReveal.cat(g, t, -MeowReveal.CAT_W / 2, CARD_Y + MeowReveal.CAT_OVERLAP - MeowReveal.CAT_H, feather)
        }
        val opacity = if (reduced) 1f else alpha * MeowReveal.popAlpha(t)
        if (opacity > 0.004f) {
            val pop = if (reduced) 1f else MeowReveal.popScale(t)
            val bottom = (CARD_Y + CARD_H).toFloat()
            pose.translate(0f, bottom)
            pose.scale(pop, pop)
            pose.translate(0f, -bottom)
            card(g, cardWidth, sub, opacity, feather / pop)
        }
        pose.popMatrix()
    }

    private fun card(g: GuiGraphicsExtractor, width: Int, sub: String, a: Float, feather: Float) {
        val x0 = -width / 2
        val x1 = x0 + width
        val cy = CARD_Y + CARD_H / 2
        val radius = Tokens.Radius.TILE
        Surfaces.draw(g, x0, CARD_Y, x1, CARD_Y + CARD_H, radius, fade(Tokens.Surface.POPUP, 0.92f * a),
            fade(Tokens.Accent.BASE, a), fade(Tokens.Border.WINDOW_HIGHLIGHT, a))
        SoulPanel.draw(g, x0 + 10, cy - 15, x0 + 40, cy + 15,
            SoulPanel.nested(radius, 10f, Tokens.Radius.CONTROL), fade(iconFill, a))
        val ink = fade(MeowReveal.ACCENT_LIGHT, a)
        val paws = Shapes(feather)
        MeowReveal.paw(paws, x0 + 25f, cy.toFloat(), 18f, 0.0, ink)
        KitText.draw(g, "Auto meow", x0 + 50f, cy - 15f, Tokens.Type.TITLE, fade(Tokens.Text.STRONG, a))
        KitText.draw(g, sub, x0 + 50f, cy + 1f, Tokens.Type.DETAIL, fade(Tokens.Text.DIM, a))

        val style = Tokens.Type.CAPTION
        val right = x1 - 8
        val left = right - 22 - ceil(KitText.width("SECRET", style)).toInt()
        val top = CARD_Y - 9
        SoulPanel.draw(g, left, top, right, top + 14, Tokens.Radius.PILL, fade(chipFill, a))
        MeowReveal.paw(paws, left + 9f, top + 7f, 9f, 0.0, ink)
        paws.submit(g)
        KitText.draw(g, "SECRET", left + 17f, top + (14 - style.lineHeight) / 2f, style, ink)
    }

    private fun fade(color: Int, a: Float): Int = (((color ushr 24) * a.coerceIn(0f, 1f)).roundToInt() shl 24) or (color and 0xFFFFFF)
}
