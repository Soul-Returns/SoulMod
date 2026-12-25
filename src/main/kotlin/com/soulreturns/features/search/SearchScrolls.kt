package com.soulreturns.features.search

import com.soulreturns.soulkit.ui.Scroll
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.key

/** KitTree retains mounted scrolls. Remember just their destinations across tab switches and trips to the game. */
internal class SearchScrolls(private val offsets: MutableMap<String, Float> = HashMap()) {
    private val pending = HashMap<String, Scroll>()
    private val mounted = HashMap<String, ScrollState>()

    fun pane(key: String, node: Scroll): Scroll {
        pending[key] = node
        return node.key(key)
    }

    fun beforeFrame() {
        if (pending.isEmpty()) return
        for ((key, pane) in pending) {
            if (pane.tree == null) continue
            val scroll = pane.state as ScrollState
            val previous = mounted.put(key, scroll)
            if (previous !== scroll) (previous?.target ?: offsets[key])?.let { scroll.jumpTo(it) }
        }
        pending.clear()
    }

    fun save() {
        for ((key, scroll) in mounted) offsets[key] = scroll.target
    }

    fun reset(key: String) {
        offsets.remove(key)
        mounted[key]?.jumpTo(0f)
    }
}
