package com.soulreturns.features.profit.dragon.gui

import com.soulreturns.features.profit.dragon.DragonPartition
import com.soulreturns.features.profit.dragon.DragonProfitStats
import com.soulreturns.features.profit.dragon.DragonType
import com.soulreturns.features.profit.dragon.KillSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DragonBreakdownTest {
    private val dragon = DragonType.WISE

    @Test
    fun sameDragonHasSeparateLootAndCostsAcrossSources() {
        val stats = DragonProfitStats(
            summoned = DragonPartition().withKill(dragon, 1).withEye(dragon, 2).withDrop(dragon, "FRAGMENT", 3),
            lootshare = DragonPartition().withKill(dragon, 2).withDrop(dragon, "FRAGMENT", 4),
        )
        fun report(source: KillSource?) = DragonBreakdown(stats, source, eyePrice = 100) { 25 }

        val all = report(null)
        assertEquals(3L, all.kills)
        assertEquals(-25L, all.net)
        assertEquals(listOf(-125L, 100L), all.sections.map { it.net })
        assertEquals(75L, report(KillSource.SUMMONED).sections.single().gross)
        val shared = report(KillSource.LOOTSHARE)
        assertEquals(2L, shared.kills)
        assertEquals(100L, shared.net)
        assertEquals(0L, shared.sections.single().eyeCost)
    }

    @Test
    fun pendingEyesAndKillsWithoutDropsAreNotEmptySections() {
        val stats = DragonProfitStats(
            summoned = DragonPartition().withEye(dragon, 3),
            lootshare = DragonPartition().withKill(DragonType.OLD, 1),
        )
        val report = DragonBreakdown(stats, null, eyePrice = 400) { error("No drops to price") }
        assertEquals(1L, report.kills)
        assertEquals(-1200L, report.net)
        assertEquals(setOf(dragon, DragonType.OLD), report.sections.map { it.type }.toSet())
        assertTrue(report.sections.all { it.drops.isEmpty() })
    }

    @Test
    fun unpricedLootRemainsVisibleAndSortsByStackValueWhenPricesArrive() {
        val stats = DragonProfitStats(
            lootshare = DragonPartition().withDrop(dragon, "FRAGMENT", 5).withDrop(dragon, "PEARL", 30),
        )
        fun report(pearl: Long) = DragonBreakdown(stats, KillSource.LOOTSHARE, eyePrice = 0) {
            if (it == "FRAGMENT") 50 else pearl
        }
        val pending = report(0).sections.single()
        assertEquals(listOf("FRAGMENT", "PEARL"), pending.drops.map { it.id })
        assertEquals(250L, pending.gross)
        val priced = report(10).sections.single()
        assertEquals(listOf("PEARL", "FRAGMENT"), priced.drops.map { it.id })
        assertEquals(550L, priced.gross)
    }
}
