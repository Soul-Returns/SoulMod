# Layout

SoulKit's layout is a small subset of CSS: flexbox rows and columns without wrapping, stacks, a grid with fixed,
fractional and auto tracks, and a vertical scroll area. All sizes are **SoulKit px** (logical pixels at the player's
SoulKit UI scale), whole numbers, and every box is border-box: a fixed width includes the padding.

Layout runs in two passes. **Measure** asks every node how large it wants to be within a maximum size; **place** gives
it a box and lets it place its children. A node also reports its **min-content** width: the narrowest it can be
without cutting what it shows. Rows, columns and stacks never make a child narrower than that.

## Rows and columns

`row` puts its children left to right, `column` top to bottom, `gap` px apart.

| Parameter | Row default | Column default | Meaning |
|---|---|---|---|
| `gap` | 0 | 0 | Px between neighboring children |
| `align` | `Align.CENTER` | `Align.STRETCH` | Placement across the axis: `START`, `CENTER`, `END`, `STRETCH` |
| `justify` | `Justify.START` | `Justify.START` | Placement of leftover space along the axis: `START`, `CENTER`, `END`, `SPACE_BETWEEN` |

@sample CoreLayout.kt#rowcolumn

`spacer()` is empty space that grows (CSS `margin-left: auto`): it pushes what follows to the far end. `gap(w, h)` is
empty space of a fixed size.

`justify` only matters when nothing in the row or column grows; with a growing child there is no leftover space:

@sample CoreLayout.kt#justify

A child with a fixed size across the axis (a `fixedHeight` in a row, a `fixedWidth` in a column) is never stretched,
as in CSS, where stretch applies to auto sizes only.

## Grow and shrink

**`grow(weight)`** makes a child take `weight` shares of the free space along its container's axis (CSS
`flex-grow`). Its starting size is 0, like CSS `flex: 1`, so growing children divide the space by their weights,
whatever their content:

@sample CoreLayout.kt#grow

In a column, `grow()` takes free height; the column needs a height of its own for that (a `fixedHeight`, a `grow()` in
its parent, or the screen).

When the children of a **row** do not fit, those marked **`shrinks()`** give up width in proportion to theirs, each down
to its min-content and no further; what one cannot give up, the others take over. Children that do not shrink keep
their width and the row overflows. One-line text that shrinks ends in an ellipsis; its min-content is 0.

@sample CoreLayout.kt#shrink

What min-content is for each kind of node:

| Node | Min-content width |
|---|---|
| A control (button, toggle, field) | Its natural width: a control never gets narrower than its content |
| One-line text that shrinks | 0 (it ellipsizes) |
| Wrapping text | Its longest word |
| Row | Sum of its children's, plus gaps |
| Column, stack | The largest of its children's |
| Grid | Its px and auto tracks |
| Scroll | 0 |

`limits(minW = …)` raises it; a node of your own can override `minContentWidth(natural, ctx)`.

## Stacks and centering

`stack(alignX, alignY)` puts its children on top of each other in one box. With `Align.STRETCH` (the default) a
child fills the box along that axis; with `START`, `CENTER` or `END` it keeps its measured size and sits at that edge.
`center { }` is a stack that centers along both axes, and takes all the space it gets.

@sample CoreLayout.kt#stack

## Grids

`grid(columns, rows, gap, rowGap)` places children row by row into cells (CSS grid auto-placement). Tracks are:

- `Track.px(n)`: exactly `n` px.
- `Track.fr(weight)`: a share of what the px and auto tracks leave.
- `Track.auto`: as large as its largest child that spans only it.
- `Track.repeat(count, track)`: `count` copies (by default of `Track.fr()`), like CSS `repeat(n, 1fr)`.

Rows you do not list are auto. `.span(cols, rows)` lets a child cover several cells; placement skips cells already
covered. Children fill their cell area.

@sample CoreLayout.kt#grid

## Scrolling

`scroll { }` is a vertical scroll area with SoulKit's scrollbar: smooth wheel scrolling, thumb dragging, paging by
clicking the track, and scrolling a focused control into view when focus moves by keyboard. It needs a height: give it
a `fixedHeight`, `grow()` it in a column that has a height, or put it where its parent decides the size.

@sample CoreLayout.kt#scroll

For long lists, use `virtualList` instead, which builds only the rows in view ([Performance rules](performance.md)).

## Sizing modifiers

| Modifier | Effect |
|---|---|
| `sized(w, h)` | Fixed width and height in px; `AUTO` keeps one axis free |
| `fixedWidth(w)`, `fixedHeight(h)` | Fix one axis |
| `limits(minW, minH, maxW, maxH)` | Bounds for an auto size (`UNBOUNDED` by default) |
| `pad(all)`, `pad(left, top, right, bottom)`, `padHV(h, v)` | Space inside the edge |
| `alignSelf(align)` | This node's own placement across its container's axis |
| `grow(weight)` | Share of free space along the container's axis |
| `shrinks()` | May give up width in a tight row, down to its min-content |
| `span(cols, rows)` | Cells covered in a grid |

@sample CoreLayout.kt#modifiers

A build may read `tree.width` and `tree.height` to pick a layout: a change of the host's size rebuilds the tree.

## Worked example

A settings window: a row whose text column grows and wraps while the switch keeps its size, a scrolling body that
takes the window's free height, and a footer with its button at the right.

@sample CoreLayout.kt#worked

Step by step:

1. `center` gives the window its measured size in the middle of the screen; `sized(360, 260)` fixes that size, and
   `pad(18)` is inside it.
2. The window is a column (stretch): the header row, the scroll and the footer row are each 324 px wide (360 minus
   2 x 18).
3. In the header, the title `shrinks()`, so a long title ellipsizes before the close button is pushed out.
4. The scroll `grow()`s: it takes the height the header, the footer and the gaps leave.
5. In each setting row, the text column `grow()`s: it takes the width the switch and the gap leave, and its
   description wraps within it, at most two lines.
6. `row(justify = Justify.END)` puts Done at the right of the footer.
