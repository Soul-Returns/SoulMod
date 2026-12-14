#!/usr/bin/env python3
"""Builds SoulKit's icon atlas (stdlib only).

Every icon is a stroked line drawing (round caps and joins) plus, for a few, filled parts. The atlas stores two
distance fields per icon cell, in viewBox units of the 24-unit box:

  red   = distance to the nearest stroke centerline, 0..STROKE_RANGE  (the shader subtracts half the stroke width,
          so the width is chosen at draw time and overlapping strokes never double-blend)
  green = signed distance to the filled parts, -FILL_OFFSET..FILL_RANGE - FILL_OFFSET (255 when the icon has none)

Outputs:
  soulkit/src/main/resources/assets/soulkit/textures/icon/icons.png
  soulkit/src/main/kotlin/com/soulreturns/soulkit/icon/KitIconAtlas.kt   (names and atlas constants)

Run from the repository root: `python3 tools/soulkit/icons.py`; `--check` exits 1 naming each stale file.

Sources (all original work for SoulMod, MIT like SoulKit; no path is taken from an icon library):
  24-unit icons: mocks/dashboard/mock.js `P` (every key), plus `gear` and `box` from mocks/storage/mock.js `P` and
                 `more` from mocks/inventory-buttons-kit/mock.js `P`
  16-unit icons: mocks/config-menu/mock.js `I` and the additions in scripts/config_icons.mjs, generic ones only
                 (no SkyBlock-specific icons, no `ct_*`/`pv_*`, not the colored `flame`); scaled x1.5 to the 24 box
  8-unit `play`: mocks/config-menu/mock.js, scaled x3
A name in both sets keeps the dashboard's drawing.
"""

import math
import re
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PNG_OUT = ROOT / "soulkit/src/main/resources/assets/soulkit/textures/icon/icons.png"
KT_OUT = ROOT / "soulkit/src/main/kotlin/com/soulreturns/soulkit/icon/KitIconAtlas.kt"

TEXELS_PER_UNIT = 3
MARGIN = 2  # viewBox units around the 24-unit box (stroke overhang plus the edge fade)
COLUMNS = 10
STROKE_RANGE = 4.0
FILL_OFFSET = 2.0
FILL_RANGE = 6.0
CELL = (24 + 2 * MARGIN) * TEXELS_PER_UNIT

# (name, viewBox size, markup). Elements stroke by default; `fill="currentColor"` fills, `stroke="none"` drops the
# stroke.
D24 = [
    ("search", '<circle cx="11" cy="11" r="6.5"/><path d="M16 16l4.5 4.5"/>'),
    ("sliders", '<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>'),
    ("users", '<circle cx="9" cy="8.5" r="3.2"/><path d="M3 19.5c.6-3.4 3-5 6-5s5.4 1.6 6 5"/><circle cx="17" cy="9.5" r="2.4"/><path d="M16.5 14.6c2.4.2 4 1.7 4.5 4.4"/>'),
    ("trophy", '<path d="M8 4h8v5a4 4 0 0 1-8 0z"/><path d="M8 6H5a3 3 0 0 0 3 4M16 6h3a3 3 0 0 1-3 4M12 13v4M8.5 20h7M10 17h4"/>'),
    ("chat", '<path d="M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v7a2.5 2.5 0 0 1-2.5 2.5H11l-4.5 4v-4A2.5 2.5 0 0 1 4 13.5z"/>'),
    ("cape", '<path d="M8.5 4L4 7l2 3.5 2-1V20h8V9.5l2 1L20 7l-4.5-3a3.5 3.5 0 0 1-7 0z"/>'),
    ("layout", '<rect x="3.5" y="4.5" width="17" height="15" rx="2.5"/><path d="M3.5 9.5h17M9.5 9.5v10"/>'),
    ("grid", '<rect x="4" y="4" width="6.5" height="6.5" rx="1.5"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1.5"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1.5"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.5"/>'),
    ("keys", '<rect x="3" y="6.5" width="18" height="11" rx="2.5"/><path d="M7 10.5h.01M10.5 10.5h.01M14 10.5h.01M17.5 10.5h.01M8 14h8"/>'),
    ("list", '<rect x="5" y="3.5" width="14" height="17" rx="2.5"/><path d="M8.5 8h7M8.5 12h7M8.5 16h4"/>'),
    ("sound", '<path d="M4 10v4h3.5L12 18V6L7.5 10z"/><path d="M15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"/>'),
    ("user", '<circle cx="12" cy="8.5" r="3.5"/><path d="M5 20c.7-3.8 3.4-5.5 7-5.5s6.3 1.7 7 5.5"/>'),
    ("chest", '<path d="M4 10a4 4 0 0 1 4-4h8a4 4 0 0 1 4 4v8.5H4zM4 12h16M12 10.5v3.5"/>'),
    ("home", '<path d="M4 11l8-6.5 8 6.5v8.5h-5.5v-5h-5v5H4z"/>'),
    ("close", '<path d="M6 6l12 12M18 6L6 18"/>'),
    ("right", '<path d="M9 5.5l6.5 6.5L9 18.5"/>'),
    ("left", '<path d="M15 5.5L8.5 12l6.5 6.5"/>'),
    ("plus", '<path d="M12 5.5v13M5.5 12h13"/>'),
    ("download", '<path d="M12 4v11M7.5 11l4.5 4.5 4.5-4.5M5 19.5h14"/>'),
    ("pin", '<path d="M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11z"/><circle cx="12" cy="10" r="2.3"/>'),
    ("clock", '<circle cx="12" cy="12" r="8"/><path d="M12 7.5V12l3 2"/>'),
    ("spark", '<path d="M12 4l1.8 5.2L19 11l-5.2 1.8L12 18l-1.8-5.2L5 11l5.2-1.8z"/>'),
    ("offline", '<path d="M7 18.5a4 4 0 0 1-.6-7.9A5.5 5.5 0 0 1 17 9.5a4.5 4.5 0 0 1 1 8.8M4 4l16 16"/>'),
    ("skull", '<path d="M5 11a7 7 0 0 1 14 0v3.5l-2 1.5v3.5H7V16l-2-1.5z"/><circle cx="9.3" cy="11.5" r="1.4"/><circle cx="14.7" cy="11.5" r="1.4"/>'),
    ("pick", '<path d="M4.5 9C8 4.5 15 3.5 19.5 6.5 16 6 10 6.8 4.5 9zM13 6.2L6.5 20.5"/>'),
    ("leaf", '<path d="M5 19C4 11 9 5 19.5 4.5 20 14 14 20 6.5 19zM5 19.5L13 11"/>'),
    ("fish", '<path d="M3.5 12c3-4.5 9-5.5 13-1.5l4-3v9l-4-3c-4 4-10 3-13-1.5z"/><path d="M8 11h.01"/>'),
    ("sword", '<path d="M20 4l-4 .6-8 8 3.4 3.4 8-8zM5.5 11l7.5 7.5M8.3 15.7L4.5 19.5"/>'),
    ("sun", '<circle cx="12" cy="12" r="3.8"/><path d="M12 3v2.2M12 18.8V21M3 12h2.2M18.8 12H21M5.6 5.6l1.6 1.6M16.8 16.8l1.6 1.6M5.6 18.4l1.6-1.6M16.8 7.2l1.6-1.6"/>'),
    ("gear", '<path d="M10.20 5.24L10.44 2.93L13.56 2.93L13.80 5.24L15.51 5.94L17.31 4.49L19.51 6.69L18.06 8.49L18.76 10.20L21.07 10.44L21.07 13.56L18.76 13.80L18.06 15.51L19.51 17.31L17.31 19.51L15.51 18.06L13.80 18.76L13.56 21.07L10.44 21.07L10.20 18.76L8.49 18.06L6.69 19.51L4.49 17.31L5.94 15.51L5.24 13.80L2.93 13.56L2.93 10.44L5.24 10.20L5.94 8.49L4.49 6.69L6.69 4.49L8.49 5.94z"/><circle cx="12" cy="12" r="3"/>'),
    ("box", '<path d="M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8"/>'),
    ("more", '<circle cx="6" cy="12" r="1.3"/><circle cx="12" cy="12" r="1.3"/><circle cx="18" cy="12" r="1.3"/>'),
]

D16 = [
    ("collapse", '<path d="M8.5 4 4.5 8l4 4M12.5 4l-4 4 4 4"/>'),
    ("expand", '<path d="M7.5 4l4 4-4 4M3.5 4l4 4-4 4"/>'),
    ("check", '<path d="m3.5 8.5 3 3 6-7"/>'),
    ("map", '<path d="M2 4l4-1.5 4 1.5 4-1.5v9.5l-4 1.5-4-1.5-4 1.5z"/><path d="M6 2.5V12M10 4v9.5"/>'),
    ("exit", '<path d="M3 13.5V2.5h7v3M10 10.5v3H3"/><path d="M7.5 8H14M12 6l2 2-2 2"/>'),
    ("panel", '<rect x="2.5" y="3" width="11" height="10" rx="1.5"/><path d="M5 6h6M5 8.5h6M5 11h3"/>'),
    ("checklist", '<path d="m3 4.5 1.2 1.2L6.5 3.5M3 9.5l1.2 1.2 2.3-2.2M8.5 4.5h5M8.5 9.5h5"/>'),
    ("gem", '<path d="M4.5 2.5h7L14 6l-6 7.5L2 6z"/><path d="M2 6h12M6 2.5 8 13.5l2-11"/>'),
    ("target", '<circle cx="8" cy="8" r="5.5"/><circle cx="8" cy="8" r="2.3"/><path d="M8 1v2M8 13v2M1 8h2M13 8h2"/>'),
    ("tools", '<path d="M10.5 2.5a3 3 0 0 0-2.8 4l-4.9 4.9a1.2 1.2 0 0 0 1.8 1.8l4.9-4.9a3 3 0 0 0 4-2.8l-1.8 1.8-1.8-.4-.4-1.8z"/>'),
    ("cloud", '<path d="M4.5 11.5h7a2.5 2.5 0 0 0 0-5 3.5 3.5 0 0 0-6.7-1A3 3 0 0 0 4.5 11.5z"/>'),
    ("mute", '<path d="M2.5 6H5l3.5-3v10L5 10H2.5z"/><path d="m11 6 3 4M14 6l-3 4"/>'),
    ("eyeoff", '<path d="M2 8s2.2-4 6-4 6 4 6 4-2.2 4-6 4-6-4-6-4z"/><circle cx="8" cy="8" r="1.8"/><path d="M3 13 13 3"/>'),
    ("bell", '<path d="M4 11V7.5a4 4 0 0 1 8 0V11l1 1.5H3z"/><path d="M6.8 14h2.4"/>'),
    ("snow", '<path d="M8 1.5v13M2.4 4.8l11.2 6.4M2.4 11.2l11.2-6.4"/>'),
    ("paw", '<ellipse cx="8" cy="10.5" rx="2.6" ry="2.2"/><circle cx="4.2" cy="7" r="1.1"/><circle cx="6.6" cy="4.6" r="1.1"/><circle cx="9.4" cy="4.6" r="1.1"/><circle cx="11.8" cy="7" r="1.1"/>'),
    ("upload", '<path d="M4.5 12h7a2.5 2.5 0 0 0 0-5 3.5 3.5 0 0 0-6.7-1A3 3 0 0 0 4.5 12z"/><path d="M8 11V7.5M6.5 9 8 7.5 9.5 9"/>'),
    ("heart", '<path d="M8 13.5S2.5 10 2.5 6.2A2.7 2.7 0 0 1 8 5a2.7 2.7 0 0 1 5.5 1.2C13.5 10 8 13.5 8 13.5z"/>'),
    ("burst", '<path d="m8 1.5 1.2 3.6 3.6-1.4-1.4 3.6L15 8.5l-3.6 1.2 1.4 3.6-3.6-1.4L8 15.5l-1.2-3.6-3.6 1.4 1.4-3.6L1 8.5l3.6-1.2-1.4-3.6 3.6 1.4z"/>'),
    ("eye", '<path d="M1.5 8S4 3.5 8 3.5 14.5 8 14.5 8 12 12.5 8 12.5 1.5 8 1.5 8z"/><path d="M8 5.5c-.8 1.6-.8 3.4 0 5"/>'),
    ("moon", '<path d="M12.5 10A5 5 0 0 1 6 3.5a5 5 0 1 0 6.5 6.5z"/>'),
    ("cursor", '<path d="m3.5 2.5 8.5 5-3.8 1 2.3 4-1.4.8-2.3-4-2.8 2.7z"/>'),
    ("book", '<path d="M3 3h4.5a1 1 0 0 1 1 1v9.5a1 1 0 0 0-1-1H3zM13 3H9.5a1 1 0 0 0-1 1v9.5a1 1 0 0 1 1-1H13z"/>'),
    ("shield", '<path d="M8 2l5 1.5v4C13 11 8 14 8 14s-5-3-5-6.5v-4z"/>'),
    ("flask", '<path d="M6.5 2h3M7 2v4l-4 6.5a1 1 0 0 0 .9 1.5h8.2a1 1 0 0 0 .9-1.5L9 6V2M4.5 10h7"/>'),
    ("chart", '<path d="M2.5 13.5h11M4.5 11V8M8 11V4.5M11.5 11V6.5"/>'),
    ("tag", '<path d="M2.5 2.5H8l6 6-5.5 5.5-6-6z"/><circle cx="5.5" cy="5.5" r="1"/>'),
    ("run", '<circle cx="10" cy="3" r="1.3"/><path d="M5 6.5 8 5l2 2 2.5.5M8 5 6.5 9.5 9 11l-1 3M6.5 9.5 3.5 12"/>'),
    ("camera", '<rect x="2" y="4.5" width="12" height="8.5" rx="1.5"/><circle cx="8" cy="8.7" r="2.3"/><path d="m5.5 4.5 1-2h3l1 2"/>'),
    ("hand", '<path d="M5.5 8V3.8a1 1 0 0 1 2 0V7.5M7.5 7V2.8a1 1 0 0 1 2 0V7.5M9.5 7.5V3.8a1 1 0 0 1 2 0V9c0 3-1.5 5-4 5s-4-1.5-4.5-3.5l-.6-1.8a1 1 0 0 1 1.8-.8L5.5 10"/>'),
    ("bar", '<rect x="1.5" y="6" width="13" height="4.5" rx="1"/><path d="M4 8.2h8"/>'),
    ("music", '<path d="M6 12.5v-9l7-1.5v9"/><circle cx="4.5" cy="12.5" r="1.6"/><circle cx="11.5" cy="11" r="1.6"/>'),
    ("monitor", '<rect x="1.5" y="2.5" width="13" height="8.5" rx="1"/><path d="M5.5 14h5M8 11v3"/>'),
    ("page", '<path d="M3.5 1.5h6l3 3v10h-9z"/><path d="M9.5 1.5v3h3"/>'),
    ("lock", '<rect x="3.5" y="7" width="9" height="6.5" rx="1"/><path d="M5.5 7V5a2.5 2.5 0 0 1 5 0v2"/>'),
    ("info", '<circle cx="8" cy="8" r="6"/><path d="M8 7v4.5M8 4.8v.2"/>'),
    ("move", '<path d="M8 1.5v13M1.5 8h13M6 3.5l2-2 2 2M6 12.5l2 2 2-2M3.5 6l-2 2 2 2M12.5 6l2 2-2 2"/>'),
    ("coins", '<ellipse cx="6.5" cy="5" rx="4" ry="2"/><path d="M2.5 5v3c0 1.1 1.8 2 4 2s4-.9 4-2V5"/><path d="M8.5 10.8c.5.1 1 .2 1.5.2 2.2 0 4-.9 4-2V6.5"/>'),
    ("pushpin", '<path d="M9.6 1.8 14.2 6.4 13.1 7.5 11.6 7.3 9.2 9.7 9.5 12.5 8.3 13.7 2.3 7.7 3.5 6.5 6.3 6.8 8.7 4.4 8.5 2.9z"/><path d="M5.3 10.7 1.8 14.2"/>'),
    ("pushpin_on", '<path fill="currentColor" d="M9.6 1.8 14.2 6.4 13.1 7.5 11.6 7.3 9.2 9.7 9.5 12.5 8.3 13.7 2.3 7.7 3.5 6.5 6.3 6.8 8.7 4.4 8.5 2.9z"/><path d="M5.3 10.7 1.8 14.2"/>'),
    ("refresh", '<path d="M12.6 6.2A5 5 0 1 0 13 9.5"/><path d="M13 3v3.4H9.6"/>'),
    ("arrow_up", '<path d="M8 13V3M4 7l4-4 4 4"/>'),
    ("arrow_down", '<path d="M8 3v10M4 9l4 4 4-4"/>'),
    ("enter", '<path d="M13 3v5.5H3.5M6.5 5.5l-3 3 3 3"/>'),
    ("copy", '<rect x="5.5" y="5.5" width="8" height="8" rx="1.2"/><path d="M10.5 3.5V3a.5.5 0 0 0-.5-.5H3a.5.5 0 0 0-.5.5v7a.5.5 0 0 0 .5.5h.5"/>'),
    ("trash", '<path d="M3 4.5h10M6.5 4.5V3h3v1.5M4.5 4.5l.6 8.5a1 1 0 0 0 1 1h3.8a1 1 0 0 0 1-1l.6-8.5"/>'),
    ("trash_body", '<path d="M4.5 4.5l.6 8.5a1 1 0 0 0 1 1h3.8a1 1 0 0 0 1-1l.6-8.5M6.8 7v4.5M9.2 7v4.5"/>'),
    ("trash_lid", '<path d="M3 4.5h10M6.5 4.5V3h3v1.5"/>'),
    ("trash_lid_open", '<g transform="translate(0 -1.5) rotate(12 13 4.5)"><path d="M3 4.5h10M6.5 4.5V3h3v1.5"/></g>'),
    ("warn", '<path d="M8 2 14.5 13.5h-13z"/><path d="M8 6.5v3.5M8 12v.2"/>'),
    ("ok_circle", '<circle cx="8" cy="8" r="6"/><path d="m5.3 8.2 1.9 1.9 3.6-4"/>'),
    ("x_circle", '<circle cx="8" cy="8" r="6"/><path d="m6 6 4 4M10 6l-4 4"/>'),
    ("restart", '<path d="M3 8a5 5 0 1 0 1.6-3.7"/><path d="M3 2.5v3h3"/>'),
    ("attach", '<path d="M13.2 7.4 8.1 12.5a3.2 3.2 0 0 1-4.6-4.6l5.4-5.4a2.1 2.1 0 0 1 3 3L6.6 10.8a1 1 0 0 1-1.5-1.5L10 4.4"/>'),
]

D8 = [
    ("play", '<path fill="currentColor" stroke="none" d="M1.5 1v6l5.5-3z"/>'),
]

ICONS = [(n, 24, s) for n, s in D24] + [(n, 16, s) for n, s in D16] + [(n, 8, s) for n, s in D8]


# ---------------------------------------------------------------- geometry

def mul(a, b):
    """Affine (a, b, c, d, e, f) as in SVG: x' = a x + c y + e, y' = b x + d y + f; returns a after b."""
    return (
        a[0] * b[0] + a[2] * b[1], a[1] * b[0] + a[3] * b[1],
        a[0] * b[2] + a[2] * b[3], a[1] * b[2] + a[3] * b[3],
        a[0] * b[4] + a[2] * b[5] + a[4], a[1] * b[4] + a[3] * b[5] + a[5],
    )


IDENT = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)


def apply(m, p):
    return (m[0] * p[0] + m[2] * p[1] + m[4], m[1] * p[0] + m[3] * p[1] + m[5])


def parse_transform(s):
    m = IDENT
    for op, args in re.findall(r"(\w+)\s*\(([^)]*)\)", s):
        v = [float(x) for x in re.findall(r"[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?", args)]
        if op == "translate":
            t = (1, 0, 0, 1, v[0], v[1] if len(v) > 1 else 0.0)
        elif op == "scale":
            t = (v[0], 0, 0, v[1] if len(v) > 1 else v[0], 0, 0)
        elif op == "rotate":
            a = math.radians(v[0])
            r = (math.cos(a), math.sin(a), -math.sin(a), math.cos(a), 0, 0)
            if len(v) == 3:
                t = mul((1, 0, 0, 1, v[1], v[2]), mul(r, (1, 0, 0, 1, -v[1], -v[2])))
            else:
                t = r
        else:
            raise ValueError("transform " + op)
        m = mul(m, t)
    return m


NUM = re.compile(r"[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?")


def path_tokens(d):
    i = 0
    out = []
    while i < len(d):
        c = d[i]
        if c.isalpha():
            out.append(c)
            i += 1
        elif c in " ,\t\n":
            i += 1
        else:
            m = NUM.match(d, i)
            if not m:
                raise ValueError("path data at %d: %r" % (i, d[i:i + 10]))
            out.append(m.group(0))
            i = m.end()
    return out


def flatten_cubic(p0, p1, p2, p3):
    n = max(8, int(math.dist(p0, p1) + math.dist(p1, p2) + math.dist(p2, p3)) * 6)
    pts = []
    for k in range(1, n + 1):
        t = k / n
        u = 1 - t
        pts.append((
            u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0],
            u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1],
        ))
    return pts


def flatten_arc(p0, rx, ry, phi, large, sweep, p1):
    """SVG endpoint arc to points (SVG 1.1 implementation notes F.6.5)."""
    if rx == 0 or ry == 0 or p0 == p1:
        return [p1]
    rx, ry = abs(rx), abs(ry)
    cp, sp = math.cos(math.radians(phi)), math.sin(math.radians(phi))
    dx, dy = (p0[0] - p1[0]) / 2, (p0[1] - p1[1]) / 2
    x1 = cp * dx + sp * dy
    y1 = -sp * dx + cp * dy
    lam = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry)
    if lam > 1:
        s = math.sqrt(lam)
        rx, ry = rx * s, ry * s
    num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1
    den = rx * rx * y1 * y1 + ry * ry * x1 * x1
    co = math.sqrt(max(num / den, 0.0)) if den else 0.0
    if large == sweep:
        co = -co
    cx1 = co * rx * y1 / ry
    cy1 = -co * ry * x1 / rx
    cx = cp * cx1 - sp * cy1 + (p0[0] + p1[0]) / 2
    cy = sp * cx1 + cp * cy1 + (p0[1] + p1[1]) / 2

    def ang(ux, uy, vx, vy):
        a = math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        return a

    t1 = ang(1, 0, (x1 - cx1) / rx, (y1 - cy1) / ry)
    dt = ang((x1 - cx1) / rx, (y1 - cy1) / ry, (-x1 - cx1) / rx, (-y1 - cy1) / ry)
    if not sweep and dt > 0:
        dt -= 2 * math.pi
    elif sweep and dt < 0:
        dt += 2 * math.pi
    n = max(8, int(abs(dt) * max(rx, ry) * 8))
    pts = []
    for k in range(1, n + 1):
        t = t1 + dt * k / n
        ex, ey = rx * math.cos(t), ry * math.sin(t)
        pts.append((cp * ex - sp * ey + cx, sp * ex + cp * ey + cy))
    pts[-1] = p1
    return pts


def parse_path(d):
    """Subpaths as (points, closed)."""
    toks = path_tokens(d)
    subs = []
    cur = None
    pos = (0.0, 0.0)
    start = pos
    last_ctrl = None
    last_cmd = ""
    i = 0
    cmd = None

    def num():
        nonlocal i
        v = float(toks[i])
        i += 1
        return v

    def flag():
        nonlocal i
        t = toks[i]
        if len(t) > 1 and t[0] in "01" and not t.startswith(("0.", "1.")):
            toks[i] = t[1:]
            return t[0] == "1"
        i += 1
        return float(t) != 0

    while i < len(toks):
        if toks[i].isalpha():
            cmd = toks[i]
            i += 1
        elif cmd is None:
            raise ValueError("path without a command")
        rel = cmd.islower()
        c = cmd.upper()
        ox, oy = pos if rel else (0.0, 0.0)
        if c == "Z":
            if cur is not None:
                subs.append((cur, True))
                cur = None
            pos = start
            last_ctrl = None
            last_cmd = c
            continue
        if c == "M":
            p = (ox + num(), oy + num())
            if cur is not None:
                subs.append((cur, False))
            cur = [p]
            pos = start = p
            cmd = "l" if rel else "L"
            last_ctrl = None
            last_cmd = "M"
            continue
        if cur is None:
            cur = [pos]
            start = pos
        if c == "L":
            p = (ox + num(), oy + num())
            cur.append(p)
            pos = p
            last_ctrl = None
        elif c == "H":
            p = (ox + num(), pos[1])
            cur.append(p)
            pos = p
            last_ctrl = None
        elif c == "V":
            p = (pos[0], oy + num())
            cur.append(p)
            pos = p
            last_ctrl = None
        elif c in "CS":
            if c == "C":
                p1 = (ox + num(), oy + num())
            else:
                p1 = (2 * pos[0] - last_ctrl[0], 2 * pos[1] - last_ctrl[1]) if last_ctrl and last_cmd in "CS" else pos
            p2 = (ox + num(), oy + num())
            p3 = (ox + num(), oy + num())
            cur.extend(flatten_cubic(pos, p1, p2, p3))
            last_ctrl = p2
            pos = p3
        elif c in "QT":
            if c == "Q":
                q = (ox + num(), oy + num())
            else:
                q = (2 * pos[0] - last_ctrl[0], 2 * pos[1] - last_ctrl[1]) if last_ctrl and last_cmd in "QT" else pos
            p3 = (ox + num(), oy + num())
            p1 = (pos[0] + 2 / 3 * (q[0] - pos[0]), pos[1] + 2 / 3 * (q[1] - pos[1]))
            p2 = (p3[0] + 2 / 3 * (q[0] - p3[0]), p3[1] + 2 / 3 * (q[1] - p3[1]))
            cur.extend(flatten_cubic(pos, p1, p2, p3))
            last_ctrl = q
            pos = p3
        elif c == "A":
            rx, ry, phi = num(), num(), num()
            large, sweep = flag(), flag()
            p = (ox + num(), oy + num())
            cur.extend(flatten_arc(pos, rx, ry, phi, large, sweep, p))
            pos = p
            last_ctrl = None
        else:
            raise ValueError("path command " + cmd)
        last_cmd = c
    if cur is not None:
        subs.append((cur, False))
    return subs


def ellipse_pts(cx, cy, rx, ry):
    n = max(24, int(max(rx, ry) * 2 * math.pi * 6))
    return [(cx + rx * math.cos(2 * math.pi * k / n), cy + ry * math.sin(2 * math.pi * k / n)) for k in range(n)]


def rect_pts(x, y, w, h, r):
    if r <= 0:
        return [(x, y), (x + w, y), (x + w, y + h), (x, y + h)]
    r = min(r, w / 2, h / 2)
    pts = []
    for cx, cy, a0 in ((x + w - r, y + r, -90), (x + w - r, y + h - r, 0), (x + r, y + h - r, 90), (x + r, y + r, 180)):
        for k in range(13):
            a = math.radians(a0 + 90 * k / 12)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


ATTR = re.compile(r'([\w-]+)="([^"]*)"')
TAG = re.compile(r"<(/?)(\w+)([^>]*?)(/?)>")


def parse_icon(markup, scale):
    """Stroked polylines and filled polygons, in 24-box units."""
    strokes, fills = [], []
    stack = [mul((scale, 0, 0, scale, 0, 0), IDENT)]
    for close, tag, attrs, selfclose in TAG.findall(markup):
        if close:
            stack.pop()
            continue
        a = dict(ATTR.findall(attrs))
        m = stack[-1]
        if "transform" in a:
            m = mul(m, parse_transform(a["transform"]))
        if tag == "g":
            if not selfclose:
                stack.append(m)
            continue
        f = lambda k: float(a.get(k, "0"))
        if tag == "path":
            subs = parse_path(a["d"])
        elif tag == "circle":
            subs = [(ellipse_pts(f("cx"), f("cy"), f("r"), f("r")), True)]
        elif tag == "ellipse":
            subs = [(ellipse_pts(f("cx"), f("cy"), f("rx"), f("ry")), True)]
        elif tag == "rect":
            subs = [(rect_pts(f("x"), f("y"), f("width"), f("height"), f("rx")), True)]
        else:
            raise ValueError("element " + tag)
        subs = [([apply(m, p) for p in pts], closed) for pts, closed in subs]
        if a.get("stroke", "currentColor") != "none":
            for pts, closed in subs:
                strokes.append(pts + [pts[0]] if closed else pts)
        if a.get("fill", "none") != "none":
            fills.extend(pts for pts, _ in subs)
    return strokes, fills


# ---------------------------------------------------------------- distance fields

def segments(polys, close):
    out = []
    for pts in polys:
        if len(pts) == 1:
            out.append((pts[0], pts[0]))
        ring = pts + [pts[0]] if close else pts
        for k in range(len(ring) - 1):
            out.append((ring[k], ring[k + 1]))
    return out


def distance_field(segs, reach):
    """Unsigned distance (24-box units) at each texel center of one cell, up to `reach`."""
    n = CELL
    big = reach * reach
    d2 = [big] * (n * n)
    t = TEXELS_PER_UNIT
    for (ax, ay), (bx, by) in segs:
        ex, ey = bx - ax, by - ay
        ll = ex * ex + ey * ey
        x0 = max(0, int((min(ax, bx) - reach + MARGIN) * t - 0.5))
        x1 = min(n - 1, int((max(ax, bx) + reach + MARGIN) * t + 0.5))
        y0 = max(0, int((min(ay, by) - reach + MARGIN) * t - 0.5))
        y1 = min(n - 1, int((max(ay, by) + reach + MARGIN) * t + 0.5))
        for ty in range(y0, y1 + 1):
            py = (ty + 0.5) / t - MARGIN - ay
            row = ty * n
            for tx in range(x0, x1 + 1):
                px = (tx + 0.5) / t - MARGIN - ax
                if ll > 0:
                    h = (px * ex + py * ey) / ll
                    h = 0.0 if h < 0 else 1.0 if h > 1 else h
                    qx, qy = px - ex * h, py - ey * h
                else:
                    qx, qy = px, py
                v = qx * qx + qy * qy
                if v < d2[row + tx]:
                    d2[row + tx] = v
    return [math.sqrt(v) for v in d2]


def winding(x, y, polys):
    w = 0
    for pts in polys:
        for k in range(len(pts)):
            (ax, ay), (bx, by) = pts[k], pts[(k + 1) % len(pts)]
            if ay <= y < by or by <= y < ay:
                cross = (bx - ax) * (y - ay) - (x - ax) * (by - ay)
                if by > ay and cross > 0:
                    w += 1
                elif by < ay and cross < 0:
                    w -= 1
    return w


def encode(d, offset, rng):
    v = (d + offset) / rng
    return 0 if v <= 0 else 255 if v >= 1 else int(round(v * 255))


def render_cell(markup, viewbox):
    strokes, fills = parse_icon(markup, 24.0 / viewbox)
    red = [encode(v, 0, STROKE_RANGE) for v in distance_field(segments(strokes, False), STROKE_RANGE)]
    if not fills:
        return red, [255] * (CELL * CELL)
    dist = distance_field(segments(fills, True), FILL_RANGE)
    green = []
    t = TEXELS_PER_UNIT
    for k, v in enumerate(dist):
        x = (k % CELL + 0.5) / t - MARGIN
        y = (k // CELL + 0.5) / t - MARGIN
        green.append(encode(-v if winding(x, y, fills) != 0 else v, FILL_OFFSET, FILL_RANGE))
    return red, green


# ---------------------------------------------------------------- outputs

def build():
    names = [n for n, _, _ in ICONS]
    if len(set(names)) != len(names):
        raise SystemExit("duplicate icon names")
    rows = (len(ICONS) + COLUMNS - 1) // COLUMNS
    w, h = COLUMNS * CELL, rows * CELL
    pix = bytearray(w * h * 4)
    for k in range(w * h):
        pix[k * 4] = 255
        pix[k * 4 + 1] = 255
        pix[k * 4 + 3] = 255
    for idx, (name, vb, markup) in enumerate(ICONS):
        red, green = render_cell(markup, vb)
        ox, oy = (idx % COLUMNS) * CELL, (idx // COLUMNS) * CELL
        for y in range(CELL):
            base = ((oy + y) * w + ox) * 4
            for x in range(CELL):
                o = base + x * 4
                pix[o] = red[y * CELL + x]
                pix[o + 1] = green[y * CELL + x]
                pix[o + 2] = 0
    return names, w, h, bytes(pix)


def png(w, h, rgba):
    raw = b"".join(b"\x00" + rgba[y * w * 4:(y + 1) * w * 4] for y in range(h))

    def chunk(kind, data):
        c = kind + data
        return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def png_pixels(data):
    """RGBA bytes of a PNG this script wrote (filter 0 rows), or None."""
    if not data.startswith(b"\x89PNG"):
        return None
    i, idat, w = 8, b"", 0
    while i < len(data):
        n = struct.unpack(">I", data[i:i + 4])[0]
        kind = data[i + 4:i + 8]
        body = data[i + 8:i + 8 + n]
        if kind == b"IHDR":
            w = struct.unpack(">I", body[:4])[0]
        elif kind == b"IDAT":
            idat += body
        i += 12 + n
    raw = zlib.decompress(idat)
    stride = w * 4 + 1
    return b"".join(raw[r * stride + 1:(r + 1) * stride] for r in range(len(raw) // stride))


def kotlin(names, w, h):
    lines = ",\n".join('        "%s"' % n for n in names)
    return f"""// Generated by tools/soulkit/icons.py. Do not edit: change the script and run it again.
package com.soulreturns.soulkit.icon

/** The icon atlas `textures/icon/icons.png`: cell order, layout and the distance encoding the icon shader reads. */
internal object KitIconAtlas {{
    const val TEXTURE: String = "textures/icon/icons.png"
    const val WIDTH: Int = {w}
    const val HEIGHT: Int = {h}
    const val COLUMNS: Int = {COLUMNS}
    const val CELL: Int = {CELL}
    const val TEXELS_PER_UNIT: Float = {float(TEXELS_PER_UNIT)}f
    const val MARGIN: Float = {float(MARGIN)}f
    const val STROKE_RANGE: Float = {STROKE_RANGE}f
    const val FILL_OFFSET: Float = {FILL_OFFSET}f
    const val FILL_RANGE: Float = {FILL_RANGE}f

    val NAMES: Array<String> = arrayOf(
{lines},
    )
}}
"""


def main():
    check = "--check" in sys.argv[1:]
    names, w, h, pix = build()
    kt = kotlin(names, w, h)
    if check:
        stale = []
        if not PNG_OUT.exists() or png_pixels(PNG_OUT.read_bytes()) != pix:
            stale.append(str(PNG_OUT.relative_to(ROOT)))
        if not KT_OUT.exists() or KT_OUT.read_text() != kt:
            stale.append(str(KT_OUT.relative_to(ROOT)))
        for s in stale:
            print("stale: " + s)
        sys.exit(1 if stale else 0)
    PNG_OUT.parent.mkdir(parents=True, exist_ok=True)
    KT_OUT.parent.mkdir(parents=True, exist_ok=True)
    PNG_OUT.write_bytes(png(w, h, pix))
    KT_OUT.write_text(kt)
    print("%d icons, atlas %dx%d" % (len(names), w, h))


if __name__ == "__main__":
    main()
