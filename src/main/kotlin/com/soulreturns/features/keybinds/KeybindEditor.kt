package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.SoulConfig
import com.soulreturns.features.keybinds.CommandKeybinds.Ref

internal enum class BindingGroup(val title: String, val icon: String) {
    ALL("All bindings", "keys"),
    MENUS("Hypixel menus", "chest"),
    SCREENS("Soul screens", "layout"),
    COMMANDS("Your commands", "chat"),
    FEATURES("Soul features", "spark"),
}

internal val CommandPreset.group: BindingGroup
    get() = if (screen == null) BindingGroup.MENUS else BindingGroup.SCREENS

internal class BindingRow(
    val ref: Ref,
    val group: BindingGroup,
    val name: String,
    val detail: String,
    val icon: String,
    val key: String,
    val enabled: Boolean = true,
) {
    companion object {
        val NEW = Ref.Custom(-1)

        fun preset(preset: CommandPreset, config: SoulConfig): BindingRow {
            val binding = config.commandKeybinds.presets[preset.id]
            val icon = when (preset.id) {
                "storage" -> "chest"
                "loadouts" -> "list"
                "stats" -> "book"
                "wardrobe" -> "shield"
                "trades" -> "gem"
                "pets" -> "paw"
                "sacks" -> "box"
                "auction_house" -> "coins"
                "bazaar" -> "chart"
                "craft" -> "grid"
                "soul_gui" -> "move"
                else -> "home"
            }
            return BindingRow(Ref.Preset(preset.id), preset.group, preset.name, "/${preset.command} · ${preset.purpose}",
                icon, binding?.key.orEmpty(), binding?.enabled ?: true)
        }

        fun command(index: Int, binding: CommandBinding): BindingRow {
            val command = CommandKeybinds.normalize(binding.command)
            return BindingRow(Ref.Custom(index), BindingGroup.COMMANDS, if (command.isEmpty()) "New command" else "/$command",
                "Edit command", "chat", binding.key, binding.enabled)
        }
    }
}

/** Group counts follow the search, which also includes matching unbound presets. */
internal class BindingList(config: SoulConfig, query: String, pending: Ref?) {
    val rows = ArrayList<BindingRow>()
    private val counts = IntArray(BindingGroup.entries.size)

    fun count(group: BindingGroup): Int = counts[group.ordinal]

    init {
        val filter = CommandKeybinds.normalize(query)
        fun add(row: BindingRow) {
            if (row.ref != pending) {
                if (filter.isEmpty()) {
                    if (row.ref is Ref.Preset && row.key.isBlank()) return
                } else if (!row.name.contains(filter, ignoreCase = true) && !row.detail.contains(filter, ignoreCase = true)) return
            }
            counts[row.group.ordinal]++
            counts[BindingGroup.ALL.ordinal]++
            rows.add(row)
        }
        for (preset in CommandPresets.all) add(BindingRow.preset(preset, config))
        config.commandBindings.forEachIndexed { index, binding -> add(BindingRow.command(index, binding)) }
        add(BindingRow(Ref.IslandChests, BindingGroup.FEATURES, "Search everywhere",
            "Soul feature · Find items in island chests, storage and sacks.", "search", config.islandChests.searchKey))
        add(BindingRow(Ref.ToggleSprint, BindingGroup.FEATURES, "Toggle sprint",
            "Soul feature · Turn Toggle sprint on or off in game.", "run", config.general.toggleSprintKey))
    }
}

/** Restore only what the edit owned, never the master switch or unrelated feature settings. */
internal class BindingUndo(val message: String, before: SoulConfig, ref: Ref? = null) {
    private val restore: (SoulConfig) -> SoulConfig = when (ref) {
        Ref.IslandChests, Ref.ToggleSprint -> {
            val key = if (ref == Ref.IslandChests) before.islandChests.searchKey else before.general.toggleSprintKey
            { current -> CommandKeybinds.rebind(current, ref, key) }
        }
        else -> {
            val commands = before.commandBindings
            val presets = before.commandKeybinds.presets
            { current -> current.copy(commandBindings = commands, commandKeybinds = current.commandKeybinds.copy(presets = presets)) }
        }
    }

    fun apply(current: SoulConfig): SoulConfig = restore(current)
}
