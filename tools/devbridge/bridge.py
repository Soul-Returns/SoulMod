import os
import subprocess
import sys
from pathlib import Path

SOULMOD = Path(__file__).resolve().parents[2]


def checkout():
    root = Path(os.environ.get("SOUL_DEVBRIDGE_DIR") or SOULMOD.with_name("soul-devbridge")).expanduser().resolve()
    if not (root / "gradlew").is_file():
        sys.exit(f"Dev bridge checkout not found at {root}; set SOUL_DEVBRIDGE_DIR to its path.")
    return root


def jar(mc, directory, build=True):
    directory = directory.resolve()
    if build:
        root = checkout()
        subprocess.run([str(root / "gradlew"), "--no-daemon", "-q", f":{mc}:stageBridge",
                        f"-Pbridge_output_dir={directory}"], cwd=root, check=True)
    artifact = directory / "soul-devbridge-local.jar"
    if not artifact.is_file():
        sys.exit(f"Missing {artifact}; build the standalone dev bridge first.")
    return artifact
