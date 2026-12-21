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

    data class Line(
        val change: Change,
        val presetId: String?,
        val command: String?,
        val key: String,
        val oldKey: String = "",
        val enabled: Boolean = true,
        val oldEnabled: Boolean = true,
    )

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
                    their != null && my == null -> lines.add(Line(Change.ADD, preset.id, null, their.key, enabled = their.enabled))
                    their != null && my != null && my != their ->
                        lines.add(Line(Change.CHANGE, preset.id, null, their.key, my.key, their.enabled, my.enabled))
                    their == null && my != null -> lines.add(Line(Change.REMOVE, preset.id, null, my.key, enabled = my.enabled))
                    their != null -> same++
                }
            }
        }
        same += compareCommands(mine, incoming.bindings, lines) { b ->
            lines.add(Line(Change.ADD, null, CommandKeybinds.normalize(b.command), b.key, enabled = b.enabled))
        }
        return Diff(lines, same)
    }

    private fun CommandBinding.normalized(): CommandBinding {
        val name = CommandKeybinds.normalize(command)
        return if (name == command) this else copy(command = name)
    }

    // Consume exact matches first: a later duplicate may already be bound to the incoming key.
    private inline fun compareCommands(
        mine: List<CommandBinding>,
        incoming: List<CommandBinding>,
        differences: MutableList<Line>? = null,
        add: (CommandBinding) -> Unit,
    ): Int {
        val counts = LinkedHashMap<CommandBinding, Int>()
        for (binding in mine) {
            val key = binding.normalized()
            counts[key] = (counts[key] ?: 0) + 1
        }
        val unmatched = incoming.filter { binding ->
            val key = binding.normalized()
            val n = counts[key] ?: return@filter true
            if (n == 1) counts.remove(key) else counts[key] = n - 1
            false
        }
        val remaining = LinkedHashMap<String, ArrayDeque<CommandBinding>>()
        for ((binding, n) in counts) {
            val group = remaining.getOrPut(binding.command) { ArrayDeque() }
            repeat(n) { group.addLast(binding) }
        }
        for (binding in unmatched) {
            val old = remaining[CommandKeybinds.normalize(binding.command)]?.removeFirstOrNull()
            if (old == null) add(binding)
            else differences?.add(Line(Change.CHANGE, null, old.command, binding.key, old.key, binding.enabled, old.enabled))
        }
        if (differences != null) {
            for (group in remaining.values) for (binding in group) {
                differences.add(Line(Change.REMOVE, null, binding.command, binding.key, enabled = binding.enabled))
            }
        }
        return incoming.size - unmatched.size
    }

    /** Keeps existing keys, adding only presets and command occurrences missing from your bindings. */
    fun addToMine(config: SoulConfig, incoming: CommandKeybindShare): SoulConfig {
        val added = ArrayList<CommandBinding>()
        compareCommands(config.commandBindings, incoming.bindings) { added.add(it) }
        val current = config.commandKeybinds
        val presets = incoming.presets?.filter { (id, binding) ->
            binding.key.isNotBlank() && current.presets[id]?.key?.isNotBlank() != true
        }
        return config.copy(
            commandBindings = if (added.isEmpty()) config.commandBindings else config.commandBindings + added,
            commandKeybinds = if (presets.isNullOrEmpty()) current else current.copy(presets = current.presets + presets),
        )
    }

    /** Replaces your commands, and your presets too unless the code is an `SK1:` one (it has none). */
    fun replaceAll(config: SoulConfig, incoming: CommandKeybindShare): SoulConfig {
        val settings = config.commandKeybinds
        val presets = incoming.presets ?: return config.copy(commandBindings = incoming.bindings)
        // Unknown local ids were neither shared nor previewed as removals.
        val unknown = settings.presets.filterKeys { CommandPresets.byId(it) == null }
        val next = if (unknown.isEmpty()) presets else unknown + presets
        return config.copy(commandBindings = incoming.bindings, commandKeybinds = settings.copy(presets = next))
    }

    fun isEmpty(share: CommandKeybindShare): Boolean = share.bindings.isEmpty() && share.presets.isNullOrEmpty()
}
