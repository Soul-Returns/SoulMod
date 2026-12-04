package com.soulreturns.features.dungeons

/**
 * The run's teammates as the sidebar lists them (everyone but yourself), pure: `[M] Luckyking110 11,437` alive with
 * health, `[A] zAmaziingCri DEAD` while a ghost. Names are cut to 12 characters. The sidebar flips to DEAD at once,
 * while the tab list keeps showing the class (live 2026-12-04, F7: tab `(Archer XXXIII)` next to sidebar `DEAD`).
 */
object DungeonSidebar {
    private val MATE = Regex("^\\[([ABHMT])] (\\w{1,16}) (DEAD|[\\d,.]+)")

    data class Mate(val name: String, val cls: DungeonClass, val dead: Boolean) {
        /** Whether this (possibly cut) sidebar name is [full]. */
        fun matches(full: String): Boolean = full.startsWith(name, ignoreCase = true) && (name.length >= 12 || full.length == name.length)
    }

    fun mate(strippedLine: String): Mate? {
        val m = MATE.find(strippedLine.trim()) ?: return null
        val cls = when (m.groupValues[1]) {
            "A" -> DungeonClass.ARCHER
            "B" -> DungeonClass.BERSERK
            "H" -> DungeonClass.HEALER
            "M" -> DungeonClass.MAGE
            else -> DungeonClass.TANK
        }
        return Mate(m.groupValues[2], cls, m.groupValues[3] == "DEAD")
    }
}
