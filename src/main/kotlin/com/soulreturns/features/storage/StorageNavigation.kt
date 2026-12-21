package com.soulreturns.features.storage

/** A page is not interactive until its full, supported snapshot answers the request. */
internal class StorageNavigation<M : Any>(private val timeoutMs: Long = 5_000) {
    sealed interface Target {
        data class Page(val id: StoragePageId) : Target
        data object Management : Target
    }

    data class Reply(val target: Target, val matched: Boolean)

    var target: Target? = null
        private set
    private var startedAt = 0L
    private var source: M? = null

    fun begin(target: Target, source: M?, now: Long): Boolean {
        if (this.target != null) return false
        this.target = target
        this.source = source
        startedAt = now
        return true
    }

    fun reply(menu: M, page: StoragePageId?): Reply? {
        if (menu === source) return null
        val target = cancel() ?: return null
        val matched = when (target) {
            is Target.Page -> page == target.id
            Target.Management -> page == null
        }
        return Reply(target, matched)
    }

    fun expire(now: Long): Target? = if (now - startedAt >= timeoutMs) cancel() else null

    fun cancel(): Target? = target.also {
        target = null
        source = null
    }
}
