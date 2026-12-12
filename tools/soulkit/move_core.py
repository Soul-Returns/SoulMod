#!/usr/bin/env python3
"""Moves SoulKit's drawing core out of SoulMod and points every reference at the new packages.

Re-runnable: a file already at its new place is left alone, and the reference rewrite only touches
references that still use an old name. Run it again after a rebase brings new code from main that
imports the old packages:

    python3 tools/soulkit/move_core.py            # move what is left, rewrite references
    python3 tools/soulkit/move_core.py --check    # list what still uses an old name, change nothing

The tables below are the whole move (plan step 2, rule soulkit). Code moved with `git mv`, so history
follows the files.
"""
import re
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
OLD_KT = "src/main/kotlin/com/soulreturns"
NEW_KT = "soulkit/src/main/kotlin/com/soulreturns/soulkit"
OLD_TEST = "src/test/kotlin/com/soulreturns"
NEW_TEST = "soulkit/src/test/kotlin/com/soulreturns/soulkit"
OLD_RES = "src/main/resources/assets/soul"
NEW_RES = "soulkit/src/main/resources/assets/soulkit"

K = "com.soulreturns.soulkit"

# Kotlin and Java sources: old path (under OLD_KT) -> new package under com.soulreturns.soulkit.
SOURCES = {
    "config/gui/render/GuiPipelines.kt": "render",
    "config/gui/render/SoulRenderPipelines.kt": "render",
    "config/gui/render/RoundRectRenderState.kt": "render",
    "config/gui/render/MsdfTextRenderState.kt": "render",
    "config/gui/render/ShapeRenderState.kt": "render",
    "config/gui/render/TexturedQuadRenderState.kt": "render",
    "config/gui/render/SoulPanel.kt": "render",
    "config/gui/render/SoulTextures.kt": "render",
    "config/gui/render/MsdfFont.kt": "text",
    "config/gui/render/SoulText.kt": "text",
    "config/gui/render/RunPen.kt": "text",
    "config/gui/render/SoulRichText.kt": "text",
    "config/gui/render/TextShadow.kt": "text",
    "config/gui/render/Chroma.kt": "color",
    "ui/SoulUi.kt": "scale",
    "ui/AutoUiScale.kt": "scale",
    "ui/CrispItems.kt": "item",
    "ui/VanillaGui.kt": "vanilla",
}
JAVA = {"src/main/java/com/soulreturns/mixin/GuiRendererMixin.java": "soulkit/src/main/java/com/soulreturns/soulkit/mixin/GuiRendererMixin.java"}

TESTS = {
    "config/gui/render/ChromaTest.kt": "color",
    "config/gui/render/RunPenTest.kt": "text",
    "config/gui/render/SoulPanelTest.kt": "render",
    "config/gui/render/TextShadowTest.kt": "text",
    "ui/AutoUiScaleTest.kt": "scale",
}

# Top-level names: old fully qualified name -> new. ChromaColor lives in SoulConfig.kt and is cut out by hand
# into color/ChromaColor.kt; its references are rewritten here like the rest.
SYMBOLS = {
    "com.soulreturns.config.gui.render.GuiPipelines": f"{K}.render.GuiPipelines",
    "com.soulreturns.config.gui.render.GuiRenderPipeline": f"{K}.render.GuiRenderPipeline",
    "com.soulreturns.config.gui.render.SoulRenderPipelines": f"{K}.render.SoulRenderPipelines",
    "com.soulreturns.config.gui.render.RoundRectRenderState": f"{K}.render.RoundRectRenderState",
    "com.soulreturns.config.gui.render.MsdfTextRenderState": f"{K}.render.MsdfTextRenderState",
    "com.soulreturns.config.gui.render.ShapeRenderState": f"{K}.render.ShapeRenderState",
    "com.soulreturns.config.gui.render.Shapes": f"{K}.render.Shapes",
    "com.soulreturns.config.gui.render.TexturedQuadRenderState": f"{K}.render.TexturedQuadRenderState",
    "com.soulreturns.config.gui.render.SoulPanel": f"{K}.render.SoulPanel",
    "com.soulreturns.config.gui.render.GradientClock": f"{K}.render.GradientClock",
    "com.soulreturns.config.gui.render.SoulTextures": f"{K}.render.SoulTextures",
    "com.soulreturns.config.gui.render.snapQuad": f"{K}.render.snapQuad",
    "com.soulreturns.config.gui.render.MsdfFont": f"{K}.text.MsdfFont",
    "com.soulreturns.config.gui.render.MsdfFonts": f"{K}.text.MsdfFonts",
    "com.soulreturns.config.gui.render.Kerning": f"{K}.text.Kerning",
    "com.soulreturns.config.gui.render.RunPen": f"{K}.text.RunPen",
    "com.soulreturns.config.gui.render.SoulText": f"{K}.text.SoulText",
    "com.soulreturns.config.gui.render.SoulRichText": f"{K}.text.SoulRichText",
    "com.soulreturns.config.gui.render.TextShadow": f"{K}.text.TextShadow",
    "com.soulreturns.config.gui.render.Chroma": f"{K}.color.Chroma",
    "com.soulreturns.config.ChromaColor": f"{K}.color.ChromaColor",
    "com.soulreturns.config.ChromaColorSerializer": f"{K}.color.ChromaColorSerializer",
    "com.soulreturns.ui.SoulUi": f"{K}.scale.SoulUi",
    "com.soulreturns.ui.AutoUiScale": f"{K}.scale.AutoUiScale",
    "com.soulreturns.ui.CrispItems": f"{K}.item.CrispItems",
    "com.soulreturns.ui.VanillaGui": f"{K}.vanilla.VanillaGui",
    "com.soulreturns.ui.ScreenDraw": f"{K}.vanilla.ScreenDraw",
    "com.soulreturns.mixin.GuiRendererMixin": f"{K}.mixin.GuiRendererMixin",
}

# Resources: old (under OLD_RES) -> new (under NEW_RES). Fonts, atlases and the shaders of the drawing core;
# pet_glow.fsh stays (Pet HUD), its vertex shader and include move.
RESOURCES = [
    "shaders/core/round_rect.vsh", "shaders/core/round_rect.fsh",
    "shaders/core/panel.vsh", "shaders/core/panel.fsh",
    "shaders/core/msdf_text.vsh", "shaders/core/msdf_text.fsh",
    "shaders/core/chroma_gui.vsh", "shaders/core/chroma_gui.fsh", "shaders/core/chroma_textured.fsh",
    "shaders/include/compat.glsl",
    "msdf", "textures/font", "fonts",
]

SCAN = ["src/main", "src/test", "src/devbridge", "soulkit/src"]
SOURCE_EXT = {".kt", ".java"}


def git(*args):
    subprocess.run(["git", *args], cwd=REPO, check=True)


def move(old: Path, new: Path, moved: list):
    if not old.exists():
        return
    new.parent.mkdir(parents=True, exist_ok=True)
    git("mv", str(old.relative_to(REPO)), str(new.relative_to(REPO)))
    moved.append(new)


def set_package(path: Path, package: str):
    text = path.read_text()
    text = re.sub(r"(?m)^package [\w.]+;?$", lambda m: f"package {package}" + (";" if m.group(0).endswith(";") else ""), text, count=1)
    path.write_text(text)


def package_of(text: str):
    m = re.search(r"(?m)^package ([\w.]+)", text)
    return m.group(1) if m else None


def add_imports(text: str, fqns):
    fqns = [f for f in fqns if not re.search(rf"(?m)^import {re.escape(f)};?$", text)]
    if not fqns:
        return text
    java = re.search(r"(?m)^package [\w.]+;$", text) is not None
    lines = "".join(f"import {f}{';' if java else ''}\n" for f in sorted(fqns))
    m = list(re.finditer(r"(?m)^import .*$\n", text))
    if m:
        at = m[0].start()
    else:
        p = re.search(r"(?m)^package .*$\n", text)
        lines = "\n" + lines
        at = p.end()
    return text[:at] + lines + text[at:]


def rewrite(path: Path, check: bool) -> list:
    text = path.read_text()
    original = text
    hits = []
    for old, new in sorted(SYMBOLS.items(), key=lambda kv: -len(kv[0])):
        pattern = re.compile(rf"(?<![\w.]){re.escape(old)}(?![\w])")
        if pattern.search(text):
            hits.append(old)
            text = pattern.sub(new, text)
    # Names used without an import because they used to share the file's package.
    pkg = package_of(text)
    if pkg:
        needed = []
        body = re.sub(r"(?m)^(package|import) .*$", "", text)
        for old, new in SYMBOLS.items():
            old_pkg, name = old.rsplit(".", 1)
            new_pkg = new.rsplit(".", 1)[0]
            if old_pkg == pkg and new_pkg != pkg and path.name != f"{name}.kt" and re.search(rf"(?<![\w.]){name}\b", body):
                needed.append(new)
        # Moved files that now share no package with names they used to.
        if path.is_relative_to(REPO / "soulkit"):
            for old, new in SYMBOLS.items():
                new_pkg, name = new.rsplit(".", 1)
                if new_pkg != pkg and re.search(rf"(?<![\w.]){name}\b", body) and old.rsplit(".", 1)[0] in OLD_PACKAGES_OF.get(path, ()):
                    needed.append(new)
        needed = [n for n in dict.fromkeys(needed) if not re.search(rf"(?m)^import {re.escape(n)};?$", text)]
        if needed:
            hits += [f"(same package) {n}" for n in needed]
            text = add_imports(text, needed)
    if text != original and not check:
        path.write_text(text)
    return hits


OLD_PACKAGES_OF = {}


def main():
    check = "--check" in sys.argv
    moved = []
    for old_root, new_root, table in ((OLD_KT, NEW_KT, SOURCES), (OLD_TEST, NEW_TEST, TESTS)):
        for rel, sub in table.items():
            old = REPO / old_root / rel
            new = REPO / new_root / sub / Path(rel).name
            OLD_PACKAGES_OF[new] = ("com.soulreturns." + str(Path(rel).parent).replace("/", "."),)
            if old.exists() and not check:
                move(old, new, moved)
                set_package(new, f"{K}.{sub}")
    if not check:
        for old_rel, new_rel in JAVA.items():
            old, new = REPO / old_rel, REPO / new_rel
            if old.exists():
                move(old, new, moved)
                set_package(new, f"{K}.mixin")
        for rel in RESOURCES:
            move(REPO / OLD_RES / rel, REPO / NEW_RES / rel, moved)
        # Shaders import the include from its new namespace.
        for shader in (REPO / NEW_RES / "shaders").rglob("*.[fv]sh"):
            t = shader.read_text()
            t2 = t.replace("<soul:compat.glsl>", "<soulkit:compat.glsl>")
            if t2 != t:
                shader.write_text(t2)
    total = 0
    for root in SCAN:
        for path in sorted((REPO / root).rglob("*")):
            if path.suffix in SOURCE_EXT and path.is_file():
                hits = rewrite(path, check)
                if hits:
                    total += 1
                    print(f"{path.relative_to(REPO)}: {', '.join(hits)}")
    print(f"{len(moved)} moved, {total} files {'still use' if check else 'rewritten for'} old names")


if __name__ == "__main__":
    main()
