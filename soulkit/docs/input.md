# Input and the version seam

SoulKit handles the pointer and the keyboard itself, in the same way on every Minecraft version it supports. This page
describes the model components and your own nodes see, and how SoulKit hides the input differences between Minecraft
26.2 and 26.3+.

## Pointer

- **Hover**: every frame the tree finds the nodes under the pointer that react to hover (`hoverable`: a node with a
  click action or a tooltip, plus components that ask for it) and moves their `state.hover` tween.
- **Press**: a button press goes to the **deepest pressable node** under the pointer (`pressable`, by default "has a
  click action and is enabled"; `wantsPress(px, py)` can narrow it to a part). That node gets `pointerDown`; returning
  true from it takes a drag, so `pointerDrag` and `pointerUp` follow it even outside its box.
- **Click**: when the button comes up over the node that took the press, its `onClick` runs (`activate()`), unless it
  took a drag.
- **Right click** (or Shift+F10 on the focused node) opens a node's context menu ([Overlays](overlays.md)).
- **Wheel**: goes to the deepest node under the pointer that takes it (`scroll(dx, dy)` returns true), a scroll area
  for example. With Shift held a vertical wheel scrolls sideways (tables).
- An open **modal** overlay blocks hover and presses below it; a click outside a non-modal popup closes the popup and
  goes no further.

## Keyboard

| Key | What it does |
|---|---|
| Tab, Shift+Tab | Next or previous focusable node, wrapping; the focus ring shows |
| Arrows | Focus the nearest focusable node in that direction, unless the focused node takes the arrow (a slider, a list) |
| Enter, Space | Activate the focused node (its click action) |
| Esc | Close the top overlay; else pass it to the focused node; else the screen closes (`onEscape`) |
| Shift+F10 | Open the focused node's context menu |

A node is **focusable** when it has a click action and is enabled, or when its component says so. Keys go to the
focused node first (`key(key, modifiers)`); whatever it does not take (it returns false) goes on to the tree as in the
table. A focused node whose **`capturesKeys`** is true gets every key before the tree acts on it, Esc and Tab included:
that is how a key-capture button records Esc as a binding. Released keys go to the focused node too (`keyUp`), which
ends a hold-to-repeat.

The **focus ring** shows only after keyboard use: Tab or an arrow shows it, a click on a control focuses it without a
ring. Focus survives rebuilds (by the node's path, see [Concepts](concepts.md#identity-and-keys)), moves into an
overlay when it opens and returns where it was when the overlay closes.

@sample CoreInput.kt#stepper

### Key codes

Nodes see **SoulKit's codes** (`Keys`), never Minecraft's:

- Named keys: `Keys.TAB`, `ENTER`, `KP_ENTER`, `SPACE`, `ESCAPE`, `LEFT`, `RIGHT`, `UP`, `DOWN`, `PAGE_UP`,
  `PAGE_DOWN`, `HOME`, `END`, `BACKSPACE`, `DELETE`, `INSERT`.
- Letters `Keys.A + i` for 'A' + i (a physical key position, whatever the layout), digits `Keys.DIGIT_0 + i`,
  function keys `Keys.F1 + i`.
- Every other key arrives as `Keys.PLATFORM_BASE - <Minecraft's code>`; `Keys.platformCode(key)` gives Minecraft's code
  back.
- Modifier bits: `Keys.SHIFT`, `CTRL`, `ALT`, `SUPER`. Mouse buttons: `Keys.MOUSE_LEFT` (0), `MOUSE_RIGHT` (1),
  `MOUSE_MIDDLE` (2), side buttons 3 to 7.

The values are GLFW's, so they read familiar to anyone who has handled keys in Minecraft before 26.3.

@sample CoreInput.kt#capture

### Text input and the clipboard

A node that takes typed characters overrides `char(codepoint)` and returns true from **`takesText`**. SoulKit's text
fields do; they also bring undo, word jumps, selection and clipboard shortcuts.

`KitClipboard.read()` and `write(text)` are the clipboard SoulKit's text components use. SoulKit points it at
Minecraft's (the system clipboard) when the client starts; until then, and in unit tests, it is a value in memory.
`KitClipboard.access` can redirect it.

@sample CoreInput.kt#text

## The version seam

Minecraft 26.2 reports input as **GLFW** codes. From 26.3 Minecraft uses **SDL**, with different numbers for the same
things:

| | 26.2 (GLFW) | 26.3 and later (SDL) |
|---|---|---|
| Mouse buttons | left 0, right 1, middle 2 | left 1, middle 2, right 3 |
| Keys | GLFW key codes | SDL scancodes |
| Modifier bits | GLFW's mask | SDL's mask |
| Typed text | always delivered | delivered only while a screen asks for text input |

Components must not care. **`KitScreen` translates every code once**, at the edge, through SoulKit's internal
`KitInput`: Minecraft's button, key and modifier values (read from Minecraft's own `InputConstants` of the version it
runs on) become `Keys` codes before the tree sees them. Everything inside a tree, SoulKit's components and yours, works
with one set of codes on every version. `KitScreen.lastInput` records the last event raw and translated
(`press button 1 -> 0, mods 0 -> 0`) for debugging.

For text, `KitScreen` asks Minecraft for text input (`onTextInputFocusChange`) while the focused node's `takesText` is
true, and stops it when focus moves on or the screen closes. On SDL no characters arrive without that request.

If you host a tree outside `KitScreen` and feed it input yourself, you translate the codes yourself: `tree.pointerDown`,
`tree.key` and friends take SoulKit's codes.

SoulKit's unit test `KitInputTest` checks the translation against each version's own constants. In the game, the
interaction sweep `tools/kitsweep/sweep` drives every live control of the gallery, Soul's dashboard and the HUD editor
with real input on 26.2, 26.3 and 26.4 and reads each control's state back ([Testing](testing.md#the-interaction-sweep)):
that is the proof the seam holds across versions.
