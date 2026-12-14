package com.soulreturns.devbridge

import com.google.common.collect.MapMaker
import net.minecraft.network.Connection
import net.minecraft.network.protocol.BundlePacket
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.network.protocol.common.custom.DiscardedPayload
import org.slf4j.LoggerFactory

/**
 * The bridge's own packet tap: [com.soulreturns.devbridge.mixin.ConnectionMixin] hands every packet of the client's
 * connection here (inbound on the netty thread, outbound on whichever thread sends). Observe only: nothing is
 * changed, dropped, delayed or sent.
 *
 * Inbound packets always feed the clock ([Ticks.onInbound]: one `instanceof` per packet). Serialization only runs
 * while a listener wants raw packets ([observing]); otherwise a packet costs one volatile read more.
 */
object PacketHook {
    private val logger = LoggerFactory.getLogger("Soul/DevBridge")

    /** Set by [Bridge] while some stream or recording wants raw packets. */
    @Volatile
    @JvmStatic
    var observing = false
        set(value) {
            field = value
            if (!value) discardedBytes.clear()
        }

    private var bundles = 0L

    /**
     * During a [Bridge.onPacket] call: the bundle the packet came in (1, 2, …; 0 = it came alone). Read it on the
     * calling thread only. A hook on `Connection.channelRead0` (Odin's) sees a bundle as one packet and none of its
     * sub-packets.
     */
    var bundle = 0L
        private set

    /** Netty thread: a packet arrived on [connection]. Only the client's own connection counts. */
    @JvmStatic
    fun inbound(connection: Connection, packet: Packet<*>) {
        if (connection.receiving != PacketFlow.CLIENTBOUND) return
        Ticks.onInbound(packet)
        if (observing) dispatch(true, packet)
    }

    /** Network or game thread: [connection] is about to send [packet]. */
    @JvmStatic
    fun outbound(connection: Connection, packet: Packet<*>) {
        if (!observing || connection.sending != PacketFlow.SERVERBOUND) return
        dispatch(false, packet)
    }

    private fun dispatch(inbound: Boolean, packet: Packet<*>) {
        if (packet is BundlePacket<*>) {
            bundle = ++bundles
            try {
                for (sub in packet.subPackets()) dispatch(inbound, sub)
            } finally {
                bundle = 0
            }
            return
        }
        try {
            Bridge.onPacket(inbound, packet)
        } catch (e: LinkageError) {
            Gate.fail(e)
        } catch (t: Throwable) {
            logger.warn("[Soul/DevBridge] packet hook failed: $t")
        }
    }

    // ---------- custom payloads ----------

    /** Raw bytes of payloads on channels nobody registered (vanilla discards them), keyed by payload identity. */
    private val discardedBytes: MutableMap<DiscardedPayload, ByteArray> = MapMaker().weakKeys().makeMap()

    /** From [com.soulreturns.devbridge.mixin.DiscardedPayloadMixin], only while [observing]. */
    @JvmStatic
    fun rememberDiscarded(payload: DiscardedPayload, bytes: ByteArray) {
        discardedBytes[payload] = bytes
    }

    fun discarded(payload: DiscardedPayload): ByteArray? = discardedBytes[payload]

    /** The payload of a custom payload packet. The outbound one is read reflectively (`payload()` of the record): bridge code never names a serverbound packet class. */
    fun customPayload(packet: Packet<*>): CustomPacketPayload? {
        if (packet is ClientboundCustomPayloadPacket) return packet.payload()
        if (packet.type().id().path != "custom_payload") return null
        return runCatching { packet.javaClass.getMethod("payload").invoke(packet) as? CustomPacketPayload }.getOrNull()
    }

    fun channel(packet: Packet<*>): String? = customPayload(packet)?.type()?.id()?.toString()
}
