package com.soulreturns.features.messages

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.VirtualList

/** Keep the newest message in view unless the reader has scrolled back. Older pages arrive above that reader. */
internal class MessageTimeline(
    private val items: List<DmMerge.Item>,
    previous: MessageTimeline?,
) : Flex(false) {
    private val list get() = children.single() as VirtualList
    private val scroll get() = list.state as ScrollState
    val atTop get() = tree != null && scroll.pos.value() < 4f

    // Snapshot before the virtual list remounts and replaces its height index with the new page's.
    private var follow = previous == null || previous.tree == null || previous.atEnd()
    private var prepended = if (follow || previous == null || previous.items.first().rowKey == items.first().rowKey) 0
        else items.indexOfFirst { it.rowKey == previous.items.first().rowKey }.coerceAtLeast(0)

    private fun atEnd() = scroll.target >= scroll.max - 2

    override fun layoutContent(ctx: LayoutContext) {
        val s = scroll
        val bottom = follow || (list.h > 0 && atEnd())
        val old = s.target
        super.layoutContent(ctx)
        if (bottom) {
            // Measuring the last window replaces estimates, so its bottom can move once more.
            if (s.target != s.max.toFloat()) {
                s.jumpTo(s.max.toFloat())
                list.sync(checkNotNull(tree), ctx, Motion.now())
                s.jumpTo(s.max.toFloat())
            }
        } else if (prepended > 0) {
            s.jumpTo(old + list.rowTop(prepended))
        }
        if (s.content < contentH) placeChild(list, contentX, contentY + contentH - s.content, contentW, s.content, ctx)
        prepended = 0
        follow = false
    }
}
