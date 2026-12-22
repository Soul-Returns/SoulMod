package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass

internal fun gateClass(item: FinderItem?): DungeonClass? {
    if (item?.id != "nether_star" || item.name != "Dungeon Classes") return null
    val line = item.lore.firstOrNull { it.startsWith("Currently Selected: ") } ?: return null
    return DungeonClass.from(line.substringAfter(": "))
}

internal fun profileClass(profile: String?): DungeonClass =
    DungeonClass.entries.firstOrNull { it.displayName.equals(profile, ignoreCase = true) } ?: DungeonClass.UNKNOWN

internal const val FINDER_TIMEOUT = 5_000L

internal class FinderStep(
    val next: FinderKind? = null,
    val origin: FinderSetup? = null,
    val selected: String? = null,
    val prompt: FinderPrompt? = null,
    val preview: List<String> = emptyList(),
    val toBrowser: Boolean = false,
)

internal fun FinderMenu.step(slot: Int, button: Int, parent: FinderSetup? = null): FinderStep? {
    if (button != 0) return if (this is FinderPage && slot == 50 && button == 1) FinderStep() else null
    if (this is FinderPage) return when (slot) {
        45 -> FinderStep(FinderKind.BUILDER)
        50 -> FinderStep(FinderKind.SEARCH, preview = with(settings) { listOf(dungeon, floor, text, skill, cata, sort) })
        46, 48 -> FinderStep()
        18 -> if (previous != null) FinderStep() else null
        26 -> if (next != null) FinderStep() else null
        else -> if (groups.any { it.slot == slot && it.joinable }) FinderStep() else null
    }
    this as FinderSetup
    if (slot == confirm) return FinderStep()
    if (slot != back && options.none { it.slot == slot }) return null
    val range = kind == FinderKind.CLASS_RANGE || kind == FinderKind.DUNGEON_RANGE
    if (kind == FinderKind.FLOOR || kind == FinderKind.TYPE || kind == FinderKind.SORT || (range && slot == back)) {
        if (parent == null) return if (range) FinderStep(FinderKind.SEARCH) else null
        val changed = when {
            kind == FinderKind.TYPE -> 0
            kind == FinderKind.FLOOR -> 1
            kind == FinderKind.CLASS_RANGE -> 3
            kind == FinderKind.DUNGEON_RANGE -> 4
            else -> 5
        }
        val selection = if (range) "${value(11)}–${value(15)}" else options.firstOrNull { it.slot == slot }?.label
        return FinderStep(parent.kind, preview = parent.options.mapIndexed { i, field ->
            if (i == changed && selection != null) selection else field.value
        })
    }
    if (slot == back) return FinderStep(toBrowser = true)
    val current = value(slot)
    fun choose(next: FinderKind): FinderStep {
        val values = if (next == FinderKind.CLASS_RANGE || next == FinderKind.DUNGEON_RANGE) current.split('–')
        else FinderReader.choiceLabels(next, kind == FinderKind.BUILDER)
        return FinderStep(next, this, current, preview = values)
    }
    fun edit(prompt: FinderPrompt) = FinderStep(origin = this, prompt = prompt)
    if (kind == FinderKind.SEARCH) return when (slot) {
        10 -> choose(FinderKind.FLOOR)
        11 -> choose(FinderKind.TYPE)
        12 -> choose(FinderKind.CLASS_RANGE)
        14 -> choose(FinderKind.DUNGEON_RANGE)
        15 -> edit(FinderPrompt(FinderField.SEARCH, current))
        16 -> choose(FinderKind.SORT)
        else -> null
    }
    if (kind == FinderKind.BUILDER) return when (slot) {
        11 -> choose(FinderKind.TYPE)
        12 -> choose(FinderKind.FLOOR)
        13 -> edit(FinderPrompt(FinderField.NOTE, current, dungeon = value(11), floor = value(12)))
        14, 15 -> edit(FinderPrompt(if (slot == 14) FinderField.CLASS_REQUIRED else FinderField.DUNGEON_REQUIRED,
            if (current == "Any") "0" else current))
        else -> null
    }
    if (!range || (slot != 11 && slot != 15)) return null
    val field = if (kind == FinderKind.CLASS_RANGE) {
        if (slot == 11) FinderField.CLASS_MIN else FinderField.CLASS_MAX
    } else if (slot == 11) FinderField.DUNGEON_MIN else FinderField.DUNGEON_MAX
    return edit(FinderPrompt(field, current, value(11).toIntOrNull() ?: return null, value(15).toIntOrNull() ?: return null))
}

/** A press authorizes only the very next matching server transition, never another click. */
internal class FinderNavigation {
    var step: FinderStep? = null
        private set
    private var expires = 0L
    private var signPosition: Long? = null
    var serverClosed = false
        private set
    val busy get() = step != null
    val awaitingSign get() = step?.prompt?.let { it.field != FinderField.NOTE } == true

    fun begin(next: FinderStep, now: Long): Boolean {
        if (busy) return false
        step = next
        expires = now + FINDER_TIMEOUT
        serverClosed = false
        signPosition = null
        return true
    }

    fun expire(now: Long): Boolean {
        if (!busy || now < expires) return false
        step = null
        return true
    }

    fun serverClose(now: Long): Boolean {
        if (serverClosed || expire(now)) return false
        val next = step ?: return false
        if (next.prompt?.field != FinderField.NOTE && next.next != FinderKind.BUILDER) return false
        serverClosed = true
        return true
    }

    private fun take(now: Long): FinderStep? {
        if (expire(now)) return null
        return step.also { step = null }
    }

    fun menu(now: Long, noteAnvil: Boolean): FinderStep? {
        val next = take(now) ?: return null
        if (noteAnvil) return next.takeIf { serverClosed && it.prompt?.field == FinderField.NOTE }
        return next.takeIf { it.prompt == null }
    }

    fun signData(position: Long) {
        if (awaitingSign) signPosition = position
    }

    fun sign(now: Long, frontPosition: Long?, lines: List<String>): FinderPrompt? {
        val prompt = take(now)?.prompt ?: return null
        if (frontPosition == null || frontPosition != signPosition || lines.size != 4 ||
            lines[0].isNotEmpty() || lines[1] != "^^^^^^^^^^^^^^^") return null
        val matches = when {
            prompt.field == FinderField.SEARCH -> lines[2] == "Enter your" && lines[3] == "search!"
            prompt.field == FinderField.CLASS_REQUIRED || prompt.field == FinderField.DUNGEON_REQUIRED ->
                lines[2] == "Enter level" && lines[3] == "requirement!"
            prompt.field == FinderField.CLASS_MIN || prompt.field == FinderField.DUNGEON_MIN ->
                lines[2] == "Enter" && lines[3] == "min level!"
            prompt.field == FinderField.CLASS_MAX || prompt.field == FinderField.DUNGEON_MAX ->
                lines[2] == "Enter" && lines[3] == "max level!"
            else -> false
        }
        return prompt.takeIf { matches }
    }
}
