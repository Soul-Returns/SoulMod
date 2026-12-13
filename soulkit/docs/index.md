# SoulKit

SoulKit is a UI library mod for Minecraft (Fabric, Kotlin). You describe a screen as a tree of components in a small
Kotlin DSL; SoulKit lays it out like CSS flexbox and grid, draws it with signed-distance shapes and MSDF vector text
so it stays crisp at any scale, animates it, and routes mouse and keyboard input to it. It comes with components
(buttons, fields, sliders, lists, tables, windows, menus, dialogs, toasts, item slots, player faces), a design-token
theme you can recolor with one accent, a shared HUD framework with a drag-and-drop editor, and one set of player
settings (UI scale, fonts, reduce motion) that every mod built on it shares. It is MIT licensed and knows nothing about
any one game mode; SoulMod, a Hypixel SkyBlock mod, is built on it.

![The Bento dashboard example, built with SoulKit](images/bento.png)

With the dev-only `soulkit-gallery` mod on your dev run (see [Getting started](getting-started.md)), `/soulkit` opens
the gallery: every component with its states and the code that makes it.

## Where to go next

**Start**

- [Getting started](getting-started.md): add SoulKit to your mod and open your first screen.

**Concepts**

- [Concepts](concepts.md): the tree, state and scopes, identity, rebuilds and replay, threads.
- [Layout](layout.md): rows, columns, stacks, grids, scrolling and the sizing modifiers.
- [Theming and tokens](theming.md): colors, the accent, and the one token source.
- [Motion](motion.md): tweens, springs, entrances and reduce motion.
- [Text and fonts](text-and-fonts.md): type levels, wrapping, rich text and the fonts.

**Components**

- [Inputs](components-inputs.md), [Structure](components-structure.md), [Feedback](components-feedback.md),
  [Minecraft parts](components-minecraft.md) and [Overlays](overlays.md).

**HUDs and settings**

- [HUDs](huds.md): put movable elements on the HUD and let players place them.
- [Settings SoulKit owns](settings.md): the shared settings file and its API.

**Platform**

- [Input and the version seam](input.md), [Performance rules](performance.md), [Accessibility](accessibility.md),
  [Testing](testing.md) and [Versioning and compatibility](versioning.md).

**Recipes**

- [A settings page](recipe-settings-page.md), [A list with search](recipe-list-search.md),
  [A dashboard-like bento](recipe-bento.md) and [A HUD tracker](recipe-hud-tracker.md).

**Reference**

- [API reference](api/index.html): every public class and function, generated from the KDoc.
