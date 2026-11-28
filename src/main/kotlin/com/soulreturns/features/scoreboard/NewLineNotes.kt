package com.soulreturns.features.scoreboard

import com.soulreturns.features.scoreboard.lines.NewLinesLine

/**
 * When a "new line from Hypixel" earns the chat note ([Scoreboard]). A line counts only when:
 *  - it is unclaimed on Hypixel's SkyBlock sidebar ([NewLinesLine.unknown]: never a lobby, limbo or
 *    another server);
 *  - every sidebar read it was in had a settled fixed block ([SidebarFields.settled]): a sidebar caught
 *    mid-update (shifted or doubled date/clock rows) breaks every run;
 *  - it stayed, unbroken, through every sidebar read for [stableMs];
 *  - its shape (digits as `#`) was never told before on this install ([Scoreboard] stores the shapes);
 *  - no other note went out within [gapMs].
 * Pure apart from its own state: tests drive it with snapshots and times.
 */
internal class NewLineNotes(private val stableMs: Long = STABLE_MS, private val gapMs: Long = GAP_MS) {
    private var lastSidebar: List<SourceLine>? = null
    private var current: Map<String, SourceLine> = emptyMap()

    /** Shape -> when its current unbroken run began. */
    private val since = HashMap<String, Long>()
    private var lastNoteAt = Long.MIN_VALUE / 2

    /** Whether [next] has anything to do: a new sidebar read, or untold lines still waiting. */
    fun wants(s: ScoreboardSnapshot): Boolean = s.sidebar !== lastSidebar || current.isNotEmpty()

    /** Feed the sources at [nowMs]; the line to tell about now (counted as told), or null. [noted] = shapes told before. */
    fun next(s: ScoreboardSnapshot, nowMs: Long, noted: Collection<String>): SourceLine? {
        if (s.sidebar !== lastSidebar) {
            lastSidebar = s.sidebar
            val unknown = if (s.fields.settled) NewLinesLine.unknown(s).associateBy(::shape) else emptyMap()
            since.keys.retainAll(unknown.keys)
            for (k in unknown.keys) since.putIfAbsent(k, nowMs)
            current = unknown.filterKeys { it !in noted }
        }
        if (current.isEmpty() || nowMs - lastNoteAt < gapMs) return null
        for ((shape, line) in current) {
            val from = since[shape] ?: continue
            if (nowMs - from < stableMs) continue
            lastNoteAt = nowMs
            current = current - shape
            return line
        }
        return null
    }

    /** Not noting now (feature, Hypixel or option off): forget every run; [s]'s sidebar starts the next. */
    fun reset(s: ScoreboardSnapshot) {
        lastSidebar = s.sidebar
        current = emptyMap()
        since.clear()
    }

    companion object {
        /** A line must stay this long, through every sidebar read, before it is told about. */
        const val STABLE_MS = 3_000L

        /** At most one note this often. */
        const val GAP_MS = 60_000L

        private val DIGITS = Regex("\\d+")

        /** What "the same line" means for the note: its text with every number as `#`. */
        fun shape(line: SourceLine): String = line.text.trim().replace(DIGITS, "#")
    }
}
