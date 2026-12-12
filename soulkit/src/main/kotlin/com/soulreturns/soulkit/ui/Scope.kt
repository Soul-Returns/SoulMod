package com.soulreturns.soulkit.ui

/**
 * A rebuild boundary (see [KitBuilder.scope]): a column (with [gap] and [align]) whose children come from its own build
 * block. A [KitState] read in that block subscribes this scope instead of the tree, so a write rebuilds only this
 * column: its block runs again, the new children take over identity and retained state by path as in a full rebuild,
 * and layout runs only as far up as the new size reaches.
 */
public class Scope internal constructor(
    gap: Int,
    align: Align,
    internal val block: KitBuilder.() -> Unit,
) : Flex(false, gap, align, Justify.START) {
    internal var reader: StateReader? = null


    override val scopeReader: StateReader? get() = reader

    /** Runs the block into the children (empty), under this scope's reader when a tree builds on this thread. */
    internal fun fill() {
        val t = KitTree.building
        if (t == null || KitTree.buildThread !== Thread.currentThread()) {
            KitBuilder(kids).block()
            return
        }
        val r = reader ?: StateReader(t, this).also { reader = it }
        r.generation++
        val previous = KitTree.reader
        KitTree.reader = r
        try {
            KitBuilder(kids).block()
        } finally {
            KitTree.reader = previous
        }
    }
}
