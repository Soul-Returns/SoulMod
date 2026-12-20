# Inputs

The controls a player changes values with. Every sample on this page is build code: it runs inside a `KitBuilder`
block (a `KitScreen`'s `build()`, a `scope { … }`, an overlay's content). [Concepts](concepts.md) explains the build,
`KitState` and `scope`; this page assumes them.

Things all inputs share, so the sections below only list what differs:

- **Values flow in, changes flow out.** A control shows the value of this build and calls its `onChange` with what the
  player asked for; your code stores it. The control never keeps a second copy, so a rebuild with the stored value is
  always right. Where a **bound form** exists (`toggle(state, …)`, `checkbox(state, …)`, `slider(state, …)`,
  `textField(state, …)`, `passwordField(state, …)`, `textArea(state, …)`), prefer it: it writes the state itself and
  redraws only the control. Every other control goes in a `scope { … }` that reads the state, so a change rebuilds only
  that scope.
- **Keyboard.** Tab and Shift+Tab move focus through the controls, the arrow keys move it to the nearest control in that
  direction (a control that uses arrows itself, like a slider, takes them first), Enter or Space activates. The focus
  ring shows only after the keyboard was used. Details: [Input and the version seam](input.md).
- **Narration.** The narrator reads the focused (or hovered) control as "label, role, value". Controls whose text is not
  visible on them (a switch, a slider, a dropdown) take a `label` argument; give it, or set `.label("…")`. See
  [Accessibility](accessibility.md).
- **Disabled and forced states.** `.enabled(false)` dims a control and makes it inert. `.force(hover, press, focus)`
  holds an interaction state without input, for screenshots, tests and "states" rows like the gallery's; a forced node
  takes no input. `pointerX` (a fraction of the width) picks which part of a multi-part control shows hovered.

@sample CompInputs.kt#buttonStates

## Button

![Buttons in every variant and state](images/button.png)

A push button: a label, an optional icon before it, and a click action. `ButtonVariant` picks the look: `DEFAULT`, a
light wash; `ACCENT`, filled with the theme's accent (the main action of a screen); `GHOST`, no fill until hovered
(secondary actions in toolbars). `iconButton` is the square, icon-only form; its `label` is both tooltip and
narration, and `spin = true` turns the icon a quarter turn on hover (close buttons).

@sample CompInputs.kt#button

- `button(label, icon = null, variant = DEFAULT, onClick)` and `iconButton(icon, label, spin = false, onClick)`.
- Hover lifts it by a pixel and brightens it; a press dips it.
- Keyboard: Enter or Space presses the focused button. Narration: "Save, button" (", disabled" when disabled).
- For a destructive action in a dialog, `tintButton(label, tint)` is the same button filled with a tint (the theme's
  danger color by default); see [Overlays](overlays.md#dialogs).

Reference: [`KitBuilder.button`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/button.html),
[`KitBuilder.iconButton`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/icon-button.html),
[`Button`](api/-soul-kit/com.soulreturns.soulkit.ui/-button/index.html),
[`ButtonVariant`](api/-soul-kit/com.soulreturns.soulkit.ui/-button-variant/index.html).

## Toggle

![Switches off and on, in every state](images/toggle.png)

A switch for one on/off setting that applies at once. The knob slides when the value changes, also when it changes from
elsewhere (another control, the search palette), because the knob's position is retained per node. The switch shows no
text: put the visible label next to it (or use it as a list row's trailing part), and pass the same text as `label`
for the narrator.

@sample CompInputs.kt#toggle

The unbound form takes the value and a callback, for values that are not a `KitState` (a field of your config object):

@sample CompInputs.kt#toggleUnbound

- `toggle(state, label, onChange = null)`: bound; `onChange` runs after the state was written.
- `toggle(on, label, onChange)`: unbound; call it in a scope that reads the value, or rebuild yourself.
- Keyboard: Enter or Space flips it. Narration: "Run tracker, switch, on".

Reference: [`KitBuilder.toggle`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/toggle.html),
[`Toggle`](api/-soul-kit/com.soulreturns.soulkit.ui/-toggle/index.html).

## Segmented control

![Segmented controls: hover on each option, pressed, focused, disabled, with icons](images/segmented.png)

A short row of options, exactly one chosen, for a choice that changes what a view shows (a time range, a view mode).
The marker slides to the chosen option. When the options need more width than the control gets, the row scrolls (wheel
or drag) and keeps the chosen option in view.

@sample CompInputs.kt#segmented

With icons, counts or disabled options, pass `StripItem`s:

@sample CompInputs.kt#segmentedIcons

- `segmented(options, selected, label = null, onChange)`; `segmentedItems(items, selected, label, onChange)`.
- `StripItem(text, icon = null, count = null, enabled = true)`.
- Keyboard: one Tab stop; Left and Right move the choice while it is focused. Narration: "Range, options, Week, 2 of 3".

Reference: [`segmented`](api/-soul-kit/com.soulreturns.soulkit.ui/segmented.html),
[`segmentedItems`](api/-soul-kit/com.soulreturns.soulkit.ui/segmented-items.html),
[`OptionStrip`](api/-soul-kit/com.soulreturns.soulkit.ui/-option-strip/index.html),
[`StripItem`](api/-soul-kit/com.soulreturns.soulkit.ui/-strip-item/index.html).

## Tabs

![Tab rows: rest, hover, pressed, focused, disabled, icons and counts](images/tabs.png)

A row of tabs that switches between sections of one screen. It is the same node as the segmented control in another
look: an underline that slides and resizes to the chosen tab. `tabs` takes `StripItem`s (icons, counts, disabled tabs),
`tabLabels` plain strings.

@sample CompInputs.kt#tabs

@sample CompInputs.kt#tabLabels

- `tabs(items, selected, label = null, onChange)`; `tabLabels(labels, selected, label, onChange)`.
- Keyboard and narration as for the segmented control ("Mail, tabs, Inbox, 1 of 3").

Reference: [`tabs`](api/-soul-kit/com.soulreturns.soulkit.ui/tabs.html),
[`tabLabels`](api/-soul-kit/com.soulreturns.soulkit.ui/tab-labels.html).

## Checkbox and radio group

![Checkboxes: off, on, mixed, hover, pressed, focused, disabled](images/checkbox.png)

A checkbox is an on/off choice with its label on it, for options in a list or a form (where a switch would apply at
once, a checkbox reads as "part of what you submit"). The check is stroked in when it turns on. A parent box can show
`CheckValue.MIXED` (a dash) while some of its children are on.

@sample CompInputs.kt#checkbox

@sample CompInputs.kt#checkboxMixed

![Radio groups: rest, hover, pressed, focused, disabled, none chosen](images/radio.png)

A radio group is one choice out of a few options that should all be visible (with more than five or six, use a
dropdown). It is one control with one Tab stop; vertical by default, `horizontal = true` for a row. Labels wrap,
and the entire labeled area selects the option. Keyboard focus follows the selected row.

@sample CompInputs.kt#radio

- `checkbox(state, label, onChange = null)` (bound), `checkbox(checked, label, onChange)`,
  `checkbox(CheckValue, label, onChange)`. A click on a box that is not `ON` asks for on, on an `ON` box for off.
- `radioGroup(options, selected, horizontal = false, label = null, onChange)`; `selected = -1` for none chosen yet.
- Keyboard: Space or Enter toggles a checkbox. In a radio group the arrow keys move the choice (wrapping).
- Narration: "Join parties automatically: unchecked" (or "partly checked"); "Density, radio group, Normal, 2 of 3".

Reference: [`checkbox`](api/-soul-kit/com.soulreturns.soulkit.ui/checkbox.html),
[`CheckValue`](api/-soul-kit/com.soulreturns.soulkit.ui/-check-value/index.html),
[`radioGroup`](api/-soul-kit/com.soulreturns.soulkit.ui/radio-group.html),
[`RadioGroup`](api/-soul-kit/com.soulreturns.soulkit.ui/-radio-group/index.html).

## Slider

![Sliders: rest, hover, pressed, focused, disabled, with ticks](images/slider.png)

A value in a range, set by dragging the knob, clicking the track, or the keyboard. The value shows as text at the right,
written by `format`. With `step` the value snaps. `ticks = true` marks steps below the thumb, even while dragging.
Dense ranges show fewer marks, still aligned to real stops, without changing the step. `step = 0.0` is continuous.

@sample CompInputs.kt#slider

When applying a value is costly (a font size, a scale that re-lays out every screen), let the knob follow the pointer
and apply once, on release:

@sample CompInputs.kt#sliderRelease

- `slider(state, min, max, step = 0.0, label = null, ticks = false, applyOnRelease = false, format = …, onChange = null)`
  (bound; dragging redraws only the slider) and the unbound `slider(value, min, max, …, onChange)`. The default
  `format` writes whole numbers plain and others with up to two decimals.
- Values are clamped to `min..max` and snapped to the `step` grid from `min`; `max` is always a stop, even when the
  range is not a multiple of the step.
- Keyboard: the arrows move one step (a hundredth of the range when continuous), Page Up/Page Down a tenth, Home/End
  the ends; keyboard steps apply at once even with `applyOnRelease`. Narration: "Volume, slider, 40".

Reference: [`slider`](api/-soul-kit/com.soulreturns.soulkit.ui/slider.html),
[`Slider`](api/-soul-kit/com.soulreturns.soulkit.ui/-slider/index.html).

## Key capture

![Key capture buttons: bound, hover, pressed, focused, listening, unbound, a mouse button, disabled](images/keycapture.png)

A key binding button. It shows the bound `KitKeyCombo` as keycaps; a click (or Enter) starts listening ("Press a key…"
with a pulsing ring). Then the next key with the modifiers held becomes the binding, a mouse button pressed on the
button binds that button, and Esc or clicking elsewhere cancels without changing the binding.

@sample CompInputs.kt#keyCapture

- `keyCapture(value, label = null, onChange)`; `onChange` gets the new combo, or null when cleared.
- `KitKeyCombo.of(key, modifiers)` with `Keys` codes (`Keys.A + i`, `Keys.F1 + i`, `Keys.CTRL or Keys.SHIFT`, …),
  `KitKeyCombo.mouse(button)`. `serialize()` writes a stable text form, `KitKeyCombo.parse(text)` reads it back, and
  `label()` is what players read ("Ctrl + K").
- While listening, Tab and Enter bind. Otherwise, press Delete on the focused button or right-click and choose Clear
  to remove a binding.
- `holdListening = true` (with `force(focus = true)`) holds the listening look for screenshots.

For a form with room for feedback, `shortcutCapture` adds a label, Cancel, Clear and one-step Undo. Tab can reach the
Cancel button during recording. Return the name of the other action from `conflict` to reject a candidate, or null
to accept it. A conflict preserves the current shortcut and offers **Try another** or **Keep current**. Undo checks
for conflicts again.

@sample CompInputs.kt#shortcutCapture

Reference: [`keyCapture`](api/-soul-kit/com.soulreturns.soulkit.ui/key-capture.html),
[`KeyCapture`](api/-soul-kit/com.soulreturns.soulkit.ui/-key-capture/index.html),
[`KitKeyCombo`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-key-combo/index.html),
[`Keys`](api/-soul-kit/com.soulreturns.soulkit.ui/-keys/index.html).

## Text field, password field and text area

![Text fields: rest, hover, focused with caret, filled, placeholder, disabled, error, masked](images/textfield.png)

One line of text input, with an optional icon, a placeholder and a clear button. The bound form keeps the text in a
`KitState`: typing redraws the field and rebuilds only the scopes that read the state (the greeting below), never the
page around it.

@sample CompInputs.kt#textField

The modifiers chain on the field: `.validate { text -> problemOrNull }` shows an error ring and the message under the
field, `.invalid(message)` sets the error from outside, `.maxLength(n)` caps the length, `.allow { codepoint -> … }`
filters typed characters, `.onSubmit { text -> … }` runs on Enter only for valid input.
`formField(label, hint) { … }` keeps a visible label above the input and uses it for narration. An error replaces
the hint until corrected. Both wrap to fit the field.

![Text areas: rest, hover, focused, disabled, error, scrolling past maxRows](images/textarea.png)

`passwordField` masks the text. Tab to the eye button and press Space to reveal or hide it. Copy, cut and narration
never expose the value, even when revealed. Set `revealable = false` to omit the eye. `textArea` wraps to its width, grows from
`minRows` to `maxRows` and then scrolls; Enter starts a new line there.

@sample CompInputs.kt#textFieldKinds

- `textField(state, placeholder = "", icon = null, onChange = null)`, `passwordField(state, placeholder, onChange)`,
  `textArea(state, placeholder, minRows = 3, maxRows = 8, onChange)`; each also takes a plain `value` with a required
  `onChange`.
- Editing is `KitTextEdit`'s: Ctrl+A selects all; Ctrl+C, X and V copy, cut and paste; Ctrl+Z undoes a word at a time
  (Ctrl+Y or Ctrl+Shift+Z redoes); Ctrl+Left/Right jump by word and Ctrl+Backspace/Delete delete one; Shift extends the
  selection. Mouse: click places the caret, drag or Shift+click selects, double click takes a word, triple click
  everything. In a text area Up/Down move by visual line and Page Up/Down by a screen.
- Narration: "Player name, text field, Kibo_"; a password field reads its length, never its text.

Reference: [`textField`](api/-soul-kit/com.soulreturns.soulkit.ui/text-field.html),
[`passwordField`](api/-soul-kit/com.soulreturns.soulkit.ui/password-field.html),
[`textArea`](api/-soul-kit/com.soulreturns.soulkit.ui/text-area.html),
[`TextField`](api/-soul-kit/com.soulreturns.soulkit.ui/-text-field/index.html),
[`KitTextEdit`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-text-edit/index.html).

## Number field

![Number fields: rest, hover, focused, disabled, out of range, two decimals](images/number.png)

A number with a stepper at its right, for exact values (a count, a threshold) where a slider would be too coarse. The
value stays within `min..max` and is rounded to `decimals` digits.

@sample CompInputs.kt#numberField

- `numberField(value, min, max, step = 1.0, decimals = 0, onChange)`; there is no bound form, so read the state in a
  scope as above.
- The compact field reports valid edits as you type. An invalid draft stays visible on Enter or blur. Correct it,
  press Esc, or choose the inline restore action to return to the last applied value.
- Keyboard: Up/Down and the stepper step by `step` (Shift: ten steps), as does the wheel while focused. Holding repeats
  after 400 ms, then every 60 ms, speeding up to 20 ms. Narration: "Runs, number field, 50".

`steppedField` pairs a labeled number field with a ticked slider. Typed values apply on Enter or blur only when
they match a stop. The slider and steppers apply immediately. Stops start at `min`, include `max` even for a shorter
last interval, and use the same precision as the number field. `unit` displays next to the number, outside the edit.

@sample CompInputs.kt#steppedField

Reference: [`numberField`](api/-soul-kit/com.soulreturns.soulkit.ui/number-field.html),
[`NumberField`](api/-soul-kit/com.soulreturns.soulkit.ui/-number-field/index.html),
[`KitNumber`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-number/index.html).

## Color picker

![Color buttons: closed, hover, focused, open, translucent, chroma, disabled](images/color.png)

A color button shows a swatch and the hex; a click opens the picker under it in a popover. The value is a
`ChromaColor`: an ARGB color, or with `chroma = true` the moving rainbow every SoulKit chroma color shares (the player's
chroma settings decide how it moves; see [Settings SoulKit owns](settings.md)).

@sample CompInputs.kt#colorButton

The picker's panel can also sit in a page:

@sample CompInputs.kt#colorPanel

- `colorButton(value, alpha = true, chroma = true, onChange)`; `colorPanel(value, alpha, chroma, onChange)`.
  `alpha = false` drops the opacity bar, `chroma = false` the chroma switch.
- The hex field takes `#RGB`, `#RRGGBB` or `#AARRGGBB` (alpha first). Enter or leaving the field applies a valid
  color. Esc first restores an unfinished draft; the inline **Use current** action also discards invalid text.
- Chroma locks saturation, brightness, hue and the base hex, but leaves opacity editable. Selecting an RGB preset
  turns Chroma off. Pass `presets` and set `presetNames` on the button or panel to name the swatches.
- Keyboard: focus the square or a bar and use the arrows (Shift: ten times as far); Esc or a click outside closes the
  popover. The square and bars display and narrate their values.
- `KitColor.hex(argb)` writes the hex form for your own labels.

Reference: [`colorButton`](api/-soul-kit/com.soulreturns.soulkit.ui/color-button.html),
[`colorPanel`](api/-soul-kit/com.soulreturns.soulkit.ui/color-panel.html),
[`ChromaColor`](api/-soul-kit/com.soulreturns.soulkit.color/-chroma-color/index.html),
[`KitColor`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-color/index.html).

## Dropdown

![Dropdowns: rest, hover, focused, open, disabled, placeholder, opening upward](images/dropdown.png)

A select: the current value's label and a chevron; the options open as a list under it (above it when there is more
room there). Use it for one choice out of many, or when space is short. Options are `DropdownOption(value, label, icon,
enabled)` of any value type; a list of strings works too.

@sample CompInputs.kt#dropdown

- `dropdown(value, options, label, onChange)`; there is no bound form.
- On the node: `placeholder` (shown when the value matches no option), `maxListHeight` (the list scrolls past it, with
  the current value in view), `showOpen = true` (holds the open look for screenshots).
- Keyboard: Enter, Space, Up or Down opens; in the list the arrows, Home/End and type-ahead move, Enter picks, Esc
  closes. Typing letters on the closed control picks the next option starting with them. Narration: "Area, dropdown,
  Mining".
- The list is an overlay; [Overlays](overlays.md#dropdowns) covers how it is placed.

Reference: [`dropdown`](api/-soul-kit/com.soulreturns.soulkit.ui/dropdown.html),
[`Dropdown`](api/-soul-kit/com.soulreturns.soulkit.ui/-dropdown/index.html),
[`DropdownOption`](api/-soul-kit/com.soulreturns.soulkit.ui/-dropdown-option/index.html).

## Chip and badge

![Chips, badges and dots](images/chip.png)

Small status parts that take no input: a **chip** is a short label in a tint (`WASH`: small caps on a wash of the tint,
the default; `PLAIN`: a status line in normal case, no wash; `STATUS`: a status line on a wash), with an optional
pulsing dot for something live. A **badge** is a count on a pill, a **dot** a status light, `kbd` a keycap.

@sample CompInputs.kt#chips

- `chip(text, tint = accent, dot = false, style = ChipStyle.WASH, textColor = null)`; `badge(count, tint, solid = true)`;
  `dot(tint, pulse = true)`; `kbd(text)`.
- Narration: they are read as part of the row or tile they sit in.

Reference: [`KitBuilder.chip`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/chip.html),
[`ChipStyle`](api/-soul-kit/com.soulreturns.soulkit.ui/-chip-style/index.html),
[`KitBuilder.badge`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/badge.html),
[`KitBuilder.dot`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/dot.html),
[`KitBuilder.kbd`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/kbd.html).
