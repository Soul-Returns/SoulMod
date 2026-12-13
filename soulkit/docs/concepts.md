# Concepts

SoulKit is declarative: you write a build function that says what the UI looks like for the current values, and
SoulKit works out what to measure, lay out, draw and animate. This page explains the model behind that, in the order
you meet it: the tree, state and scopes, identity, rebuilds and replay, and threads.

## The tree

A SoulKit UI is a **tree of nodes** (`Node`). Containers (`row`, `column`, `stack`, `grid`, `scroll`, `surface`, …)
hold children; leaves (`text`, `button`, `toggle`, `custom`, …) draw something. You never create the tree by hand: a
build block written in the **`KitBuilder` DSL** declares it. Every DSL function adds one node to the container it is
called in and returns that node, so modifiers chain: `text("Hi").grow().pad(4)`.

A **`KitTree`** owns one such UI: the build block, the theme, the root node of the last build, focus, hover, open
overlays and the retained state of every node. A **`KitScreen`** is a Minecraft `Screen` that hosts one tree: it calls
your `build()` as the tree's build block, scales the tree to the SoulKit UI scale, and feeds it every frame and every
input event.

@sample CoreConcepts.kt#screen

A tree does not need a screen. Anything that can call it once per frame on the client thread can host one, a HUD layer
for example: `update(width, height)` builds and lays out as needed, `updateHover()` follows the pointer (skip it when
there is none), and `draw(g, now)` draws. Sizes are in SoulKit px, so the host scales the pose by `SoulUi.factor()`
first, as `KitScreen` does:

@sample CoreConcepts.kt#tree

For HUDs, prefer SoulKit's HUD framework ([HUDs](huds.md)), which hosts trees for you and lets players move them.

## State and scopes

The build function is not called every frame. It runs when the tree is first shown, and again only when something it
read has changed. "Something it read" means a **`KitState`**: a holder made with `state(initial)`.

- Reading `state.value` during a build **subscribes** the part of the tree being built.
- Writing `state.value = …` (or `state.update { … }`) with a different value refreshes exactly the subscribed parts
  before the next frame.

Which part is subscribed depends on where the read happens:

| Where you read `value` | What a write rebuilds |
|---|---|
| Inside `scope { … }` | That scope only (a column; its block runs again) |
| Inside an overlay's content (a popover, a dialog) | That overlay's content only |
| Anywhere else in the build | The whole tree |
| In a state-bound control: `toggle(state, …)`, `checkbox(state, …)`, `slider(state, …)`, `textField(state)`, `passwordField(state)`, `textArea(state)` | Nothing: the control redraws (and re-measures) itself |

The rule that follows: **read a state in the smallest scope that shows it**, and hand controls the state itself rather
than its value.

@sample CoreConcepts.kt#scope

A scope is a column (it takes `gap` and `align` like one). Its rebuild replaces its children, keeps everything around it
untouched (nodes, layout, recorded drawing, focus, running entrances), and lays out only as far up as its new size
reaches: when the scope keeps its size, nothing outside it is even measured again. Scopes nest; when an outer scope
rebuilds, its inner scopes are built anew with it.

**`select`** subscribes to a part of a value. The scope rebuilds only when that part (compared with `equals`) changes:

@sample CoreConcepts.kt#select

**`peek()`** reads without subscribing: use it in event handlers, draw code and anywhere outside a build. **`update`**
is an atomic read-modify-write:

@sample CoreConcepts.kt#peek

State that is not in a `KitState` (a config object, a service of your own) cannot subscribe anything. When it changes,
call `tree.invalidate()`, which rebuilds the whole tree before the next frame:

@sample CoreConcepts.kt#invalidate

States hold their readers weakly, so a state kept in a long-lived object never keeps a closed screen alive.

## Identity and keys

Nodes are cheap and short-lived: every rebuild creates new node objects. What must survive a rebuild lives in the
node's **retained state** (`NodeState`): hover, press and focus (each with its tween), the entrance progress, and
component state such as a toggle's knob position, a field's text and cursor, or a scroll position. Components with more
state return a `NodeState` subclass from `newState()`.

The tree hands a retained state to the node with the same **identity** (path) in the next build. A node's path is its
parent's path plus either:

- `#<key>` when the node has a key (`.key("…")`, any value with a stable `equals`), or
- its class name and its index among siblings of the same class without a key (`TextNode0`, `TextNode1`, `Button0`).

Because of this, a rebuilt toggle slides its knob from where it was instead of jumping, a field keeps its cursor, and
focus stays on the control that had it. It also means **list items that can be reordered, inserted or removed need
keys**: without them, item 3 inherits item 2's state when item 2 is removed. Give each item a key from its data (an
id, a name), not from its index. If a node at a path has a different type than last time (`accepts(state)` returns
false), it gets a fresh state.

## Rebuild and replay

There are three kinds of frame work, from most to least expensive:

1. **Rebuild**: run a build block (the tree's, a scope's or an overlay's), mount the new nodes on their retained state,
   and lay out what changed. Happens after a state write, `invalidate()`, a size change of the host, or
   `replayEntrance()`.
2. **Layout**: measure and place nodes. After a rebuild, a resize, or `requestLayout()` (a node's size changed without
   a rebuild).
3. **Draw**: every frame. But a node that did not change is not drawn again: SoulKit records the GUI elements each node
   submitted to Minecraft the last time it drew and **replays** them. A replay is only taken when the node's pose,
   opacity, clip, layout, theme and `drawVersion` are unchanged, no transition of its retained state is running, and
   the node is not `dynamic`. A resource reload (F3+T, a resource pack change) drops every recording.

So for a node of your own:

- If its drawing depends on time or on the pointer (a pulse, a light that follows the cursor), override
  **`dynamic(now)`** to return true while that is so; it is then drawn every frame.
- If what it draws changes without a rebuild or layout (a value set from an event), bump **`drawVersion`**.
- If it animates a tween of its own, keep the tween in a `NodeState` subclass and include it in `running(now)`; the
  node draws every frame while it runs (see [Motion](motion.md#a-component-that-animates)).

@sample CoreConcepts.kt#nodes

`custom(w, h, redraw) { d, n -> }` draws with full access to the drawing context without writing a class. It has no
default for `redraw`: say `Redraw.ON_CHANGE` for static drawing (recorded once, replayed until the tree rebuilds or lays
out) or `Redraw.EVERY_FRAME` when it reads the time or the pointer.

@sample CoreConcepts.kt#custom

Drawing helpers on `KitDraw` (`panel`, `surface`, `shadow`, `glow`, `icon`, `text`) apply the inherited opacity and the
clip of the nearest clipping ancestor for you. Read colors from `d.theme` ([Theming](theming.md)) and the frame time
from `d.now`.

**Entrances** (`.enter(Enter.RISE)` and friends) play when the tree first builds and again after
`tree.replayEntrance()`. A node that appears later (a new list row) shows at once, unless the tree's
`replayIfFresh` is set.

## Threads

- **State writes are thread-safe.** Write a `KitState` from a network thread, an event thread or a scheduler: the value
  is published safely, and the rebuild it causes runs on the client thread in the next frame. `update { }` is atomic.
  `tree.invalidate()` may also be called from any thread.
- **Everything else is client-thread only**: building, layout, input, drawing, opening overlays, `setFocus`,
  `tree.theme`. Nothing of the tree runs on the writer's thread, except a `select` transform, which runs at every write
  on the writer's thread to decide whether the part changed. Keep it a pure, cheap function of the value.
- Reads from other threads never subscribe anything.
- A value whose insides another thread mutates needs its own synchronization. Prefer immutable values: write a new
  list instead of adding to the old one.

@sample CoreConcepts.kt#threads

## Next

- [Layout](layout.md) for how containers size and place their children.
- [Performance rules](performance.md) for what these mechanics mean in practice.
- The reference: [KitTree](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-tree/index.html),
  [KitState](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-state/index.html),
  [Node](api/-soul-kit/com.soulreturns.soulkit.ui/-node/index.html).
