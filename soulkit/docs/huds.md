# HUDs

SoulKit has a HUD framework that any mod can put its HUDs into: one host draws every mod's HUD elements at the SoulKit
UI scale, players place them in one shared editor, and their placements live in one file. Two mods that both use
SoulKit share the editor; each mod gets its own tab. This page covers the framework from an outside mod's side, for a
mod with the id `mymod`. [A HUD tracker](recipe-hud-tracker.md) puts it together.

![The gallery's HUD page: a tracker, an alert and a toast on the HUD](images/hud.png)

## Elements and the host

Everything on the HUD is a `HudElement(modId, id)`. Its `key` is `<modId>:<id>` (`mymod:ping`): it names the element
everywhere (placements, links, crash isolation), so keep ids stable across versions. `SoulKitHud.add(element)` adds it
to the host; call it on the client thread at start (your `ClientModInitializer`), never from inside a HUD pass.

The host is one Fabric HUD layer (`soulkit:hud`, before the chat). Each frame it pushes the SoulKit UI scale, draws
the elements in the order they were added (`foreground` elements after the others), then SoulKit's own HUD parts and
the HUD toasts. It is hidden with the rest of the HUD (F1). An element that throws is logged once and left out for the
rest of the session, without taking the other HUDs down.

An element draws in SoulKit px, the UI scale already applied, and reads its state at the point of use, every frame:

@sample CompHuds.kt#plainElement

Most HUDs should be movable instead (next section); a plain `HudElement` is for things the player does not place
(a crosshair mark, a full-screen effect).

Reference: [`HudElement`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-element/index.html),
[`SoulKitHud`](api/-soul-kit/com.soulreturns.soulkit.hud/-soul-kit-hud/index.html).

## Movable HUDs

A `MovableHud(modId, id, displayName, group)` is an element the player drags, scales and attaches in the editor. The
subclass owns only its content: it reports a size and draws at (0, 0); where it goes comes from its stored placement,
resolved by the same layout for the live HUD and the editor, so the two never disagree.

@sample CompHuds.kt#settings

@sample CompHuds.kt#movableHud

What to implement:

- `configuredOn()`: the feature is switched on. The editor lists only HUDs whose feature is on, so a player can place a
  HUD before it has anything to show, and never sees one they turned off.
- `isEnabled()`: it draws this frame (on, and something to show now).
- `defaultTransform()`: where a new player sees it, and where the editor's Reset puts it.
- `contentSize(preview)`: width and height in SoulKit px at scale 1. With `preview` true (in the editor) report and draw
  sample content even when there is no live data.
- `drawContent(g, preview)`: draw with the top-left at (0, 0); position and the HUD's scale are already applied.

Optional: `menuToggles()` adds switches to the editor's inspector, `settingsScreen(parent)` a "Settings…" button,
`supportsFontOverride()` and `supportsTextShadow()` hide the per-HUD font and shadow controls when your HUD owns those
settings. In `drawContent`, `boldFont()`, `fontChoiceIndex()` and `textShadow()` give the effective text style: the
player's per-HUD choice in the editor, else `SoulKitHud.textDefaults` and SoulKit's HUD font.

Register the HUD and the editor tabs it names:

@sample CompHuds.kt#register

Reference: [`MovableHud`](api/-soul-kit/com.soulreturns.soulkit.hud/-movable-hud/index.html),
[`HudMenuToggle`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-menu-toggle/index.html),
[`HudTextDefaults`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-text-defaults/index.html).

## Groups

The editor shows one mod's HUDs at a time, as tabs, and within a mod one **group** at a time: HUDs of different groups
may share a spot because they never show together (a dungeon HUD and a fishing HUD), so they are placed in separate
views. `HudGroups.register(modId, HudGroup(id, title, order, backdrop))` declares a group's tab title and order; a HUD
naming a group nobody registered still gets a tab, titled from its id, after the registered ones.

A `HudBackdrop` is drawn behind a group's HUDs in the editor and offers its frame as a snap target: for HUDs that only
show over a certain screen, like an inventory preview. Both its methods work in GUI px.

@sample CompHuds.kt#backdrop

Reference: [`HudGroups`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-groups/index.html),
[`HudGroup`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-group/index.html),
[`HudBackdrop`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-backdrop/index.html).

## Placements and `huds.json`

A HUD's place is a `HudTransform`:

- **Screen anchor.** `hAnchor` (left, center, right) and `vAnchor` (top, middle, bottom), as `HudAnchor.START`,
  `CENTER`, `END`, with `offsetX`/`offsetY` from that region (negative from the right or bottom). The margin stays the
  same at any window size. With `autoAnchor` (the default) every drop in the editor picks the nearest region again.
- **Scale**, a multiplier on top of the global UI scale.
- **Text style** overrides: `fontMode`, `fontChoice`, `textShadowMode` (0 = follow the default).
- **Link** (optional, next section).

The resolved box is always kept on screen; the stored values stay for when there is room again. Everything is in
SoulKit px.

Placements are stored in `config/soulkit/huds.json`, for every mod, by mod id and placement key (the HUD's `id`, or
what `placementKey()` returns: a HUD with several setups can switch keys). `MovableHud.readTransform()` reads the
stored transform or the default; `writeTransform` stores one. Read the transform at the point of use, never cache it:
the editor or a reload can change it at any moment.

`HudPlacements` is the store: `get`/`put`/`remove` for transforms, `option`/`setOption` for small per-HUD strings
(a tracker's tab, a sort order), `editor`/`updateEditor` for the editor's own preferences (edge snapping, link gap,
detach confirmation, …), `addListener` and `reload`. It loads on first use, saves atomically on every change, and backs
an unreadable or newer file up before replacing it.

@sample CompHuds.kt#options

If your mod stored placements itself before it used SoulKit, hand them over once.
`HudPlacements.adopt(HudHandover(...))` fills only what SoulKit's file does not have yet, so a player's choice in
SoulKit always wins, and returns false when the save failed: keep your copy then and try again at the next start.
Repeating it is harmless.

@sample CompHuds.kt#handover

Reference: [`HudTransform`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-transform/index.html),
[`HudAnchor`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-anchor/index.html),
[`HudPlacements`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-placements/index.html),
[`HudHandover`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-handover/index.html).

## Links and anchors

A HUD can be attached to another HUD or to a vanilla HUD element: it then follows its target's position (and, on the
attached side, its size). `HudLink(target, h, v, offsetX, offsetY, …)` names the target as `hud:<modId>:<id>`
(`HudTargets.hud(…)`) or `vanilla:<id>` (`HudTargets.vanilla(…)`, ids in `VanillaIds`) and the side with `HudPlace`
values per axis: `OUT_START`/`OUT_END` outside the target (left/right of it, above/below it), `START`/`CENTER`/`END`
lined up with its edges. A linked HUD never overlaps its target: with no room on its side it shows on the opposite side
until there is room again. While the target is hidden, `whenHidden` picks between the HUD's own screen anchor
(`HudLinkHidden.SCREEN`) and taking the target's place (`TAKE_PLACE`). A link cycle is broken at the HUD that closes
it.

Players make links in the editor by dropping a HUD next to another. A default transform can carry one too:

@sample CompHuds.kt#link

Vanilla targets exist only when a mod tells SoulKit where vanilla's HUD elements are: `HudLayouts.vanillaTargets` takes
a `HudVanillaTargets` provider (none by default; Soul provides one). `HudLayout` is the resolver behind all of this, and
`HudLayouts.live()` the layout of the current HUD pass (one per frame, shared by every HUD in it).

Reference: [`HudLink`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-link/index.html),
[`HudPlace`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-place/index.html),
[`HudTargets`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-targets/index.html),
[`HudLayouts`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-layouts/index.html),
[`HudLayout`](api/-soul-kit/com.soulreturns.soulkit.hud/-hud-layout/index.html).

## Trackers

`TrackerHud` (package `hud.tracker`) is a ready-made movable panel for counting things: a header, tabs (Session,
Total, …), a scrollable list of rows with numeric columns, summary chips, and, while the player's own inventory is open,
controls for sort, columns, filter and reset. It is a `MovableHud`, so it is placed like any other; you supply:

- a `TrackerSpec<T>`: the title, `columns` (`TrackerColumn`: a cell value per row and tab, a total for the chip),
  `sorts` (`TrackerSort`: a comparator), `rowsProvider` (the rows for a tab), `rowLabel`, `rowLabelColor`, `isVisible`,
  and optional parts (filters, a reset action, a timer line, extra header or footer lines, footer dropdowns);
- `TrackerSettings`: the panel's tab, sort, scroll, filter and column visibility. Persisting it is yours; store it as
  HUD options next to the placement, as the recipe does;
- `drawBackground()` and `backgroundColor()`, plus the `MovableHud` parts (`configuredOn`, `defaultTransform`).

The spec's functions run more than once per frame (the panel measures, then draws): keep them pure and cheap, and
prepare the rows when your data changes, not in `rowsProvider`.

`SoulKitHud.add(tracker)` puts it on the HUD; `TrackerHudHost.add(tracker)` also draws it over the player's inventory
(on top of the inventory's dim, where its controls work). SoulKit hooks the inventory itself. Over any other container
screen the panel hides. `TrackerHudHost.controlsOnHover` decides whether the controls show only while the pointer is
over the panel (the default) or always.

`TrackerSpec.icon` identifies a tracker even when it is empty. Reset is available only for a nonempty Session,
never for Total. It asks for confirmation and leaves all-time totals alone. If your tracker prefilters rows,
has permanent watch entries or tracks time without rows, use `hasSessionData` to report what a reset would clear.

Reference: [`TrackerHud`](api/-soul-kit/com.soulreturns.soulkit.hud.tracker/-tracker-hud/index.html),
[`TrackerSpec`](api/-soul-kit/com.soulreturns.soulkit.hud.tracker/-tracker-spec/index.html),
[`TrackerSettings`](api/-soul-kit/com.soulreturns.soulkit.hud.tracker/-tracker-settings/index.html),
[`TrackerColumn`](api/-soul-kit/com.soulreturns.soulkit.hud.tracker/-tracker-column/index.html),
[`TrackerHudHost`](api/-soul-kit/com.soulreturns.soulkit.hud.tracker/-tracker-hud-host/index.html).

## Alerts

`Alerts` (package `hud.alert`) is one shared on-screen alert: a big centered title in a color, a smaller line under
it, and `+N` when more are waiting (the highest `priority` shows, newest first among equals). Every feature of every
mod hands its alert here instead of drawing its own, so alerts never pile up on each other. `AlertHud` draws it; it is a
movable HUD (`soulkit:alert`) in SoulKit's General group. Its **Backdrop** is on by default and can be turned off
in the editor. Reduced motion keeps the message still.

- **Timed**: `Alerts.show(id, title, subtitle, color, sound, durationMs, priority)` shows it and fades it out over the
  last half second; showing the same id while it is up replaces the text and extends it, without replaying the sound.
  `dismiss(id)` drops it early. `declare { featureOn }` lists the alert in the editor while that feature is on.
- **Persistent**: `showWhile(id, title, subtitle, color, priority, sound, enabled, condition)`, registered once: up while
  `enabled` and `condition` hold, the sound on every rising edge. `showWhileLive` reads its text every tick.
- **Sound**: a `HudSound` is any `play()` lambda (plug in your own sound settings); `HudSound.of(soundEvent)` plays a
  Minecraft sound.
- `Alerts.avoid` reports something drawn above the crosshair; an alert registered with `showWhileLive(…, avoid = true)`
  moves clear of it while it sits at its default spot.

Call `Alerts.register()` once (after your own tick handlers, so conditions read this tick's state) and add `AlertHud` to
the host where it belongs in your draw order:

@sample CompHuds.kt#alerts

Reference: [`Alerts`](api/-soul-kit/com.soulreturns.soulkit.hud.alert/-alerts/index.html),
[`AlertHud`](api/-soul-kit/com.soulreturns.soulkit.hud.alert/-alert-hud/index.html),
[`HudSound`](api/-soul-kit/com.soulreturns.soulkit.hud.alert/-hud-sound/index.html).

## Toasts and SoulKit trees on the HUD

`KitHud.toasts` is the HUD's toast stack: push from any thread, and the toast shows over the world, outside any
screen. Players place the stack like any HUD (`soulkit:toasts`, top right by default). Toasts are covered on
[Feedback](components-feedback.md#toast).

@sample CompHuds.kt#hudToast

`KitHud.add(key) { … }` puts a SoulKit tree on the HUD: any components, drawn over the world at the UI scale, without
input. Each part fills the screen; place its content with a stack's alignment and padding. `KitHud.remove(key)` takes it
away. While there are no parts and no toasts they cost nothing.

@sample CompHuds.kt#hudPart

Reference: [`KitHud`](api/-soul-kit/com.soulreturns.soulkit.ui/-kit-hud/index.html).

## The editor

![The shared HUD editor with Soul, SoulKit and SoulKit Example tabs](images/example-hud-editor.png)

`HudEditor.open(parent)` opens the shared editor over the running game; Done and Esc return to `parent` (null: back to
the game). `HudEditor.screen(parent)` gives the screen to open yourself. SoulKit adds no command for it: give players
a command or a button of your own.

@sample CompHuds.kt#editor

The editor opens on **General** when available, otherwise the first enabled group. Use the arrows beside the
dropdown to cycle through groups without showing them all at once. Choose **All HUDs** in the
toolbar to see every enabled HUD together. Switching groups clears the selection. Click a HUD or press Tab to select
one, drag to move it and scroll over it to change its scale. With **Snap** on in **Editor settings**, drop a HUD
next to another to attach it; Alt ignores snapping.
Select **Adjust** or right-click a HUD to open its inspector next to it. It switches sides near an edge, or moves
above or below when neither side fits. The scale slider moves in 5% steps. Enter a precise value in **Advanced**.
When the hotbar is available, **Attach above hotbar** keeps the HUD with it as the window changes size.
F6 switches between HUDs and controls. Ctrl+Tab selects the next HUD even inside the inspector. Ctrl+Z and Ctrl+Y
undo and redo. Both actions are also in **Editor settings**, alongside toolbar pinning, controls and group reset.

Performance: `-Dsoulkit.hudFrameLog=true` logs the HUD host's own time and allocation every five seconds
(`[SoulKit/HudFrame]`). See [Performance rules](performance.md).

Reference: [`HudEditor`](api/-soul-kit/com.soulreturns.soulkit.hud.editor/-hud-editor/index.html).
