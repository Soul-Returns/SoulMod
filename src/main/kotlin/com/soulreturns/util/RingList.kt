package com.soulreturns.util

/**
 * A list over a circular array: adding or removing at either end is O(1), elsewhere it moves the shorter side.
 * Vanilla's chat keeps its displayed lines newest first in an `ArrayList` and adds every line at index 0, which
 * moves the whole list; with a long chat history ([com.soulreturns.config.GeneralConfig.chatHistory]) a rebuild
 * (window resize, chat settings) would become quadratic. `ChatComponentMixin` swaps this in.
 */
class RingList<E> : AbstractMutableList<E>(), RandomAccess {
    private var items = arrayOfNulls<Any?>(16)
    private var head = 0

    override var size = 0
        private set

    private fun slot(index: Int): Int = (head + index) and (items.size - 1)

    private fun check(index: Int, bound: Int) {
        if (index < 0 || index >= bound) throw IndexOutOfBoundsException("Index $index, size $size")
    }

    @Suppress("UNCHECKED_CAST")
    override fun get(index: Int): E {
        check(index, size)
        return items[slot(index)] as E
    }

    @Suppress("UNCHECKED_CAST")
    override fun set(index: Int, element: E): E {
        check(index, size)
        val s = slot(index)
        val old = items[s]
        items[s] = element
        return old as E
    }

    override fun add(index: Int, element: E) {
        check(index, size + 1)
        if (size == items.size) grow()
        if (index < size - index) {
            head = (head - 1) and (items.size - 1)
            for (i in 0 until index) items[slot(i)] = items[slot(i + 1)]
        } else {
            for (i in size downTo index + 1) items[slot(i)] = items[slot(i - 1)]
        }
        items[slot(index)] = element
        size++
        modCount++
    }

    @Suppress("UNCHECKED_CAST")
    override fun removeAt(index: Int): E {
        check(index, size)
        val old = items[slot(index)]
        if (index < size - 1 - index) {
            for (i in index downTo 1) items[slot(i)] = items[slot(i - 1)]
            items[head] = null
            head = (head + 1) and (items.size - 1)
        } else {
            for (i in index until size - 1) items[slot(i)] = items[slot(i + 1)]
            items[slot(size - 1)] = null
        }
        size--
        modCount++
        return old as E
    }

    override fun clear() {
        if (size == 0) return
        items.fill(null)
        head = 0
        size = 0
        modCount++
    }

    private fun grow() {
        val bigger = arrayOfNulls<Any?>(items.size * 2)
        for (i in 0 until size) bigger[i] = items[slot(i)]
        items = bigger
        head = 0
    }
}
