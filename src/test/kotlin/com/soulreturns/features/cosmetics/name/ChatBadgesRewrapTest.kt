package com.soulreturns.features.cosmetics.name

import java.util.Collections
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [rewrapRuns]: a name's badge changing re-wraps its messages in place, at a cost that does not grow with the history. */
class ChatBadgesRewrapTest {
    private class Message(val id: Int)
    private class Line(val message: Message, val text: String)

    private val history = List(HISTORY) { Message(it) }

    /** Message 0 is the newest, as in the chat; every third message takes two lines. */
    private fun linesOf(message: Message) = if (message.id % 3 == 0) 2 else 1

    private fun lines(): MutableList<Line> {
        val lines = ArrayList<Line>()
        for (m in history) repeat(linesOf(m)) { lines.add(Line(m, "${m.id}.$it")) }
        return lines
    }

    private fun stale(vararg ids: Int): Set<Message> =
        Collections.newSetFromMap(IdentityHashMap<Message, Boolean>()).apply { ids.forEach { add(history[it]) } }

    private fun firstLineOf(lines: List<Line>, id: Int) = lines.indexOfFirst { it.message === history[id] }

    @Test
    fun `a badge change near the bottom of a 16k history wraps only its messages and walks only up to them`() {
        val lines = lines()
        val before = lines.toList()
        val stale = stale(2, 10, 50)
        var parents = 0
        val wrapped = ArrayList<Int>()

        val pos = rewrapRuns(lines, 0, stale, { parents++; it.message }) { m ->
            wrapped.add(m.id)
            List(3) { Line(m, "new ${m.id}.$it") }
        }

        assertEquals(0, pos)
        assertEquals(listOf(2, 10, 50), wrapped)
        assertTrue(parents < 100, "walked $parents lines of ${before.size}")
        val expected = history.flatMap { m -> List(if (m in stale) 3 else linesOf(m)) { m } }
        assertEquals(expected.size, lines.size)
        for (i in lines.indices) assertSame(expected[i], lines[i].message, "line $i")
        val untouched = lines.filter { it.message !in stale }
        val original = before.filter { it.message !in stale }
        assertEquals(original.size, untouched.size)
        for (i in untouched.indices) assertSame(original[i], untouched[i])
    }

    @Test
    fun `a chat scrolled up stays on the same line of the same message`() {
        val lines = lines()
        val anchor = firstLineOf(lines, 7998) + 1
        assertEquals("7998.1", lines[anchor].text)

        val newer = rewrapRuns(lines, anchor, stale(4), { it.message }) { m -> List(3) { Line(m, "new ${m.id}.$it") } }
        assertEquals(anchor + 2, newer)
        assertEquals("7998.1", lines[newer].text)

        val older = rewrapRuns(lines, newer, stale(12000), { it.message }) { m -> listOf(Line(m, "new ${m.id}")) }
        assertEquals(newer, older)

        val itself = rewrapRuns(lines, older, stale(7998), { it.message }) { m -> listOf(Line(m, "new ${m.id}")) }
        assertEquals(firstLineOf(lines, 7998), itself)
        assertEquals("new 7998", lines[itself].text)
    }

    @Test
    fun `a stale message that left the chat changes nothing`() {
        val lines = lines()
        val before = lines.toList()
        val gone = Collections.newSetFromMap(IdentityHashMap<Message, Boolean>()).apply { add(Message(-1)) }
        var wraps = 0

        val pos = rewrapRuns(lines, 5, gone, { it.message }) { wraps++; emptyList() }

        assertEquals(5, pos)
        assertEquals(0, wraps)
        assertEquals(before.size, lines.size)
        for (i in lines.indices) assertSame(before[i], lines[i])
    }

    private companion object {
        const val HISTORY = 16_000
    }
}
