package com.soulreturns.soulkit.hud.alert

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.Holder
import net.minecraft.sounds.SoundEvent
import org.slf4j.LoggerFactory

/** A sound an alert plays when it comes up; a mod plugs in its own sound system with a lambda. */
public fun interface HudSound {
    /** Plays it. Client thread. */
    public fun play()

    /** Makes [HudSound]s from Minecraft sounds. */
    public companion object {
        /** Plays [event] as a UI sound at normal pitch. */
        public fun of(event: SoundEvent): HudSound = HudSound {
            //? if >=26.4 {
            /*Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(Holder.direct(event), 1f, 1f))
            *///?} else {
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(event, 1f))
            //?}
        }
    }
}

/**
 * The one on-screen alert every feature uses ([AlertHud] draws it). A feature keeps its own toggles
 * and sound setting and only hands the visual part here:
 * - **Timed**: [show] (fades out over the last [FADE_MS], unless Reduce motion is on); showing an id
 *   again replaces its text and restarts the clock without replaying the sound.
 * - **Persistent**: [showWhile], registered once; up while its condition holds, the sound plays on
 *   every rising edge; its text may be live (read every tick while it is up).
 *
 * Several active: the highest [Alert.priority] shows (newest first among equals) with a small `+N`.
 * Client thread only (conditions and sounds read the world). [register] starts the tick; a mod calls it after its
 * own tick handlers so persistent conditions read their state of the same tick.
 */
public object Alerts {
    /** The default alert color. */
    public const val RED: Int = 0xFFFF5555.toInt()

    /** How long a timed alert stays by default, ms. */
    public const val DEFAULT_MS: Long = 4_000L

    /** How long a timed alert fades out at its end, ms. */
    public const val FADE_MS: Long = 500L

    /**
     * Where something drawn above the crosshair is right now, as (top, bottom) in SoulKit px, or null while there is
     * nothing; an alert shown with `avoid = true` at its default spot moves clear of it. None by default.
     */
    @Volatile
    public var avoid: () -> FloatArray? = { null }

    /** One alert as drawn. */
    public class Alert(
        /** The id it was shown with. */
        public val id: String,
        /** The big line. */
        public val title: String,
        /** The smaller line under it, or null. */
        public val subtitle: String?,
        /** The warning icon and title's color (ARGB). */
        public val color: Int,
        /** Higher shows first. */
        public val priority: Int,
        /** When it came up (wall clock ms). */
        public val startedAt: Long,
        /** Wall-clock end of a timed alert; [Long.MAX_VALUE] for a persistent one. */
        public val until: Long,
        /** Drawn clear of [Alerts.avoid]'s extent while that shows (unless the player moved the alert). */
        public val avoid: Boolean = false,
    )

    private class Persistent(
        val id: String,
        val title: () -> String,
        val subtitle: () -> String?,
        val color: Int,
        val priority: Int,
        val sound: () -> HudSound?,
        val enabled: () -> Boolean,
        val condition: () -> Boolean,
        val avoid: Boolean,
    )

    private val logger = LoggerFactory.getLogger("SoulKit/Alerts")
    private val queue = AlertQueue()
    private val persistent = ArrayList<Persistent>()
    private val sources = ArrayList<() -> Boolean>()
    private var registered = false

    /** Starts evaluating persistent alerts every client tick (once; later calls do nothing). */
    public fun register() {
        if (registered) return
        registered = true
        ClientTickEvents.END_CLIENT_TICK.register { tick() }
    }

    /**
     * Declares a feature that posts timed alerts, so the editor lists the alert while [enabled]
     * (its own toggles) holds. Persistent alerts declare themselves through [showWhile].
     */
    public fun declare(enabled: () -> Boolean) {
        sources.add(enabled)
    }

    /** Timed alert. The caller has already checked its feature toggle. */
    public fun show(
        id: String,
        title: String,
        subtitle: String? = null,
        color: Int = RED,
        sound: HudSound? = null,
        durationMs: Long = DEFAULT_MS,
        priority: Int = 0,
    ) {
        if (queue.showTimed(id, title, subtitle, color, priority, System.currentTimeMillis(), durationMs)) sound?.play()
    }

    /**
     * Persistent alert, registered once at startup: shown while [enabled] (the feature's toggles) and
     * [condition] hold, [sound] read live and played when it comes up.
     */
    public fun showWhile(
        id: String,
        title: String,
        subtitle: String? = null,
        color: Int = RED,
        priority: Int = 0,
        sound: () -> HudSound? = { null },
        enabled: () -> Boolean,
        condition: () -> Boolean,
    ) {
        showWhileLive(id, { title }, { subtitle }, color, priority, sound, enabled, condition = condition)
    }

    /**
     * [showWhile] with text read every client tick while the alert is up (a counter, a countdown).
     * [avoid]: while [Alerts.avoid] reports an extent, the alert (at its default spot) moves clear of it.
     */
    public fun showWhileLive(
        id: String,
        title: () -> String,
        subtitle: () -> String? = { null },
        color: Int = RED,
        priority: Int = 0,
        sound: () -> HudSound? = { null },
        enabled: () -> Boolean,
        avoid: Boolean = false,
        condition: () -> Boolean,
    ) {
        persistent.removeAll { it.id == id }
        persistent.add(Persistent(id, title, subtitle, color, priority, sound, enabled, condition, avoid))
    }

    /** Drops timed alert [id] early. */
    public fun dismiss(id: String): Unit = queue.dismissTimed(id)

    /** Whether any feature that uses the alert is switched on (the editor lists it then). */
    public fun anyConfiguredOn(): Boolean = sources.any { it() } || persistent.any { it.enabled() }

    /** Active alerts, the one to draw first. */
    public fun active(): List<Alert> = queue.active(System.currentTimeMillis())

    internal fun view(now: Long = System.currentTimeMillis()): AlertQueue.View = queue.view(now)

    private fun tick() {
        val now = System.currentTimeMillis()
        queue.expire(now)
        for (p in persistent) {
            val on = try {
                p.enabled() && p.condition()
            } catch (t: Throwable) {
                logger.error("Alert '${p.id}' condition threw", t)
                false
            }
            if (!on) {
                queue.dismissPersistent(p.id)
                continue
            }
            if (queue.showPersistent(p.id, p.title(), p.subtitle(), p.color, p.priority, now, p.avoid)) p.sound()?.play()
        }
    }
}
