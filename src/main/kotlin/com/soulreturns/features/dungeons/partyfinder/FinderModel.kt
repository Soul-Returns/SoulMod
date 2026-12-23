package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass

internal data class FinderItem(val id: String, val name: String, val lore: List<String>)

internal data class FinderMember(val name: String, val role: DungeonClass, val level: Int)

internal data class FinderRoster(
    val dungeon: String,
    val floor: String,
    val note: String,
    val cata: Int,
    val skill: Int,
    val members: List<FinderMember>,
)

internal data class FinderGroup(
    val slot: Int,
    val leader: String,
    val roster: FinderRoster,
    val reason: String? = null,
) {
    val joinable get() = reason == null
}

internal data class FinderSettings(
    val dungeon: String,
    val floor: String,
    val skill: String,
    val cata: String,
    val text: String,
    val sort: String,
)

internal sealed interface FinderMenu

internal data class FinderPage(
    val groups: List<FinderGroup>,
    val settings: FinderSettings,
    val previous: Int? = null,
    val next: Int? = null,
    val yourParty: FinderRoster? = null,
) : FinderMenu

internal enum class FinderKind { SEARCH, BUILDER, CLASS_RANGE, DUNGEON_RANGE, FLOOR, TYPE, SORT }

internal data class FinderOption(val slot: Int, val label: String, val value: String = "")

internal data class FinderSetup(
    val kind: FinderKind,
    val options: List<FinderOption>,
    val back: Int,
    val confirm: Int? = null,
) : FinderMenu {
    fun value(slot: Int) = options.first { it.slot == slot }.value
}

internal enum class FinderField { SEARCH, NOTE, CLASS_REQUIRED, DUNGEON_REQUIRED, CLASS_MIN, CLASS_MAX, DUNGEON_MIN, DUNGEON_MAX }

internal data class FinderPrompt(
    val field: FinderField,
    val value: String,
    val low: Int = 0,
    val high: Int = 50,
    val dungeon: String = "",
    val floor: String = "",
)
