# Text and fonts

SoulKit draws text with **MSDF** (multi-channel signed distance field) fonts: each glyph is stored as a distance field
and drawn by a shader, so text stays sharp at every UI scale and size, including fractional ones. The fonts share
Minecraft's baseline, cap height and line height per nominal size, so SoulKit text and Minecraft-font text line up in
one layout.

## Text in a tree

| Function | What it makes |
|---|---|
| `text(text, style, color, wrap, maxLines)` | One line, or with `wrap = true` a paragraph |
| `rich(runs, style, color, wrap)` | A paragraph of runs, each with its own color and weight |
| `caption(text, color)` | A small-caps label in the accent's label color (`Tokens.Type.CAPTION`) |

Screen text is drawn in the player's **menu font** without a shadow. `color` defaults to the theme's color for the
level ([Theming](theming.md#components-read-the-theme)).

## Type levels

`style` is a `TypeStyle` from `Tokens.Type`. Each level has a size, a weight (400 regular or 600 semibold), letter
spacing, a line height and whether it is upper-cased:

| Level | Size (px) | Weight | Line height | Use |
|---|---|---|---|---|
| `DISPLAY` | 36 | 600 | 36 | A large figure |
| `PAGE_TITLE` | 20 | 600 | 25 | A page's title |
| `HEADING` | 19 | 400 | 22 | A greeting heading |
| `TITLE` | 13.5 | 600 | 17 | A tile's or window's title |
| `TOOL_TITLE` | 12.5 | 600 | 15.5 | The title of a compact tile |
| `LABEL` | 12 | 400 | 15 | A label |
| `BODY` | 11.5 | 400 | 14.5 | Body text (the default) |
| `DETAIL` | 10.5 | 400 | 13 | A subtitle under a title |
| `SMALL` | 10 | 400 | 12.5 | Small detail text |
| `CAPTION` | 9 | 600 | 11 | A section caption: upper-case, tracked 0.1 em |

@sample CoreText.kt#levels

## One line, wrapping and ellipsis

A one-line `text` that is wider than its box ends in an ellipsis (…). It is also marked `shrinks()` by default, so in a
tight row it gives up width before controls do ([Layout](layout.md#grow-and-shrink)). With `wrap = true` the text
breaks at spaces and at `\n`, a word longer than the line is cut where it stops fitting, and `maxLines` limits the
lines (the last one then ends in an ellipsis). A wrapping text's min-content is its longest word.

@sample CoreText.kt#wrap

## Rich text

`rich` takes a list of `Run(text, color, bold)`. A run without a color takes the paragraph's; `bold` uses the level's
semibold weight. Runs wrap like `text`, and may break inside a run.

@sample CoreText.kt#rich

## Text in a component of your own

`KitDraw.text(text, x, y, style, color)` draws one line with its line box's top-left at (`x`, `y`), the cap height
centered in the level's line height. For layout, measure with the `LayoutContext` your node gets (`ctx.textWidth`), so
tests can measure without fonts; `Wrap.ellipsize` and `Wrap.lines` do the cutting and breaking `text` does.
`KitText.width` measures outside layout.

@sample CoreText.kt#measure

## Fonts

SoulKit ships four font choices (`SoulFont`), stored by name in its settings file:

| `SoulFont` | Name in the file | Notes |
|---|---|---|
| `BALOO2` | `baloo2` | Baloo 2, the default for both menus and HUDs |
| `NUNITO` | `nunito` | Nunito |
| `INTER` | `inter` | Inter |
| `MINECRAFT` | `minecraft` | Minecraft's own font from the resource pack; HUDs only |

Each MSDF family comes in regular and semibold. The player picks two fonts, shared by every mod that uses SoulKit:

- **`menuFont`**: screens and menus (everything in a `KitScreen`). It is always a vector font: `minecraft` draws as
  Inter there.
- **`hudFont`**: HUDs and overlays. `minecraft` draws with the resource pack's font (ASCII only), with Minecraft's
  scaling.

Read the choice from `SoulKitSettings.current` at the point of use, never cached. HUD code draws with `SoulText`, which
follows `hudFont`, including the fallback to Minecraft's font; `MsdfFonts.regular` and `semibold` are the HUD font as
an `MsdfFont`, and `menuRegular`/`menuSemibold` the menu font.

@sample CoreText.kt#fonts

Licenses of the bundled fonts are listed in `assets/soulkit/licenses/THIRD-PARTY-NOTICES.md` inside the jar.
