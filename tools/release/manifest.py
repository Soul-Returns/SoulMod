#!/usr/bin/env python3
"""Write the release manifest that `make sign` signs (contract: docs/research/auto-updater-2026-11-10.md §API).

usage: manifest.py <jar> <version> <out>

<version> is the jar's own version, `<mod version>+mc<minecraft>` (one manifest per jar).

The manifest is signed as exact bytes and never re-serialized, so the layout here is free; it is
compact and in a fixed key order so the same jar always yields the same bytes.

`depends` leaves out every mod the jar nests itself (`jars`: SoulKit, the Hypixel Mod API): the jar brings
those, so they can never be missing. The updater checks the signed `depends` against the running game before
the download (`UpdateService.incompatibility`), and a client whose own jar does not nest a newly bundled mod
yet would otherwise call the release incompatible. The downloaded jar's own `fabric.mod.json`, nested versions
included, is still checked in full (`DependencyGuard`).
"""
import hashlib
import io
import json
import os
import re
import sys
import zipfile

from versions import channel as channel_of, without_build


def fail(msg: str) -> None:
    print(f"error: {msg}", file=sys.stderr)
    sys.exit(1)


def nested_ids(z: zipfile.ZipFile, mod: dict) -> set:
    """Ids (and `provides`) of the mods the jar nests directly (`jars`)."""
    ids = set()
    for entry in mod.get("jars") or []:
        with zipfile.ZipFile(io.BytesIO(z.read(entry["file"]))) as inner:
            meta = json.loads(inner.read("fabric.mod.json"))
        ids.add(meta["id"])
        ids.update(meta.get("provides") or [])
    return ids


def main() -> None:
    if len(sys.argv) != 4:
        fail("usage: manifest.py <jar> <version> <out>")
    jar, version, out = sys.argv[1:]

    with zipfile.ZipFile(jar) as z:
        mod = json.loads(z.read("fabric.mod.json"))
        nested = nested_ids(z, mod)
    if mod.get("id") != "soul":
        fail(f"{jar} is mod '{mod.get('id')}', not soul")
    if mod.get("version") != version:
        fail(f"{jar} says version {mod.get('version')}, expected {version}")
    if re.search(r"(^|[.-])dev$", without_build(version)):
        fail(f"{version} is a local build name (.dev); releases never carry it")
    depends = mod.get("depends") or {}
    minecraft = depends.get("minecraft")
    if not isinstance(minecraft, str):
        fail("depends.minecraft must be a single string predicate")
    if "-" in minecraft:
        fail(f"{jar} depends on minecraft {minecraft}: it was built against a Minecraft prerelease; "
             "pin the final version in versions/<mc>/gradle.properties")

    try:
        channel = channel_of(version)
    except ValueError as e:
        fail(str(e))
    with open(jar, "rb") as f:
        sha256 = hashlib.sha256(f.read()).hexdigest()

    manifest = {
        "mod": "soul",
        "version": version,
        "channel": channel,
        "minecraft": minecraft,
        "depends": {k: v for k, v in depends.items() if k not in nested},
        "file": f"soul-{version}.jar",
        "size": os.path.getsize(jar),
        "sha256": sha256,
    }
    with open(out, "wb") as f:
        f.write(json.dumps(manifest, separators=(",", ":"), ensure_ascii=False).encode("utf-8"))


if __name__ == "__main__":
    main()
