# A dashboard-like bento

A home screen made of tiles: a header with the player's face, a greeting and a search box, a grid of tiles of
different sizes (one spanning two rows, holding switches), and a row of compact tool tiles. The search box and Ctrl K
open the search palette over the features and tools; switching a feature there keeps the palette open.

![The gallery's bento example](images/bento.png)

## The screen

@sample RecipeBento.kt#recipe

## How it works

- **The layout is two grids.** The first has three columns (300 px and two equal shares) and two 112 px rows; the
  Features tile takes both rows with `span(rows = 2)`. The Tools grid is four equal columns of compact tiles. Fixed
  row heights keep the bento's shape whatever the tiles hold ([Layout](layout.md)).
- **Tiles navigate.** Each tile's `onClick` calls `open(id)`, which the mod maps to its pages. A tile with a body (the
  Features tile) holds controls; the switches take their own clicks, the rest of the tile still opens the page
  ([Structure](components-structure.md#tile)).
- **The search box is a `box` with `onClick`**, not a text field: it looks like a field and opens the palette, where
  the typing happens. `label("Search")` names it for the narrator.
- **The palette** lists the features (with their state as the sub text) and the tools. `keepOpen` keeps it open for
  the feature switches, and it asks for the items again after one runs, so the row shows "On" or "Off" at once
  ([Overlays](overlays.md#search-palette)). `peek()` reads a state without subscribing, since `searchItems()` runs
  outside a build.
- **Ctrl K** is the screen's own key handling: SoulKit does not bind it. The check for `tree.hasOverlay` keeps it from
  opening a second palette over the first; Cmd works as well as Ctrl on macOS.
- **Entrances**: `enter(Enter.WINDOW)` on the window and `enter(Enter.RISE)` on the tiles make them rise in one after
  another when the screen opens ([Motion](motion.md)).

## Variations

- **Live tiles**: show changing data in a tile's sub line or body from a `KitState` read in a `scope` inside the body,
  so a change rebuilds only that tile.
- **A tile with a chart, a countdown or a progress ring** in its body: any component fits
  ([Feedback](components-feedback.md)).
- **Narrow windows**: give the first track `Track.fr()` instead of a fixed width, and the grid shares the width out.
