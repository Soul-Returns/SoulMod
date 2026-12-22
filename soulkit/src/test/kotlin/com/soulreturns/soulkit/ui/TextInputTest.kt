package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The text editing model, text area line breaking, and text and number fields in a tree. Text is 6 px per char. */
class TextInputTest {
    private val clipboard = object : KitClipboard.Access {
        var text = ""

        override fun read(): String = text

        override fun write(text: String) {
            this.text = text
        }
    }
    private var saved: KitClipboard.Access? = null

    @BeforeTest
    fun fakeClipboard() {
        saved = KitClipboard.access
        KitClipboard.access = clipboard
    }

    @AfterTest
    fun restoreClipboard() {
        KitClipboard.access = saved!!
    }

    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun KitTree.type(s: String) {
        for (c in s) char(c.code)
    }

    private fun KitTree.click(x: Float, y: Float, modifiers: Int = 0) {
        pointerDown(x, y, 0, modifiers)
        pointerUp(x, y, 0)
    }

    // ---------------------------------------------------------------- model

    @Test
    fun `typing inserts at the caret and replaces a selection`() {
        val e = KitTextEdit("hello")
        assertEquals(5, e.caret)
        e.moveTo(0)
        e.char('>'.code)
        assertEquals(">hello", e.text)
        e.select(1, 6)
        e.insert("bye")
        assertEquals(">bye", e.text)
        assertEquals(4, e.caret)
        assertFalse(e.hasSelection)
    }

    @Test
    fun `word moves stop at word starts and ends, and shift extends`() {
        val e = KitTextEdit("hello world, foo_bar")
        e.key(Keys.LEFT, Keys.CTRL)
        assertEquals(13, e.caret, "start of foo_bar (underscore is part of a word)")
        e.key(Keys.LEFT, Keys.CTRL)
        assertEquals(6, e.caret, "over the comma and space to world")
        e.key(Keys.LEFT, Keys.CTRL)
        assertEquals(0, e.caret)
        e.key(Keys.RIGHT, Keys.CTRL or Keys.SHIFT)
        assertEquals("hello", e.selectedText)
        e.key(Keys.RIGHT, Keys.CTRL or Keys.SHIFT)
        assertEquals("hello world", e.selectedText)
        e.key(Keys.RIGHT, 0)
        assertEquals(11, e.caret, "plain Right collapses to the selection's end")
        assertFalse(e.hasSelection)
        e.key(Keys.HOME, Keys.SHIFT)
        assertEquals("hello world", e.selectedText)
        e.key(Keys.LEFT, 0)
        assertEquals(0, e.caret, "plain Left collapses to the start")
    }

    @Test
    fun `backspace and delete take a char, with ctrl a word`() {
        val e = KitTextEdit("one two three")
        e.key(Keys.BACKSPACE, Keys.CTRL)
        assertEquals("one two ", e.text)
        e.key(Keys.BACKSPACE, 0)
        assertEquals("one two", e.text)
        e.moveTo(0)
        e.key(Keys.DELETE, Keys.CTRL)
        assertEquals(" two", e.text)
        e.key(Keys.DELETE, 0)
        assertEquals("two", e.text)
        assertTrue(e.key(Keys.BACKSPACE, 0), "an editing key at the start is still taken")
        assertEquals("two", e.text)
    }

    @Test
    fun `clipboard copies, cuts and pastes through KitClipboard`() {
        val e = KitTextEdit("copy me")
        e.key(Keys.A, Keys.CTRL)
        e.key(Keys.A + ('C' - 'A'), Keys.CTRL)
        assertEquals("copy me", clipboard.text)
        e.select(0, 5)
        e.key(Keys.A + ('X' - 'A'), Keys.CTRL)
        assertEquals("me", e.text)
        assertEquals("copy ", clipboard.text)
        clipboard.text = "line one\r\nline two"
        e.moveEnd()
        e.key(Keys.A + ('V' - 'A'), Keys.CTRL)
        assertEquals("meline one line two", e.text, "a single-line paste turns breaks into spaces")
    }

    @Test
    fun `a masked model never copies`() {
        val e = KitTextEdit("secret")
        e.secret = true
        e.selectAll()
        clipboard.text = "before"
        assertFalse(e.copy())
        assertFalse(e.cut())
        assertEquals("before", clipboard.text)
        assertEquals("secret", e.text)
        e.moveTo(3)
        e.key(Keys.LEFT, Keys.CTRL)
        assertEquals(0, e.caret, "word moves jump over the whole masked text")
    }

    @Test
    fun `max length and the allow filter shape what is typed and pasted`() {
        val e = KitTextEdit("", maxLength = 5)
        e.allow = { it in '0'.code..'9'.code }
        e.insert("12a34b567")
        assertEquals("12345", e.text)
        assertFalse(e.char('9'.code), "full")
        e.select(0, 2)
        assertFalse(e.insert("xy"), "all rejected: the selection stays")
        assertEquals("12345", e.text)
        assertTrue(e.hasSelection)
    }

    @Test
    fun `undo takes back typing a word at a time, redo restores`() {
        val e = KitTextEdit()
        for (c in "hello world") e.char(c.code)
        e.key(Keys.A + ('Z' - 'A'), Keys.CTRL)
        assertEquals("hello", e.text)
        e.key(Keys.A + ('Z' - 'A'), Keys.CTRL)
        assertEquals("", e.text)
        e.key(Keys.A + ('Y' - 'A'), Keys.CTRL)
        assertEquals("hello", e.text)
        e.key(Keys.A + ('Z' - 'A'), Keys.CTRL or Keys.SHIFT)
        assertEquals("hello world", e.text)
        e.selectAll()
        e.deleteBackward()
        e.undo()
        assertEquals("hello world", e.text)
        assertEquals("hello world", e.selectedText, "the selection comes back too")
    }

    @Test
    fun `caret never stops inside a surrogate pair`() {
        val face = String(Character.toChars(0x1F600))
        val e = KitTextEdit("a${face}b")
        e.moveTo(2)
        assertEquals(1, e.caret, "inside the pair snaps to its start")
        e.moveRight()
        assertEquals(3, e.caret)
        e.deleteBackward()
        assertEquals("ab", e.text)
        e.char(0x1F600)
        assertEquals("a${face}b", e.text)
    }

    @Test
    fun `double click selects a word`() {
        val e = KitTextEdit("say hello, world")
        e.selectWordAt(6)
        assertEquals("hello", e.selectedText)
        e.selectWordAt(3)
        assertEquals(" ", e.selectedText)
    }

    // ---------------------------------------------------------------- text area lines

    @Test
    fun `text area lines break after spaces, cut long words and keep newlines`() {
        val text = "one two three\nabcdefghijkl"
        val b = EditLines.lines(text, 48) { a, c -> (c - a) * 6f }
        val lines = (0 until b.size / 2).map { text.substring(b[it * 2], b[it * 2 + 1]) }
        assertEquals(listOf("one two ", "three", "abcdefgh", "ijkl"), lines)
        // Every index is on some line: soft breaks join, the newline sits between.
        assertEquals(8, b[2], "the next line starts where the soft one ended")
        assertEquals(listOf(0, 0), EditLines.lines("", 48) { a, c -> (c - a) * 6f }.toList())
    }

    // ---------------------------------------------------------------- fields in a tree

    @Test
    fun `a field takes typing, keeps the caret over rebuilds and places it by click`() {
        val name = state("")
        lateinit var f: TextField
        val t = tree { row { f = textField(name.value, "Name") { name.value = it } } }
        t.update(400, 100)
        t.click(f.x + 20f, f.y + 10f)
        assertTrue(t.focused === f)
        t.type("Soul")
        t.update(400, 100)
        assertEquals("Soul", name.value)
        t.type("Kit")
        t.update(400, 100)
        assertEquals("SoulKit", name.value)
        // Text starts 10 px in; 6 px per char: x = 10 + 4 * 6 is between "Soul" and "Kit".
        t.click(t.focused!!.x + 10f + 24f, f.y + 10f)
        t.type(" ")
        t.update(400, 100)
        assertEquals("Soul Kit", name.value)
        t.key(Keys.END, 0)
        t.click(t.focused!!.x + 10f + 6f, f.y + 10f, Keys.SHIFT)
        val field = t.focused as TextField
        assertEquals(1, field.state.let { (it as TextFieldState).edit.selectionStart })
        assertEquals("oul Kit", (field.state as TextFieldState).edit.selectedText, "shift+click extends from the caret")
    }

    @Test
    fun `a value changed from outside replaces the text, the field's own value does not`() {
        val v = state("abc")
        val t = tree { row { textField(v.value) { v.value = it } } }
        t.update(400, 100)
        val f = t.root!!.children[0] as TextField
        t.click(f.x + 40f, f.y + 10f)
        t.type("d")
        t.update(400, 100)
        val st = t.root!!.children[0].state as TextFieldState
        assertEquals("abcd", st.edit.text)
        v.value = "reset"
        t.update(400, 100)
        assertEquals("reset", st.edit.text)
        assertEquals(5, st.edit.caret)
    }

    @Test
    fun `a validator puts the error under the field and the box keeps its height`() {
        val v = state("")
        lateinit var f: TextField
        val t = tree { column { f = textField(v.value) { v.value = it }.validate { if (it.length < 3) "Too short" else null } } }
        t.update(400, 200)
        assertEquals("Too short", f.currentError())
        val withError = f.h
        assertEquals(TextField.FIELD_H, withError - f.ringInsetBottom)
        t.click(f.x + 20f, f.y + 10f)
        t.type("long")
        t.update(400, 200)
        f = t.root!!.children[0] as TextField
        assertNull(f.currentError())
        assertEquals(TextField.FIELD_H, f.h, "no message, no extra height")
    }

    @Test
    fun `a wrapped error replaces the hint and blocks an invalid submission`() {
        val name = state("")
        lateinit var f: TextField
        var submission: String? = null
        val t = tree {
            formField("Preset name", "Up to 40") {
                textField(name).validate { if (it.isBlank()) "Name this preset to identify it later." else null }
                    .onSubmit { submission = it }.also { f = it }
            }
        }
        t.update(100, 200)
        val invalidHeight = f.h
        assertTrue(f.narration().contains("Preset name, text field, empty, Name this preset"))
        t.moveFocus(1)
        assertTrue(t.key(Keys.ENTER, 0))
        assertNull(submission)
        t.type("Mining")
        t.update(100, 200)
        assertTrue(f.h < invalidHeight)
        assertEquals("Preset name, text field, Mining, Up to 40", f.narration())
        t.key(Keys.ENTER, 0)
        assertEquals("Mining", submission)
    }

    @Test
    fun `keyboard reveal never exposes a password in narration or clipboard`() {
        lateinit var pass: TextField
        val t = tree {
            column {
                pass = passwordField("mining", "Passphrase") {}
                passwordField("1234", "PIN") {}.also { it.revealable = false }
                passwordField("disabled", "Disabled") {}.enabled(false)
            }
        }
        t.update(400, 200)
        t.moveFocus(1)
        t.key(Keys.TAB, 0)
        assertEquals("Show password, button", t.focused?.narration())
        t.key(Keys.SPACE, 0)
        assertEquals("Hide password, button", t.focused?.narration())
        t.key(Keys.TAB, Keys.SHIFT)
        assertTrue(t.focused === pass)
        assertEquals("Passphrase, password field, 6 characters", pass.narration())
        clipboard.text = "before"
        t.key(Keys.A, Keys.CTRL)
        t.key(Keys.A + ('C' - 'A'), Keys.CTRL)
        t.key(Keys.A + ('X' - 'A'), Keys.CTRL)
        assertEquals("before", clipboard.text)
        assertEquals("mining", (pass.state as TextFieldState).edit.text)
        t.key(Keys.TAB, 0)
        t.key(Keys.TAB, 0)
        assertEquals("PIN, password field, 4 characters", t.focused?.narration())
        t.key(Keys.TAB, 0)
        assertTrue(t.focused === pass, "PIN and disabled fields have no reveal stop")
    }

    @Test
    fun `a text area moves by line with up and down and inserts newlines`() {
        val v = state("aaaa bbbb cccc")
        lateinit var a: TextField
        // 60 px wide box: 40 px of text after the 10 px paddings, so "aaaa " / "bbbb " / "cccc".
        val t = tree { row { a = textArea(v.value) { v.value = it }.fixedWidth(60) } }
        t.update(400, 200)
        t.click(a.x + 10f + 12f, a.y + 8f)
        val st = a.state as TextFieldState
        assertEquals(2, st.edit.caret)
        t.key(Keys.DOWN, 0)
        assertEquals(7, st.edit.caret, "same x on the next line")
        t.key(Keys.DOWN, 0)
        assertEquals(12, st.edit.caret)
        t.key(Keys.UP, Keys.SHIFT)
        assertEquals("bbcc", st.edit.selectedText.replace(" ", ""))
        t.key(Keys.END, 0)
        t.key(Keys.ENTER, 0)
        t.update(400, 200)
        assertTrue(v.value.contains('\n'))
    }

    @Test
    fun `a live field keeps an invalid draft on enter and restores the last accepted edit on escape`() {
        val n = state(5.0)
        var submitted: String? = null
        lateinit var f: NumberField
        val t = tree {
            row {
                f = numberField(n.value, min = 0.0, max = 10.0, step = 1.0) { n.value = it }
                    .onSubmit { submitted = it }
            }
        }
        t.update(400, 100)
        t.click(f.x + 20f, f.y + 10f)
        t.key(Keys.UP, 0)
        t.keyUp(Keys.UP)
        t.update(400, 100)
        assertEquals(6.0, n.value)
        t.key(Keys.UP, Keys.SHIFT)
        t.keyUp(Keys.UP)
        t.update(400, 100)
        assertEquals(10.0, n.value, "ten steps, clamped at the max")
        t.key(Keys.A, Keys.CTRL)
        t.type("42")
        t.update(400, 100)
        f = t.root!!.children[0] as NumberField
        assertEquals(4.0, n.value, "the last valid value; 42 is out of range and not reported")
        assertEquals("42", (f.state as TextFieldState).edit.text, "the echo of 4 does not undo the typing")
        assertEquals("At most 10", f.currentError())
        t.key(Keys.ENTER, 0)
        t.update(400, 100)
        assertNull(submitted)
        assertEquals("42", (f.state as TextFieldState).edit.text)
        assertEquals(4.0, n.value)
        assertTrue(t.key(Keys.ESCAPE, 0))
        assertNull(f.currentError())
        assertEquals("4", (f.state as TextFieldState).edit.text)
        t.key(Keys.A, Keys.CTRL)
        t.type("x")
        assertEquals("4", (f.state as TextFieldState).edit.text, "letters are filtered")
        t.key(Keys.ENTER, 0)
        assertEquals("4", submitted)
    }

    @Test
    fun `integer drafts keep invalid pastes through blur and pass Escape to the dialog`() {
        val draft = state("9")
        val submitted = mutableListOf<String>()
        val t = tree { gap() }
        t.update(400, 300)
        t.dialog("Set an amount", actions = listOf(DialogAction("Cancel", DialogRole.CANCEL))) {
            integerField(draft, 0, 10).onSubmit { submitted.add(it) }.also { it.externalError = true }
        }
        t.update(400, 300)
        val field = t.focused as NumberField
        t.key(Keys.A, Keys.CTRL)
        clipboard.text = "1.0"
        t.key(Keys.A + ('V' - 'A'), Keys.CTRL)
        t.key(Keys.ENTER, 0)
        t.key(Keys.TAB, 0)
        t.update(400, 300)
        assertEquals("1.0", draft.value)
        assertNotNull(field.currentError())
        assertEquals(field.fieldHeight, field.h)
        assertTrue(submitted.isEmpty())
        draft.value = "9"
        t.update(400, 300)
        t.key(Keys.TAB, Keys.SHIFT)
        t.key(Keys.UP, 0)
        t.keyUp(Keys.UP)
        t.key(Keys.ENTER, 0)
        assertEquals(listOf("10"), submitted)
        t.key(Keys.A, Keys.CTRL)
        t.type("99")
        t.key(Keys.ESCAPE, 0)
        assertFalse(t.hasOverlay)
        assertEquals("99", draft.value)
    }

    @Test
    fun `a click on the length counter is not a request to clear`() {
        val note = state("Keep")
        lateinit var field: TextField
        val t = tree { field = textField(note).maxLength(50).also { it.showLength = true } }
        t.update(300, 30)
        val end = field.x + field.w - TextField.PAD_X
        t.click(end - 30f, 15f)
        assertEquals("Keep", note.value)
        t.click(end - 8f, 15f)
        assertEquals("", note.value)
        assertTrue(t.focused === field)
    }

    @Test
    fun `a number field keeps half-typed numbers`() {
        val n = state(1.0)
        val t = tree { row { numberField(n.value, step = 0.5, decimals = 1) { n.value = it } } }
        t.update(400, 100)
        val f = t.root!!.children[0] as NumberField
        t.click(f.x + 20f, f.y + 10f)
        t.key(Keys.A, Keys.CTRL)
        t.type("2.")
        t.update(400, 100)
        assertEquals(2.0, n.value)
        val st = t.root!!.children[0].state as TextFieldState
        assertEquals("2.", st.edit.text, "the rebuild with 2.0 keeps what is being typed")
        t.type("5")
        t.update(400, 100)
        assertEquals(2.5, n.value)
    }

    @Test
    fun `exact drafts do not move the slider until committed and slider keys clear a rejected edit`() {
        val scale = state(125.0)
        val changes = mutableListOf<Double>()
        val t = tree { steppedField(scale, 75.0, 225.0, 25.0, "Scale", "%") { changes.add(it) } }
        t.update(240, 180)
        t.key(Keys.TAB, 0)
        val field = t.focused as NumberField
        val edit = (field.state as TextFieldState).edit
        t.key(Keys.A, Keys.CTRL)
        t.type("750")
        assertEquals(125.0, scale.value, "the valid prefix 75 must not be applied")
        assertNull(field.currentError())
        t.key(Keys.TAB, 0)
        t.update(240, 180)
        val slider = t.focused as Slider
        assertEquals("750", edit.text)
        assertNotNull(field.currentError())
        assertEquals(125.0, slider.value)
        assertTrue(changes.isEmpty())
        t.key(Keys.RIGHT, 0)
        t.update(240, 180)
        assertEquals("150", edit.text)
        t.key(Keys.TAB, Keys.SHIFT)
        assertNull((t.focused as NumberField).currentError())
        t.key(Keys.A, Keys.CTRL)
        t.type("+200")
        assertEquals(150.0, slider.value)
        t.key(Keys.TAB, 0)
        assertEquals(200.0, slider.value)
        assertEquals("200", edit.text)
        assertEquals(listOf(150.0, 200.0), changes)
    }

    @Test
    fun `escape restores an uncommitted number before closing the containing dialog`() {
        val scale = state(125.0)
        val t = tree { gap(w = 1, h = 1) }
        t.update(320, 220)
        t.open(KitOverlay("edit", modal = true) { steppedField(scale, 75.0, 225.0, 25.0, "Scale", "%") })
        t.update(320, 220)
        val field = t.focused as NumberField
        t.key(Keys.A, Keys.CTRL)
        t.type("150")
        t.key(Keys.ESCAPE, 0)
        assertEquals("125", (field.state as TextFieldState).edit.text)
        assertEquals(125.0, scale.value)
        assertEquals("edit", t.openOverlays.single().key)
        t.key(Keys.ESCAPE, 0)
        assertTrue(t.openOverlays.isEmpty())
    }

    @Test
    fun `a narrow field keeps a rejected paste until the inline restore action is clicked`() {
        val scale = state(125.0)
        val t = tree { steppedField(scale, 75.0, 225.0, 25.0, "Scale", "%") }
        t.update(84, 220)
        t.key(Keys.TAB, 0)
        val field = t.focused as NumberField
        t.key(Keys.A, Keys.CTRL)
        clipboard.text = "1.50"
        t.key(Keys.A + ('V' - 'A'), Keys.CTRL)
        t.key(Keys.TAB, 0)
        t.update(84, 220)
        val slider = t.focused as Slider
        val edit = (field.state as TextFieldState).edit
        assertEquals("1.50", edit.text, "dropping the decimal point would silently accept 150")
        assertNotNull(field.currentError())
        assertEquals(125.0, slider.value)
        val action = field.children.single()
        assertTrue(action.narration()!!.contains("125%"))
        assertTrue(action.x >= field.x && action.x + action.w <= field.x + field.w)
        assertTrue(action.y >= field.y + field.fieldHeight && action.y + action.h <= slider.y)
        t.click(action.x + action.w / 2f, action.y + action.h / 2f)
        t.update(84, 220)
        assertTrue(t.focused === field)
        assertEquals("125", edit.text)
        assertNull(field.currentError())
        assertTrue(field.children.isEmpty())
        assertEquals(125.0, scale.value)
    }

    @Test
    fun `an off-grid draft never rounds into a stop and stepping uses the last applied decimal`() {
        val value = state(0.25)
        val t = tree { steppedField(value, 0.05, 0.52, 0.05, "Time", "s") }
        t.update(232, 180)
        t.key(Keys.TAB, 0)
        val field = t.focused as NumberField
        val edit = (field.state as TextFieldState).edit
        t.key(Keys.A, Keys.CTRL)
        t.type("0.301")
        t.key(Keys.ENTER, 0)
        assertNotNull(field.currentError())
        assertEquals(0.25, value.value)
        assertEquals("0.301", edit.text)
        t.key(Keys.UP, 0)
        t.keyUp(Keys.UP)
        t.update(232, 180)
        assertEquals("0.30", edit.text)
        assertEquals(0.3, value.value)
        t.key(Keys.UP, Keys.SHIFT)
        t.keyUp(Keys.UP)
        assertEquals(0.52, value.value)
        t.key(Keys.DOWN, 0)
        t.keyUp(Keys.DOWN)
        assertEquals(0.50, value.value, "step back from a partial final interval")
        t.key(Keys.A, Keys.CTRL)
        t.type(".45")
        t.key(Keys.ENTER, 0)
        assertEquals("0.45", edit.text)
        assertEquals(0.45, value.value)
        t.key(Keys.A, Keys.CTRL)
        t.type(".40")
        t.key(Keys.ESCAPE, 0)
        assertEquals("0.45", edit.text)
        assertEquals(0.45, value.value)
    }

    @Test
    fun `stepper hit targets adapt to a narrow column without stepping on a unit click`() {
        val value = state(125.0)
        val t = tree { steppedField(value, 75.0, 225.0, 25.0, "Scale", "%") }
        t.update(232, 180)
        t.key(Keys.TAB, 0)
        val f = t.focused as NumberField
        val right = f.x + f.w - TextField.PAD_X
        t.click(right - 60f, f.y + 15f)
        assertEquals(125.0, value.value)
        t.click(right - 40f, f.y + 15f)
        assertEquals(100.0, value.value)
        t.click(right - 12f, f.y + 15f, Keys.SHIFT)
        assertEquals(225.0, value.value)
        t.update(84, 220)
        val compact = t.focused as NumberField
        assertTrue(compact.x + compact.w <= 84)
        val cx = compact.x + compact.w - TextField.PAD_X - 4f
        t.click(cx, compact.y + 23f)
        assertEquals(200.0, value.value)
        t.click(cx, compact.y + 6f)
        assertEquals(225.0, value.value)
    }

    @Test
    fun `numbers parse strictly and format with Locale ROOT`() {
        assertEquals(12.0, KitNumber.parse(" 12 "))
        assertEquals(-3.5, KitNumber.parse("-3.5"))
        assertEquals(2.0, KitNumber.parse("+2"))
        assertEquals(0.5, KitNumber.parse(".5"))
        for (bad in listOf("", "-", ".", "1e3", "1.2.3", "abc", "1,5", "NaN")) assertNull(KitNumber.parse(bad), bad)
        assertEquals("0.00", KitNumber.format(-0.0001, 2))
        assertEquals("1.5", KitNumber.format(1.5, 1))
        assertEquals("3", KitNumber.format(2.5, 0))
        assertEquals(0.3, KitNumber.step(0.2, 0.1, 0.0, 1.0, 1))
        assertEquals(1.0, KitNumber.step(0.95, 0.1, 0.0, 1.0, 2))
        assertEquals(-2.0, KitNumber.clamp(-2.4, -10.0, 10.0, 0))
        assertEquals("Enter a number", KitNumber.problem(" ", 0.0, 1.0, 0))
        assertEquals("Not a number", KitNumber.problem("-", 0.0, 1.0, 0))
        assertEquals("At least 0.5", KitNumber.problem("0.1", 0.5, 1.0, 1))
        assertNotNull(KitNumber.problem("2", 0.0, 1.0, 0))
        assertNull(KitNumber.problem("1", 0.0, 1.0, 0))
    }
}
