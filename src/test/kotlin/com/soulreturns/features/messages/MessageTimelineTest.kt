package com.soulreturns.features.messages

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.*
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MessageTimelineTest {
    private class ThreadView {
        var timeline: MessageTimeline? = null
        lateinit var list: VirtualList
        val scroll get() = list.state as ScrollState
        private val page = state(emptyList<DmMerge.Item>())
        private val tree = KitTree {
            val items = page.value
            timeline = add(MessageTimeline(items, timeline)) {
                list = virtualList(items.size, estimate = 46, gap = 6, key = { items[it].rowKey }) { i ->
                    gap(h = if (items[i].rowKey % 5 == 0L) 140 else 32)
                }.grow()
            }
        }.apply {
            metrics = object : LayoutContext {
                override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
            }
        }

        fun show(range: IntRange, height: Int = 190) {
            val messages = range.map { id -> DmMessage(id.toLong(), sentAt = Instant.ofEpochSecond(id.toLong()).toString()) }
            page.value = DmMerge.thread(messages, emptyList(), null)
            tree.update(420, height)
        }
    }

    @Test
    fun openingAndAppendingStayOnTheNewestMessageEvenWhenImageHeightsDifferFromEstimates() {
        val view = ThreadView()
        view.show(1..99)
        assertEquals(99, view.list.lastBuilt + 1)
        assertTrue(view.scroll.max > 0)
        assertEquals(view.scroll.max.toFloat(), view.scroll.target)
        view.show(1..100, height = 145)
        val newest = assertNotNull(view.list.builtRow(99))
        assertEquals(view.list.h.toFloat(), newest.y + newest.h - view.list.y - view.scroll.pos.value())
    }

    @Test
    fun aReaderAtTheOldestMessageKeepsTheirPlaceOnAppendAndWhenOlderHistoryArrives() {
        val view = ThreadView()
        view.show(51..100)
        view.scroll.jumpTo(0f)
        view.show(51..101)
        assertTrue(view.timeline!!.atTop)
        view.show(1..101)
        val previousFirst = assertNotNull(view.list.builtRow(50))
        assertEquals(0f, previousFirst.y - view.list.y - view.scroll.pos.value())
    }
}
