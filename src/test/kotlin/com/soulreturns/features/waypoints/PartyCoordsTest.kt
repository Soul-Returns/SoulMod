package com.soulreturns.features.waypoints

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartyCoordsTest {
    private fun coord(sender: String, x: Double, y: Double, z: Double, label: String? = null) = PartyCoords.Coord(sender, x, y, z, label)

    @Test
    fun readsTheShapesPartiesSend() {
        assertEquals(coord("Bob", -138.0, 4.0, -170.0, "Vanguard Corpse"), PartyCoords.parse("Party > [MVP+] Bob: x: -138, y: 4, z: -170 | (Vanguard Corpse)"))
        assertEquals(coord("Bob", -161.0, 11.0, -154.0, "Lapis Corpse"), PartyCoords.parse("Party > [MVP+] Bob: x: -161, y: 11, z: -154 | (Lapis Corpse) (x2)"))
        assertEquals(coord("Al", -3.0, 66.0, -63.0), PartyCoords.parse("Party > Al: x: -3, y: 66, z: -63"))
        assertEquals(coord("Al", -651.0, 102.0, 166.0), PartyCoords.parse("Party > Al: x: -651, y: 102, z: 166 "))
        assertEquals(coord("Al", -606.0, 22.0, -275.0), PartyCoords.parse("Party > Al: x: -606, y: 22, z: -275 (x3)"), "repeat marker only")
        assertEquals("Minos Inquisitor", PartyCoords.parse("Party > [VIP] Al: x: 1, y: 70, z: 2 | Minos Inquisitor")?.label)
        assertEquals(coord("Al", 692.0, 96.0, 660.0), PartyCoords.parse("Party > [MVP+] Al: 692 96 660"))
    }

    @Test
    fun takesTextBeforeTheCoordinatesAndDecimalCommas() {
        assertEquals(coord("Bob", -133.41, 75.0, -117.69, "[IQ] X Cannon"), PartyCoords.parse("Party > [MVP++] Bob: [IQ] X Cannon x: -133.41, y: 75, z: -117.69"))
        assertEquals(coord("Bob", -141.58, 75.0, -78.84, "[IQ] Square"), PartyCoords.parse("Party > [MVP+] Bob: [IQ] Square x: -141,58, y: 75, z: -78,84"))
    }

    @Test
    fun sendCoordsLinesReadBackAsWaypoints() {
        assertEquals(coord("Al", -138.0, 4.0, -170.0, "Royal Mines"), PartyCoords.parse("Party > Al: " + SendCoords.line(-138, 4, -170, "Royal Mines")))
        assertEquals("x: 1, y: 70, z: 2", SendCoords.line(1, 70, 2, "  "))
        assertEquals(256, SendCoords.line(1, 70, 2, "a".repeat(400)).length)
    }

    @Test
    fun ironmanEmblemBeforeTheRank() {
        assertEquals("Crime", PartyCoords.parse("Party > ♲ [MVP+] Crime: x: 5, y: 70, z: 6 | Manticore")?.sender)
        assertEquals("Crime", WaypointShareLine.parse("Party > ♲ [MVP+] Crime: x: 5, y: 70, z: 6 | Pangolin")?.sender)
    }

    @Test
    fun ignoresLinesWithoutCoordinates() {
        assertNull(PartyCoords.parse("Party > Al: [Skyblocker] score = 1+2+3"))
        assertNull(PartyCoords.parse("Party > Al: 2 eyes iman"))
        assertNull(PartyCoords.parse("Party > Al: max: 1, y: 70, z: 2"), "x glued to a word")
        assertNull(PartyCoords.parse("Party > Al: x: 1, y: 900, z: 2"), "out of the world")
        assertNull(PartyCoords.parse("Guild > Al: x: 1, y: 70, z: 2"))
        assertNull(PartyCoords.parse("Al: x: 1, y: 70, z: 2"), "public chat")
    }

    @Test
    fun longLabelsAreCut() {
        val label = PartyCoords.parse("Party > Al: x: -455, y: 114, z: -435 | +1⛃ Treasure Chance Hotspot at Crimson Isle and more words")?.label
        assertEquals(PartyCoords.MAX_LABEL, label?.length)
        assertEquals('…', label?.last())
    }

    @Test
    fun theSameSpotSentAgainReplacesIt() {
        val l = PartyWaypointList()
        l.add(coord("Al", 10.0, 70.0, 10.0, "a"), 0)
        l.add(coord("Bob", 11.0, 70.0, 10.0, "b"), 100)
        l.add(coord("Al", 20.0, 70.0, 10.0), 200)
        assertEquals(listOf("Al", "b (Bob)"), l.all.map { it.title }.sorted())
        assertEquals(100, l.all.first { it.sender == "Bob" }.receivedAtMs)
    }

    @Test
    fun goneWhenReachedOrExpired() {
        val l = PartyWaypointList()
        l.add(coord("Al", -140.4, 70.0, 5.0), 0) // block (-141, 70, 5)
        l.add(coord("Al", 50.0, 70.0, 50.0), 1_000)
        assertEquals(0, l.removeReached(-136.5, 70.0, 5.5, 3.0).size, "4 blocks off")
        assertEquals(1, l.removeReached(-138.5, 71.0, 5.5, 3.0).size, "standing 2.1 blocks off")
        assertEquals(0, l.expire(60_999, 60_000).size)
        assertEquals(1, l.expire(61_000, 60_000).size)
        assertEquals(emptyList(), l.all)
    }

    @Test
    fun keepsAtMostTen() {
        val l = PartyWaypointList()
        for (i in 0 until 12) l.add(coord("Al", i * 10.0, 70.0, 0.0), i.toLong())
        assertEquals(PartyWaypointList.MAX, l.all.size)
        assertEquals(20, l.all.first().bx)
    }

    @Test
    fun dianaLabels() {
        for (l in listOf("Minos Inquisitor", "Sphinx", "Manticore", "King Minos")) {
            kotlin.test.assertTrue(PartyCoords.isDianaMob(PartyCoords.parse("Party > [MVP+] Al: x: 1, y: 70, z: 2 | $l")?.label), l)
        }
        kotlin.test.assertFalse(PartyCoords.isDianaMob("Lapis Corpse"))
        kotlin.test.assertFalse(PartyCoords.isDianaMob(null))
    }
}
