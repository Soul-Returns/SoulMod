package com.soulreturns.soulkit.hud.alert

internal class AlertQueue {
    internal class View(val top: Alerts.Alert?, val more: Int) {
        fun opacity(now: Long, reducedMotion: Boolean): Float {
            val alert = top ?: return 0f
            if (alert.until == Long.MAX_VALUE) return 1f
            if (alert.until <= now) return 0f
            if (reducedMotion) return 1f
            return ((alert.until - now).toFloat() / Alerts.FADE_MS).coerceAtMost(1f)
        }
    }

    private class Entry(val alert: Alerts.Alert, val order: Long)

    private val timed = LinkedHashMap<String, Entry>()
    private val persistent = LinkedHashMap<String, Entry>()
    private var order = 0L
    private var cached: View? = null
    private var nextExpiry = Long.MAX_VALUE

    /** Returns true on a fresh appearance, not on a refresh of an alert that's still active. */
    internal fun showTimed(id: String, title: String, subtitle: String?, color: Int, priority: Int, now: Long, durationMs: Long): Boolean {
        val previous = timed[id]?.takeIf { it.alert.until > now }
        timed[id] = Entry(Alerts.Alert(id, title, subtitle, color, priority, previous?.alert?.startedAt ?: now, now + durationMs), previous?.order ?: ++order)
        cached = null
        return previous == null
    }

    /** Returns true on the rising edge; updating live text keeps the original queue position. */
    internal fun showPersistent(id: String, title: String, subtitle: String?, color: Int, priority: Int, now: Long, avoid: Boolean = false): Boolean {
        val previous = persistent[id]
        val old = previous?.alert
        if (old != null && old.title == title && old.subtitle == subtitle && old.color == color && old.priority == priority && old.avoid == avoid) return false
        persistent[id] = Entry(Alerts.Alert(id, title, subtitle, color, priority, old?.startedAt ?: now, Long.MAX_VALUE, avoid), previous?.order ?: ++order)
        cached = null
        return previous == null
    }

    internal fun dismissTimed(id: String) {
        if (timed.remove(id) != null) cached = null
    }

    internal fun dismissPersistent(id: String) {
        if (persistent.remove(id) != null) cached = null
    }

    internal fun expire(now: Long) {
        if (timed.values.removeAll { it.alert.until <= now }) cached = null
    }

    internal fun view(now: Long): View {
        cached?.let { if (now < nextExpiry) return it }
        var winner: Entry? = null
        var count = 0
        var expiry = Long.MAX_VALUE
        for (entry in persistent.values) {
            val first = winner
            if (first == null || compare(entry, first) < 0) winner = entry
            count++
        }
        for (entry in timed.values) {
            val until = entry.alert.until
            if (until <= now) continue
            val first = winner
            if (first == null || compare(entry, first) < 0) winner = entry
            count++
            expiry = minOf(expiry, until)
        }
        nextExpiry = expiry
        return View(winner?.alert, (count - 1).coerceAtLeast(0)).also { cached = it }
    }

    internal fun active(now: Long): List<Alerts.Alert> {
        val entries = ArrayList<Entry>(persistent.size + timed.size)
        entries.addAll(persistent.values)
        timed.values.filterTo(entries) { it.alert.until > now }
        entries.sortWith(::compare)
        return entries.map { it.alert }
    }

    private fun compare(a: Entry, b: Entry): Int {
        val priority = b.alert.priority.compareTo(a.alert.priority)
        return if (priority != 0) priority else b.order.compareTo(a.order)
    }
}
