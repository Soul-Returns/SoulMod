#!/usr/bin/env python3
"""Release version rules shared by the Makefile, the release scripts and manifest.py (rule updater,
"Release-tool contracts").

usage: versions.py channel <version>         print stable, beta or test (exit 1 when not x.y.z[-pre][+build])
       versions.py next-test <last-release>  print the next free test version for that base, from `git tag`
       versions.py jars <version> [<ref>]    print the version of every jar of release <version>, one per line
       versions.py jar <path>                print the version in a jar's fabric.mod.json

Channel rule (the backend's upload validation and the mod's ReleaseVerifier enforce the same):
`test` iff the prerelease part has the identifier `test`, `beta` for any other prerelease, else
`stable`. Build metadata (`+mc26.3`) is ignored, as SemVer, Fabric and the backend ignore it.

A release is one mod version with one jar per Minecraft version, `<version>+mc<minecraft>`
(`soul-0.3.6-beta.1+mc26.3.jar`). The Minecraft versions are the Stonecutter `versions(...)` in
settings.gradle.kts, the one list to edit when a version is added or dropped; `jars` reads it from
git ref <ref> (the release tag) or from ./settings.gradle.kts. A tree without that list (tags before
S-114) built one jar named after the plain version. `jars` leaves out a version whose
versions/<mc>/gradle.properties pins a Minecraft prerelease (`minecraft_version=26.4-rc-1`) and says so
on stderr: a release is built against final Minecraft versions only.

A test build is `<base>.test.M` (M >= 1) on top of the last release, the base the dev builds use
(buildSrc ModVersion): after a beta `x.y.z-beta.N` the base is that beta, after a stable `x.y.z` it is
`x.y.(z+1)-beta.0`. M is one above the highest `v<base>.test.M` tag (1 when there is none).
"""
import json
import re
import subprocess
import sys
import zipfile

VERSION = re.compile(r"^(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?$")
STONECUTTER_VERSIONS = re.compile(r"\bversions\(([^)]*)\)")
MINECRAFT_PIN = re.compile(r"^minecraft_version\s*=\s*(\S+)\s*$", re.M)
FINAL_MINECRAFT = re.compile(r"^\d+\.\d+(?:\.\d+)?$")


def fail(msg: str) -> None:
    print(f"error: {msg}", file=sys.stderr)
    sys.exit(1)


def channel(version: str) -> str:
    m = VERSION.match(version)
    if not m:
        raise ValueError(f"'{version}' is not x.y.z or x.y.z-<prerelease>")
    pre = m.group(4)
    if pre is None:
        return "stable"
    return "test" if "test" in pre.split(".") else "beta"


def without_build(version: str) -> str:
    """The mod version of a jar version: `0.3.6-beta.1+mc26.3` -> `0.3.6-beta.1`."""
    return version.split("+", 1)[0]


def test_base(last_release: str) -> str:
    """The version a test build is a prerelease of: the last beta itself, or the next patch's beta.0."""
    m = VERSION.match(last_release)
    if not m or "+" in last_release:
        raise ValueError(f"mod_version '{last_release}' is not x.y.z or x.y.z-<prerelease>")
    major, minor, patch, pre = m.groups()
    if pre is None:
        return f"{major}.{minor}.{int(patch) + 1}-beta.0"
    ids = pre.split(".")
    if "test" in ids or ids[-1] == "dev":
        raise ValueError(f"mod_version '{last_release}' is not a release (test or dev build)")
    return last_release


def next_test(last_release: str, tags: list[str]) -> str:
    base = test_base(last_release)
    taken = re.compile(r"^v" + re.escape(base) + r"\.test\.(\d+)$")
    used = [int(m.group(1)) for m in (taken.match(t.strip()) for t in tags) if m]
    return f"{base}.test.{max(used, default=0) + 1}"


def minecraft_versions(settings: str) -> list[str]:
    """The Stonecutter versions listed in a settings.gradle.kts; empty for a tree without them."""
    m = STONECUTTER_VERSIONS.search(settings)
    return re.findall(r'"([^"]+)"', m.group(1)) if m else []


def jar_versions(version: str, settings: str) -> list[str]:
    """Every jar of release `version`: `<version>+mc<minecraft>` per listed Minecraft version."""
    if not VERSION.match(version) or "+" in version:
        raise ValueError(f"'{version}' is not x.y.z or x.y.z-<prerelease>")
    return [f"{version}+mc{mc}" for mc in minecraft_versions(settings)] or [version]


def prerelease_pins(settings: str, read) -> dict[str, str]:
    """Stonecutter version -> pin, for each `versions/<mc>/gradle.properties` that pins a Minecraft snapshot,
    pre-release or release candidate (`26.4-rc-1`): such a jar admits prereleases (`~26.4-`) and is never
    released. `read(path)` is a file's text."""
    bad = {}
    for mc in minecraft_versions(settings):
        path = f"versions/{mc}/gradle.properties"
        m = MINECRAFT_PIN.search(read(path))
        if not m:
            raise ValueError(f"{path} has no minecraft_version")
        if not FINAL_MINECRAFT.match(m.group(1)):
            bad[mc] = m.group(1)
    return bad


def jar_version(path: str) -> str:
    with zipfile.ZipFile(path) as z:
        mod = json.loads(z.read("fabric.mod.json"))
    if mod.get("id") != "soul":
        raise ValueError(f"{path} is mod '{mod.get('id')}', not soul")
    return str(mod.get("version"))


def read_file(ref: str | None, path: str) -> str:
    """`path` at git ref `ref` (the release tag), or in the working tree."""
    if ref is None:
        with open(path, encoding="utf-8") as f:
            return f.read()
    shown = subprocess.run(["git", "show", f"{ref}:{path}"], capture_output=True, text=True)
    if shown.returncode != 0:
        raise ValueError(f"no {path} at {ref}: {shown.stderr.strip()}")
    return shown.stdout


def main() -> None:
    args = sys.argv[1:]
    usage = "usage: versions.py channel <version> | next-test <last-release> | jars <version> [<ref>] | jar <path>"
    if not args or (args[0], len(args)) not in {("channel", 2), ("next-test", 2), ("jars", 2), ("jars", 3), ("jar", 2)}:
        fail(usage)
    command, value = args[0], args[1]
    try:
        if command == "channel":
            print(channel(value))
        elif command == "next-test":
            tags = subprocess.run(["git", "tag", "-l", "v*"], check=True, capture_output=True, text=True).stdout.splitlines()
            print(next_test(value, tags))
        elif command == "jars":
            ref = args[2] if len(args) == 3 else None
            settings = read_file(ref, "settings.gradle.kts")
            skipped = prerelease_pins(settings, lambda path: read_file(ref, path))
            for mc, pin in skipped.items():
                print(f"note: no jar for Minecraft {mc}: versions/{mc}/gradle.properties pins the prerelease {pin}", file=sys.stderr)
            jars = [v for v in jar_versions(value, settings) if v.rsplit("+mc", 1)[-1] not in skipped]
            if not jars:
                fail("every Minecraft version of this release is pinned to a prerelease")
            print("\n".join(jars))
        else:
            print(jar_version(value))
    except (ValueError, OSError, KeyError, zipfile.BadZipFile) as e:
        fail(str(e))


if __name__ == "__main__":
    main()
