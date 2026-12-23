package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinderReaderTest {
    private fun item(id: String, name: String, vararg lore: String) = FinderItem(id, name, lore.toList())
    private val pane = item("black_stained_glass_pane", "")
    private val close = item("barrier", "Close")
    private fun back(target: String) = item("arrow", "Go Back", "To $target")
    private fun menu(target: String, size: Int = 36) = MutableList<FinderItem?>(size) { pane }.apply {
        this[size - 6] = back(target)
        this[size - 5] = close
    }

    private fun head(leader: String, vararg requirements: String, verdict: String = "Click to join!") = item(
        "player_head", "$leader's Party", "Dungeon: The Catacombs", "Floor: Floor VII", "Note: S+", *requirements,
        "", "Members:", "Scout: Archer (0)", "$leader: Berserk (58)", "Empty", "Empty", "Empty", "", verdict,
    )

    private val groupSlots = listOf(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34)
    private fun results(count: Int) = menu("Catacombs Gate", 54).apply {
        groupSlots.forEachIndexed { index, slot -> this[slot] = if (index < count) head("Leader$index") else null }
        if (count == 0) this[22] = item("bedrock", "None", "No groups found that match your", "search!")
        this[45] = item("redstone_block", "Start a New Queue", "Queue up with other players to", "defeat a Dungeon.", "", "Click to queue!")
        this[46] = item("emerald_block", "Refresh", "Refresh the list of active groups", "matching your search.", "", "Click to refresh!")
        this[50] = item("nether_star", "Search Settings", "Change your search settings to find", "groups suited to you!", "",
            "Dungeon: Any", "Floor: Any", "Search Text: None!", "Class Level: 0-50", "Dungeon Level: 0-50",
            "Sort: Recently Created", "", "Left-Click to open!", "Right-Click to reset settings!")
    }

    private fun page(slots: List<FinderItem?>) = assertIs<FinderPage>(FinderReader.read("Party Finder", slots))
    private fun setup(title: String, slots: List<FinderItem?>) = assertIs<FinderSetup>(FinderReader.read(title, slots))

    @Test
    fun eachPageUsesOnlyItsOwnServerDestinationsAndHeadSlots() {
        val first = results(21).apply { this[26] = item("arrow", "Next Page", "Page 2") }
        val second = results(18).apply { this[18] = item("arrow", "Previous Page", "Page 1") }
        for (slots in listOf(first, second, first)) {
            val page = page(slots)
            assertEquals(if (slots === second) 1 else null, page.previous)
            assertEquals(if (slots === second) null else 2, page.next)
            assertEquals(if (slots === second) groupSlots.take(18) else groupSlots, page.groups.map { it.slot })
        }
        assertEquals(FinderSettings("Any", "Any", "0–50", "0–50", "", "Recently Created"), page(first).settings)
        first[18] = item("arrow", "Previous Page", "Page 1")
        assertNull(FinderReader.read("Party Finder", first))
        first[26] = item("arrow", "Next Page", "Page 3")
        assertEquals(3, page(first).next)
        first[26] = item("arrow", "Next Page", "Page 3 of 10")
        assertNull(FinderReader.read("Party Finder", first))
    }

    @Test
    fun emptyResultsNeedTheServerPlaceholderAndStillCarryTheSearch() {
        val slots = results(0)
        slots[50] = slots[50]!!.copy(lore = listOf("Change your search settings to find", "groups suited to you!", "",
            "Dungeon: Master Mode The Catacombs", "Floor: Floor V", "Search Text: test", "Class Level: 5-10",
            "Dungeon Level: 5-19", "Sort: Recently Created", "", "Left-Click to open!", "Right-Click to reset settings!"))
        val page = page(slots)
        assertTrue(page.groups.isEmpty())
        assertEquals(FinderSettings("Master Mode The Catacombs", "Floor V", "5–10", "5–19", "test", "Recently Created"), page.settings)
        slots[10] = head("Leader")
        assertNull(FinderReader.read("Party Finder", slots))
        slots[10] = null
        slots[22] = null
        assertNull(FinderReader.read("Party Finder", slots))
    }

    private val own = item("player_head", "Your Party", "Dungeon: The Catacombs", "Floor: Floor VII",
        "Note: S+ [no dupe]", "Class Level Required: 30", "Dungeon Level Required: 31", "", "Members:",
        "Scout: Healer (30)", "Pine: Archer (32)", "Dusk: Mage (34)", "Oak: Tank (30)", "Empty")

    @Test
    fun yourPartySurvivesEmptyAndPopulatedPagesWithoutBecomingAJoinTarget() {
        val empty = page(results(0).apply { this[53] = own })
        assertTrue(empty.groups.isEmpty())
        val roster = assertIs<FinderRoster>(empty.yourParty)
        assertEquals(listOf("Scout", "Pine", "Dusk", "Oak"), roster.members.map { it.name })
        assertEquals(31, roster.cata)
        assertEquals(30, roster.skill)
        assertEquals("S+ [no dupe]", roster.note)
        assertNull(empty.step(53, 0))

        val slots = results(2).apply { this[53] = own }
        val separate = page(slots)
        assertEquals(roster, separate.yourParty)
        assertEquals(2, separate.groups.size)
        assertTrue(separate.groups.all { it.joinable })
        slots[11] = own.copy(name = "Pine's Party", lore = own.lore + listOf("", "You are in this party!"))
        val listed = page(slots)
        assertEquals(roster, listed.yourParty)
        assertEquals(listOf(10), listed.groups.map { it.slot })
        assertNull(listed.step(11, 0))
        assertTrue(listed.step(10, 0) != null)
        assertNull(listed.step(53, 0))
        slots[53] = pane
        val listingOnly = page(slots)
        assertEquals(roster, listingOnly.yourParty)
        assertNull(listingOnly.step(11, 0))
        slots[10] = slots[11]
        slots[11] = null
        val alone = page(slots)
        assertTrue(alone.groups.isEmpty())
        assertEquals(roster, alone.yourParty)
        assertNull(alone.step(10, 0))
        slots[10] = head("Guide")
        assertNull(page(slots).yourParty)
    }

    @Test
    fun ownListingCountsForServerPaginationButNeverShiftsOtherJoinSlots() {
        val slots = results(21)
        slots[26] = item("arrow", "Next Page", "Page 2")
        slots[10] = own.copy(name = "Pine's Party", lore = own.lore + listOf("", "You are in this party!"))
        slots[53] = own.copy(lore = own.lore.dropLast(1) + "Leaf: Berserk (33)")
        val full = page(slots)
        assertEquals(5, full.yourParty?.members?.size)
        assertEquals(groupSlots.drop(1), full.groups.map { it.slot })
        assertTrue(full.step(26, 0) != null)
        assertNull(full.step(10, 0))
        assertTrue(full.step(11, 0) != null)
        slots[11] = slots[10]
        assertNull(FinderReader.read("Party Finder", slots))
    }

    @Test
    fun onlyACompleteReadOnlyRosterCanReplaceTheBottomRightPane() {
        val slots = results(1)
        slots[53] = own.copy(lore = own.lore.dropLast(1) + "Leaf: Berserk (33)")
        assertEquals(5, page(slots).yourParty?.members?.size)
        for (bad in listOf(
            own.copy(id = "paper"), own.copy(name = "Manage Party"), own.copy(lore = own.lore.dropLast(1)),
            own.copy(lore = own.lore + listOf("", "Click to join!")), own.copy(lore = own.lore + "Click to leave!"),
            own.copy(lore = own.lore.dropLast(5) + List(5) { "Empty" }), head("Guide"),
        )) {
            slots[53] = bad
            assertNull(FinderReader.read("Party Finder", slots))
        }
        slots[53] = pane
        slots[52] = own
        assertNull(FinderReader.read("Party Finder", slots))
    }

    @Test
    fun headOwnsThePartyEvenWhenTheLeaderIsLastAndOverLevelFifty() {
        val slots = results(4)
        slots[10] = head("Guide", "Class Level Required: 30", "Dungeon Level Required: 33")
        slots[11] = head("Helper", "Dungeon Level Required: 33", verdict = "Requires Catacombs Level 33!")
        slots[12] = head("Player", "Class Level Required: 36", verdict = "Requires a Class at Level 36!")
        slots[13] = item("player_head", "Ranger's Party", "Dungeon: Master Mode The Catacombs", "Floor: Floor VI",
            "Note: Click to join!", "no dupes", "Members:", "Ranger: Tank (33)", "Empty", "Empty", "Empty", "Empty",
            "You don't meet the requirement!", "You must complete Master Mode The Catacombs Floor V!")
        val (open, cata, skill, completion) = page(slots).groups
        assertEquals("Guide", open.leader)
        assertEquals(listOf(FinderMember("Scout", DungeonClass.ARCHER, 0), FinderMember("Guide", DungeonClass.BERSERK, 58)), open.roster.members)
        assertEquals(30, open.roster.skill)
        assertEquals(33, open.roster.cata)
        assertTrue(open.joinable)
        assertEquals(0, cata.roster.skill)
        assertEquals("Requires Catacombs Level 33!", cata.reason)
        assertEquals(0, skill.roster.cata)
        assertEquals("Requires a Class at Level 36!", skill.reason)
        assertEquals("Click to join! no dupes", completion.roster.note)
        assertEquals("Master Mode The Catacombs", completion.roster.dungeon)
        assertEquals("Floor VI", completion.roster.floor)
        assertEquals("You don't meet the requirement! You must complete Master Mode The Catacombs Floor V!", completion.reason)
        assertFalse(completion.joinable)
    }

    @Test
    fun mismatchedHeadsPartialRostersAndAmbiguousActionsStayVanilla() {
        val slots = results(2)
        val valid = head("Leader")
        val lines = valid.lore
        for (bad in listOf(
            valid.copy(name = "Somebody's Party"), valid.copy(id = "paper"), valid.copy(lore = lines.dropLast(1)),
            valid.copy(lore = lines + "Requires Catacombs Level 42!"), head("Leader", verdict = "Right-Click to join!"),
            valid.copy(lore = lines.map { it.replace("Berserk", "Unknown") }),
            valid.copy(lore = lines.filterIndexed { i, _ -> i != 7 }),
            valid.copy(lore = lines.map { it.replace("Scout:", "Leader:") }), head("Leader", "Dungeon Level Required: -1"),
        )) {
            slots[10] = bad
            assertNull(FinderReader.read("Party Finder", slots), bad.toString())
        }
        slots[10] = null
        assertNull(FinderReader.read("Party Finder", slots))
    }

    @Test
    fun refusesOtherFindersPlayerInventoryAndChangedServerControls() {
        val slots = results(1)
        for (name in listOf("Catacombs Gate", "Party Finder (1/2)", "Enter your note!", "Group Finder")) {
            assertFalse(FinderReader.accepts(name, 54, null))
            assertNull(FinderReader.read(name, slots))
        }
        assertNull(FinderReader.read("Party Finder", slots + List(36) { null }))
        for ((slot, bad) in listOf(0 to null, 45 to pane, 46 to item("emerald_block", "Refresh", "Click to buy!"),
            48 to back("SkyBlock Menu"), 49 to null, 50 to slots[50]!!.copy(lore = slots[50]!!.lore.dropLast(1)),
            51 to item("book", "Manage Queue"), 26 to item("arrow", "Previous Page", "Page 1"))) {
            assertNull(FinderReader.read("Party Finder", slots.toMutableList().apply { this[slot] = bad }), "slot $slot")
        }
    }

    @Test
    fun `only the expected setup can bind before the full container snapshot`() {
        assertTrue(FinderReader.accepts("Search Settings", 36, FinderKind.SEARCH))
        assertFalse(FinderReader.accepts("Search Settings", 36, null))
        assertFalse(FinderReader.accepts("Search Settings", 36, FinderKind.BUILDER))
        assertFalse(FinderReader.accepts("Search Settings", 54, FinderKind.SEARCH))
        assertTrue(FinderReader.accepts("Select Floor", 54, FinderKind.FLOOR))
        for (size in listOf(36, 54)) {
            val burst = FinderSetupBurst(size)
            for (slot in size - 1 downTo 0) {
                if (slot != 10) assertFalse(burst.received(slot))
            }
            assertFalse(burst.received(size + 10))
            assertFalse(burst.received(-1))
            assertFalse(burst.received(11))
            assertTrue(burst.received(10))
            assertFalse(burst.received(10))
        }
    }

    private fun field(id: String, name: String, vararg values: String) = item(id, name, "", *values, "", "Click to change!")

    @Test
    fun searchCarriesServerSlotNumbersAndNormalizedOptionsInDisplayOrder() {
        val slots = menu("Party Finder").apply {
            this[10] = field("grass_block", "Select Floor", "Currently Selected: Any")
            this[11] = field("orange_stained_glass_pane", "Select Dungeon Type", "Currently Selected: Any")
            this[12] = field("blaze_rod", "Select Class Level", "Currently Selected: 5-10")
            this[14] = field("diamond_sword", "Select Dungeon Level", "Currently Selected: 5-19")
            this[15] = field("oak_sign", "Enter Search", "Current search: None!")
            this[16] = field("paper", "Sort Groups", "Currently Selected: Highest Dungeon Level")
        }
        val search = setup("Search Settings", slots)
        assertEquals(FinderKind.SEARCH, search.kind)
        assertEquals(listOf(11, 10, 15, 12, 14, 16), search.options.map { it.slot })
        assertEquals(listOf("Any", "Any", "", "5–10", "5–19", "Highest Dungeon Level"), search.options.map { it.value })
        slots[15] = field("oak_sign", "Enter Search", "Current search: test")
        assertEquals("test", setup("Search Settings", slots).value(15))
        slots[12] = field("blaze_rod", "Select Class Level", "Currently Selected: 9-5")
        assertNull(FinderReader.read("Search Settings", slots))
    }

    @Test
    fun builderSeparatesNotePunctuationRequirementsAndPublishButton() {
        val slots = menu("Party Finder").apply {
            this[11] = field("player_head", "Select Dungeon Type", "Currently Selected: The Catacombs")
            this[12] = field("player_head", "Select Floor", "Currently Selected: Floor VII")
            this[13] = field("paper", "Set Group Note", "Current Note:", "S+..")
            this[14] = field("nether_star", "Set Class Level Required", "Current Level Required:", "None!")
            this[15] = field("player_head", "Set Dungeon Level Required", "Current Level Required:", "25.")
            this[30] = pane
            this[31] = back("Party Finder")
            this[32] = item("emerald_block", "Confirm Group", "Open up your group so other", "players can start joining!", "", "Click to confirm!")
        }
        val builder = setup("Group Builder", slots)
        assertEquals(FinderKind.BUILDER, builder.kind)
        assertEquals(listOf("The Catacombs", "Floor VII", "S+.", "Any", "25"), builder.options.map { it.value })
        assertEquals(31, builder.back)
        assertEquals(32, builder.confirm)
        slots[14] = field("nether_star", "Set Class Level Required", "Current Level Required:", "21.")
        assertEquals("21", setup("Group Builder", slots).value(14))
        slots[32] = item("emerald_block", "Confirm Group", "You cannot list this group!")
        assertNull(FinderReader.read("Group Builder", slots))
    }

    @Test
    fun bothBoundsMustMatchTheRangeAndBeInOrder() {
        for (type in listOf("Class", "Dungeon")) {
            fun bound(name: String, n: Int) = item("oak_sign", "Enter $name Level", "Allows you to search for groups",
                "with a ${type.lowercase()} level requirement", "between a given range.", "", "Current value: $n", "", "Click to change!")
            val slots = menu("Search Settings").apply { this[11] = bound("Min", 5); this[15] = bound("Max", 19) }
            val title = "$type Level Range"
            val range = setup(title, slots)
            assertEquals(if (type == "Class") FinderKind.CLASS_RANGE else FinderKind.DUNGEON_RANGE, range.kind)
            assertEquals("5", range.value(11))
            assertEquals("19", range.value(15))
            assertEquals(30, range.back)
            assertNull(FinderReader.read(if (type == "Class") "Dungeon Level Range" else "Class Level Range", slots))
            slots[15] = bound("Max", 5)
            assertEquals("5", setup(title, slots).value(15))
            for (bad in listOf(bound("Max", 4), bound("Max", 51), bound("Min", 20), pane)) {
                slots[15] = bad
                assertNull(FinderReader.read(title, slots))
            }
        }
    }

    @Test
    fun choicesRequireKnownCompleteButtonsAndTheCorrectReturnTarget() {
        fun choice(name: String, id: String = "player_head") = item(id, name, "Click to select!")
        val slots = menu("Search Settings").apply {
            this[11] = choice("Any", "orange_stained_glass_pane")
            this[13] = choice("The Catacombs")
            this[15] = choice("Master Mode The Catacombs")
        }
        assertEquals(FinderOption(15, "Master Mode The Catacombs"), setup("Select Type", slots).options.last())
        slots[11] = pane
        assertNull(FinderReader.read("Select Type", slots))
        slots[30] = back("Group Builder")
        assertEquals(listOf(13, 15), setup("Select Type", slots).options.map { it.slot })
        slots[30] = back("Search Settings")
        slots[11] = choice("Recently Created", "clock")
        slots[13] = choice("Highest Dungeon Level", "diamond_sword")
        slots[15] = choice("Largest Group Size")
        assertEquals(FinderKind.SORT, setup("Sort", slots).kind)
        slots[30] = back("Auction House")
        assertNull(FinderReader.read("Sort", slots))
        slots[30] = back("Search Settings")
        slots[13] = pane
        assertNull(FinderReader.read("Sort", slots))

        val floor = menu("Search Settings", 54).apply {
            this[10] = choice("Any", "grass_block")
            this[12] = choice("Entrance")
            val numerals = listOf("I", "II", "III", "IV", "V", "VI", "VII")
            listOf(14, 16, 22, 28, 30, 32, 34).forEachIndexed { index, slot -> this[slot] = choice("Floor ${numerals[index]}") }
        }
        assertEquals(FinderOption(22, "Floor III"), setup("Select Floor", floor).options[4])
        floor[10] = pane
        assertNull(FinderReader.read("Select Floor", floor))
        floor[48] = back("Group Builder")
        assertEquals(FinderOption(12, "Entrance"), setup("Select Floor", floor).options.first())
        floor[16] = choice("Floor VIII")
        assertNull(FinderReader.read("Select Floor", floor))
    }
}
