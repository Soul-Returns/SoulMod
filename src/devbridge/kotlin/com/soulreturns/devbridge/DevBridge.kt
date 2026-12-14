package com.soulreturns.devbridge

import net.fabricmc.api.ClientModInitializer
import org.slf4j.LoggerFactory
import java.security.SecureRandom
import java.util.HexFormat

/**
 * Dev-only mod `soul-devbridge` (never in a release jar): serves live events, state providers, recordings, marks,
 * screenshots and world captures on 127.0.0.1 for `tools/devbridge/listen`. Read-only by construction (see
 * rule://backend, Dev bridge).
 *
 * Runs on its own: its packet tap, packet and text JSON, server clock, location readers and `/devbridge` commands are
 * its own. With Soul installed it also shows what Soul's features think ([SoulLink]), with SoulKit the nodes of a
 * SoulKit screen ([KitDump]); both are optional and never break the rest.
 *
 * Listens from client start and stays idle-cheap until an agent attaches.
 */
object DevBridge : ClientModInitializer {
    private val logger = LoggerFactory.getLogger("Soul/DevBridge")

    override fun onInitializeClient() {
        val token = HexFormat.of().formatHex(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val port = System.getProperty("soul.devbridge.port")?.toIntOrNull() ?: 0
        SoulLink.init()
        var server: BridgeServer? = null
        server = BridgeServer(port, token) { status(server!!.port) }
        server.start()
        val info = BridgeInfo.write(server.port, token)
        Gate.on = true
        Live.install(server)
        logger.info(
            "[Soul/DevBridge] listening on 127.0.0.1:${server.port} ($info); Soul link: ${SoulLink.off ?: "on (Soul ${SoulLink.soulVersion}, bridge API ${SoulLink.BUILT_API})"}",
        )
    }

    private fun status(port: Int): String {
        val out = LinkedHashMap<String, Any?>(BridgeInfo.describe(port))
        out["on"] = Gate.on
        out["listening"] = Gate.listening
        out["failure"] = Gate.failure
        if (Gate.on) runCatching { Live.status() }.getOrNull()?.let(out::putAll)
        return json(out).toString()
    }
}
