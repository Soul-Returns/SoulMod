#!/usr/bin/env python3
"""Release version rules shared by the Makefile and manifest.py (rule updater, "Release-tool contracts").

usage: versions.py channel <version>        print stable, beta or test (exit 1 when not x.y.z[-pre])
       versions.py next-test <last-release> print the next free test version for that base, from `git tag`

Channel rule (the backend's upload validation and the mod's ReleaseVerifier enforce the same):
`test` iff the prerelease part has the identifier `test`, `beta` for any other prerelease, else
`stable`.

A test build is `<base>.test.M` (M >= 1) on top of the last release, the base the dev builds use
(buildSrc ModVersion): after a beta `x.y.z-beta.N` the base is that beta, after a stable `x.y.z` it is
`x.y.(z+1)-beta.0`. M is one above the highest `v<base>.test.M` tag (1 when there is none).
"""
import re
import subprocess
import sys

VERSION = re.compile(r"^(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$")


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


def test_base(last_release: str) -> str:
    """The version a test build is a prerelease of: the last beta itself, or the next patch's beta.0."""
    m = VERSION.match(last_release)
    if not m:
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


def main() -> None:
    if len(sys.argv) != 3 or sys.argv[1] not in ("channel", "next-test"):
        fail("usage: versions.py channel <version> | versions.py next-test <last-release>")
    command, value = sys.argv[1:]
    try:
        if command == "channel":
            print(channel(value))
        else:
            tags = subprocess.run(["git", "tag", "-l", "v*"], check=True, capture_output=True, text=True).stdout.splitlines()
            print(next_test(value, tags))
    except ValueError as e:
        fail(str(e))


if __name__ == "__main__":
    main()
