# Performance rules

A SoulKit screen costs little per frame when nothing changes: unchanged nodes replay what they drew last frame, and
rebuilds are limited to the parts of the tree that read a changed value ([Concepts](concepts.md#rebuild-and-replay)).
These rules keep it that way in your own screens and components.

## Rules

1. **Read state in the smallest scope that shows it.** A read outside any `scope` subscribes the whole tree: every
   write then rebuilds and lays out the whole screen, and every node draws anew once.

   @sample CorePerformance.kt#smallest

2. **Give controls the state, not its value.** `toggle(state, …)`, `checkbox(state, …)`, `slider(state, …)`,
   `textField(state)`, `passwordField(state)` and `textArea(state)` redraw themselves when the state changes; nothing
   around them rebuilds. Reading `state.value` in the page only to pass it to a control rebuilds the page on every
   keystroke or slider step.

3. **Use `select` for derived reads.** A list filtered by a search field should rebuild when the set of matches
   changes, not on every letter (`query.select { … }`).

4. **Do not allocate per frame.** `drawSelf` runs every frame a node is not replayed (while it animates, is dynamic, or
   after a change). Keep strings, lists and lambdas out of it: format when the value changes and keep the result.
   SoulKit's motion types allocate nothing, and an idle SoulKit frame allocates next to nothing (see below).

   @sample CorePerformance.kt#alloc

5. **Let nodes replay.** A node is drawn anew only when it must: override `dynamic(now)` only while its drawing really
   depends on time or the pointer, bump `drawVersion` when its look changes without a rebuild, and state the redraw of a
   `custom` node honestly: `Redraw.ON_CHANGE` for static drawing, `Redraw.EVERY_FRAME` only when it reads the clock or
   the pointer.

6. **Virtualize long lists.** `virtualList(count, estimate, key = …) { i -> … }` builds, lays out and draws only the
   rows in view plus `overscan` rows (2 by default) on each side, measures each row once by its key and estimates the
   rest. A `column` of thousands of rows in a `scroll` builds and measures all of them on every rebuild.

   @sample CorePerformance.kt#virtual

7. **Key rows from their data.** Keys keep retained state, recordings and focus with the right row when the list
   changes ([Concepts](concepts.md#identity-and-keys)); `virtualList` also caches measured heights by key.

8. **Respect the clip.** Scroll areas, collapsing sections and tables clip their children; `KitDraw`'s helpers
   (`panel`, `surface`, `text`, `icon`, …) apply the current clip (`d.scissor`) for you, and nodes wholly outside the
   nearest scroll area's view are skipped without drawing. When you draw through `d.g` with lower-level SoulKit parts,
   pass `d.scissor` on, and draw nothing when your own clip computes to an empty box: never hand Minecraft a zero-size
   scissor (vanilla throws "Scissor size must be >0").

9. **Item slots stay live.** An item slot's frame, count and mark replay like any node, but the item itself is
   extracted by Minecraft every frame (its model can change without any change SoulKit sees: clocks, compasses,
   cooldowns). A screen with hundreds of slots costs that much per frame.

## Measuring

`KitScreen.stats` (`FrameStats`) measures the library's own work for a screen, on the render thread: the time of
update, hover and drawing the tree (not Minecraft's rendering), and the bytes allocated, averaged over the last frames.
Log it from your screen to see what a change costs:

@sample CorePerformance.kt#stats

SoulKit's gallery does the same and logs a line every 5 seconds:

`[SoulKit/Frame] page=colors scale=1.50 avg … ms (max …) · … B/frame avg · …/… frames allocated nothing · last frame: … nodes drawn, … replayed, … B allocated while replaying`

For HUDs, start the game with **`-Dsoulkit.hudFrameLog=true`**: SoulKit's HUD layer then logs
`[SoulKit/HudFrame] avg … ms (max …) · … B/frame · … frames` every 5 seconds. That is the HUD host's own extraction
work on the render thread, not the GPU or the whole frame.

For reference, the gallery's Colors page (reduce motion on, UI scale 1.5) was measured at 0 of 218 nodes drawn anew,
0.14 ms and 3.2 KB per frame, of which 3.1 KB is Minecraft's own `GuiRenderState` taking the replayed elements; SoulKit
itself allocated about 64 bytes.
