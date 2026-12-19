# Theming and tokens

SoulKit's look comes from **design tokens**: named colors, radii, spacing steps, type levels, shadows and motion
timings. Colors are themable per tree; everything else is fixed, so every SoulKit UI shares one rhythm.

## KitTheme

`KitTheme` holds every color a component draws with, as ARGB ints: surfaces (`surfaceWindow`, `surfaceTile`,
`surfaceControl`, …), borders, text levels (`textStrong` down to `textFaint`), the accent family (`accent`,
`accentLight`, `accentLabel`, `accentHover`, `accentDim`), six category tints and the states `stateOk`, `stateWarn` and
`stateDanger`. Its defaults are the token values, so `KitTheme.DEFAULT` is SoulKit's own look.

There is **one theme per tree**: `KitScreen(title, theme)` or `KitTree(theme) { … }`. Screens of different mods can
therefore look different while they share one SoulKit.

## One accent

The accent is the intended knob. `withAccent(argb)` returns a copy with that accent and derives its light, label, hover
and dim variants by the same hue, saturation and lightness shifts that turn the default blue into its own variants
(the alpha of your color is kept on all of them):

@sample CoreTheming.kt#accent

`KitTheme` is a data class, so `copy(…)` replaces any other color:

@sample CoreTheming.kt#copy

The theme can change while a screen is open. Setting `tree.theme` to a different theme redraws every node; nothing is
rebuilt:

@sample CoreTheming.kt#switch

## Components read the theme

A component reads its colors from the theme of the tree it is drawn in, `d.theme`, and never from `Tokens` directly;
that is what makes a theme apply everywhere. Sizes, radii, spacing and type levels are not themable and come from
`Tokens`:

@sample CoreTheming.kt#read

`textColorOf(style)` gives the theme's color for a type level (titles strong, headings heading, body body, small sizes
dim, captions the accent's label color); `text(…)` uses it when you pass no color.

## Tokens

`Tokens` is a generated Kotlin object with one nested object per group:

| Group | Holds |
|---|---|
| `Tokens.Surface`, `Border`, `Text`, `Accent`, `Tint`, `State` | Colors (the defaults of `KitTheme`) |
| `Tokens.Radius` | Corner radii in px (`WINDOW` 16, `TILE` 12, `CONTROL` 8, …; `PILL` = fully round) |
| `Tokens.Space` | The spacing scale in px (`S2` … `S22`, all in `ALL`) |
| `Tokens.Type` | The type levels ([Text and fonts](text-and-fonts.md)) |
| `Tokens.Stroke` | Line widths (hairline, focus ring, icon stroke) |
| `Tokens.Shadow`, `Tokens.Glow` | Drop shadows and glows |
| `Tokens.Motion` | Easing control points and durations in ms ([Motion](motion.md)) |

### One source: tokens.json

Every token has one source, `soulkit/tokens.json`: groups of entries, each with a name, value and documentation.
To change a token, edit that file and run `python3 tools/soulkit/tokens.py` from the repository root. This updates
`soulkit/src/main/kotlin/com/soulreturns/soulkit/theme/Tokens.kt`; do not edit the generated file by hand.
`python3 tools/soulkit/tokens.py --check` writes nothing and exits with status 1 if the Kotlin needs regenerating.
SoulKit's `TokensGeneratedTest` runs that check.

A mod that builds on SoulKit does not run the generator; it uses `Tokens` and its own `KitTheme`.
