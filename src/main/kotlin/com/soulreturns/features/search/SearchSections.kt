package com.soulreturns.features.search

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal class SearchSections(private val query: KitState<String>) {
    private val open = state(emptySet<String>())
    private val minute = state(0L)
    val position = state<Long?>(null)

    fun reset() { open.value = emptySet() }
    fun refresh() { minute.value = System.currentTimeMillis() / 60_000L }

    fun build(builder: KitBuilder, row: SearchRow, sources: List<SearchSource>): Boolean = with(builder) {
        minute.value
        position.value
        var stale = false
        for (source in sources) {
            val hits = row.hitsIn(source.id)
            if (hits.isEmpty()) continue
            val section = source.section(row.item, row.key, hits)
            stale = stale || section.stale
            val expanded = source.id in open.value
            column(gap = 4) {
                box(Tokens.Radius.CONTROL, Tokens.Surface.TILE, hoverFill = Tokens.Surface.CONTROL, gap = 8) {
                    dot(source.color, false)
                    column(gap = 3) {
                        text(source.label, Tokens.Type.TOOL_TITLE)
                        text(section.places, Tokens.Type.SMALL, wrap = true)
                    }.grow()
                    text(SearchItems.number(hits.sumOf { it.count }), Tokens.Type.TITLE)
                    section.action?.let { action(row, it) }
                    icon(icon(if (expanded) "collapse" else "expand"), 14)
                }.pad(8).label("${source.label}, ${if (expanded) "expanded" else "collapsed"}").onClick {
                    open.value = if (expanded) open.peek() - source.id else open.peek() + source.id
                }
                section.note?.let { text(it, Tokens.Type.SMALL, if (section.noteWarn) Tokens.State.WARN else Tokens.Text.DIM, wrap = true) }
                if (expanded) for (card in section.cards) {
                    column(gap = 4) {
                        row(gap = 6) {
                            chip(card.badge, source.color)
                            text(card.title, Tokens.Type.LABEL, wrap = true).grow()
                            text(SearchItems.number(card.count), Tokens.Type.TOOL_TITLE)
                            card.action?.let { action(row, it) }
                        }
                        flow(gap = 5, rowGap = 2) {
                            if (card.detail.isNotBlank()) text(card.detail, Tokens.Type.DETAIL, wrap = true)
                            if (card.dim.isNotBlank()) text(card.dim, Tokens.Type.SMALL, wrap = true)
                            if (card.warn.isNotBlank()) text(card.warn, Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
                            if (card.trailing.isNotBlank()) text(card.trailing, Tokens.Type.SMALL, if (card.stale) Tokens.State.WARN else Tokens.Text.DIM)
                        }
                    }.pad(8).apply {
                        if (card.tooltip.isNotEmpty()) tooltip {
                            title(card.tooltip.first())
                            for (i in 1 until card.tooltip.size) line(card.tooltip[i])
                        }
                    }
                }
            }.key(source.id)
        }
        stale
    }

    private fun KitBuilder.action(row: SearchRow, action: SectionAction) {
        button(action.label, variant = if (action.accent) ButtonVariant.ACCENT else ButtonVariant.DEFAULT) {
            SearchEverywhere.remember(query.peek(), row.key)
            action.run()
        }.enabled(action.enabled)
    }
}
