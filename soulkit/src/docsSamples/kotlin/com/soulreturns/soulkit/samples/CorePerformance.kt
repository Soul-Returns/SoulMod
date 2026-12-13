package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.virtualList
import net.minecraft.network.chat.Component
import org.slf4j.LoggerFactory
import java.util.Locale

// region virtual
fun KitBuilder.auctionList(items: List<String>) {
    column(gap = 6) {
        text("${items.size} auctions")
        // Only the rows in view (plus two above and below) are built, whatever the size of the list.
        virtualList(items.size, estimate = 28, key = { items[it] }) { i ->
            listRow(items[i], sub = "Row $i")
        }.grow()
    }.fixedHeight(300)
}
// endregion

// region smallest
class Totals(private val coins: KitState<Long>, private val names: List<String>) {
    // Wrong: the whole page reads the value, so every change rebuilds the page and the long list in it.
    fun KitBuilder.slow() {
        column {
            text("Coins: ${coins.value}")
            for (n in names) listRow(n)
        }
    }

    // Right: only the label reads it.
    fun KitBuilder.fast() {
        column {
            scope { text("Coins: ${coins.value}") }
            for (n in names) listRow(n)
        }
    }
}
// endregion

// region alloc
/** Draw code runs every frame a node is not replayed: keep it free of allocation. */
class Gauge(private val value: KitState<Float>) : Node() {
    // Format once per change, not once per frame.
    private var shown = ""
    private var shownFor = Float.NaN

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(80, 15)

    override fun dynamic(now: Long): Boolean = value.peek() != shownFor

    override fun drawSelf(d: KitDraw) {
        val v = value.peek()
        if (v != shownFor) {
            shownFor = v
            shown = String.format(Locale.ROOT, "%.1f", v)
        }
        d.text(shown, x.toFloat(), y.toFloat(), Tokens.Type.BODY, d.theme.textBody)
    }
}
// endregion

// region stats
class MeasuredScreen : KitScreen(Component.literal("Measured")) {
    private val rows = state(List(500) { "Row $it" })
    private var ticks = 0

    override fun KitBuilder.build() {
        auctionList(rows.value)
    }

    override fun tick() {
        // stats: the screen's own library time and bytes allocated per frame, over its last frames.
        if (++ticks % 100 != 0 || stats.windowFrames == 0) return
        LOG.info(
            String.format(
                Locale.ROOT, "[MyMod/Frame] avg %.3f ms (max %.3f) · %.0f B/frame · %d/%d frames allocated nothing",
                stats.averageMs, stats.maxMs, stats.averageBytes, stats.zeroAllocFrames, stats.windowFrames,
            ),
        )
    }

    private companion object {
        val LOG = LoggerFactory.getLogger("MyMod")
    }
}
// endregion
