package com.soulreturns.features.waypoints

import kotlin.math.floor

/**
 * Coordinates a party member sends in party chat (rule://waypoints, Party coordinates). Shapes from the owner's
 * logs (53k party lines, 2026-12-04):
 * - `x: -138, y: 4, z: -170`, optionally ` | <label>` (Soul, SkyHanni and Skyblocker shares: `| (Lapis Corpse)`,
 *   `| Minos Inquisitor`, `| +2⚓ Double Hook Chance Hotspot at Crimson Isle`) and a repeat marker ` (2)` / ` (x2)`
 *   that dodges Hypixel's repeated-message filter;
 * - text before it: `[IQ] X Cannon x: -133.41, y: 75, z: -117.69`;
 * - a decimal comma: `[IQ] Square x: -141,58, y: 75, z: -78,84`;
 * - three bare numbers as the whole message: `692 96 660`.
 */
object PartyCoords {
    data class Coord(val sender: String, val x: Double, val y: Double, val z: Double, val label: String?)

    private const val XZ = """(-?\d{1,8}(?:[.,]\d+)?)"""
    private const val Y = """(-?\d{1,3}(?:[.,]\d+)?)"""

    /** `x: N, y: N, z: N` anywhere in the message, not glued to a word before it (`max: 5`). */
    private val XYZ = Regex("""(?<![\w.])[xX]: ?$XZ,? [yY]: ?$Y,? [zZ]: ?$XZ(?!\d)""")

    /** The whole message is three integers. */
    private val BARE = Regex("""^(-?\d{1,8}),? (-?\d{1,3}),? (-?\d{1,8})$""")

    private val REPEAT = Regex("""\s*\(x?\d{1,3}\)$""")

    const val MAX_LABEL = 48

    /** A color-stripped chat line, or null when it is no party line with coordinates in the world's height. */
    fun parse(stripped: String): Coord? {
        val (sender, body) = PartyChatLine.parse(stripped) ?: return null
        val text = body.trim()
        val m = XYZ.find(text)
        val coord =
            if (m != null) {
                val label = label(text.substring(0, m.range.first), text.substring(m.range.last + 1))
                Coord(sender, num(m.groupValues[1]), num(m.groupValues[2]), num(m.groupValues[3]), label)
            } else {
                val b = BARE.matchEntire(text) ?: return null
                Coord(sender, num(b.groupValues[1]), num(b.groupValues[2]), num(b.groupValues[3]), null)
            }
        return coord.takeIf { it.y in -64.0..320.0 }
    }

    private fun num(s: String): Double = s.replace(',', '.').toDouble()

    /**
     * Labels of Mythological Ritual mobs as shares name them (owner's log, 2026-12-04: `Minos Inquisitor`, `Sphinx`,
     * `Manticore`, `King Minos`). Anything with "Minos" counts, so new Minos mobs are covered without a list change.
     */
    private val DIANA = Regex("""\b(minos|sphinx|manticore|minotaur|gaia construct|siamese lynx(es)?|bagheera)\b""", RegexOption.IGNORE_CASE)

    fun isDianaMob(label: String?): Boolean = label != null && DIANA.containsMatchIn(label)

    /** What follows the coordinates (after a `|` or not), else what came before them; without a repeat marker or one pair of parentheses. */
    private fun label(before: String, after: String): String? {
        val rest = REPEAT.replace(after.trim(), "")
        var text = (if (rest.startsWith("|")) rest.substring(1) else rest.ifEmpty { before }).trim()
        if (text.length > 2 && text.startsWith("(") && text.endsWith(")")) text = text.substring(1, text.length - 1).trim()
        if (text.isEmpty()) return null
        return if (text.length > MAX_LABEL) text.take(MAX_LABEL - 1).trimEnd() + "…" else text
    }
}

/** A waypoint from a party member's line: the block the coordinates fall in. */
data class PartyWaypoint(val sender: String, val label: String?, val bx: Int, val by: Int, val bz: Int, val receivedAtMs: Long) {
    /** `Lapis Corpse (Bob)`, or the sender alone for bare coordinates. */
    val title: String get() = if (label != null) "$label ($sender)" else sender

    fun dist2(x: Double, y: Double, z: Double): Double {
        val dx = bx + 0.5 - x
        val dy = by + 0.5 - y
        val dz = bz + 0.5 - z
        return dx * dx + dy * dy + dz * dz
    }
}

/**
 * The party coordinate waypoints (pure; [PartyWaypoints] feeds it). A line for a block within [SAME_SPOT] of one
 * already marked replaces it (the same spot sent again, by anyone); at most [MAX] at once, oldest dropped.
 */
class PartyWaypointList {
    companion object {
        const val SAME_SPOT = 2.0
        const val MAX = 10
    }

    private val list = ArrayList<PartyWaypoint>()

    val all: List<PartyWaypoint> get() = list

    fun clear() = list.clear()

    fun add(c: PartyCoords.Coord, nowMs: Long): PartyWaypoint {
        val w = PartyWaypoint(c.sender, c.label, floor(c.x).toInt(), floor(c.y).toInt(), floor(c.z).toInt(), nowMs)
        list.removeAll { it.dist2(w.bx + 0.5, w.by + 0.5, w.bz + 0.5) <= SAME_SPOT * SAME_SPOT }
        if (list.size >= MAX) list.removeAt(0)
        list += w
        return w
    }

    /** Drops the waypoints within [reach] blocks of the player's feet (their block's center); returns them. */
    fun removeReached(x: Double, y: Double, z: Double, reach: Double): List<PartyWaypoint> = drop { it.dist2(x, y, z) <= reach * reach }

    /** Drops the waypoints older than [lifetimeMs]; returns them. */
    fun expire(nowMs: Long, lifetimeMs: Long): List<PartyWaypoint> = drop { nowMs - it.receivedAtMs >= lifetimeMs }

    private fun drop(gone: (PartyWaypoint) -> Boolean): List<PartyWaypoint> {
        val out = list.filter(gone)
        if (out.isNotEmpty()) list.removeAll(gone)
        return out
    }
}
