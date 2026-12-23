package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.soulkit.ui.TableSort
import com.soulreturns.soulkit.ui.state

internal class FinderResults {
    val query = state("")
    val joinable = state(false)
    val sort = state<TableSort?>(null)
    val leader = state<String?>(null)
    private var initial = true

    fun clearSelection() {
        initial = false
        leader.value = null
    }

    fun clearFilters() {
        query.value = ""
        joinable.value = false
    }

    fun bind(page: FinderPage) {
        if (initial) {
            if (page.yourParty != null) return clearSelection()
            val first = page.groups.firstOrNull() ?: return
            leader.value = first.leader
            initial = false
            return
        }
        // A local filter can temporarily hide the selection. A departed party must not come back selected.
        val name = leader.peek() ?: return
        if (page.groups.none { it.leader == name }) leader.value = null
    }

    fun rows(page: FinderPage): List<FinderGroup> {
        val only = joinable.value
        val order = sort.value
        return query.select { input ->
            val q = input.trim()
            val source = page.groups
            if (q.isEmpty() && !only && order == null) return@select source
            val rows = source.filterTo(ArrayList(source.size)) { it.matches(q, only) }
            if (order != null) {
                val by = when (order.column) {
                    0 -> BY_LEADER
                    2 -> BY_CATA
                    3 -> BY_CLASS
                    5 -> BY_SIZE
                    else -> return@select rows
                }
                rows.sortWith(if (order.ascending) by else by.reversed())
            }
            rows
        }
    }

    fun current(page: FinderPage): FinderGroup? {
        val name = leader.value ?: return null
        val group = page.groups.firstOrNull { it.leader == name } ?: return null
        val only = joinable.value
        return query.select { group.takeIf { g -> g.matches(it.trim(), only) } }
    }

    fun hasResults(page: FinderPage): Boolean {
        val only = joinable.value
        return query.select { input ->
            val q = input.trim()
            page.groups.any { it.matches(q, only) }
        }
    }

    private fun FinderGroup.matches(q: String, only: Boolean): Boolean {
        if (only && !this.joinable) return false
        if (q.isEmpty() || roster.note.contains(q, ignoreCase = true)) return true
        if (' ' !in q) return roster.members.any {
            it.name.contains(q, ignoreCase = true) || it.role.displayName.contains(q, ignoreCase = true) ||
                (q.first().isDigit() && it.level.toString().contains(q))
        }
        return buildString {
            append(roster.note)
            for (m in roster.members) append(' ').append(m.name).append(' ').append(m.role.displayName).append(' ').append(m.level)
        }.contains(q, ignoreCase = true)
    }

    private companion object {
        val BY_LEADER = compareBy(String.CASE_INSENSITIVE_ORDER, FinderGroup::leader)
        val BY_CATA = compareBy<FinderGroup> { it.roster.cata }
        val BY_CLASS = compareBy<FinderGroup> { it.roster.skill }
        val BY_SIZE = compareBy<FinderGroup> { it.roster.members.size }
    }
}

internal val FinderPage.number: Int get() = previous?.plus(1) ?: next?.minus(1) ?: 1

internal fun FinderGroup.hasClass(role: DungeonClass?): Boolean =
    role != null && role != DungeonClass.UNKNOWN && roster.members.any { it.role == role }
