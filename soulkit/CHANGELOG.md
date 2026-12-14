# Changelog

All notable changes to SoulKit are written down here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and SoulKit uses semantic versioning: before 1.0 a minor
release may change the public API, a patch release never does ([Versioning](docs/versioning.md)). Deprecations and
breaking changes are listed under their release.

## 0.2.0 (unreleased)

Parts for settings screens, made for SoulMod's settings menu.

### Added

- `drawerHost`: a content area with a drawer at its right edge that docks beside wide content and floats over narrow
  content; it slides in and closes on Esc after overlays and the focused node.
- `flow`: a row that wraps its children to more lines (`FlowRow`).
- `sortable`: items reordered by dragging (a press that moves becomes a drag; the item's click is cancelled), and
  `List.moved(from, to)`.
- `flash`: a node a search result or link lands on scrolls to the middle and flashes an accent ring;
  `Scroll.revealCenter`.
- `link`: a text link (`LinkText`).
- `listRow(wrap = true)`: title and sub line wrap and the row grows to fit them.
- `StripItem.dot` and `StripItem.tag`: a "you are here" dot and a NEW mark on segments and tabs.
- `tile(arrow = false, selected = …)`: a header that keeps still for a switch in its chip slot, and a selected look.
- `colorButton(note = …)` / `colorPanel(note = …)`: a line under the chroma switch while chroma is on.
- `PaletteItem.tag` and `tagTint` (a chip after the title), the matched part of a title lit, a palette `decor` slot
  and `PaletteState.rowOf`.
- `KitInput` is public, with `minecraftKey` and `minecraftButton` for mods that store bindings in Minecraft's codes.
- Pixel art ([Pixel art](docs/pixel-art.md)): `KitSprite` / `KitSprites` draw a region of any texture by its id
  (server resource packs included), nine-sliced (`NineSlice`, edges and centre stretched or tiled) and tinted, sampled
  NEAREST; a missing texture draws nothing and `KitSprites.exists` reports it. `sprite`, `spriteBox` (hover and pressed
  sprites) and `KitDraw.sprite`. Sprites draw with SoulKit's own shaders (`SoulRenderPipelines.SPRITE`), so a server
  pack that overrides vanilla's core shaders cannot move them.
- `vanillaText` (`VanillaTextNode`) and `VanillaText`: Minecraft's own font renderer with any resource-pack font,
  `VanillaTextStyle(font, scale, shadow)`, laid out like `text` (ellipsis or Minecraft's word wrap);
  `KitDraw.vanillaText`.
- Whole-pixel scale: `KitScreen.pixelScale` / `KitHost.pixelScale` draw a screen at the UI scale rounded to a whole
  number (`PixelRounding`); `PixelScale.push` does the same for a HUD element or any drawing code.

### Changed

- Key capture: a mouse button binds with the modifiers held (`KitKeyCombo.mouse(button, modifiers)`, `shift+mouse4`
  parses), and a modifier pressed and released alone binds itself.

## 0.1.0 (unreleased)

The first version: SoulKit split out of SoulMod as a library mod of its own.

### Added

- **The module**: mod id `soulkit`, MIT licensed, one jar per Minecraft version (26.2, 26.3, 26.4) from one source
  tree; Kotlin explicit API mode with KDoc on every public symbol. SoulMod nests it in its jar.
- **Drawing core**: rounded panels, glass surfaces, shadows and glows from signed-distance shaders; MSDF text in Baloo 2,
  Nunito and Inter (regular and semibold) plus Minecraft's own font for HUDs; chroma colors; 84 stroke icons in one
  distance atlas; crisp scaled items; a UI scale of its own, independent of Minecraft's GUI Scale and picked from the
  monitor on the first start.
- **Component tree**: `KitTree`, `KitScreen` and the `KitBuilder` DSL; `KitState` with scoped rebuilds (`scope`,
  `select`, `peek`, thread-safe writes); retained node state by identity and key; idle replay of unchanged nodes.
- **Layout**: rows, columns, stacks, grids (px, fr and auto tracks, spans), scroll areas; grow, shrink to
  min-content, padding, fixed sizes and limits.
- **Theming**: `KitTheme` with `withAccent`; design tokens generated from one source, `soulkit/tokens.json`, into
  `Tokens` and the mocks' CSS variables.
- **Motion**: a time-based clock, `Tween`, `Spring`, `ColorTween`, `CountUp`, `Stagger`, easings, entrances, reduce
  motion and `/soulkit slowmo`.
- **Components**: inputs (buttons, toggle, checkbox, radio group, segmented control, tabs, slider, key capture,
  dropdown, text field, password field, text area, number field, color picker), structure (tile, list row, section
  header, separator, collapsible, virtual list, table, split view, window), feedback (progress bar and ring, skeletons
  and spinners, empty state, counters and timers, key hints, chips and badges, banner, ticker, toasts), dashboard parts
  (icon square, rank row) and Minecraft parts (player faces, item slots and grids, Minecraft text).
- **Overlays**: tooltips (plain and rich), popovers, context menus with submenus, dropdown lists, alert, confirm and
  custom dialogs, and a search palette.
- **Input**: pointer, Tab and arrow focus, a focus ring after keyboard use, key capture, a clipboard, narration; one set
  of key codes on every Minecraft version (GLFW on 26.2, SDL from 26.3 translated at the screen).
- **HUD framework**: a shared HUD host, movable HUD elements with stored placements, anchors and links, groups per mod,
  the HUD editor (`HudEditor.open`), tracker panels, alerts and HUD toasts; placements in `config/soulkit/huds.json`.
- **Settings**: `config/soulkit/config.json` (UI scale, menu and HUD fonts, chroma, reduce motion) shared by every mod,
  with versioned, atomic, backed-up saves and `SoulKitSettings.adopt` for taking over a mod's earlier values.
- **Gallery**: the dev-only `soulkit-gallery` mod (`/soulkit`): every token, part and component with its states and
  code, and example screens.
- **Documentation**: a guide in `soulkit/docs` with compiled code samples and a Dokka API reference, as one site at
  <https://soulkit.soulreturns.com>.
- **Publication**: `com.soulreturns.soulkit:soulkit:<version>+mc<minecraft>` with sources and javadoc jars in the Maven
  repository `https://soulkit.soulreturns.com/maven/`; `soulkit-example/` is a mod built only on the public API.
