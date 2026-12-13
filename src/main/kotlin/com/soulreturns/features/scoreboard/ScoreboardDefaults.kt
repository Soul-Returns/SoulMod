package com.soulreturns.features.scoreboard

import com.soulreturns.config.ScoreboardEntry

/**
 * Ready-made setups from the mock (`mocks/scoreboard/mock.js`: `FULL` and `ACTS`). Ids of types not
 * built yet are listed anyway: they are skipped until their type lands, then appear in place.
 */
object ScoreboardDefaults {
    private fun of(vararg ids: String): List<ScoreboardEntry> = (listOf("header") + ids + "footer").map { ScoreboardEntry(it) }

    /** Everywhere: the owner's Custom Scoreboard order (the mock's demo custom line left out). */
    fun mainEntries(): List<ScoreboardEntry> =
        of(
            "server", "date", "time", "players", "area", "profile", "visiting", "sep",
            "island", "purse", "motes", "sowdust", "bank", "gems", "heat", "bits",
            "copper", "kernels", "northStars", "soulflow", "cold", "sep",
            "events", "sep", "power", "tunings", "objective", "sep",
            "slayer", "powder", "party", "sep", "extra",
        )

    fun dungeonEntries(): List<ScoreboardEntry> = of("area", "time", "sep", "events", "sep", "party", "sep", "purse", "bits", "extra")

    fun kuudraEntries(): List<ScoreboardEntry> = of("area", "sep", "events", "sep", "party", "sep", "purse", "extra")

    /** A ready-made set of lines the setup screen's "Apply preset" puts in place of a setup's lines (spec `mocks/scoreboard-setup/`). */
    class Preset(val name: String, val ids: List<String>) {
        /** Lines it holds, gaps and the Header/Footer not counted. */
        val lineCount: Int get() = ids.count { it != "sep" && it != "header" && it != "footer" }

        /**
         * [current] with its lines replaced by this preset's: the Header and Footer keep their settings, entries of
         * types this version does not know stay (before the Footer).
         */
        fun applyTo(current: List<ScoreboardEntry>): List<ScoreboardEntry> {
            val header = current.firstOrNull { it.type == "header" } ?: ScoreboardEntry("header")
            val footer = current.firstOrNull { it.type == "footer" } ?: ScoreboardEntry("footer")
            val lines = ids.map { id -> ScoreboardCatalog.type(id)?.newEntry() ?: ScoreboardEntry(id) }
            val unknown = current.filter { ScoreboardCatalog.type(it.type) == null }
            return listOf(header) + lines + unknown + footer
        }
    }

    val presets: List<Preset> =
        listOf(
            Preset("Hypixel-like", listOf("server", "date", "time", "area", "sep", "purse", "bits", "sep", "objective", "sep", "events")),
            Preset("Minimal", listOf("area", "time", "purse", "bits")),
            Preset("Money first", listOf("purse", "bank", "bits", "gems", "sep", "area", "time", "sep", "events")),
            Preset("Everything", mainEntries().map { it.type }.filter { it != "header" && it != "footer" }),
        )
}
