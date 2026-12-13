# A settings page

A settings screen for one feature of a mod: sections, rows with a title, an explanation and a control at the right,
switches and sliders bound to the mod's options, dropdowns, a button into the HUD editor, and an Advanced section that
stays folded until a player looks for it. The options are saved to the mod's own file when the screen closes.

![A fuller settings screen built from the same parts (the gallery's Settings example)](images/example-settings.png)

## The options

The screen binds controls to `KitState`s, so the options are states. They are created once (an `object`), loaded at
start and saved when the screen closes; the file format is the mod's business (here a `.properties` file). `peek()`
reads a state without subscribing, which is what code outside a build should use.

@sample RecipeSettingsPage.kt#options

## The screen

@sample RecipeSettingsPage.kt#screen

What each part does:

- **`window(title, icon, onClose)`** draws the glass window with its header and close button and scrolls the content
  when the page is taller than the window ([Structure](components-structure.md#window)).
- **`sectionHeader`** starts each group of rows.
- **`setting(…)`** is a small helper of this screen: a `listRow` with the control in its trailing slot. Helpers like it
  keep a long page readable and every row the same.
- **Bound controls** (`toggle(state, …)`, `slider(state, …)`) write the option and redraw only themselves; nothing else
  rebuilds while the player drags a slider. Give each its `label` for the narrator, since the row's title is not part
  of the control.
- **Dropdowns** have no bound form; `choice(…)` reads the state in a `scope`, so a pick rebuilds only that scope
  ([Inputs](components-inputs.md#dropdown)).
- **`HudEditor.open(this)`** opens the shared HUD editor; Done returns to this screen ([HUDs](huds.md#the-editor)).
- **`collapsible("Advanced", initiallyOpen = false)`** keeps the deep settings out of the way. Its content is not
  built while closed. The open state is kept by the section itself and survives rebuilds.
- **`removed()`** runs whenever the screen goes away (closed, or replaced by the HUD editor): the options are saved
  there, once, rather than on every change.
- **`onClose()`** returns to the screen this one was opened from.

## Opening it

A command or a key binding opens the screen on the client thread, with the current screen as the way back:

@sample RecipeSettingsPage.kt#open

## Variations

- **Settings SoulKit owns** (UI scale, fonts, chroma, reduce motion) can sit on the same page as rows of their own; see
  [Settings SoulKit owns](settings.md#changing-them).
- **Many settings**: put a `textField` with a search icon in the window's `actions` and filter the rows in a scope that
  reads it ([A list with search](recipe-list-search.md)), or offer the search palette over them
  ([Overlays](overlays.md#search-palette)).
- **Several pages**: a `split` with a rail of pages on the left ([Structure](components-structure.md#split-and-rail)).
