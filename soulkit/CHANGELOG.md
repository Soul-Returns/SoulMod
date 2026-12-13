# Changelog

All notable changes to SoulKit are written down here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and SoulKit uses semantic versioning: before 1.0 a minor
release may change the public API, a patch release never does ([Versioning](docs/versioning.md)). Deprecations and
breaking changes are listed under their release.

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
