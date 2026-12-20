#!/usr/bin/env python3
"""Tests for the test-release version rule and `make test-release`: python3 tools/release/test_versions.py

The Makefile cases run in a throwaway git repository (a copy of the Makefile and tools/release/), so
no tag is ever created in this checkout.
"""
import base64
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

from versions import channel, jar_versions, minecraft_versions, next_test, prerelease_pins, test_base

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent


class VersionRuleTest(unittest.TestCase):
    def test_channel_follows_the_test_identifier(self):
        self.assertEqual("stable", channel("0.3.5"))
        self.assertEqual("beta", channel("0.3.5-beta.5"))
        self.assertEqual("test", channel("0.3.5-beta.5.test.1"))
        self.assertEqual("test", channel("0.3.6-beta.0.test.12"))
        self.assertEqual("beta", channel("0.3.5-beta.5.testing.1"))
        with self.assertRaises(ValueError):
            channel("0.3")
        # Build metadata (the jars' +mc<minecraft>) does not change the channel.
        self.assertEqual("beta", channel("0.3.6-beta.1+mc26.3"))
        self.assertEqual("stable", channel("0.3.6+mc26.2"))
        self.assertEqual("test", channel("0.3.6-beta.1.test.2+mc26.3"))

    def test_base_is_the_dev_builds_base(self):
        self.assertEqual("0.3.5-beta.5", test_base("0.3.5-beta.5"))
        self.assertEqual("0.3.6-beta.0", test_base("0.3.5"))
        for bad in ("0.3.5-beta.5.test.1", "0.3.6-beta.0.dev", "0.3"):
            with self.assertRaises(ValueError):
                test_base(bad)

    def test_next_free_number_for_the_base(self):
        tags = ["v0.3.5-beta.4", "v0.3.5-beta.5", "v0.3.5-beta.4.test.7", "v0.3.5-beta.5.test.1"]
        self.assertEqual("0.3.5-beta.5.test.2", next_test("0.3.5-beta.5", tags))
        self.assertEqual("0.3.5-beta.5.test.1", next_test("0.3.5-beta.5", ["v0.3.5-beta.5"]))
        # Numeric, not lexical: after test.9 and test.10 comes test.11.
        self.assertEqual("0.3.5-beta.5.test.11", next_test("0.3.5-beta.5", ["v0.3.5-beta.5.test.9", "v0.3.5-beta.5.test.10"]))
        self.assertEqual("0.3.6-beta.0.test.1", next_test("0.3.5", ["v0.3.5", "v0.3.5-beta.5.test.3"]))
        self.assertEqual("0.3.6-beta.0.test.3", next_test("0.3.5", ["v0.3.6-beta.0.test.2"]))

    def test_one_jar_per_stonecutter_version(self):
        settings = 'stonecutter {\n    create(rootProject) {\n        versions("26.2", "26.3")\n        vcsVersion = "26.2"\n    }\n}\n'
        self.assertEqual(["26.2", "26.3"], minecraft_versions(settings))
        self.assertEqual(["0.3.6-beta.1+mc26.2", "0.3.6-beta.1+mc26.3"], jar_versions("0.3.6-beta.1", settings))
        # A tree before the multi-version build had one jar under the plain version.
        self.assertEqual(["0.3.5-beta.7"], jar_versions("0.3.5-beta.7", 'rootProject.name = "soul"\n'))
        self.assertEqual(["26.2", "26.3", "26.4"], minecraft_versions((ROOT / "settings.gradle.kts").read_text()))
        with self.assertRaises(ValueError):
            jar_versions("0.3.6+mc26.2", settings)

    def test_a_release_pins_final_minecraft_versions(self):
        settings = 'stonecutter {\n    create(rootProject) {\n        versions("26.3", "26.4")\n    }\n}\n'
        files = {"versions/26.3/gradle.properties": "minecraft_version=26.3\n"}
        for pin in ("26.4-rc-1", "26.4-pre-2", "26.4-snapshot-3", "26w14a"):
            files["versions/26.4/gradle.properties"] = f"loader_version=0.20.1\nminecraft_version={pin}\n"
            self.assertEqual({"26.4": pin}, prerelease_pins(settings, files.__getitem__))
        for pin in ("26.4", "26.4.1"):
            files["versions/26.4/gradle.properties"] = f"minecraft_version={pin}\n"
            self.assertEqual({}, prerelease_pins(settings, files.__getitem__))
        # A tree before the multi-version build has no per-version pins.
        self.assertEqual({}, prerelease_pins('rootProject.name = "soul"\n', files.__getitem__))


class TestReleaseTargetTest(unittest.TestCase):
    def setUp(self):
        self.repo = Path(tempfile.mkdtemp(prefix="soul-test-release-"))
        self.addCleanup(shutil.rmtree, self.repo)
        # Fixture tags and commits must never reach the maintainer's credentials or signing agent.
        self.env = {"PATH": os.environ["PATH"], "HOME": str(self.repo)}
        shutil.copy(ROOT / "Makefile", self.repo / "Makefile")
        shutil.copytree(HERE, self.repo / "tools" / "release", ignore=shutil.ignore_patterns("__pycache__"))
        self.git("init", "-q")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "test")
        self.git("config", "tag.gpgSign", "false")
        self.git("config", "commit.gpgSign", "false")
        self.release("0.3.5-beta.5")

    def git(self, *args) -> str:
        return subprocess.run(["git", *args], cwd=self.repo, env=self.env, check=True, capture_output=True, text=True).stdout

    def make(self, *args, ok=True, **extra_env) -> subprocess.CompletedProcess:
        r = subprocess.run(["make", "--no-print-directory", *args], cwd=self.repo, capture_output=True, text=True,
                           env=self.env | extra_env)
        if ok:
            self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        return r

    def release(self, version: str):
        (self.repo / "gradle.properties").write_text(f"mod_version={version}\n")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", f"Bump version to {version}")
        self.git("tag", "-a", f"v{version}", "-m", f"v{version}")

    def test_tags_the_next_free_test_version_with_the_notes(self):
        self.make("test-release", "NOTES=## New\n- **Corpse sharing** for two")
        head = self.git("rev-parse", "HEAD").strip()
        self.assertEqual(head, self.git("rev-parse", "v0.3.5-beta.5.test.1^{commit}").strip())
        self.assertEqual("tag", self.git("cat-file", "-t", "v0.3.5-beta.5.test.1").strip())
        body = self.git("for-each-ref", "--format=%(contents:body)", "refs/tags/v0.3.5-beta.5.test.1")
        self.assertEqual("## New\n- **Corpse sharing** for two\n", body.rstrip("\n") + "\n")
        self.make("test-release")
        self.assertIn("v0.3.5-beta.5.test.2", self.git("tag", "-l"))
        self.assertEqual("mod_version=0.3.5-beta.5\n", (self.repo / "gradle.properties").read_text())
        self.assertEqual("", self.git("status", "--porcelain"))

    def test_after_a_stable_release(self):
        self.release("0.3.5")
        out = self.make("test-release").stdout
        self.assertIn("v0.3.6-beta.0.test.1", out)
        self.assertIn("v0.3.6-beta.0.test.1", self.git("tag", "-l"))

    def test_refuses_a_dirty_tree(self):
        (self.repo / "gradle.properties").write_text("mod_version=0.3.5-beta.5\n# edited\n")
        r = self.make("test-release", ok=False)
        self.assertNotEqual(0, r.returncode)
        self.assertIn("dirty", r.stderr)
        self.assertNotIn("test", self.git("tag", "-l"))

    def test_publish_notes_for_a_test_version(self):
        self.make("test-release", "NOTES=- from the tag")
        self.make("notes", "V=0.3.5-beta.5.test.1")
        changelog = self.repo / "build/release/0.3.5-beta.5.test.1/changelog.md"
        self.assertEqual("- from the tag", changelog.read_text().strip())
        self.make("notes", "V=0.3.5-beta.5.test.1", "NOTES=- given again")
        self.assertEqual("- given again", changelog.read_text().strip())
        # No notes anywhere is an error, not an empty changelog.
        self.make("test-release")
        r = self.make("notes", "V=0.3.5-beta.5.test.2", ok=False)
        self.assertIn("no notes", r.stderr)

    def test_check_bump_validates_without_mutating_the_checkout(self):
        version = "0.3.5-beta.6"
        (self.repo / "release-notes").mkdir()
        (self.repo / f"release-notes/{version}.md").write_text("- New release\n")
        menu = self.repo / "src/main/kotlin/com/soulreturns/config/gui/menu/MenuState.kt"
        menu.parent.mkdir(parents=True)
        menu.write_text(f'"{version}" to listOf()\n')
        self.git("add", "-A")
        self.git("commit", "-qm", "Release notes")
        before = self.git("rev-parse", "HEAD")
        self.make("check-bump", f"V={version}")
        self.assertEqual(before, self.git("rev-parse", "HEAD"))
        self.assertEqual("", self.git("tag", "-l", f"v{version}"))
        self.assertEqual("", self.git("status", "--porcelain"))

    def test_bump_refuses_test_versions_and_sign_refuses_github(self):
        r = self.make("bump", "V=0.3.5-beta.5.test.1", ok=False)
        self.assertIn("make test-release", r.stderr)
        r = self.make("sign", "V=0.3.5-beta.5.test.1", "GITHUB=1", ok=False)
        self.assertIn("drop GITHUB=1", r.stderr)

    def test_refuses_credentials_as_make_arguments(self):
        for name in ("SIGNING_KEY", "ADMIN_PASSWORD"):
            r = self.make("help", f"{name}=fixture", ok=False)
            self.assertNotEqual(0, r.returncode)
            self.assertIn("through the environment", r.stderr)
            self.assertNotIn("fixture", r.stdout + r.stderr)

    def test_a_release_leaves_out_a_minecraft_prerelease(self):
        (self.repo / "settings.gradle.kts").write_text('stonecutter {\n    create(rootProject) {\n        versions("26.3", "26.4")\n    }\n}\n')
        for mc, pin in (("26.3", "26.3"), ("26.4", "26.4-rc-1")):
            (self.repo / "versions" / mc).mkdir(parents=True)
            (self.repo / "versions" / mc / "gradle.properties").write_text(f"minecraft_version={pin}\n")
        self.release("0.3.6-beta.1")
        jars = [sys.executable, "tools/release/versions.py", "jars", "0.3.6-beta.1", "v0.3.6-beta.1"]
        r = subprocess.run(jars, cwd=self.repo, env=self.env, capture_output=True, text=True)
        self.assertEqual((0, "0.3.6-beta.1+mc26.3\n"), (r.returncode, r.stdout))
        self.assertIn("no jar for Minecraft 26.4", r.stderr)
        # Nothing left to release is an error.
        (self.repo / "versions/26.3/gradle.properties").write_text("minecraft_version=26.3-rc-1\n")
        self.release("0.3.6-beta.2")
        r = subprocess.run([*jars[:3], "0.3.6-beta.2", "v0.3.6-beta.2"], cwd=self.repo, env=self.env, capture_output=True, text=True)
        self.assertEqual(1, r.returncode)
        self.assertIn("pinned to a prerelease", r.stderr)

    def test_staged_release_checks_the_entire_set_before_upload(self):
        version = "0.3.6-beta.1"
        key = subprocess.check_output(["openssl", "genpkey", "-algorithm", "ed25519", "-outform", "DER"])
        pub = subprocess.check_output(["openssl", "pkey", "-inform", "DER", "-pubout", "-outform", "DER"], input=key)
        trusted = self.repo / "src/main/kotlin/com/soulreturns/platform/updater/TrustedKeys.kt"
        trusted.parent.mkdir(parents=True)
        trusted.write_text(f'val keys = listOf("{base64.b64encode(pub).decode()}")\n')
        (self.repo / "settings.gradle.kts").write_text('versions("26.2", "26.3")\n')
        (self.repo / "release-notes").mkdir()
        (self.repo / f"release-notes/{version}.md").write_text("- New release\n")
        for mc in ("26.2", "26.3"):
            pin = self.repo / "versions" / mc
            pin.mkdir(parents=True)
            (pin / "gradle.properties").write_text(f"minecraft_version={mc}\n")
            with zipfile.ZipFile(self.repo / f"soul-{version}+mc{mc}.jar", "w") as z:
                z.writestr("fabric.mod.json", json.dumps({"id": "soul", "version": f"{version}+mc{mc}",
                                                        "depends": {"minecraft": f"~{mc}"}}))
        (self.repo / "tools/release/build-jar.sh").write_text(
            'set -eu\n[[ ! -v SIGNING_KEY && ! -v ADMIN_PASSWORD ]]\ncp soul-*.jar "$2/"\n')
        self.release(version)
        stage = self.repo / "build/release" / version / "staged"
        self.make("prepare", f"V={version}")
        log = self.repo / "requests"
        curl = self.repo / "curl"
        curl.write_text(
            """#!/usr/bin/env python3
import os, sys
from pathlib import Path
assert not {'SIGNING_KEY', 'ADMIN_PASSWORD', 'credential', 'auth'} & os.environ.keys()
assert sys.argv[-1] == 'https://sky.soulreturns.com/admin/api/mod-releases'
assert 'rolloutPercent=25' in sys.argv
assert Path(sys.argv[sys.argv.index('-K') + 1]).read_text().startswith('header = "Authorization: Basic ')
with Path('requests').open('a') as f:
    print(next(a for a in sys.argv if a.startswith('jar=@')), file=f)
print(201)
""")
        curl.chmod(0o700)

        def run(*args, secret=b"fixture", ok=False):
            result = subprocess.run(["bash", "tools/release/staged.sh", *args], cwd=self.repo, input=secret,
                                    capture_output=True, env={"PATH": f"{self.repo}:/usr/bin:/bin", "BACKEND": "https://invalid"})
            self.assertNotIn(secret, result.stdout + result.stderr)
            self.assertEqual(ok, result.returncode == 0, result.stderr)
            return result.stderr

        signing = base64.b64encode(key)
        run("check-key", version, secret=signing, ok=True)
        run("sign", version, secret=signing, ok=True)
        publish = ("publish", version, "25")
        self.assertIn(b"rollout", run("publish", version, "101"))
        self.assertIn(b"rollout", run("publish", "0.3.6-beta.1.test.1", "25"))
        self.assertIn(b"invalid release version", run("sign", "../other"))
        for file, reason in (("changelog.md", b"differs from tag"), ("tag", b"differs from tag"),
                             (f"soul-{version}+mc26.3.jar", b"changed jar"),
                             (f"soul-{version}+mc26.3.manifest.sig", b"untrusted signature")):
            path = stage / file
            original = path.read_bytes()
            path.write_bytes(original + b"changed")
            self.assertIn(reason, run(*publish))
            path.write_bytes(original)
        self.assertFalse(log.exists())
        run(*publish, ok=True)
        self.assertEqual(2, len(log.read_text().splitlines()))

    def test_sign_writes_a_signed_manifest_per_jar(self):
        """make publish DRY_RUN=1 with given jars and a throwaway key: one manifest + signature per jar."""
        version = "0.3.6-beta.1"
        key = subprocess.run(["openssl", "genpkey", "-algorithm", "ed25519", "-outform", "DER"], check=True, capture_output=True).stdout
        pub = subprocess.run(["openssl", "pkey", "-inform", "DER", "-pubout", "-outform", "DER"], input=key, check=True, capture_output=True).stdout
        signing_key = base64.b64encode(key).decode()
        (self.repo / "trusted.kt").write_text(f'val keys = listOf("{base64.b64encode(pub).decode()}")\n')
        (self.repo / "notes.md").write_text("## New\n- Minecraft 26.3\n")
        jars = []
        for mc in ("26.2", "26.3"):
            path = self.repo / f"built-{mc}.jar"
            with zipfile.ZipFile(path, "w") as z:
                z.writestr("fabric.mod.json", json.dumps({"id": "soul", "version": f"{version}+mc{mc}", "depends": {"minecraft": f"~{mc}"}}))
            jars.append(str(path))

        args = [f"V={version}", "DRY_RUN=1", f"JAR={' '.join(jars)}", "CHANGELOG=notes.md", "TRUSTED_KEYS=trusted.kt"]
        out = self.make("publish", *args, SIGNING_KEY=signing_key).stdout
        release = self.repo / "build/release" / version
        for mc in ("26.2", "26.3"):
            name = f"soul-{version}+mc{mc}"
            manifest = json.loads((release / f"{name}.manifest.json").read_text())
            self.assertEqual((f"{version}+mc{mc}", f"{name}.jar", "beta", f"~{mc}"),
                             (manifest["version"], manifest["file"], manifest["channel"], manifest["minecraft"]))
            (self.repo / "pub.der").write_bytes(pub)
            subprocess.run(["openssl", "pkeyutl", "-verify", "-rawin", "-pubin", "-keyform", "DER", "-inkey", "pub.der",
                            "-in", str(release / f"{name}.manifest.json"), "-sigfile", str(release / f"{name}.manifest.sig")],
                           cwd=self.repo, check=True, capture_output=True)
            self.assertIn(f"{name}.manifest.sig", out)

        publish_args = [arg for arg in args if arg != "DRY_RUN=1"]
        r = self.make("publish", *publish_args, ok=False, SIGNING_KEY=signing_key)
        self.assertNotEqual(0, r.returncode)
        self.assertIn("the owner must supply ADMIN_PASSWORD", r.stderr)

        curl = self.repo / "curl"
        curl.write_text(
            "#!/usr/bin/env python3\n"
            "import os, sys\n"
            "from pathlib import Path\n"
            "assert not {'SIGNING_KEY', 'ADMIN_PASSWORD'} & os.environ.keys()\n"
            "with Path('upload.config').open('a') as out:\n"
            "    out.write(Path(sys.argv[sys.argv.index('-K') + 1]).read_text())\n"
            "print(201)\n"
        )
        curl.chmod(0o700)
        password = 'dummy:"\\$with spaces'
        self.make("publish", *publish_args, "BACKEND=http://127.0.0.1:1",
                  PATH=f"{self.repo}:{os.environ['PATH']}", SIGNING_KEY=signing_key, ADMIN_PASSWORD=password)
        expected = base64.b64encode(f"soul:{password}".encode()).decode()
        self.assertEqual([f'header = "Authorization: Basic {expected}"'] * 2,
                         (self.repo / "upload.config").read_text().splitlines())

        r = self.make("sign", f"V={version}", f"JAR={jars[0]}", "TRUSTED_KEYS=notes.md", ok=False,
                      SIGNING_KEY=signing_key)
        self.assertNotEqual(0, r.returncode)
        self.assertIn("installed mods would refuse this release", r.stderr)

        # A jar of another version is refused before anything is signed.
        r = self.make("sign", "V=0.3.6-beta.2", f"JAR={jars[0]}", "TRUSTED_KEYS=trusted.kt", ok=False, SIGNING_KEY=signing_key)
        self.assertIn("not 0.3.6-beta.2", r.stderr)

        # A jar built against a Minecraft prerelease admits prereleases (`~26.4-`) and is refused.
        rc = self.repo / "built-rc.jar"
        with zipfile.ZipFile(rc, "w") as z:
            z.writestr("fabric.mod.json", json.dumps({"id": "soul", "version": f"{version}+mc26.4", "depends": {"minecraft": "~26.4-"}}))
        r = self.make("sign", f"V={version}", f"JAR={rc}", "TRUSTED_KEYS=trusted.kt", ok=False, SIGNING_KEY=signing_key)
        self.assertIn("built against a Minecraft prerelease", r.stderr)

        r = self.make("sign", f"V={version}", f"JAR={' '.join(jars)}", "TRUSTED_KEYS=trusted.kt", ok=False)
        self.assertNotEqual(0, r.returncode)
        self.assertIn("the owner must supply SIGNING_KEY", r.stderr)
        self.assertEqual([], list(release.glob("*.manifest.sig")))


if __name__ == "__main__":
    unittest.main()
