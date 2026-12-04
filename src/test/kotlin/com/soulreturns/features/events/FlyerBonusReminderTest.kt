package com.soulreturns.features.events

import com.soulreturns.features.events.FlyerBonusReminder.Vote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FlyerBonusReminderTest {
    private val hour = FlyerBonusState.BONUS_MS

    @Test
    fun `only your own bonus line starts the hour`() {
        // Captured 2026-12-04 (chat event text) and 2026-12-03 (guild echo, latest.log).
        assertTrue(FlyerBonusReminder.isBonusLine("§r§aYou got a §r§b+10\uE01A Magic Find §r§abonus for one hour for ripping that flyer down!"))
        assertFalse(FlyerBonusReminder.isBonusLine("GUILD > [MVP+] MisterSoy [Cray]: You got a +10 Magic Find bonus for one hour for ripping that flyer down!"))
        assertFalse(FlyerBonusReminder.isBonusLine("§r§aYou tore down a §r§a§lINNOCENT §r§aflyer!"))
    }

    @Test
    fun `vote comes from the glyph after your name`() {
        val tab = listOf(
            "§r         §r§a§lPlayers §r§f(2)",
            "§r§8[§r§c441§r§8] §r§bzAmaziingCrime §r§f\uE103",
            "§r§8[§r§d340§r§8] §r§6SoulReturns §r§f\uE102§r§7♲",
        )
        assertEquals(Vote.GUILTY, FlyerBonusReminder.voteOf(tab, "SoulReturns"))
        assertEquals(Vote.INNOCENT, FlyerBonusReminder.voteOf(tab, "zAmaziingCrime"))
        assertNull(FlyerBonusReminder.voteOf(tab, "Soul"))
        assertNull(FlyerBonusReminder.voteOf(listOf("§r§8[§r§d340§r§8] §r§6SoulReturns §r§7♲"), "SoulReturns"))
    }

    @Test
    fun `reminds once when the hour is up and a new flyer restarts it`() {
        val s = FlyerBonusState()
        s.onBonus(0L)
        assertFalse(s.poll(hour - 1))
        s.onBonus(30 * 60_000L)
        assertFalse(s.poll(hour))
        assertTrue(s.poll(30 * 60_000L + hour))
        assertFalse(s.pending)
        assertFalse(s.poll(30 * 60_000L + hour + 1))
    }

    @Test
    fun `a bonus that ran out long ago while the game was closed stays quiet`() {
        val s = FlyerBonusState(endsAt = hour)
        assertFalse(s.poll(hour + FlyerBonusState.STALE_MS + 1))
        assertFalse(s.pending)
    }

    @Test
    fun `the trial is over only after a full stretch without flyers in their area`() {
        val s = FlyerBonusState()
        s.onBonus(0L)
        val absent = FlyerBonusState.ABSENT_MS
        // Join: the first scan can come before the flyers load.
        assertFalse(s.onScan(false, 1_000L))
        assertFalse(s.onScan(true, 2_000L))
        assertFalse(s.onScan(false, 3_000L))
        // Walking out of the Village resets the stretch.
        s.leftArea()
        assertFalse(s.onScan(false, 3_000L + absent))
        assertFalse(s.onScan(false, 3_000L + 2 * absent - 1))
        assertTrue(s.pending)
        assertTrue(s.onScan(false, 3_000L + 2 * absent))
        assertFalse(s.pending)
        assertFalse(s.poll(hour))
    }
}
