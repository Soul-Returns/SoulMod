package com.soulreturns.soulkit.ui

import java.lang.ref.WeakReference

/**
 * A value a tree's build reads. Reading [value] while a [KitTree] builds subscribes that tree; writing a different value
 * marks every subscribed tree for a rebuild before its next frame. This is the one rebuild mechanism: build code reads
 * state holders, event handlers write them. Data that lives elsewhere (a service, a config) calls [KitTree.invalidate]
 * instead when it changes.
 *
 * **Threads:** write from any thread (a network or event thread included). A write publishes the value safely (the
 * next build on the client thread sees it, or a later one), and the rebuild itself always runs on the client thread,
 * in the frame after the write; nothing of the tree runs on the writer's thread. Writes are atomic one by one;
 * [update] is the atomic read-modify-write. A value whose own insides are mutated from another thread needs its
 * own synchronization: write a new value instead.
 *
 * Trees are held weakly, so a state in a long-lived object never keeps a closed screen alive.
 */
public class KitState<T>(initial: T) {
    @Volatile private var current: T = initial
    private val readers = ArrayList<WeakReference<KitTree>>(1)

    /** The value. Reading it during a build subscribes the building tree. */
    public var value: T
        get() {
            val tree = KitTree.building
            if (tree != null && KitTree.buildThread === Thread.currentThread()) subscribe(tree)
            return current
        }
        set(next) {
            update { next }
        }

    /** Replaces the value with [transform] of it, atomically with respect to other writes (any thread). */
    public fun update(transform: (T) -> T) {
        val changed: Boolean
        synchronized(this) {
            val old = current
            val next = transform(old)
            changed = next != old
            if (changed) current = next
        }
        if (changed) notifyReaders()
    }

    /** The value without subscribing (draw code, event handlers). */
    public fun peek(): T = current

    private fun notifyReaders() {
        synchronized(readers) {
            var i = 0
            while (i < readers.size) {
                val tree = readers[i].get()
                if (tree == null) readers.removeAt(i) else { tree.invalidate(); i++ }
            }
        }
    }

    private fun subscribe(tree: KitTree) {
        synchronized(readers) {
            for (i in readers.indices) if (readers[i].get() === tree) return
            readers.add(WeakReference(tree))
        }
    }
}

/** A new [KitState] holding [initial]. */
public fun <T> state(initial: T): KitState<T> = KitState(initial)
