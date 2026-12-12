package com.soulreturns.soulkit.ui

import java.lang.ref.WeakReference

/**
 * A value a tree's build reads. Reading [value] while a [KitTree] builds subscribes the innermost **scope** that is
 * building: a [KitBuilder.scope] block, an overlay's content, or else the whole tree. Writing a different value rebuilds
 * exactly those scopes before the next frame, and nothing outside them (see [KitBuilder.scope]). A state-bound control
 * (`slider(state)`, `textField(state)`, `toggle(state)`, `checkbox(state)`) subscribes only itself: it shows the new
 * value without any rebuild. [select] subscribes to a part of the value: the scope rebuilds only when that part changes.
 * This is the one rebuild mechanism: build code reads state holders, event handlers write them. Data that lives
 * elsewhere (a service, a config) calls [KitTree.invalidate] instead when it changes.
 *
 * **Threads:** write from any thread (a network or event thread included). A write publishes the value safely (the
 * next build on the client thread sees it, or a later one), and the rebuild itself always runs on the client thread,
 * in the frame after the write; nothing of the tree runs on the writer's thread except a [select] transform, which must
 * therefore be a pure function of the value. Writes are atomic one by one; [update] is the atomic read-modify-write. A
 * value whose own insides are mutated from another thread needs its own synchronization: write a new value instead.
 *
 * Readers are held weakly, so a state in a long-lived object never keeps a closed screen alive.
 */
public class KitState<T>(initial: T) {
    @Volatile private var current: T = initial
    private val subs = ArrayList<Sub>(1)

    /** The value. Reading it during a build subscribes the scope that is building. */
    public var value: T
        get() {
            val reader = KitTree.currentReader() ?: return current
            @Suppress("UNCHECKED_CAST")
            return subscribe(reader, null) as T
        }
        set(next) {
            update { next }
        }

    /**
     * The part of the value [part] picks. Read during a build, it subscribes the building scope to that part only: a
     * write rebuilds the scope when [part] of the new value differs (`equals`) from what the build got, so typing into
     * a search field rebuilds a list only when the set of matches changes. [part] runs again on the writer's thread at
     * every write: keep it pure and cheap.
     */
    public fun <R> select(part: (T) -> R): R {
        val reader = KitTree.currentReader() ?: return part(current)
        @Suppress("UNCHECKED_CAST")
        return subscribe(reader, part as (Any?) -> Any?) as R
    }

    /** Replaces the value with [transform] of it, atomically with respect to other writes (any thread). */
    public fun update(transform: (T) -> T) {
        val changed: Boolean
        val next: T
        synchronized(this) {
            val old = current
            next = transform(old)
            changed = next != old
            if (changed) current = next
        }
        if (changed) notifyReaders()
    }

    /** The value without subscribing (draw code, event handlers). */
    public fun peek(): T = current

    private fun notifyReaders() {
        synchronized(subs) {
            val next = current
            var i = 0
            while (i < subs.size) {
                val s = subs[i]
                val reader = s.ref.get()
                if (reader == null || !reader.alive || reader.generation != s.generation) {
                    subs.removeAt(i)
                    continue
                }
                i++
                val part = s.part
                if (part != null) {
                    val v = part(next)
                    if (v == s.last) continue
                    s.last = v
                }
                reader.stateChanged()
            }
        }
    }

    /** Subscribes [reader] (to [part] of the value, or the whole value) and returns what it read. */
    internal fun subscribe(reader: StateReader, part: ((Any?) -> Any?)?): Any? {
        synchronized(subs) {
            // Read under the lock: a write after this point notifies, a write before it is what the build sees.
            val v: Any? = current
            val read = if (part != null) part(v) else v
            var i = 0
            while (i < subs.size) {
                val s = subs[i]
                val r = s.ref.get()
                if (r == null || !r.alive) {
                    subs.removeAt(i)
                    continue
                }
                if (r === reader) {
                    if (s.generation != reader.generation) {
                        // The reader rebuilt since it subscribed: what this build reads replaces the old subscription.
                        s.generation = reader.generation
                        s.part = part
                        s.last = read
                    } else if (part == null || s.part !== part) {
                        // Read twice in one build, as a whole or through two transforms: any change rebuilds it.
                        s.part = null
                    }
                    return read
                }
                i++
            }
            subs.add(Sub(WeakReference(reader), reader.generation, part, read))
            return read
        }
    }

    private class Sub(val ref: WeakReference<StateReader>, var generation: Int, var part: ((Any?) -> Any?)?, var last: Any?)
}

/** A new [KitState] holding [initial]. */
public fun <T> state(initial: T): KitState<T> = KitState(initial)

/**
 * Something that reads states while a tree builds and is refreshed when they change: the tree itself ([owner] null,
 * a full rebuild), a [Scope] or an overlay's content (a rebuild of that part), or a state-bound control (a redraw).
 * [generation] grows with every rebuild of the reader, so subscriptions an older build made lapse.
 */
internal class StateReader(@JvmField val tree: KitTree, @JvmField val owner: Node?) {
    @Volatile
    @JvmField
    var generation: Int = 0

    /** Whether the reader waits in its tree's queue (any thread sets it, the client thread clears it). */
    @Volatile
    @JvmField
    var queued: Boolean = false

    /** Whether the reader is still part of its tree (a replaced scope's subscriptions lapse). */
    val alive: Boolean get() = owner == null || !owner.unmounted

    /** A state it read changed (any thread). */
    fun stateChanged() {
        if (owner == null) tree.invalidate() else tree.enqueue(this)
    }
}
