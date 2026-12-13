# A HUD tracker

A tracker panel on the HUD that counts what the player catches: a Session and a Total tab, a count per row, a sort
choice, a reset action, and a background the player can switch off. The player places it in the shared HUD editor, in
the mod's own tab and its own group, and sees it over the inventory with its controls. Everything used here is
explained on [HUDs](huds.md).

![The shared HUD editor with a tab per mod](images/example-hud-editor.png)

## The data

The tracker reads rows; the mod counts. Keep the rows ready when the data changes, so the panel only reads a list each
frame:

@sample RecipeHudTracker.kt#data

## The panel's own state

`TrackerSettings` is what the player changes on the panel itself: the tab, the sort, the visible columns, the scroll
position and which dropdown is open. SoulKit asks you to keep it, so it can live wherever your settings live. Here the
lasting parts are stored as HUD options in `config/soulkit/huds.json`, next to the panel's placement, through
`HudPlacements.option`/`setOption`; `markDirty()` is the panel's signal that something changed. The panel's background
switch is stored the same way.

@sample RecipeHudTracker.kt#panelState

## The HUD

The `TrackerHud` gets its id (`mymod:catches`), its name in the editor and its group. The `TrackerSpec` describes the
panel: one column (the count, per tab), two sorts, where the rows come from and how a row is labeled, the reset action,
and when the panel shows at all. `configuredOn()` lists it in the editor while the feature is on, so a player can place
it before the first catch. `menuToggles()` adds the background switch to the editor's inspector.

@sample RecipeHudTracker.kt#hud

## Registering it

At start, on the client thread (your `ClientModInitializer`): declare the group's tab, add the HUD to the host and to
the inventory overlay. `HudEditor.open(parent)` is the "Move HUDs" button of your settings screen
([A settings page](recipe-settings-page.md)); `/soulkit hud` opens the same editor.

@sample RecipeHudTracker.kt#register

## What the player gets

- In the HUD editor: a tab named after your mod (its name in `fabric.mod.json`) with a **Fishing** group tab, the
  panel showing its preview or live rows at its default place (12 px from the left, 100 px down). They drag it,
  scroll to scale it, attach it to another HUD, and right-click it for its inspector, with the Background switch.
- On the HUD: the panel while there is something caught, at the player's place and scale.
- With the inventory open: the panel over it, with its tab strip, sort and column choices and the reset action. The
  controls show while the pointer is over the panel (`TrackerHudHost.controlsOnHover`).
- Placement, tab, sort and column choices survive restarts in `config/soulkit/huds.json`; the counts are the mod's to
  keep.

## Variations

- **More columns**: add `TrackerColumn`s (coins, XP per hour); each can be shown or hidden by the player.
- **A filter**: `TrackerSpec`'s `filterVariants` and `filterPredicate` let the player hide kinds of rows.
- **A simpler HUD**: a `MovableHud` with its own `drawContent` ([HUDs](huds.md#movable-huds)).
