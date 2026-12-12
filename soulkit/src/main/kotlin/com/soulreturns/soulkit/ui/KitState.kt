package com.soulreturns.soulkit.ui

import java.lang.ref.WeakReference

/**
 * A value a tree's build reads. Reading [value] while a [KitTree] builds subscribes that tree; writing a different value
 * marks every subscribed tree for a rebuild before its next frame. This is the one rebuild mechanism: build code reads
 * state holders, event handlers write them. Data that lives elsewhere (a service, a config) calls [KitTree.invalidate]
 * instead when it changes.
 *
 * Trees are held weakly, so a state in a long-lived object never keeps a closed screen alive. Write from the client
 * thread, or from any thread for a plain value: the rebuild always runs on the client thread.
 */
public class KitState<T>(initial: T) {
    @Volatile private var current: T = initial
    private val readers = ArrayList<WeakReference<KitTree>>(1)

    /** The value. Reading it during a build subscribes the building tree. */
    public var value: T
        get() {
            val tree = KitTree.building
            if (tree != null) subscribe(tree)
            return current
        }
        set(next) {
            if (next == current) return
            current = next
            synchronized(readers) {
                var i = 0
                while (i < readers.size) {
                    val tree = readers[i].get()
                    if (tree == null) readers.removeAt(i) else { tree.invalidate(); i++ }
                }
            }
        }

    /** The value without subscribing (draw code, event handlers). */
    public fun peek(): T = current

    private fun subscribe(tree: KitTree) {
        synchronized(readers) {
            for (i in readers.indices) if (readers[i].get() === tree) return
            readers.add(WeakReference(tree))
        }
    }
}

/** A new [KitState] holding [initial]. */
public fun <T> state(initial: T): KitState<T> = KitState(initial)
