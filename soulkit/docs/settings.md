# Settings SoulKit owns

A few settings belong to the player rather than to any one mod: how large SoulKit UI is, which fonts it uses, how
chroma colors move and whether things animate. SoulKit keeps them once for every mod that uses it, so a player who sets
the UI scale in one mod's menu sees every SoulKit mod at that size. SoulKit shows no settings screen of its own: put
the rows in your mod's settings, and they change the shared values.

## What is stored

The settings live in `config/soulkit/config.json`, as a `KitSettings`:

| Key | Type | Default | What it does |
|---|---|---|---|
| `uiScale` | number, 1 to 6, or absent | absent | The scale every SoulKit screen and HUD renders at, independent of Minecraft's GUI Scale (physical pixels per SoulKit px). Absent until chosen: the first client start stores a pick for the player's monitor. |
| `hudFont` | `"baloo2"`, `"nunito"`, `"inter"`, `"minecraft"` | `"baloo2"` | The font of HUDs and overlays. `minecraft` draws with the resource pack's font. |
| `menuFont` | same | `"baloo2"` | The font of screens. Always a vector font: `minecraft` draws as Inter there. |
| `chroma.motion` | `"screen"` or `"together"` | `"screen"` | `screen`: one diagonal rainbow across the whole screen, moving down-right. `together`: one hue at a time for every chroma color. |
| `chroma.speed` | number, 0.5 to 20 | 6 | How fast chroma colors move. |
| `reduceMotion` | boolean | false | Every SoulKit animation (tweens, springs, loops, count-ups) jumps to its end value. |

The file also holds `version`, for SoulKit's own migrations. In code the fonts are the `SoulFont` enum (`id` is the
stored name, `label` the name players read, `ofId`/`ofIndex` look one up), and the chroma constants are on
`ChromaSettings` (`SCREEN`, `TOGETHER`, `DEFAULT_SPEED`, `MIN_SPEED`, `MAX_SPEED`).

What SoulKit guarantees about the file:

- **Saves are atomic**: a temporary file, then a move. A crash never leaves half a file.
- **Loading is tolerant**: an unknown key is ignored; a value that does not read falls back to its default on its own,
  and the others keep theirs.
- **Nothing is lost silently**: a file that could not be read in full, or one written by a newer SoulKit, is copied to
  `config/soulkit/backups/` before anything replaces it.
- It loads on first use, so it works whichever mod's entrypoint runs first.

Reference: [`KitSettings`](api/-soul-kit/com.soulreturns.soulkit.settings/-kit-settings/index.html),
[`SoulFont`](api/-soul-kit/com.soulreturns.soulkit.settings/-soul-font/index.html),
[`ChromaSettings`](api/-soul-kit/com.soulreturns.soulkit.settings/-chroma-settings/index.html).

## Reading them

`SoulKitSettings.current` is the settings now. It is cheap: read it where the value is used, every time. **Never keep a
copy** (in a field, a cached layout, a lazy value): a settings row in another mod, a reload or the first-start scale
pick can change it at any moment, and a copy would be stale. The same goes for the values derived from it:
`SoulUi.scale`, the fonts, `Motion.reduced`.

@sample CompSettings.kt#read

SoulKit's own components already follow every change: they read the settings when they lay out and draw.

## Changing them

`SoulKitSettings.update { it.copy(…) }` replaces the settings with a changed copy, saves the file and tells the
listeners; a change to the same value does nothing. These are the rows a mod puts in its settings screen. The settings
are not a `KitState`, so a build does not rebuild by itself when they change; invalidate the tree after an update (or
keep the shown value in a state of your own):

@sample CompSettings.kt#rows

`SoulKitSettings.addListener { old, new -> … }` is called after every change: your updates, another mod's, a reload
and an adoption. It runs on the thread that made the change; a listener that throws is logged and the others still
run. Use it for work that must happen once per change (a re-layout of something you measured with the old font), not
to keep a copy.

@sample CompSettings.kt#listen

`SoulKitSettings.reload()` reads the file again (for your mod's reload command) and tells the listeners when anything
changed.

Reference: [`SoulKitSettings`](api/-soul-kit/com.soulreturns.soulkit.settings/-soul-kit-settings/index.html).

## Taking over settings your mod stored before

A mod that kept a UI scale, fonts or chroma settings itself before it used SoulKit hands them over once with
`SoulKitSettings.adopt(AdoptedSettings(…))`. Every value is optional (null: nothing to hand over), and each is taken
only where SoulKit's file has no value of its own, so a player's SoulKit choice always wins. It saves before it returns
and returns false when the save failed: then keep your own copy so the next start can hand it over again. Repeating it
is harmless, so it can simply run at every start until your copy is gone.

@sample CompSettings.kt#adopt

`AdoptedSettings` takes `uiScale`, `hudFont`, `menuFont`, `chromaMotion` and `chromaSpeed`. `reduceMotion` is new with
SoulKit and has nothing to hand over.

Reference: [`AdoptedSettings`](api/-soul-kit/com.soulreturns.soulkit.settings/-adopted-settings/index.html).

## HUD placements

Where HUDs sit is player data too, kept the same way in `config/soulkit/huds.json` (atomic saves, backups of
unreadable or newer files) and read through `HudPlacements`. It has its own hand-over, `HudPlacements.adopt`. Both are
covered on [HUDs](huds.md#placements-and-hudsjson).

## Files at a glance

| File | Holds | Read and changed through |
|---|---|---|
| `config/soulkit/config.json` | UI scale, fonts, chroma, reduce motion | `SoulKitSettings` |
| `config/soulkit/huds.json` | Every mod's HUD placements, HUD options and the HUD editor's preferences | `HudPlacements` |
| `config/soulkit/backups/` | Copies of files that could not be read or came from a newer SoulKit | (nothing; for the player) |

Your own mod's settings stay in your own files; SoulKit stores nothing for you beyond the HUD options you set.
