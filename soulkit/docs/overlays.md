# Overlays

An overlay is a layer over a tree: a dropdown's list, a popover, a context menu, a dialog, the search palette, or a
layer of your own. Each tree has one overlay stack. Overlays draw after the tree in their own stratum, so they are
always on top; tooltips draw last. The pictures of each kind are on [Feedback](components-feedback.md).

Opening an overlay needs the tree: in a `KitScreen` that is `tree`. Samples on this page take it as a parameter.

## The overlay stack

`tree.open(KitOverlay(key) { content })` opens an overlay; `tree.close(key)` closes it; `tree.closeTop()` closes the
topmost. Opening an overlay with the key of an open one replaces it, so keys name a role ("help", "dialog"), not an
instance. `tree.hasOverlay` and `tree.openOverlays` tell what is open.

@sample CompOverlays.kt#overlayModal

What closes an overlay:

- **Esc** hides visible help first, then closes one popup or dialog per press. With no layers or pending edits,
  the tree's `onEscape` runs (a `KitScreen` closes itself).
- **A click outside** a non-modal overlay closes it, and the click goes no further: it does not also hit what is under
  it.
- `tree.close(key)`, or the overlay's own buttons calling it. `onClose` runs whenever it closes, however.

Overlays fade in (and out) and move a few px from their anchor; reduce motion makes that instant.

Reference: [`KitOverlay`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-overlay/index.html),
[`KitTree.open`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-tree/open.html),
[`KitTree.close`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-tree/close.html).

## Placement

`Placement` decides where the content sits:

| Placement | Where |
|---|---|
| `CENTER` | Centered on the screen; `top` (px) moves it up from the vertical center. Modals, the palette. |
| `BELOW` | Under the anchor, left edges aligned; above it when there is more room there. Dropdowns, popovers. |
| `ABOVE` | Above the anchor, centered on it; below it when there is more room there. |
| `POINTER` | At a point, opening right and down, flipping left and up at the screen's edges. Context menus. |

The anchor is a node (`anchor = node`): its on-screen box is read again on every layout and while its scroll moves, so
the overlay follows it. Without a node, `anchorX`/`anchorY`/`anchorW`/`anchorH` give a fixed box in SoulKit px. `gap`
is the distance from the anchor; `matchAnchorWidth = true` requests at least the anchor's width within the screen margins.

@sample CompOverlays.kt#overlayAnchored

## Modal, scrim and blur

- `modal = true`: the overlay takes all input and Tab focus until it closes; hover and clicks never reach what is under
  it. Dialogs and the palette are modal.
- `scrim` (on for a modal by default) dims everything under the overlay.
- `blur = true` blurs the world and the screen under it. A screen blurs once per frame, so an overlay that blurs takes
  that one blur from the screen's backdrop. Use it for one overlay at a time (the palette does).

## Focus and keys

When an overlay is laid out, focus moves into it (`autoFocus`, on by default): to the node `initialFocus` picks among
its focusable nodes, else to the first. When it closes, focus goes back to where it was. `onKey(key, modifiers)` gets
the keys the focused node did not take (a dialog's Enter runs its primary action this way); return true when you took
the key.

An overlay's content is a scope of its own: a `KitState` read there rebuilds only that overlay. See
[Concepts](concepts.md).

## Tooltips

`.tooltip(text)` wraps plain text near its control. Hover for 350 ms; moving straight to the next control with help
shows it at once. Keyboard focus shows help immediately. Esc hides it until the target changes.
`.tooltip { title(…); line(…, color); keys(…) }` or `.tooltip(kitTooltip { … })` gives rich help. Tooltips take no input.

@sample CompOverlays.kt#tooltip

## Popovers

A popover is an anchored overlay with the popup panel's look. `.popover(placement) { … }` on a node opens it on click
(it replaces the node's click action); `tree.popover(anchor, key, placement) { … }` opens one from code. A click
outside or Esc closes it.

@sample CompOverlays.kt#popover

## Context menus

`.contextMenu { … }` gives a node a menu on right click, or on Shift+F10 while it is focused. The menu opens at the
pointer (`Placement.POINTER`). `tree.openMenu(anchor) { … }` opens the same kind of menu under a node, and
`tree.openMenu(x, y) { … }` at a point.

@sample CompOverlays.kt#contextMenu

In the `MenuBuilder`:

- `item(label, icon = null, shortcut = null, danger = false, enabled = true, checked = false, action)`: `shortcut` is a
  hint only (bind the key yourself), `checked` draws a check mark, `danger` the danger color. The action runs after the
  menu closed.
- `submenu(label, icon, enabled) { … }`: opens to the side after 250 ms of hover, or with Right or Enter; it flips to
  the other side at the screen's edge. Left or Esc closes that submenu and keeps its parent.
- `separator()`: a divider.

Keys in a menu: Up/Down (wrapping), Home/End, Page Up/Down and type-ahead move; Enter or Space picks; Esc closes one
level; Tab or a picked item closes the whole chain. A menu taller than its room scrolls.

`menuItems { … }` builds a `List<MenuItem>` and `menuPanel(items, active)` draws a menu in place (galleries,
screenshots).

Reference: [`contextMenu`](api/-soul-kit/com.soulreturns.soulkit.ui/context-menu.html),
[`openMenu`](api/-soul-kit/com.soulreturns.soulkit.ui/open-menu.html),
[`MenuBuilder`](api/-soul-kit/com.soulreturns.soulkit.ui/-menu-builder/index.html),
[`MenuItem`](api/-soul-kit/com.soulreturns.soulkit.ui/-menu-item/index.html).

## Dropdowns

A dropdown's list is an overlay too ([Inputs](components-inputs.md#dropdown) shows the control). It opens under the
control, 4 px away, matching its width where space permits. If it does not fit below, it can open upward with the same gap. When
neither side fits the full list, it takes the roomier side, shrinks to the room left there and scrolls, with the
current value in view; it never covers the control.

## Dialogs

Dialogs are modal overlays with a fixed shape: an optional icon on a tint, a title, an optional text, an optional body
and action buttons. Tab cycles inside the dialog. Normally the first field or primary action takes focus, and
Enter runs the primary action unless the focused control takes Enter. A dialog with a dangerous action focuses
Cancel first and has no default Enter action. Choose the dangerous button explicitly to proceed. Esc cancels;
focus returns to the opener.

`alert` and `confirm` cover the common cases:

@sample CompOverlays.kt#dialogs

`dialog` takes your own body and `DialogAction`s. A `DialogAction` has a `label`, a `DialogRole` (`DEFAULT`, `PRIMARY`:
the accent button Enter runs, `DANGER`: a danger-colored primary, `CANCEL`: what Esc runs), `enabled` (read on every
build of the dialog) and `run`, which returns whether the dialog closes. A prompt keeps its field's text in a `KitState`
made before the call:

@sample CompOverlays.kt#dialogBody

Every dialog call returns a `KitDialog`: `isOpen`, and `close()` to close it from code (a finished task) without running
the cancel action.

@sample CompOverlays.kt#dialogClose

- `tree.alert(title, text, ok = "OK", icon = icon("info"), key = "dialog", onOk = {})`: Enter, Esc and the button all
  close it, then `onOk` runs.
- `tree.confirm(title, text, confirm = "Confirm", cancel = "Cancel", danger = false, icon, key, onCancel = {}, onConfirm)`:
  `danger` makes the confirm button a danger button and the icon a warning.
- `tree.dialog(title, text = null, icon = null, tint = 0, width = 360, key = "dialog", actions, onDismiss = {}, body = null)`.
- `dialogPanel(…)` draws the panel in place, for screenshots; `tintButton(label, tint)` is its danger button.

Reference: [`dialog`](api/-soul-kit/com.soulreturns.soulkit.ui/dialog.html),
[`alert`](api/-soul-kit/com.soulreturns.soulkit.ui/alert.html),
[`confirm`](api/-soul-kit/com.soulreturns.soulkit.ui/confirm.html),
[`DialogAction`](api/-soul-kit/com.soulreturns.soulkit.ui/-dialog-action/index.html),
[`DialogRole`](api/-soul-kit/com.soulreturns.soulkit.ui/-dialog-role/index.html),
[`KitDialog`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-dialog/index.html).

## Search palette

`tree.openPalette { query -> items }` opens a search palette: a modal overlay near the top of the screen, blurred and
dimmed behind, the field focused. As the player types, the palette asks for the items for the query, ranks them, and
lists them under their group captions. Up/Down and Page Up/Down move the selection, Enter or a click runs the item (the
palette closes first), Esc or a click beside it closes it. It does not bind a key itself: call it from your screen's
Ctrl K (see [A dashboard-like bento](recipe-bento.md)).

@sample CompOverlays.kt#palette

**Items.** `PaletteItem` takes a `title` and an `action`. `group` is the caption it is listed under, `sub` describes
where it lives, `shortcut` is a keycap hint and `keywords` adds other search terms. Use `note` for state and `verb`
for the Enter action (default `Open`). With `keepOpen`, a switch can update its state and verb without losing the
current query. The `items` function may return the same list for every query (or use
`openPalette(items)` for a fixed list), or build items from the query itself (a "look up player <query>" entry).

**Ranking.** By default the title is matched first: an exact match beats a prefix, a prefix beats the start of a word,
and that beats the query's letters appearing in order; keywords match a little lower than the title. Ties keep your
order, and groups are listed in the order of their best item. An empty query lists everything in your order. A
`PaletteRanker` scores an item for a query (below 0 leaves it out); `PaletteRanking` has the default and its helpers:

@sample CompOverlays.kt#paletteRanker

Pass it as `openPalette(ranker = …)`.

**Switches that stay open.** `keepOpen = { item -> … }` says which items run without closing the palette. After such an
item runs, the palette asks for its items again, so a switch shows its new state (the "Run tracker" item above).
`openPalette` returns a `PaletteState`; `refresh()` asks for the items again from outside (any thread), `query` and
`selected` are its states.

**Inline.** `palette(state, placeholder) { query -> items }` is the panel without the overlay, for a page that is a
search (give it a width):

@sample CompOverlays.kt#paletteInline

Reference: [`openPalette`](api/-soul-kit/com.soulreturns.soulkit.ui/open-palette.html),
[`PaletteItem`](api/-soul-kit/com.soulreturns.soulkit.ui/-palette-item/index.html),
[`PaletteRanker`](api/-soul-kit/com.soulreturns.soulkit.ui/-palette-ranker/index.html),
[`PaletteRanking`](api/-soul-kit/com.soulreturns.soulkit.ui/-palette-ranking/index.html),
[`PaletteState`](api/-soul-kit/com.soulreturns.soulkit.ui/-palette-state/index.html),
[`palette`](api/-soul-kit/com.soulreturns.soulkit.ui/palette.html).
