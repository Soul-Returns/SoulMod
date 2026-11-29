package com.soulreturns.features.scoreboard

import com.soulreturns.features.scoreboard.lines.PowderLine

/**
 * The sidebar's fixed block, found by shape (every capture from 2026-11-15/16 has it, top first):
 *
 * ```
 * 11/15/26 m144BH          date + server id   (+ anything after, e.g. a mineshaft layout)
 *                          blank
 *  Early Summer 11th       SkyBlock date
 *  1:20am ☽                SkyBlock time + day/night/weather icon (none in some places)
 *  <U+E067> Upper Mines    area (location marker; older ⏣), else the line under the clock
 *                          blank
 * Purse: 4,464,676 (+5)    Purse (Piggy: with a piggy bank) + Hypixel's own gain
 * Bits: 1,034              Bits
 * Objective ⬈              Objective heading (often a marker after it), its text on every line under it
 * Buy an Abiphone          up to the next blank or the footer (long ones wrap; some add a progress line)
 *                          blank
 * www.hypixel.net          footer: the last line when it is a host name (alpha.hypixel.net on Alpha,
 *                          mc.dungeonsim.net on DungeonSim)
 * ```
 *
 * Date, SkyBlock date and clock rows are found by their content wherever they are: a sidebar caught
 * mid-update can be shifted or show one of them twice, and every copy is claimed ([dateLines] …).
 * In a dungeon run Hypixel drops the date row to make room. Index -1 = not on the sidebar now. Values
 * are color-stripped; the lines' colors are in the snapshot.
 */
class SidebarFields(
    val dateIndex: Int = -1,
    val date: String? = null,
    val serverId: String? = null,
    val skyblockDateIndex: Int = -1,
    val timeIndex: Int = -1,
    /** `1:20am` as Hypixel shows it. */
    val time: String? = null,
    val areaIndex: Int = -1,
    val purseIndex: Int = -1,
    /** `Purse` or `Piggy`. */
    val purseLabel: String? = null,
    val purse: Double? = null,
    /** Hypixel's own gain, `+5`, while it shows one. */
    val purseGain: String? = null,
    val bitsIndex: Int = -1,
    val bits: Double? = null,
    val bitsGain: String? = null,
    val objectiveIndex: Int = -1,
    /** The objective's text lines (under the heading, up to the next blank). */
    val objectiveLines: List<Int> = emptyList(),
    val footerIndex: Int = -1,
    /** Every row that reads as a date + server id; [dateIndex] is the first. */
    val dateLines: List<Int> = listOfNotNull(dateIndex.takeIf { it >= 0 }),
    val skyblockDateLines: List<Int> = listOfNotNull(skyblockDateIndex.takeIf { it >= 0 }),
    val timeLines: List<Int> = listOfNotNull(timeIndex.takeIf { it >= 0 }),
) {
    /**
     * The block reads as a settled SkyBlock sidebar: the footer and a date row (date or SkyBlock date; a
     * dungeon boss fight keeps only the first) found, and no row twice (a sidebar caught mid-update shows
     * the old and the new copy).
     */
    val settled: Boolean
        get() = footerIndex >= 0 && (dateIndex >= 0 || skyblockDateIndex >= 0) &&
            dateLines.size <= 1 && skyblockDateLines.size <= 1 && timeLines.size <= 1

    /** These fields with [from]'s purse. Its row is not on the sidebar, so [purseIndex] stays -1 and there is no gain. */
    fun withPurseOf(from: SidebarFields) =
        SidebarFields(
            dateIndex, date, serverId, skyblockDateIndex, timeIndex, time, areaIndex,
            -1, from.purseLabel, from.purse, null, bitsIndex, bits, bitsGain,
            objectiveIndex, objectiveLines, footerIndex, dateLines, skyblockDateLines, timeLines,
        )
}

object SidebarParser {
    private val DATE = Regex("(\\d{1,2}/\\d{1,2}/\\d{2,4})\\s+(\\S+).*")
    private val SKYBLOCK_DATE = Regex("(?:Early |Late )?(?:Spring|Summer|Autumn|Winter) \\d{1,2}(?:st|nd|rd|th)")
    private val CLOCK = Regex("(\\d{1,2}:\\d{2}\\s*[ap]m).*", RegexOption.IGNORE_CASE)
    private val PURSE = Regex("(Purse|Piggy): ([\\d,.]+)(?:\\s*\\(\\+([\\d,.]+)\\))?.*")
    private val BITS = Regex("Bits: ([\\d,.]+)(?:\\s*\\(\\+([\\d,.]+)\\))?.*")
    /** The footer: a bare host name (`www.hypixel.net`, `alpha.hypixel.net`, `mc.dungeonsim.net`). */
    private val FOOTER = Regex("(?:[a-z0-9-]+\\.)+[a-z]{2,}", RegexOption.IGNORE_CASE)
    /** `Objective`, `Objective ⬈` (Crimson Isle 2026-11-27), `Objective ⬇`: the word, then any marker. */
    private val OBJECTIVE = Regex("Objective(?:\\s.*)?")

    /** Location markers, newest first (see `SkyblockStateReader.LOCATION_MARKERS`). */
    private val LOCATION_MARKERS = charArrayOf('\uE067', '\u23E3')

    fun parse(lines: List<SourceLine>): SidebarFields {
        val text = lines.map { it.text.trim() }
        var date: String? = null
        var server: String? = null
        var clock: String? = null
        val dates = ArrayList<Int>()
        val sbDates = ArrayList<Int>()
        val times = ArrayList<Int>()
        var area = -1
        var purse = -1
        var purseLabel: String? = null
        var purseValue: Double? = null
        var purseGain: String? = null
        var bits = -1
        var bitsValue: Double? = null
        var bitsGain: String? = null
        var objective = -1
        val objectiveLines = ArrayList<Int>()
        var footer = -1
        for ((i, t) in text.withIndex()) {
            if (t.isEmpty()) continue
            val dateMatch = DATE.matchEntire(t)
            if (dateMatch != null) {
                if (dates.isEmpty()) {
                    date = dateMatch.groupValues[1]
                    server = dateMatch.groupValues[2]
                }
                dates += i
                continue
            }
            if (SKYBLOCK_DATE.matchEntire(t) != null) {
                sbDates += i
                continue
            }
            val clockMatch = CLOCK.matchEntire(t)
            if (clockMatch != null) {
                if (times.isEmpty()) clock = clockMatch.groupValues[1].replace(" ", "")
                times += i
                continue
            }
            if (area < 0 && t.any { it in LOCATION_MARKERS }) {
                area = i
                continue
            }
            if (purse < 0) {
                PURSE.matchEntire(t)?.let { m ->
                    purse = i
                    purseLabel = m.groupValues[1]
                    purseValue = number(m.groupValues[2])
                    purseGain = m.groupValues[3].ifEmpty { null }?.let { "+$it" }
                }
                if (purse == i) continue
            }
            if (bits < 0) {
                BITS.matchEntire(t)?.let { m ->
                    bits = i
                    bitsValue = number(m.groupValues[1])
                    bitsGain = m.groupValues[2].ifEmpty { null }?.let { "+$it" }
                }
                if (bits == i) continue
            }
            if (objective < 0 && OBJECTIVE.matches(t)) {
                objective = i
                var j = i + 1
                while (j < text.size && text[j].isNotEmpty() && !(j == text.lastIndex && FOOTER.matches(text[j]))) objectiveLines += j++
                continue
            }
            if (i == text.lastIndex && FOOTER.matches(t)) footer = i
        }
        val time = times.firstOrNull() ?: -1
        // No marker on the area line (Hypixel changed it once already): the line right under the clock.
        if (area < 0 && time >= 0 && time + 1 < text.size && text[time + 1].isNotEmpty() && time + 1 != purse) area = time + 1
        return SidebarFields(
            dates.firstOrNull() ?: -1, date, server, sbDates.firstOrNull() ?: -1, time, clock, area,
            purse, purseLabel, purseValue, purseGain, bits, bitsValue, bitsGain,
            objective, objectiveLines, footer, dates, sbDates, times,
        )
    }

    /**
     * For a few seconds after a powder gain Hypixel replaces the Purse row with its powder line
     * (`᠅ Gemstone: 245,807`). [now] then keeps the purse of [last], the latest fields that had a Purse row.
     */
    fun keepPurse(now: SidebarFields, last: SidebarFields?, lines: List<SourceLine>): SidebarFields =
        if (now.purse == null && last?.purse != null && lines.any { PowderLine.isOwnLine(it.text) }) now.withPurseOf(last) else now

    /** `4,464,676` -> 4464676.0. */
    fun number(text: String): Double? = text.replace(",", "").toDoubleOrNull()
}
