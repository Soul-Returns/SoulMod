package com.soulreturns.features.messages

import com.soulreturns.platform.http.BackendResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DmFallbackTest {
    private fun failed(status: Int, error: String? = null) = MessagesApi.Reply<DmMessage>(null, status, error)

    private fun route(reply: MessagesApi.Reply<DmMessage>, text: Boolean = true, images: Boolean = false, fits: Boolean = true) =
        DmFallback.route(reply, text, images, fits)

    @Test
    fun aSentMessageStaysOnSoul() {
        assertEquals(DmFallback.Route.SOUL, route(MessagesApi.Reply(DmMessage(id = 7), 200, null)))
        assertEquals(DmFallback.Route.SOUL, route(MessagesApi.Reply(DmMessage(id = 7), 200, null), images = true))
    }

    @Test
    fun aPartnerWhoStoppedReceivingGoesToHypixel() {
        assertEquals(DmFallback.Route.HYPIXEL, route(failed(404, "not_soul_user")))
    }

    @Test
    fun serverAndNetworkErrorsOfATextMessageGoToHypixel() {
        for (status in listOf(500, 502, 503, BackendResult.Failure.TRANSPORT, BackendResult.Failure.TIMEOUT, BackendResult.Failure.NO_AUTH, BackendResult.Failure.ALPHA_BLOCKED)) {
            assertEquals(DmFallback.Route.HYPIXEL, route(failed(status)), "status $status")
        }
    }

    @Test
    fun aMessageWithImagesIsReportedNeverSentWithoutThem() {
        assertEquals(DmFallback.Route.ERROR, route(failed(404, "not_soul_user"), text = false, images = true))
        assertEquals(DmFallback.Route.ERROR, route(failed(500), text = false, images = true))
        assertEquals(DmFallback.Route.ERROR, route(failed(BackendResult.Failure.TRANSPORT), text = true, images = true))
    }

    @Test
    fun aTextTooLongForOneHypixelLineIsReported() {
        assertEquals(DmFallback.Route.ERROR, route(failed(404, "not_soul_user"), fits = false))
        assertTrue(DmFallback.fits("Kaeso", "x".repeat(DmFallback.maxText("Kaeso"))))
        assertFalse(DmFallback.fits("Kaeso", "x".repeat(DmFallback.maxText("Kaeso") + 1)))
        assertEquals(256, "/${DmFallback.command("Kaeso", "x".repeat(DmFallback.maxText("Kaeso")))}".length)
    }

    @Test
    fun refusalsThatSoulOwnsAreNotHandedToHypixel() {
        assertEquals(DmFallback.Route.ERROR, route(failed(423, "locked")))
        assertEquals(DmFallback.Route.ERROR, route(failed(403, "blocked")))
        assertEquals(DmFallback.Route.ERROR, route(failed(429, "rate_limited")))
        assertEquals(DmFallback.Route.ERROR, route(failed(400, "text_too_long")))
        assertEquals(DmFallback.Route.ERROR, route(failed(404, "not_found")))
        assertEquals(DmFallback.Route.ERROR, route(failed(BackendResult.Failure.MALFORMED)))
    }

    @Test
    fun theFallbackIsAWhisperNeverMsg() {
        assertEquals("w Kaeso see  https://x.y now", DmFallback.command("Kaeso", "see  https://x.y now"))
        assertTrue(DmCommands.parse(DmFallback.command("Kaeso", "hi")) is DmCommand.To)
    }
}
