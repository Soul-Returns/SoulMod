# Feedback

The parts that tell the player something: tooltips, menus, popovers and dialogs (all overlays), toasts and banners,
progress and loading, empty states, timers and counters. How overlays are hosted, placed and closed is in
[Overlays](overlays.md); the sections here show each part and link there for the details. Samples are build code
([Concepts](concepts.md)); the ones that open an overlay take the screen's `tree`.

## Tooltip

![Icon boxes with tooltips, and a modal overlay](images/tooltip.png)

A short text that shows after the pointer rests on a node for 350 ms (moving to the next node with a tooltip shows its
tooltip at once). Any node takes one with `.tooltip(text)`; icon-only controls should always have one.

@sample CompOverlays.kt#tooltip

- `.tooltip(text)` for wrapping text; `.tooltip { title(…); line(…, color); keys(…) }` for a rich tooltip (see
  [Rich tooltip](#rich-tooltip)).
- The narrator reads a node's tooltip when the node has no `label`.
- Keyboard focus shows help immediately. Esc dismisses visible help before it closes a popup or screen.

Reference: [`tooltip`](api/-soul-kit/com.soulreturns.soulkit.ui/tooltip.html).

## Search palette

![Palette rows: rest, hover, selected, with a shortcut](images/palette.png)

A Ctrl K style search: a field over grouped results that rank as the player types. Up/Down move the selection, Enter
runs it, a click runs a row. A switch can stay open after Enter and show its new state (`keepOpen`). The host binds its
own shortcut to open it ([A dashboard-like bento](recipe-bento.md) does).

@sample CompOverlays.kt#palette

- `tree.openPalette(placeholder = "Search", ranker = PaletteRanking.DEFAULT, key = PALETTE_KEY, keepOpen = { false }) { query -> items }`,
  or `openPalette(items, placeholder)` over a fixed list.
- `PaletteItem(title, group = "", sub = null, icon = null, shortcut = null, keywords = "", action)`.
- Ranking, custom rankers and the inline panel: [Overlays](overlays.md#search-palette). Narration: a row reads its
  title, sub text and shortcut.

Reference: [`openPalette`](api/-soul-kit/com.soulreturns.soulkit.ui/open-palette.html),
[`PaletteItem`](api/-soul-kit/com.soulreturns.soulkit.ui/-palette-item/index.html).

## Context menu

![Menu rows: rest, active, disabled, danger, a submenu row and an open submenu](images/menu.png)

A menu on right click (or Shift+F10 on the focused node): items with icons, shortcut hints, check marks, separators,
danger items and submenus. The same menus open from a button with `tree.openMenu(anchor) { … }`.

@sample CompOverlays.kt#contextMenu

- `.contextMenu { item(…); submenu(…) { … }; separator() }` on any node; `MenuBuilder.item(label, icon, shortcut, danger, enabled, checked, action)`.
- Keyboard: Up/Down (wrapping), Home/End, Page Up/Down and type-ahead move; Enter or Space picks; Right or Enter opens a
  submenu (hovering opens it after 250 ms), Left or Esc closes one level, Tab dismisses the whole chain.
- `menuPanel(items, active)` draws a menu in place, for screenshots.
- Details: [Overlays](overlays.md#context-menus).

Reference: [`contextMenu`](api/-soul-kit/com.soulreturns.soulkit.ui/context-menu.html),
[`openMenu`](api/-soul-kit/com.soulreturns.soulkit.ui/open-menu.html),
[`MenuBuilder`](api/-soul-kit/com.soulreturns.soulkit.ui/-menu-builder/index.html).

## Popover

![A popover's anchor in its states, and the panel](images/popover.png)

A small panel anchored to the node that opened it, holding anything: text, a few controls, a short form. It sits under
its anchor (above with `Placement.ABOVE`, or when there is more room there) and follows it while the page scrolls. A
click outside or Esc closes it; focus moves in and back.

@sample CompOverlays.kt#popover

- `.popover(placement = Placement.BELOW, key = null) { … }` sets the node's click action to open the panel;
  `tree.popover(anchor, key, placement) { … }` opens one from code. `popoverPanel { … }` is the panel alone.
- The panel's content is an overlay's content: a state read there rebuilds only the panel.

Reference: [`popover`](api/-soul-kit/com.soulreturns.soulkit.ui/popover.html),
[`popoverPanel`](api/-soul-kit/com.soulreturns.soulkit.ui/popover-panel.html).

## Dialog

![Dialog panels: an alert, a danger confirmation, a dialog with a body, a question](images/dialog.png)

A modal question over a dimmed screen: an alert with one button, a confirmation, or a dialog with your own body and
actions. Tab cycles inside it, Enter runs the primary action, Esc cancels, and focus returns to where it was.

@sample CompOverlays.kt#dialogs

- `tree.alert(title, text, ok = "OK", icon, key, onOk)`, `tree.confirm(title, text, confirm, cancel, danger = false, icon, key, onCancel, onConfirm)`,
  `tree.dialog(title, text, icon, tint, width, key, actions, onDismiss) { body }`.
- A destructive dialog starts on Cancel, never on the dangerous action. Select the action explicitly to proceed.
- Prompts with a field, actions that stay disabled until the body is valid, closing a dialog from code:
  [Overlays](overlays.md#dialogs).

Reference: [`alert`](api/-soul-kit/com.soulreturns.soulkit.ui/alert.html),
[`confirm`](api/-soul-kit/com.soulreturns.soulkit.ui/confirm.html),
[`dialog`](api/-soul-kit/com.soulreturns.soulkit.ui/dialog.html).

## Rich tooltip

![Rich tooltip panels: one line, title and line, colored lines, keys](images/tooltip-rich.png)

A tooltip with a title, several lines (each in its own color if you like) and keycaps for a shortcut. It shows and
hides like a plain tooltip; the narrator reads its text as one line.

@sample CompOverlays.kt#tooltipPanel

- `kitTooltip { title(text); line(text, color = null); keys(vararg) }` builds a `KitTooltip`; `.tooltip(kitTooltip)` or
  `.tooltip { … }` attaches it, `tooltipPanel(tip)` draws it in place (a specimen, as above).

Reference: [`kitTooltip`](api/-soul-kit/com.soulreturns.soulkit.ui/kit-tooltip.html),
[`KitTooltip`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-tooltip/index.html),
[`tooltipPanel`](api/-soul-kit/com.soulreturns.soulkit.ui/tooltip-panel.html).

## Toast

![Toast cards: showing, hovered, with an action, sticky](images/toast.png)

A short notice at a corner with time remaining and an optional action. Hover or keyboard focus pauses the stack.
Cards that do not fit wait without losing time. A screen shows its own stack; the HUD shares one outside screens.
If the action matters after dismissal, keep it available on the page too.

@sample CompFeedback.kt#toastScreen

@sample CompFeedback.kt#toastHud

- `KitToasts(maxVisible = 3)`; `push(title, text = null, icon = null, tint = 0, durationMs = 5000, action = null)` from
  any thread returns the `Toast` (`dismiss()` it early); `durationMs = 0` keeps it until closed. `clear()` removes all.
- `toastStack(toasts, corner)` goes last in a `stack { … }` over the screen's content; input passes through except over
  a card. `ToastCorner`: `TOP_RIGHT`, `TOP_LEFT`, `BOTTOM_RIGHT`, `BOTTOM_LEFT`.
- `KitHud.toasts` is the HUD's stack; players place it in the HUD editor ([HUDs](huds.md)).
- `toastCard(…)` draws a card in place, for screenshots:

@sample CompFeedback.kt#toastCard

Reference: [`KitToasts`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-toasts/index.html),
[`toastStack`](api/-soul-kit/com.soulreturns.soulkit.ui/toast-stack.html),
[`ToastAction`](api/-soul-kit/com.soulreturns.soulkit.ui/-toast-action/index.html),
[`KitHud.toasts`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-hud/toasts.html).

## Banner

![Banners: an update strip and a dismissible notice](images/banner.png)

A notice across a page for something that concerns the whole page (an update is ready, the server is unreachable).
Text wraps, and actions move below it when space is tight. The close button is optional.

@sample CompFeedback.kt#banner

- `banner(title, text = null, icon = null, tint = 0, tint2 = 0, onDismiss = null) { actions }`; `tint = 0` uses the
  accent, `tint2 = 0` fades the same color.
- Dismissing is yours to store: `onDismiss` runs, and the next build leaves the banner out.

Reference: [`banner`](api/-soul-kit/com.soulreturns.soulkit.ui/banner.html).

## Ticker

![Tickers: one line, two lines, hover, focused](images/ticker.png)

One line that takes turns with others ("what's new"): each line rises in, holds, and rises out. A bold lead stays whole,
the rest ends in an ellipsis when narrow. Clickable when given an action.

@sample CompFeedback.kt#ticker

- `ticker(lines, turnMs = 4500, onClick = null)`; `TickerLine(lead, rest)`. One line stands still.
- Rotation stops on hover, keyboard focus or reduced motion. Enter or Space runs the action.
- `tipTicker(tips, autoAdvanceMs = null)` wraps longer tips and provides Previous/Next buttons. Switching is manual
  unless you set an interval, in which case Pause and Resume are available too.

Reference: [`ticker`](api/-soul-kit/com.soulreturns.soulkit.ui/ticker.html),
[`TickerLine`](api/-soul-kit/com.soulreturns.soulkit.ui/-ticker-line/index.html).

## Progress

![Progress bars and rings at 0, 40 and 100 %, and indeterminate](images/progress.png)

A bar or a ring filled to a fraction (0..1). The fill grows in when it first shows and glides to each new value. `null`
is indeterminate: a sweeping segment, a spinning arc.

@sample CompFeedback.kt#progress

- `progressBar(value, title = null, tint = null, showValue = title != null, thickness = 6)`: the title sits above with
  the percent at its right. It stretches to its width (160 px alone).
- `progressRing(value, size = 32, thickness = 3f, tint = null, showValue = size >= 28 && value != null)`.
- Narration: "Nucleus runs · 12 of 50, progress bar, 24 %"; "in progress" when indeterminate.

Reference: [`progressBar`](api/-soul-kit/com.soulreturns.soulkit.ui/progress-bar.html),
[`progressRing`](api/-soul-kit/com.soulreturns.soulkit.ui/progress-ring.html).

## Skeleton and spinner

![Skeleton blocks and spinners](images/loading.png)

Placeholders while content loads. Skeleton blocks stand where the content will be; every skeleton of a tree shimmers in
one wave, so a card of them reads as one loading card. A spinner is a ring of dots with a bright head running round.

@sample CompFeedback.kt#loading

- `skeleton(w = AUTO, h = 10, radius, fraction = 1f)` (without a width it takes `fraction` of the width it gets: a
  shorter last line), `skeletonCircle(size)`, `skeletonLines(lines = 3, lineHeight = 9, gap = 7, lastLine = 0.6f)`,
  `spinner(size = 18, tint = null)`.
- Reduce motion stops the shimmer and the spinner; the blocks and dots stay.

Reference: [`skeleton`](api/-soul-kit/com.soulreturns.soulkit.ui/skeleton.html),
[`skeletonLines`](api/-soul-kit/com.soulreturns.soulkit.ui/skeleton-lines.html),
[`spinner`](api/-soul-kit/com.soulreturns.soulkit.ui/spinner.html).

## Empty state

![Empty states with and without an action](images/empty.png)

What a list or tile shows when it has nothing: an icon floating in a soft glow, a title, a line of explanation and,
when there is something to do about it, one accent button. Centered in the space it gets.

@sample CompFeedback.kt#emptyState

- `emptyState(icon, title, text = null, tint = null, actionLabel = null, actionIcon = null, onAction = null)`: the
  button shows when both `actionLabel` and `onAction` are given.
- Say what is missing and what to do, not that something "failed". Narration: the title.

Reference: [`emptyState`](api/-soul-kit/com.soulreturns.soulkit.ui/empty-state.html).

## Countdown and count-up

![Countdowns and a count-up in several formats](images/timers.png)

Time to or since a moment, as text that redraws only when it changes (once a second), never every frame. A countdown
stops at zero.

@sample CompFeedback.kt#timers

- `countdown(targetMs, timeStyle = TimeStyle.COMPACT, style = DETAIL, color = null)`,
  `elapsedTime(startMs, timeStyle, style, color)`; times are epoch milliseconds (`System.currentTimeMillis()`).
- `TimeStyle.COMPACT` writes `1:05:09`, `5:09`, `9s`; `CLOCK` `1:05:09`, `5:09`, `0:09` (its shape never changes below
  an hour); `WORDS` `2d 4h`, `1h 5m`, `5m 9s`, `9s`. `TimeFormat.format(seconds, style)` gives the same text.
- Narration: the label (if set) and the current text.

Reference: [`countdown`](api/-soul-kit/com.soulreturns.soulkit.ui/countdown.html),
[`elapsedTime`](api/-soul-kit/com.soulreturns.soulkit.ui/elapsed-time.html),
[`TimeStyle`](api/-soul-kit/com.soulreturns.soulkit.ui/-time-style/index.html),
[`TimeFormat`](api/-soul-kit/com.soulreturns.soulkit.ui/-time-format/index.html).

## Counting numbers

![Counting numbers and compact formats](images/counters.png)

A number that counts up from 0 when it first shows, then glides from what it shows to each new value. It is laid out at
the width of the final value, so the layout does not move while it counts.

@sample CompFeedback.kt#counters

- `countNumber(value, style = DISPLAY, color = null, fromZero = true, format = KitNumbers::grouped)`.
- `KitNumbers.grouped` writes `1,234,567`, `KitNumbers.compact` `742.3k`, `1.2M`, `3.4B` (always `Locale.ROOT`).
- Reduce motion shows the value straight away.

Reference: [`countNumber`](api/-soul-kit/com.soulreturns.soulkit.ui/count-number.html),
[`KitNumbers`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-numbers/index.html).

## Key hint

![Joined keycaps and footer hints](images/keyhint.png)

Keycaps that tell the player which keys do what, for footers and empty areas: keys joined by "+" and an optional action
word after them.

@sample CompFeedback.kt#keyHint

- `keyHint(vararg keys, joiner = "+", action = null)`; `joiner = null` sets the keys side by side (a sequence).
- Narration: the keys and the action ("Ctrl+K, search").

Reference: [`keyHint`](api/-soul-kit/com.soulreturns.soulkit.ui/key-hint.html),
[`KitBuilder.kbd`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/kbd.html).
