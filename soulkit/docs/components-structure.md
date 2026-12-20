# Structure

The parts that hold and arrange content: cards, lists, sections, tables, app shells and windows. The plain layout
containers (`row`, `column`, `stack`, `grid`, sizes, padding, growth) are in [Layout](layout.md); this page is about the
components built on them. As on every component page, samples are build code ([Concepts](concepts.md)).

## Tile

![Tiles: rest, hover, pressed, focused; header, chip and body variants](images/tile.png)

A card for a destination or a summary: a tinted icon box, a title, a sub line, an optional chip at the right and a body
below. With an action it is clickable and focusable: it lifts on hover, a soft light in its tint follows the pointer,
an arrow slides in next to the chip, and a press dips it. Without `onClick` it is a static card. `compact = true` is the
one-row, 58 px form for a grid of tools.

@sample CompStructure.kt#tile

- `tile(tint, icon, title, sub = null, subDot = 0, compact = false, chip = null, onClick = null, body = null)`: `chip`
  and `body` are build blocks; `subDot` puts a status dot in that color before the sub line.
- Give tiles a size: grid tracks (as above), `fixedHeight`, or `span(rows = 2)` in a grid with fixed row tracks. A tile's
  body sits under its header; pad it to line up with the title.
- Keyboard: Enter or Space runs the action. Narration: the title.
- The light follows the pointer, so a forced hover places it from `force(pointerX = …)` (a fraction of the width):

@sample CompStructure.kt#tileStates

Reference: [`KitBuilder.tile`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/tile.html),
[`Tile`](api/-soul-kit/com.soulreturns.soulkit.ui/-tile/index.html).

## Scroll

![A scroll area with its scrollbar](images/scroll.png)

A vertical scroll area. Its one child is laid out at full height and shown through the area's box; the wheel scrolls
smoothly, the thumb drags, a click on the track pages, and focus moving into the area scrolls the focused node into
view. The position survives rebuilds. The scrollbar is absent while the content fits.

@sample CompStructure.kt#scroll

- `scroll { … }` holds one child (use a column for several). It needs a height: `fixedHeight`, `grow()` in a column
  with a fixed height, or a parent that gives it one; its min-content height is 0, so without one it collapses.
- `step` (px per wheel notch) is a property of the returned `Scroll`.
- Windows (`window { … }`) and the split's rail scroll on their own; do not wrap them again.

Reference: [`KitBuilder.scroll`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/scroll.html),
[`Scroll`](api/-soul-kit/com.soulreturns.soulkit.ui/-scroll/index.html).

## List row

![List rows: rest, hover, pressed, focused, selected, disabled](images/listrow.png)

The row of a list: an icon or a leading slot (an avatar, a face, a dot), a title with an optional sub line (both cut
with an ellipsis when narrow) and a trailing slot (a chip, a switch, a chevron, a keycap). It washes on hover, `selected`
gives it the accent wash and a marker at its left edge. With an action it is clickable and focusable.

@sample CompStructure.kt#listRow

- `listRow(title, sub = null, icon = null, selected = false, variant = RowVariant.LIST, leading = null, trailing = null, onClick = null)`.
- Key rows whose order can change (`.key(name)`), so hover, focus and a switch's knob stay with their row.
- A control in the trailing slot (a switch) takes its own clicks; the rest of the row runs the row's action.
- `railItem(title, icon, selected, trailing, onClick)` is the row in `RowVariant.NAV` for navigation rails; see
  [Split and rail](#split-and-rail).
- Keyboard: Enter or Space runs the action; inside a virtual list Page Up/Down, Home and End move by rows. Narration:
  "Kibo_, Dungeon Hub, selected".

Reference: [`listRow`](api/-soul-kit/com.soulreturns.soulkit.ui/list-row.html),
[`ListRow`](api/-soul-kit/com.soulreturns.soulkit.ui/-list-row/index.html),
[`RowVariant`](api/-soul-kit/com.soulreturns.soulkit.ui/-row-variant/index.html).

## Sections and separators

![Section headers, captions and separators](images/sections.png)

Headings and dividers inside a page or a list. `sectionHeader` is a caption with an optional action at the right (a
"See all" button); `separator` is a hairline across the width, optionally with a small caption at its left; `caption`
is the small-caps label alone.

@sample CompStructure.kt#sections

- `sectionHeader(title, action = null)`, `separator(text = null)`, `caption(text, color = null)`.
- None of them takes focus; the narrator reads a section header's text when it reads the content.

Reference: [`sectionHeader`](api/-soul-kit/com.soulreturns.soulkit.ui/section-header.html),
[`separator`](api/-soul-kit/com.soulreturns.soulkit.ui/separator.html),
[`KitBuilder.caption`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/caption.html).

## Collapsible

![Collapsible sections: closed, open, hover, focused, disabled](images/collapsible.png)

A section that opens and closes: a header row (a chevron that turns, the title, an optional trailing part) over content
whose height animates. Use it to keep deep settings out of a newcomer's way ("Advanced"). Closed content is not built at
all, so it takes no focus, layout or drawing.

@sample CompStructure.kt#collapsible

- `collapsible(title, open = null, initiallyOpen = true, onToggle = null, trailing = null, content)`. With `open = null`
  the section keeps open/closed in its retained state (surviving rebuilds), starting at `initiallyOpen`. With a value,
  the caller owns it: a click calls `onToggle` with the new value, and the section animates when the next build passes
  it.
- Sections nest.
- Keyboard: Enter or Space on the header toggles, Right opens, Left closes. Narration: "Advanced, collapsed".

Reference: [`collapsible`](api/-soul-kit/com.soulreturns.soulkit.ui/collapsible.html),
[`Collapsible`](api/-soul-kit/com.soulreturns.soulkit.ui/-collapsible/index.html).

## Virtual list

![A virtual list of 10,000 rows, with the count of rows built](images/virtual.png)

A list of any length that builds, mounts, lays out and draws only the rows in view (plus a few on each side): ten
thousand rows cost what the twenty on screen cost. Rows may differ in height: a row not measured yet counts as
`estimate` px, and the list corrects its position as rows get their real heights, so the rows on screen do not jump.

@sample CompStructure.kt#virtualList

- `virtualList(count, estimate = 28, gap = 0, overscan = 2, key = { it }, focusEntry = -1, empty = null, row)`.
  `row` builds row `i`; `key` gives it its identity. Use the data's own key when the list can reorder or filter.
  Pass the selected index as `focusEntry` to start keyboard navigation on the selected row.
- Give it a height (`fixedHeight`, or `grow()` in a fixed column).
- The rows are lazy: build only what the row needs from your data, and keep the data itself outside the build.
- Keyboard: Tab and the arrows walk into rows just outside the view; Page Up/Down, Home and End jump. Wheel, thumb drag
  and track paging as in a scroll.
- On the returned `VirtualList`: `builtRows`, `firstBuilt`/`lastBuilt`, `rowTop(i)`, `focusRow(i)` (scrolls to the row
  and focuses it).

Reference: [`virtualList`](api/-soul-kit/com.soulreturns.soulkit.ui/virtual-list.html),
[`VirtualList`](api/-soul-kit/com.soulreturns.soulkit.ui/-virtual-list/index.html).

## Table

![Tables sorted ascending, descending and with a selected row](images/table.png)

Rows and columns of data on a virtual list: a header that stays while the rows scroll, fixed or flexible column widths
with minimums, per-column alignment, and text that ends in an ellipsis when narrow. Sortable columns show a caret; the
table only reports a header click, and the caller sorts its data and passes the order back.

@sample CompStructure.kt#table

When the columns need more width than the table has, the table scrolls sideways (header and rows together):
Shift+wheel, the thin scrollbar under the rows, or Left/Right on a focused row. `stickyFirst` keeps the first column in
place.

@sample CompStructure.kt#tableWide

- `table(columns, count, key = { it }, sort = null, onSort = null, rowHeight = 26, selected = -1, onRowClick = null, stickyFirst = false, empty = null, cell)`.
  `empty` can explain why there are no rows and offer a way to clear a filter. Use stable row keys to keep keyboard
  focus with an item when its position changes.
- `TableColumn(title, width = Track.fr(), minWidth = 40, align = Align.START, sortable = false)`; `TableSort(column, ascending)`,
  whose `clicked(column)` gives the next sort for a header click (the table uses it for `onSort`).
- Sort in the scope that reads the sort, once per change; for large data keep the sorted order cached by sort rather
  than sorting on every build.
- Keyboard: a sortable header sorts on Enter; rows are focusable when `onRowClick` is set. Narration: "Coins, column,
  sorted descending"; a row reads its cells.

Reference: [`table`](api/-soul-kit/com.soulreturns.soulkit.ui/table.html),
[`TableColumn`](api/-soul-kit/com.soulreturns.soulkit.ui/-table-column/index.html),
[`TableSort`](api/-soul-kit/com.soulreturns.soulkit.ui/-table-sort/index.html).

## Rearranging data

- `dataSplit(label, firstWidth, minFirst = 140, maxFirst = 320, onResize, first, second)` puts two working panes
  side by side. Save the new width in `onResize`. Drag the separator or press Left/Right to adjust it, Home/End
  for the limits, Esc to cancel a drag. Use `split` for navigation, which needs no resize control.
- `sortableList(items, label, key = { it }, itemLabel = { it.toString() }, onMove = …) { item -> … }` gives each
  item a numbered row, drag handle and move buttons. The handle supports Up/Down and Home/End. Supply stable keys
  and update the order with `items.moved(from, to)` so focus stays on the moved item.

## Details drawer

`drawerHost(open, onClose, width = 380, inset = 10, drawer = { … }) { … }` opens a panel over the right side
of its content. It leaves the page's columns and scroll position alone. The dimmed area is inactive; click it
or press Esc to close. Keyboard focus moves inside on open and back to the opener on close. Put navigation
outside the host if it should stay usable.

## Split and rail

![A split with a fixed-width rail of grouped entries](images/split.png)

For a short list of destinations, supply `StripItem`s. The fixed-width rail moves above the content when the split
gets narrow. Each destination keeps its label. If the row overflows, scroll with the wheel or drag it sideways;
selecting a destination brings it into view.

@sample CompStructure.kt#split

- `split(items, selected, onChange, title = null, railWidth = 136, compactBelow = 510, content)`. Widths are in
  logical pixels. The breakpoint uses the width of the split itself, not the screen.
- For a larger directory, `split(railWidth = 184, filter = null, rail, content)` keeps a fixed left rail. The
  optional filter stays above the scrolling groups. Build the entries with `railGroup(title, first = false)` and
  `railItem(title, icon, selected = false, trailing = null, onClick)`.
- Keyboard: Enter or Space opens a focused rail entry. The compact row is one Tab stop; Left/Right, Home and End
  select a destination, skipping disabled entries.

Reference: [`split`](api/-soul-kit/com.soulreturns.soulkit.ui/split.html),
[`railGroup`](api/-soul-kit/com.soulreturns.soulkit.ui/rail-group.html),
[`railItem`](api/-soul-kit/com.soulreturns.soulkit.ui/rail-item.html),
[`Split`](api/-soul-kit/com.soulreturns.soulkit.ui/-split/index.html).

## Window

![A window with a header, scrolling content and a footer](images/window.png)

The glass window of a screen: a header (an optional icon, the title, actions at the right, a close button), content that
scrolls between, and an optional footer row. The surface itself is `surface(SurfaceStyle.WINDOW)`; `window` adds the
parts around it.

@sample CompStructure.kt#window

- `window(title = null, icon = null, actions = null, onClose = null, footer = null, scrolls = true, content)`.
  `scrolls = false` lays the content out in a plain column (for content that scrolls itself, like a split).
- Size it with `sized(w, h)`, or let a parent stretch it.
- Keyboard: the close button is focusable like any icon button; Esc closing the screen is the screen's job
  (`KitScreen` does it).

Reference: [`window`](api/-soul-kit/com.soulreturns.soulkit.ui/window.html),
[`KitBuilder.surface`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-builder/surface.html),
[`SurfaceStyle`](api/-soul-kit/com.soulreturns.soulkit.ui/-surface-style/index.html).

## Icon square

![Icon squares: rest, hover, focused, disabled](images/iconsquare.png)

A small square holding one icon, for a row of quick actions or categories. On hover it lifts and fills with the accent;
give each a tooltip, since the icon is all it shows.

@sample CompStructure.kt#iconSquare

- `iconSquare(icon, label, size = 28, onClick)`; the icon scales with the square (15 px in 28). `label` is its
  narration.
- Keyboard: focusable; Tab and the arrows walk a row of them, Enter runs one.

Reference: [`iconSquare`](api/-soul-kit/com.soulreturns.soulkit.ui/icon-square.html).

## Rank row

![Rank rows: normal, highlighted, without a face, in other tints](images/rankrow.png)

One leaderboard row: the rank, an optional player face, the name and a total that counts up, with a bar of the row's
share growing in behind them. The bars of a list grow in one after another.

@sample CompStructure.kt#rankRow

- `rankRow(index, rank, profile, name, total, fraction, highlight = false, tint = AMBER, format = KitNumbers::compact)`.
  `fraction` is the bar's share of the row (0..1, usually total ÷ the leader's total). `index` is the row's place in
  its list and only staggers the entrance (520 ms + 90 ms per row). `highlight` marks the player's own row.
- Not clickable; wrap it for that. Reduce motion shows the bars at once. Narration: "2, Kibo_, 742.3k".

Reference: [`rankRow`](api/-soul-kit/com.soulreturns.soulkit.ui/rank-row.html).
