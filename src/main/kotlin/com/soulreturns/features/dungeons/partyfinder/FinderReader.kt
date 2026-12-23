package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass

private typealias Contents = List<FinderItem?>

// Setup menus fill every cell in the opening burst. Listings can have holes and temporary loading items.
internal class FinderSetupBurst(private val size: Int) {
    private var missing = (1L shl size) - 1

    fun received(slot: Int): Boolean {
        if (slot !in 0 until size || missing == 0L) return false
        missing = missing and (1L shl slot).inv()
        return missing == 0L
    }
}

internal object FinderReader {
    private const val FINDER = "Party Finder"
    private const val SEARCH = "Search Settings"
    private const val BUILDER = "Group Builder"
    private const val CLASS_RANGE = "Class Level Range"
    private const val DUNGEON_RANGE = "Dungeon Level Range"
    private const val FLOOR = "Select Floor"
    private const val TYPE = "Select Type"
    private const val SORT = "Sort"
    private const val ANY = "Any"
    private const val SELECTED = "Currently Selected: "
    private const val IN_PARTY = "You are in this party!"

    private val dungeons = listOf(ANY, "The Catacombs", "Master Mode The Catacombs")
    private val floors = listOf(ANY, "Entrance", "Floor I", "Floor II", "Floor III", "Floor IV", "Floor V", "Floor VI", "Floor VII")
    private val sorts = listOf("Recently Created", "Highest Dungeon Level", "Largest Group Size")
    private val floorSlots = intArrayOf(10, 12, 14, 16, 22, 28, 30, 32, 34)
    private val pane = FinderItem("black_stained_glass_pane", "", emptyList())
    private val close = FinderItem("barrier", "Close", emptyList())
    private val none = FinderItem("bedrock", "None", listOf("No groups found that match your", "search!"))
    private val queue = FinderItem("redstone_block", "Start a New Queue", listOf(
        "Queue up with other players to", "defeat a Dungeon.", "", "Click to queue!",
    ))
    private val refresh = FinderItem("emerald_block", "Refresh", listOf(
        "Refresh the list of active groups", "matching your search.", "", "Click to refresh!",
    ))
    private val confirm = FinderItem("emerald_block", "Confirm Group", listOf(
        "Open up your group so other", "players can start joining!", "", "Click to confirm!",
    ))
    private val member = Regex("""([A-Za-z0-9_]{1,16}): ([A-Za-z]+) \(([0-9]{1,3})\)""")
    private val blocked = Regex("""Requires (?:Catacombs Level|a Class at Level) [0-9]{1,2}!|You don't meet the requirement! You must complete (?:Master Mode )?The Catacombs (?:Entrance|Floor [IV]+)!""")

    private fun size(title: String) = when (title) {
        FINDER, FLOOR -> 54
        SEARCH, BUILDER, TYPE, SORT, CLASS_RANGE, DUNGEON_RANGE -> 36
        else -> 0
    }

    fun accepts(title: String, count: Int, next: FinderKind?): Boolean {
        if (count == 0 || count != size(title)) return false
        return when (title) {
            FINDER -> next == null
            SEARCH -> next == FinderKind.SEARCH
            BUILDER -> next == FinderKind.BUILDER
            CLASS_RANGE -> next == FinderKind.CLASS_RANGE
            DUNGEON_RANGE -> next == FinderKind.DUNGEON_RANGE
            FLOOR -> next == FinderKind.FLOOR
            TYPE -> next == FinderKind.TYPE
            SORT -> next == FinderKind.SORT
            else -> false
        }
    }

    fun choiceLabels(kind: FinderKind, building: Boolean): List<String> {
        val labels = when {
            kind == FinderKind.FLOOR -> floors
            kind == FinderKind.TYPE -> dungeons
            else -> sorts
        }
        return if (building) labels.subList(1, labels.size) else labels
    }

    fun read(title: String, slots: Contents): FinderMenu? {
        if (slots.isEmpty() || slots.size != size(title)) return null
        if (title == FINDER) return page(slots)
        if (title == BUILDER) return builder(slots)
        val back = slots.size - 6
        if (slots[back + 1] != close) return null
        val building = slots[back].backTo("To Group Builder")
        when (title) {
            SEARCH -> if (!slots[back].backTo("To Party Finder")) return null
            FLOOR, TYPE -> if (!building && !slots[back].backTo("To Search Settings")) return null
            else -> if (!slots[back].backTo("To Search Settings")) return null
        }
        return when (title) {
            SEARCH -> search(slots)
            CLASS_RANGE, DUNGEON_RANGE -> range(slots, title == CLASS_RANGE)
            FLOOR -> choices(slots, FinderKind.FLOOR, back, building)
            TYPE -> choices(slots, FinderKind.TYPE, back, building)
            SORT -> choices(slots, FinderKind.SORT, back, false)
            else -> null
        }
    }

    private fun FinderItem?.isButton(id: String, name: String, action: String) =
        this != null && this.id == id && this.name == name && lore.lastOrNull() == action

    private fun FinderItem?.backTo(target: String) = isButton("arrow", "Go Back", target) && this?.lore?.size == 1

    private fun page(slots: Contents): FinderPage? {
        if (slots[45] != queue || slots[46] != refresh || !slots[48].backTo("To Catacombs Gate") || slots[49] != close) return null
        val settings = summary(slots[50] ?: return null) ?: return null
        val previous = if (slots[18] == pane) null else destination(slots[18], "Previous Page") ?: return null
        val next = if (slots[26] == pane) null else destination(slots[26], "Next Page") ?: return null
        if (next != null && next != (previous ?: 0) + 2) return null

        val empty = slots[22] == none
        val groups = ArrayList<FinderGroup>()
        var yourParty: FinderRoster? = null
        var listedParty: FinderRoster? = null
        var endOfList = empty
        for (slot in slots.indices) {
            if (slot == 18 || slot == 26 || slot == 45 || slot == 46 || slot in 48..50) continue
            val item = slots[slot]
            if (slot == 53 && item != pane) {
                if (item?.id != "player_head" || item.name != "Your Party") return null
                yourParty = roster(item.lore, item.lore.size) ?: return null
            } else if (slot !in 10..34 || slot % 9 !in 1..7) {
                if (item != pane) return null
            } else if (item == null) {
                endOfList = true
            } else if (!(slot == 22 && empty)) {
                if (endOfList) return null
                val group = group(slot, item) ?: return null
                if (group.reason == IN_PARTY) {
                    if (listedParty != null) return null
                    listedParty = group.roster
                } else groups.add(group)
            }
        }
        // The server counts our listing for pagination even though it belongs only in the pinned row.
        val count = groups.size + if (listedParty == null) 0 else 1
        if (count == 0 && (!empty || previous != null)) return null
        if (next != null && count != 21) return null
        return FinderPage(groups, settings, previous, next, yourParty ?: listedParty)
    }

    private fun destination(item: FinderItem?, name: String): Int? {
        if (item == null || item.id != "arrow" || item.name != name) return null
        val line = item.lore.singleOrNull() ?: return null
        val number = line.after("Page ") ?: return null
        return number.toIntOrNull()?.takeIf { it > 0 && number.first() in '1'..'9' }
    }

    private fun summary(item: FinderItem): FinderSettings? {
        val lines = item.lore
        if (!item.isButton("nether_star", SEARCH, "Right-Click to reset settings!") ||
            lines.size != 12 || lines[10] != "Left-Click to open!" || lines[9] != "" || lines[2] != "") return null
        return FinderSettings(
            lines[3].after("Dungeon: ")?.takeIf { it in dungeons } ?: return null,
            lines[4].after("Floor: ")?.takeIf { it in floors } ?: return null,
            lines[6].after("Class Level: ")?.levelRange() ?: return null,
            lines[7].after("Dungeon Level: ")?.levelRange() ?: return null,
            lines[5].after("Search Text: ")?.noneAsEmpty() ?: return null,
            lines[8].after("Sort: ")?.takeIf { it in sorts } ?: return null,
        )
    }

    private fun group(slot: Int, item: FinderItem): FinderGroup? {
        if (item.id != "player_head" || !item.name.endsWith("'s Party")) return null
        val leader = item.name.removeSuffix("'s Party")
        val lines = item.lore
        val membersAt = lines.indexOf("Members:")
        if (membersAt < 0) return null
        var i = membersAt + 1 + 5
        val roster = roster(lines, i) ?: return null
        if (roster.members.none { it.name == leader }) return null
        if (lines.getOrNull(i) == "") i++
        // A note is player text. Only the server verdict after all five seats can enable Join.
        val reason = if (i == lines.lastIndex && lines[i] == "Click to join!" && roster.members.size < 5) null
        else lines.unwrapped(i, lines.size).takeIf { it == IN_PARTY || blocked.matches(it) } ?: return null
        return FinderGroup(slot, leader, roster, reason)
    }

    private fun roster(lines: List<String>, end: Int): FinderRoster? {
        var i = 0
        val dungeon = lines.getOrNull(i++)?.after("Dungeon: ") ?: return null
        val floor = lines.getOrNull(i++)?.after("Floor: ") ?: return null
        if (dungeon == ANY || dungeon !in dungeons || floor == ANY || floor !in floors) return null
        val noteStart = i
        while (i < lines.size && lines[i].isNotEmpty() && lines[i] != "Members:" &&
            !lines[i].startsWith("Class Level Required:") && !lines[i].startsWith("Dungeon Level Required:")) i++
        if (i == noteStart) return null
        val rawNote = lines.unwrapped(noteStart, i)
        val note = if (rawNote == "Note:") "" else rawNote.after("Note: ") ?: return null
        fun requirement(prefix: String): Int? {
            val value = lines.getOrNull(i)?.after(prefix) ?: return 0
            i++
            return value.level()
        }
        val skill = requirement("Class Level Required: ") ?: return null
        val cata = requirement("Dungeon Level Required: ") ?: return null
        if (lines.getOrNull(i) == "") i++
        if (lines.getOrNull(i++) != "Members:" || i + 5 != end || end > lines.size) return null
        val members = ArrayList<FinderMember>(5)
        repeat(5) { seat ->
            val line = lines[i++]
            if (line == "Empty") return@repeat
            if (seat != members.size) return null
            val (name, role, level) = member.matchEntire(line)?.destructured ?: return null
            val cls = DungeonClass.from(role)
            if (cls == DungeonClass.UNKNOWN || members.any { it.name.equals(name, ignoreCase = true) }) return null
            members.add(FinderMember(name, cls, level.toInt()))
        }
        if (members.isEmpty()) return null
        return FinderRoster(dungeon, floor, note.noneAsEmpty(), cata, skill, members)
    }

    private fun List<String>.unwrapped(start: Int, end: Int) =
        if (end == start + 1) this[start] else subList(start, end).joinToString(" ")

    private fun search(slots: Contents): FinderSetup? {
        if (slots.count { it != pane } != 8) return null
        val options = listOf(
            slots.selection(11, "Select Dungeon Type", dungeons) ?: return null,
            slots.selection(10, FLOOR, floors) ?: return null,
            slots.option(15, "oak_sign", "Enter Search", "Current search: ") { it.noneAsEmpty() } ?: return null,
            slots.option(12, "blaze_rod", "Select Class Level", SELECTED) { it.levelRange() } ?: return null,
            slots.option(14, "diamond_sword", "Select Dungeon Level", SELECTED) { it.levelRange() } ?: return null,
            slots.option(16, "paper", "Sort Groups", SELECTED) { it.takeIf { value -> value in sorts } } ?: return null,
        )
        return FinderSetup(FinderKind.SEARCH, options, 30)
    }

    private fun builder(slots: Contents): FinderSetup? {
        if (slots.count { it != pane } != 7 || !slots[31].backTo("To Party Finder") || slots[32] != confirm) return null
        val options = listOf(
            slots.selection(11, "Select Dungeon Type", dungeons, true) ?: return null,
            slots.selection(12, FLOOR, floors, true) ?: return null,
            slots.option(13, "paper", "Set Group Note", "Current Note:") { it.removeSuffix(".").noneAsEmpty() } ?: return null,
            slots.option(14, "nether_star", "Set Class Level Required", "Current Level Required:", ::minimum) ?: return null,
            slots.option(15, "player_head", "Set Dungeon Level Required", "Current Level Required:", ::minimum) ?: return null,
        )
        return FinderSetup(FinderKind.BUILDER, options, 31, 32)
    }

    private fun range(slots: Contents, skill: Boolean): FinderSetup? {
        if (slots.count { it != pane } != 4) return null
        val kind = if (skill) FinderKind.CLASS_RANGE else FinderKind.DUNGEON_RANGE
        val description = if (skill) "with a class level requirement" else "with a dungeon level requirement"
        fun bound(slot: Int, name: String): FinderOption? {
            if (slots[slot]?.lore?.getOrNull(1) != description) return null
            return slots.option(slot, "oak_sign", name, "Current value: ") { it.level()?.toString() }
        }
        val min = bound(11, "Enter Min Level") ?: return null
        val max = bound(15, "Enter Max Level") ?: return null
        if (min.value.toInt() > max.value.toInt()) return null
        return FinderSetup(kind, listOf(min, max), 30)
    }

    private fun Contents.selection(slot: Int, label: String, values: List<String>, building: Boolean = false): FinderOption? {
        val item = this[slot] ?: return null
        return option(slot, item.id, label, SELECTED) { value ->
            value.takeIf { it in values && (!building || it != ANY) && item.id == choiceId(label, value) }
        }
    }

    private inline fun Contents.option(slot: Int, id: String, name: String, key: String, parse: (String) -> String?): FinderOption? {
        val item = this[slot] ?: return null
        val lines = item.lore
        if (!item.isButton(id, name, "Click to change!") || lines.size < 4 || lines[lines.lastIndex - 1] != "") return null
        val value = lines.lastIndex - 2
        val raw = if (key.endsWith(':')) {
            if (value < 2 || lines[value - 2] != "" || lines[value - 1] != key) return null
            lines[value]
        } else {
            if (lines[value - 1] != "") return null
            lines[value].after(key) ?: return null
        }
        return FinderOption(slot, name, parse(raw) ?: return null)
    }

    private fun choices(slots: Contents, kind: FinderKind, back: Int, building: Boolean): FinderSetup? {
        val names = choiceLabels(kind, building)
        val options = ArrayList<FinderOption>(names.size)
        var index = 0
        for (slot in slots.indices) {
            if (slot == back || slot == back + 1 || slots[slot] == pane) continue
            val item = slots[slot] ?: return null
            if (building) {
                if (slot !in 10..(slots.size - 19) || slot % 9 !in 1..7) return null
            } else if (slot != (if (kind == FinderKind.FLOOR) floorSlots.getOrNull(index) else 11 + 2 * index)) return null
            val name = names.getOrNull(index++) ?: return null
            val id = choiceId(if (kind == FinderKind.FLOOR) FLOOR else TYPE, name)
            if (!item.isButton(id, name, "Click to select!") || item.lore.size != 1) return null
            options.add(FinderOption(slot, item.name))
        }
        if (index != names.size) return null
        return FinderSetup(kind, options, back)
    }

    private fun choiceId(label: String, value: String) = when (value) {
        ANY -> if (label == FLOOR) "grass_block" else "orange_stained_glass_pane"
        "Recently Created" -> "clock"
        "Highest Dungeon Level" -> "diamond_sword"
        else -> "player_head"
    }

    private fun String.after(prefix: String) = if (startsWith(prefix)) substring(prefix.length) else null
    private fun String.noneAsEmpty() = if (this == "None!") "" else this
    private fun String.level() = toIntOrNull()?.takeIf { it in 0..50 && length <= 2 && first().isDigit() }
    private fun minimum(raw: String) = if (raw == "None!") ANY else raw.removeSuffix(".").level()?.toString()

    private fun String.levelRange(): String? {
        val min = substringBefore('-').level() ?: return null
        val max = substringAfter('-', "").level() ?: return null
        return if (min <= max) "$min–$max" else null
    }
}
