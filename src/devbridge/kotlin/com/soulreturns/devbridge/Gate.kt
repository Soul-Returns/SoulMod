package com.soulreturns.devbridge

import org.slf4j.LoggerFactory

/**
 * The switch every bridge hook checks first. On from the bridge's start; a linkage error in a hook (game classes
 * the bridge was not built for) turns it off for good instead of breaking the game.
 */
object Gate {
    private val logger = LoggerFactory.getLogger("Soul/DevBridge")

    /** The bridge runs (no linkage failure since start). */
    @JvmField
    @Volatile
    var on = false

    /** Some stream or recording is attached; everything optional checks this first. */
    @JvmField
    @Volatile
    var listening = false

    @Volatile
    var failure: String? = null
        private set

    /** Runs [block] when on; a linkage error turns the bridge off for good. */
    @JvmStatic
    fun run(block: Runnable) {
        if (!on) return
        try {
            block.run()
        } catch (e: LinkageError) {
            fail(e)
        } catch (t: Throwable) {
            logger.warn("[Soul/DevBridge] hook failed: $t")
        }
    }

    fun fail(e: Throwable) {
        if (!on) return
        on = false
        listening = false
        failure = "disabled after a linkage error ($e): this bridge does not match the game it runs in; reinstall it for this Minecraft version (tools/devbridge/install)"
        logger.error("[Soul/DevBridge] $failure")
    }
}
