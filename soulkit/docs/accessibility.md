# Accessibility

SoulKit screens can be used with the keyboard alone, speak through Minecraft's narrator, honor the player's reduce
motion setting and scale to the player's eyes. Most of it comes with the components; this page is what you need to do
for your own content.

## Keyboard reachability

Every built-in control is focusable and works without a mouse: Tab and Shift+Tab move through the controls, arrows move
to the nearest control in that direction (or change the focused control's value: sliders, segmented controls, tabs),
Enter or Space activates, Esc closes the top overlay and then the screen ([Input](input.md#keyboard)). Overlays take
focus when they open and give it back when they close; dialogs keep Tab inside themselves until they close; menus open
with Shift+F10 as well as with a right click.

For your own content:

- Anything clickable must be focusable. A node with `onClick` is focusable automatically; a node of your own that acts
  on presses without `onClick` overrides `focusable` and handles Enter/Space in `key` or through `activate()`.
- A focused node must react to the keys its role implies (arrows for a value, Enter/Space for an action) and return
  false for the rest, so Tab and Esc keep working.
- `capturesKeys` is for recording a key (a binding) only: it takes Esc and Tab away from the player while it is on.
- Disabled controls (`.enabled(false)`) draw dimmed and are skipped by Tab.

## The focus ring

The tree draws a ring in the accent color around the focused node **after keyboard use**: Tab or an arrow shows it, a
click does not. Your nodes get it for free; override `radius` to match their corners, `ringInsetBottom` when something
below the box (a message under a field) should stay outside it, and `drawsFocusRing = false` only when the node shows
focus in another way (a menu highlights its active row).

## Narration

Minecraft's narrator reads the focused node after keyboard use, otherwise the hovered one. What it reads is the node's
`narration()`, by default its `label` or else its `tooltip`. SoulKit's components say "name, role, state":
"Volume, slider, 40", "Sounds, switch, on", "Save, button, disabled".

- Controls take their name from the label you pass (`toggle(state, "Sounds")`, `slider(…, label = "Volume")`).
- `iconButton(icon, label)` uses the label as both tooltip and narration: always give one.
- A clickable row or card made of plain parts needs `.label("…")`; without one the narrator has nothing to say.

@sample CoreAccessibility.kt#names

A node of your own overrides `narration()`, using `named(name, role)` for the "name, role" form:

@sample CoreAccessibility.kt#narration

## Reduce motion

When the player turns on **reduce motion** (SoulKit's settings, shared by every mod), every SoulKit tween, spring,
loop, count-up and entrance jumps to its end. Animate with SoulKit's motion types and you need nothing else; anything
you animate otherwise checks `Motion.reduced` at the point of use ([Motion](motion.md#reduce-motion)). Do not hide
information in motion: a state that only a pulse shows disappears for these players.

## Contrast and color

Text colors come in levels on SoulKit's dark surfaces, from `textStrong` (white) through `textBody`, `textSecondary` and
`textDim` to `textFaint` (`Tokens.Text`). Use the theme's level that matches the role of the text and keep important
text at body level or above: dim and faint are meant for hints, timestamps and disabled text. When you change colors
with a theme ([Theming](theming.md)), check text against the surfaces it sits on. Do not carry meaning by color alone:
pair state colors (`stateOk`, `stateWarn`, `stateDanger`) with text or an icon.

## UI scale

SoulKit draws at its own **UI scale**, independent of Minecraft's GUI Scale: one setting (1 to 6) for every SoulKit
screen and HUD of every mod. On the first start SoulKit picks it from the monitor's height (the height divided by 720,
to the nearest 0.25) and stores it; the player can change it in any mod that offers the setting (`SoulUi.scale` reads
it). Layouts in SoulKit px follow it automatically. To work at every scale:

- Do not assume a screen size: let containers grow and scroll, read `tree.width`/`tree.height` if the layout must
  change, and check your screens at a large scale on a small window.
- Let text shrink (`shrinks()`, ellipsis) or wrap instead of overflowing.
