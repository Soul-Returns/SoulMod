package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.PresetBinding
import com.soulreturns.config.SoulConfig

/**
 * A friend's share code against your own bindings: what it would add, change or remove ([diff]), and the two ways to
 * take it, [addToMine] and [replaceAll]. Importing never runs a command.
 */
object KeybindImport {
    enum class Change { ADD, CHANGE, REMOVE }

    /** One difference: a preset ([presetId]) or a command ([command], normalized), their [key] and, changed, your [oldKey]. */
    data class Line(val change: Change, val presetId: String?, val command: String?, val key: String, val oldKey: String = "")

    class Diff(val lines: List<Line>, val unchanged: Int)

    fun diff(mine: List<CommandBinding>, myPresets: Map<String, PresetBinding>, incoming: CommandKeybindShare): Diff {
        val lines = ArrayList<Line>()
        var same = 0
        val theirPresets = incoming.presets
        if (theirPresets != null) {
            for (preset in CommandPresets.all) {
                val my = myPresets[preset.id]?.takeIf { it.key.isNotBlank() }
                val their = theirPresets[preset.id]?.takeIf { it.key.isNotBlank() }
                when {
                    their != null && my == null -> lines.add(Line(Change.ADD, preset.id, null, their.key))
                    their != null && my != null && my.key != their.key -> lines.add(Line(Change.CHANGE, preset.id, null, their.key, my.key))
                    their == null && my != null -> lines.add(Line(Change.REMOVE, preset.id, null, my.key))
                    their != null -> same++
                }
            }
        }
        val myByCommand = LinkedHashMap<String, CommandBinding>()
        for (b in mine) myByCommand.putIfAbsent(CommandKeybinds.normalize(b.command), b)
        val seen = HashSet<String>()
        for (b in incoming.bindings) {
            val command = CommandKeybinds.normalize(b.command)
            if (!seen.add(command)) continue
            val my = myByCommand[command]
            when {
                my == null -> lines.add(Line(Change.ADD, null, command, b.key))
                my.key != b.key -> lines.add(Line(Change.CHANGE, null, command, b.key, my.key))
                else -> same++
            }
        }
        for ((command, b) in myByCommand) if (command !in seen) lines.add(Line(Change.REMOVE, null, command, b.key))
        return Diff(lines, same)
    }

    /** Keeps everything you have and adds what only the code has: presets you have not bound, commands you lack. */
    fun addToMine(config: SoulConfig, incoming: CommandKeybindShare): SoulConfig {
        val have = config.commandBindings.mapTo(HashSet()) { CommandKeybinds.normalize(it.command) }
        val added = incoming.bindings.filter { have.add(CommandKeybinds.normalize(it.command)) }
        val presets = LinkedHashMap(config.commandKeybinds.presets)
        for ((id, binding) in incoming.presets.orEmpty()) {
            if (presets[id]?.key?.isNotBlank() != true) presets[id] = binding
        }
        return config.copy(
            commandBindings = config.commandBindings + added,
            commandKeybinds = config.commandKeybinds.copy(presets = presets),
        )
    }

    /** Replaces your commands, and your presets too unless the code is an `SK1:` one (it has none). */
    fun replaceAll(config: SoulConfig, incoming: CommandKeybindShare): SoulConfig {
        val presets = incoming.presets
        return config.copy(
            commandBindings = incoming.bindings,
            commandKeybinds = if (presets == null) config.commandKeybinds else config.commandKeybinds.copy(presets = presets),
        )
    }

    fun isEmpty(share: CommandKeybindShare): Boolean = share.bindings.isEmpty() && share.presets.isNullOrEmpty()
}
