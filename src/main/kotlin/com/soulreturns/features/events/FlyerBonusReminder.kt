package com.soulreturns.features.events

import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.data.skyblock.TabWidgets
import com.soulreturns.sound.SoulSounds
import com.soulreturns.soulkit.hud.alert.Alerts
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.SoulLogger
import com.soulreturns.util.soulChat
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.Display
import java.nio.file.Files
import java.nio.file.Path

/**
 * Trial of Scorpius (2026-11-30 to 12-07): tearing down a flyer in the Hub gives +10 Magic Find for one
 * hour, and Hypixel says nothing when it runs out. This remembers the hour and reminds once it is over.
 *
 * Signals (capture `scorpius-flyers`, 2026-12-04):
 * - The bonus line `You got a +10✯ Magic Find bonus for one hour for ripping that flyer down!` starts the
 *   hour (anchored: guild mates paste it as `GUILD > …`). While the bonus runs, tearing down another flyer
 *   only says `You tore down a … flyer!` (no new bonus, no new hour; seen 2026-12-04).
 * - Flyers are `item_display` entities whose item model lies under `…/events/scorpius/flyer/`, spread over
 *   the Village and the Community Center at other spots in every lobby; they all load within ~1.5 s of a
 *   Hub join. [ABSENT_MS] in those sublocations without one means the trial is over: the hour is dropped.
 * - The player's vote is a glyph after their name in the tab list: `U+E102` GUILTY, `U+E103` INNOCENT
 *   (absent before the trial; the owner's line had `U+E102` while he tore down INNOCENT flyers, which
 *   only a GUILTY voter can). Only flyers against your vote can be torn down, so the reminder names them.
 *
 * The end time is wall clock in `config/soul/flyer_bonus.txt`, so a restart keeps it.
 */
object FlyerBonusReminder {
    private val logger = SoulLogger("Soul/FlyerBonus")

    private val BONUS_LINE = Regex("""^You got a \+\d+\S* Magic Find bonus for one hour for ripping that flyer down!$""")
    private const val MODEL_DIR = "/events/scorpius/flyer/"
    private val FLYER_AREAS = setOf("Village", "Community Center")
    private const val GUILTY_GLYPH = '\uE102'
    private const val INNOCENT_GLYPH = '\uE103'

    private const val SCAN_TICKS = 20
    private const val ALERT_ID = "flyer_bonus"
    private const val ALERT_MS = 6_000L
    private const val MF_COLOR = 0xFF55FFFF.toInt()

    enum class Vote { GUILTY, INNOCENT }

    internal var file: () -> Path = { FabricLoader.getInstance().configDir.resolve("soul").resolve("flyer_bonus.txt") }

    private val state = FlyerBonusState()
    private var ticks = 0

    fun register() {
        state.endsAt = load()
        Events.subscribe<ChatMessage> { if (it.source == ChatMessage.Source.SERVER) onChat(it.raw) }
        ClientTickEvents.END_CLIENT_TICK.register { tick(it) }
        Alerts.declare { cfg.events.flyerReminder }
    }

    /** Whether [raw] (colors allowed) is the bonus line. */
    fun isBonusLine(raw: String): Boolean = BONUS_LINE.matches(MessageDetector.stripColorCodes(raw).trim())

    /** The vote glyph after [name] in the tab list [lines] (legacy text), or null when not shown. */
    fun voteOf(lines: List<String>, name: String): Vote? {
        val pattern = Regex("""(?:^|[\s\]])${Regex.escape(name)}\s+([$GUILTY_GLYPH$INNOCENT_GLYPH])""")
        for (line in lines) {
            val glyph = pattern.find(MessageDetector.stripColorCodes(line))?.groupValues?.get(1) ?: continue
            return if (glyph[0] == GUILTY_GLYPH) Vote.GUILTY else Vote.INNOCENT
        }
        return null
    }

    private fun onChat(raw: String) {
        if (!cfg.events.flyerReminder || !isBonusLine(raw)) return
        state.onBonus(System.currentTimeMillis())
        Alerts.dismiss(ALERT_ID)
        save()
    }

    private fun tick(mc: Minecraft) {
        if (!state.pending || !cfg.events.flyerReminder) return
        if (++ticks < SCAN_TICKS) return
        ticks = 0
        val level = mc.level ?: return
        if (mc.player == null) return
        val now = System.currentTimeMillis()
        if (SkyblockLocation.area == "Hub" && SkyblockLocation.subLocation in FLYER_AREAS) {
            if (state.onScan(flyerLoaded(level), now)) {
                logger.info("No Trial flyers in the ${SkyblockLocation.subLocation}: the trial is over, reminder dropped")
                save()
                return
            }
        } else {
            state.leftArea()
        }
        if (!SkyblockState.onSkyblock) return
        val before = state.endsAt
        val fire = state.poll(now)
        if (state.endsAt != before) save()
        if (fire) remind(mc)
    }

    private fun flyerLoaded(level: ClientLevel): Boolean =
        level.entitiesForRendering().any { e ->
            e is Display.ItemDisplay && e.itemStack.get(DataComponents.ITEM_MODEL)?.path?.contains(MODEL_DIR) == true
        }

    private fun remind(mc: Minecraft) {
        val vote = voteOf(TabWidgets.lastLines, mc.user.name)
        val (plain, colored) =
            if (vote == Vote.GUILTY) "an INNOCENT flyer" to "an §a§lINNOCENT§7 flyer"
            else if (vote == Vote.INNOCENT) "a GUILTY flyer" to "a §c§lGUILTY§7 flyer"
            else "a flyer" to "a flyer"
        Alerts.show(ALERT_ID, "Magic Find bonus ran out", "Tear down $plain in the Hub", color = MF_COLOR, durationMs = ALERT_MS, priority = 10)
        soulChat("§bYour +10 Magic Find flyer bonus ran out §7— tear down $colored in the Hub for another hour.")
        cfg.events.flyerReminderSound?.let { SoulSounds.play(it) }
    }

    private fun load(): Long =
        try {
            val path = file()
            if (Files.isRegularFile(path)) Files.readString(path).trim().toLongOrNull() ?: 0L else 0L
        } catch (e: Exception) {
            logger.warn("Cannot read the flyer bonus end; no reminder pending", e)
            0L
        }

    private fun save() {
        try {
            val path = file()
            if (state.pending) {
                Files.createDirectories(path.parent)
                Files.writeString(path, state.endsAt.toString() + "\n")
            } else {
                Files.deleteIfExists(path)
            }
        } catch (e: Exception) {
            logger.warn("Cannot save the flyer bonus end; it lasts until the game closes", e)
        }
    }
}

/** The reminder's timer, pure: wall-clock ms in, decisions out. */
class FlyerBonusState(var endsAt: Long = 0L) {
    /** When scans in the flyer area began to find none; 0 = a flyer was seen or no scan yet. */
    private var absentSince = 0L

    val pending: Boolean get() = endsAt > 0L

    fun onBonus(now: Long) {
        endsAt = now + BONUS_MS
        absentSince = 0L
    }

    /** One scan in the Village or Community Center. True when the trial is over; the timer is dropped then. */
    fun onScan(flyerLoaded: Boolean, now: Long): Boolean {
        if (flyerLoaded || !pending) {
            absentSince = 0L
            return false
        }
        if (absentSince == 0L) absentSince = now
        if (now - absentSince < ABSENT_MS) return false
        endsAt = 0L
        absentSince = 0L
        return true
    }

    fun leftArea() {
        absentSince = 0L
    }

    /** True once when the hour is up; a bonus that ran out more than [STALE_MS] ago (game closed) is dropped silently. */
    fun poll(now: Long): Boolean {
        if (!pending || now < endsAt) return false
        val fresh = now - endsAt <= STALE_MS
        endsAt = 0L
        absentSince = 0L
        return fresh
    }

    companion object {
        const val BONUS_MS = 3_600_000L

        /** Flyers load within ~1.5 s of a Hub join; this long in their area without one means none are left. */
        const val ABSENT_MS = 10_000L

        const val STALE_MS = 6 * 3_600_000L
    }
}
