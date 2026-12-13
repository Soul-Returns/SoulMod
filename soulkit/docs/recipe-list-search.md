# A list with search

A screen with a search field over a long list: typing filters the list as you type, only the rows in view are built,
and an empty state explains when nothing matches and offers to clear the search. The list here is a player's friends,
each row with the friend's face and an online chip.

![A virtual list of 10,000 rows (the gallery's Virtual list page)](images/virtual.png)

## The screen

@sample RecipeListSearch.kt#recipe

## How it works

- **The query is a state**, owned by the screen. The field is bound to it (`textField(query, …)`), so typing writes it
  and redraws the field without rebuilding the page. `autoFocus` puts the caret in the field when the screen opens.
- **Only the results rebuild.** `scope { results() }` is the only place that reads `query.value`, so each keystroke
  rebuilds that scope and nothing else: the window, the title and the field stay as they are, and the field keeps its
  caret and selection ([Concepts](concepts.md)).
- **The filter runs once per change**, in the scope's build. For a few thousand entries a plain `filter` is fine; for
  more, or for a costly match, cache the result by query rather than filtering in every row.
- **`virtualList`** builds only the rows on screen. The rows are keyed by the friend's name (`key = { shown[it].name }`):
  when the filter removes rows above, hover and focus stay with the right friend instead of with a position
  ([Structure](components-structure.md#virtual-list)).
- **The empty state** replaces the list when nothing matches, quotes the query, and its action clears it. Setting
  `query.value = ""` also clears the bound field.
- **Rows** are `listRow`s with a face in the leading slot and a chip in the trailing one; a click (or Enter) runs the
  row's action ([Minecraft parts](components-minecraft.md#player-face)).

Keyboard: the field has focus; Tab moves into the list, the arrows walk the rows (the list scrolls along), Page Up/Down
and Home/End jump, Enter runs a row, Esc closes the screen.

## Variations

- **Sorting or columns**: use a `table` instead of the virtual list; it takes the same `count`/`key` and adds sortable
  headers ([Structure](components-structure.md#table)).
- **A count in the field**: put the shown count in the scope, as above, or in the field's placeholder.
- **Search across pages** rather than within one list: the search palette ([Overlays](overlays.md#search-palette)).
