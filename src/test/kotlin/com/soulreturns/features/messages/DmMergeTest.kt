package com.soulreturns.features.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DmMergeTest {
    private val self = "a".repeat(32)
    private val crime = "c".repeat(32)

    private fun soul(id: Long, out: Boolean, at: String, text: String = "s$id", readAt: String? = null) =
        DmMessage(id = id, from = if (out) self else crime, to = if (out) crime else self, text = text, sentAt = at, readAt = readAt)

    private fun conv(name: String, uuid: String, lastAt: String, unread: Int = 0) =
        DmConversation(DmPlayer(uuid, name), soul(1, true, lastAt), unread)

    private fun local(name: String, unread: Int = 0, vararg lines: LocalDm) = LocalConversation(name, "", lines.toList(), unread)

    private val nameOf: (DmConversation) -> String = { it.player.name }

    @Test
    fun aThreadIsOneListSortedByTimeWhateverTheSource() {
        val items = DmMerge.thread(
            soul = listOf(soul(1, true, "2026-12-01T10:00:00Z"), soul(2, false, "2026-12-01T10:10:00Z")),
            local = listOf(LocalDm(false, "h-early", DmMerge.epoch("2026-12-01T09:00:00Z")), LocalDm(true, "h-mid", DmMerge.epoch("2026-12-01T10:05:00Z"))),
            self = self,
        )
        assertEquals(listOf("h-early", "s1", "h-mid", "s2"), items.map { it.text })
        assertEquals(listOf(false, true, false, true), items.map { it.soul })
        assertEquals(listOf(false, true, true, false), items.map { it.out })
    }

    @Test
    fun theLockMarkOnlyAppearsWhenBothKindsAreInTheThread() {
        val soulOnly = DmMerge.thread(listOf(soul(1, true, "2026-12-01T10:00:00Z")), emptyList(), self)
        val hypixelOnly = DmMerge.thread(emptyList(), listOf(LocalDm(true, "x", 5)), self)
        val both = DmMerge.thread(listOf(soul(1, true, "2026-12-01T10:00:00Z")), listOf(LocalDm(true, "x", 5)), self)
        assertFalse(DmMerge.mixed(soulOnly))
        assertFalse(DmMerge.mixed(hypixelOnly))
        assertTrue(DmMerge.mixed(both))
    }

    @Test
    fun seenOnlyMarksTheNewestOwnSoulMessage() {
        val items = DmMerge.thread(
            listOf(soul(1, true, "2026-12-01T10:00:00Z", readAt = "2026-12-01T10:01:00Z"), soul(2, true, "2026-12-01T10:02:00Z", readAt = "2026-12-01T10:03:00Z")),
            emptyList(),
            self,
        )
        assertEquals(listOf(false, true), items.map { it.seen })
    }

    @Test
    fun aLocalConversationJoinsTheSoulOneOfTheSameUuidEvenUnderAnotherName() {
        val partners = DmMerge.partners(
            soul = listOf(conv("zAmaziingCrime", crime, "2026-12-01T10:00:00Z", unread = 1)),
            local = listOf(local("OldName", unread = 2, LocalDm(false, "hi", 1))),
            nameOf = nameOf,
            uuidOf = { if (it == "OldName") crime else null },
        )
        assertEquals(1, partners.size)
        val p = partners.single()
        assertEquals("zAmaziingCrime", p.name)
        assertEquals(crime, p.uuid)
        assertEquals(3, p.unread)
        assertTrue(p.soul != null && p.local != null)
    }

    @Test
    fun withoutAUuidTheNamesMatchIgnoringCase() {
        val partners = DmMerge.partners(
            soul = listOf(conv("zAmaziingCrime", crime, "2026-12-01T10:00:00Z")),
            local = listOf(local("zamaziingcrime", 0, LocalDm(true, "w", DmMerge.epoch("2026-12-02T10:00:00Z")))),
            nameOf = nameOf,
            uuidOf = { null },
        )
        assertEquals(1, partners.size)
        assertEquals("n:zamaziingcrime", partners.single().key)
        assertEquals(crime, partners.single().uuid)
    }

    @Test
    fun differentPlayersStaySeparateAndTheNewestComesFirst() {
        val other = "d".repeat(32)
        val partners = DmMerge.partners(
            soul = listOf(conv("Alice", other, "2026-12-01T10:00:00Z")),
            local = listOf(local("Bob", 0, LocalDm(false, "yo", DmMerge.epoch("2026-12-02T10:00:00Z")))),
            nameOf = nameOf,
            uuidOf = { null },
        )
        assertEquals(listOf("Bob", "Alice"), partners.map { it.name })
        assertNull(partners.first().soul)
        assertNull(partners.last().local)
    }

    @Test
    fun theUuidWinsOverANameThatBelongsToSomeoneElse() {
        val other = "d".repeat(32)
        val partners = DmMerge.partners(
            soul = listOf(conv("Alice", other, "2026-12-01T10:00:00Z"), conv("Bob", crime, "2026-12-01T11:00:00Z")),
            local = listOf(local("Alice", 0, LocalDm(true, "w", 1))),
            nameOf = nameOf,
            uuidOf = { crime },
        )
        val bob = partners.single { it.name == "Bob" }
        assertTrue(bob.local != null)
        assertNull(partners.single { it.name == "Alice" }.local)
    }

    @Test
    fun firstContactIsSelectableWithoutChangingAnExistingThread() {
        val inbox = listOf(conv("Alice", crime, "2026-12-01T10:00:00Z", unread = 2))
        fun open(name: String) = DmMerge.partners(inbox, emptyList(), nameOf, { null }, recipient = name)
        val partners = open("New_Player")
        val target = partners.single { it.key == DmMerge.key("New_Player") }
        assertEquals("", DmMerge.preview(target))
        assertEquals(0, target.unread)
        assertEquals(2, partners.single { it.name == "Alice" }.unread)
        assertEquals(crime, open("ALICE").single().uuid)
        assertEquals("Alice", open("not a name").single().name)
    }

    @Test
    fun previewAndSourceAgreeWhenBothChannelsArriveAtTheSameTime() {
        val at = "2026-12-01T10:00:00Z"
        val p = DmMerge.Partner(crime, "Crime", conv("Crime", crime, at), local("Crime", 0, LocalDm(true, "local", DmMerge.epoch(at))))
        assertTrue(p.latestIsSoul)
        assertEquals("s1", DmMerge.preview(p))
        assertEquals(DmMerge.epoch(at), p.lastAt)
    }

    @Test
    fun thePreviewIsTheNewestSide() {
        val p = DmMerge.partners(
            soul = listOf(conv("Crime", crime, "2026-12-01T10:00:00Z")),
            local = listOf(local("Crime", 0, LocalDm(true, "later hypixel line", DmMerge.epoch("2026-12-02T10:00:00Z")))),
            nameOf = nameOf,
            uuidOf = { null },
        ).single()
        assertEquals("later hypixel line", DmMerge.preview(p))
        assertFalse(p.latestIsSoul)
    }
}
