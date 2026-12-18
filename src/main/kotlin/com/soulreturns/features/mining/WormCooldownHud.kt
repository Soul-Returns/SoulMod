package com.soulreturns.features.mining

import com.soulreturns.api.HypixelModApi
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.data.skyblock.AreaChanged
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.hud.alert.Alerts
import com.soulreturns.soulkit.render.RoundRectRenderState
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.ui.hud.SoulHudDefaults
import com.soulreturns.util.MessageDetector
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.gui.screens.Screen
import org.joml.Matrix3x2f

internal class WormCooldown {
    private var deadline = 0L
    var seconds = 0
        private set

    fun approach(line: String, now: Long): Boolean {
        if (MessageDetector.stripColorCodes(line) != "You hear the sound of something approaching...") return false
        deadline = now + 30_000
        seconds = 30
        return true
    }

    fun reset() { seconds = 0 }

    fun expired(now: Long): Boolean {
        if (seconds == 0) return false
        seconds = ((deadline - now + 999).coerceAtLeast(0) / 1000).toInt()
        return seconds == 0
    }
}

object WormCooldownHud : MovableHud("soul", "worm_cooldown", "Worm cooldown", "mining") {
    private const val ALERT = "worm_ready"
    private const val SIZE = 12f
    private val timer = WormCooldown()
    private const val LABEL = "Worm cooldown "
    private val times = Array(31) { "${it}s" }

    private fun active() = (cfg.mining.wormCooldownHud || cfg.mining.wormReadyAlert) &&
        SkyblockState.onSkyblock && SkyblockLocation.isInArea(HollowsWeather.AREA)

    private fun reset() {
        timer.reset()
        Alerts.dismiss(ALERT)
    }

    fun register() {
        Alerts.declare { cfg.mining.wormReadyAlert }
        Events.subscribe<AreaChanged> { if (it.current != HollowsWeather.AREA) reset() }
        Events.subscribe<HypixelModApi.LocationChangeEvent> { reset() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> reset() }
        Events.subscribe<ChatMessage> {
            if (it.source == ChatMessage.Source.SERVER && active() && timer.approach(it.raw, System.nanoTime() / 1_000_000)) {
                Alerts.dismiss(ALERT)
            }
        }
        ClientTickEvents.END_CLIENT_TICK.register tick@{
            if (timer.seconds == 0) return@tick
            if (!active()) reset()
            else if (timer.expired(System.nanoTime() / 1_000_000) && cfg.mining.wormReadyAlert) {
                Alerts.show(ALERT, "Worms can spawn again", color = 0xFF55FF55.toInt())
            }
        }
    }

    override fun isEnabled() = configuredOn() && timer.seconds > 0
    override fun configuredOn() = cfg.mining.wormCooldownHud
    override fun settingsScreen(parent: Screen?): Screen = SoulConfigScreen.forFeature(parent, "wormcooldown")
    override fun defaultTransform() = SoulHudDefaults.transform(id)
    private fun font(c: Int) = if (boldFont()) MsdfFonts.semiboldFor(c) else MsdfFonts.regularFor(c)

    override fun contentSize(preview: Boolean): Pair<Int, Int> {
        val c = fontChoiceIndex()
        val font = font(c)
        val width = SoulText.width(LABEL, SIZE, font, fontChoice = c) +
            SoulText.width(times[if (preview) 18 else timer.seconds], SIZE, font, fontChoice = c)
        return (width + 10) to 26
    }

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val (w, h) = contentSize(preview)
        g.guiRenderState.addGuiElement(RoundRectRenderState(
            SoulRenderPipelines.ROUND_SMALL, TextureSetup.noTexture(), Matrix3x2f(g.pose()), 0, 0, w, h, 0xB0101010.toInt(), null,
        ))
        val c = fontChoiceIndex()
        val line = SoulText.Line(g, 5, 5, SIZE, fontChoice = c)
        line.text(LABEL, 0xFFFFAA00.toInt(), font(c), textShadow())
        line.text(times[if (preview) 18 else timer.seconds], -1, font(c), textShadow())
    }
}
