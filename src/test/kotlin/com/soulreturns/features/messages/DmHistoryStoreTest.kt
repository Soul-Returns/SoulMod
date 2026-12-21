package com.soulreturns.features.messages

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DmHistoryStoreTest {
    private val alice = "11111111111141118111111111111111"
    private val bob = "22222222222242228222222222222222"

    private fun temporary(body: (Path) -> Unit) {
        val directory = Files.createTempDirectory("soul-messages-test")
        try {
            body(directory.resolve("messages.json"))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun conversationsSurviveARestart() = temporary { file ->
        val store = DmHistoryStore(file) { _, _ -> }.also { it.load() }
        store.record(alice, "Kaeso", "§b[MVP§c+§b] Kaeso", LocalDm(out = false, text = "you around?", at = 1_000), unread = true)
        store.record(alice, "kaeso", null, LocalDm(out = true, text = "yes", at = 2_000), unread = false)
        store.record(alice, "Bramble", "§7Bramble", LocalDm(out = false, text = "thanks", at = 3_000), unread = true)
        store.record(bob, "Lumi", "§a[VIP] Lumi", LocalDm(out = true, text = "kuudra?", at = 4_000), unread = false)
        store.flush()
        assertFalse(store.hasChanges())
        assertFalse(Files.exists(file.resolveSibling("messages.json.tmp")))

        val reloaded = DmHistoryStore(file) { _, _ -> }.also { it.load() }
        val kaeso = reloaded.read(alice).conversations.getValue("kaeso")
        assertEquals("§b[MVP§c+§b] Kaeso", kaeso.display, "a line without a display keeps the stored one")
        assertEquals(listOf(LocalDm(false, "you around?", 1_000), LocalDm(true, "yes", 2_000)), kaeso.messages)
        assertEquals(0, kaeso.unread, "your own reply reads the conversation")
        assertEquals(1, reloaded.read(alice).conversations.getValue("bramble").unread)
        assertEquals("kuudra?", reloaded.read(bob).conversations.getValue("lumi").messages.single().text)
        assertTrue(Files.readString(file).contains("\"schemaVersion\":1"))
    }

    @Test
    fun markReadClearsTheBadge() = temporary { file ->
        val store = DmHistoryStore(file) { _, _ -> }.also { it.load() }
        store.record(alice, "Bramble", null, LocalDm(false, "a", 1), unread = true)
        store.record(alice, "Bramble", null, LocalDm(false, "b", 2), unread = true)
        assertEquals(2, store.read(alice).conversations.getValue("bramble").unread)
        assertTrue(store.markRead(alice, "BRAMBLE"))
        assertFalse(store.markRead(alice, "Bramble"))
        assertFalse(store.markRead(bob, "Bramble"))
        assertEquals(0, store.read(alice).conversations.getValue("bramble").unread)
    }

    @Test
    fun onlyTheNewestLinesAreKept() = temporary { file ->
        val store = DmHistoryStore(file) { _, _ -> }.also { it.load() }
        repeat(DmHistoryStore.MAX_MESSAGES + 5) { store.record(alice, "Kaeso", null, LocalDm(true, "m$it", it.toLong()), unread = false) }
        val messages = store.read(alice).conversations.getValue("kaeso").messages
        assertEquals(DmHistoryStore.MAX_MESSAGES, messages.size)
        assertEquals("m5", messages.first().text)
    }

    @Test
    fun anotherAccountsDataIsWrittenBackVerbatim() = temporary { file ->
        val foreign = """{"conversations":{"lumi":{"name":"Lumi","messages":[],"futureField":[1,2,3]}},"alsoNew":true}"""
        Files.writeString(file, """{"schemaVersion":1,"accounts":{"$bob":$foreign}}""")
        val store = DmHistoryStore(file) { _, _ -> }.also { it.load() }
        store.record(alice, "Kaeso", null, LocalDm(false, "hi", 1), unread = true)
        store.flush()
        assertTrue(Files.readString(file).contains("\"$bob\":$foreign"), Files.readString(file))
    }

    @Test
    fun aNewerOrUnreadableFileIsBackedUpAndNeverOverwritten() = temporary { file ->
        for ((content, reason) in listOf("""{"schemaVersion":99,"accounts":{}}""" to "newer-v99", "{not json" to "unreadable")) {
            Files.writeString(file, content)
            val reasons = ArrayList<String>()
            val store = DmHistoryStore(file) { _, reason -> reasons += reason }.also { it.load() }
            store.record(alice, "Kaeso", null, LocalDm(false, "hi", 1), unread = true)
            assertFalse(store.hasChanges())
            store.flush()
            assertEquals(listOf(reason), reasons)
            assertEquals(content, Files.readString(file))
        }
    }
}
