# Versioning and compatibility

## Version numbers

SoulKit's version (`soulkit_version` in the SoulMod repository's `gradle.properties`) is its own, separate from
SoulMod's. It follows semantic versioning, with the usual rule for versions before 1.0:

- **0.x (now)**: a **minor** release (0.1 to 0.2) may change or remove public API. A **patch** release (0.1.0 to 0.1.1)
  never does: it only fixes and adds.
- **1.0 and later**, once the API has settled: only a major release breaks API.
- Before something is removed or changed incompatibly, it is deprecated where a replacement can live next to it
  (`@Deprecated` naming the replacement), and every deprecation and break is announced in the
  [changelog](https://github.com/Soul-Returns/SoulMod/blob/main/soulkit/CHANGELOG.md).

## One artifact per Minecraft version

SoulKit compiles against each Minecraft version's own classes, so every SoulKit version is built once per supported
Minecraft version, from one source tree. The artifact version carries the Minecraft version:
`com.soulreturns.soulkit:soulkit:0.1.0+mc26.2`, `…+mc26.3`, `…+mc26.4`, and the jars are
`soulkit-0.1.0+mc26.3.jar` and so on. A SoulKit jar runs only on the Minecraft version it names and its patch releases
(its `fabric.mod.json` says so). The public API is the same on every version; where Minecraft differs (input codes,
rendering calls), SoulKit hides it behind its own types ([Input and the version seam](input.md#the-version-seam)).

**Which Minecraft versions** SoulKit supports follows the versions Hypixel SkyBlock allows, because SoulMod, the mod it
was made for, must run there. Today that is 26.2, 26.3 and 26.4. A version Hypixel no longer allows may be dropped in a
minor release.

## What counts as public API

SoulKit is built with Kotlin's **explicit API mode**: every declaration states its visibility, and everything a mod may
use is `public` and documented. The [API reference](api/index.html) lists exactly that. Everything else is `internal`
or `private` and may change in any release.

Public but not meant for everyday use:

- Members documented as being for tests, debug dumps or test drivers (`KitTree.inspect()`, `lastClicked`,
  `KitScreen.lastInput`, `inspectState()`): stable in shape, but their text contents (narration strings, class names)
  follow the components and may change.
- The gallery (`/soulkit`) and its example screens are not API.
- Visual details (exact colors, sizes, timings of components) are design, not API: they can be refined in any release.
  Read colors from the theme and sizes from `Tokens` instead of copying numbers.

## Files that outlive a version

SoulKit keeps players' choices in files of its own, and they **migrate forward**: a newer SoulKit reads every older file
and keeps the player's values.

- `config/soulkit/config.json` (UI scale, fonts, chroma, reduce motion) and `config/soulkit/huds.json` (HUD placements
  and the HUD editor's preferences) carry a `version`. When a later SoulKit moves or changes a setting, it raises the
  version and migrates the file when it loads it.
- Unknown keys are ignored, and a value that does not read falls back to its default on its own, so the rest of the
  file survives.
- A file that cannot be read at all, or that was written by a newer SoulKit (a downgrade), is copied to
  `config/soulkit/backups/` before anything replaces it.
- Saves are atomic (a temporary file, then a move).

Details: [Settings SoulKit owns](settings.md) and [HUDs](huds.md).
