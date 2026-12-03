#!/usr/bin/env python3
"""Tests for the test-release version rule and `make test-release`: python3 tools/release/test_versions.py

The Makefile cases run in a throwaway git repository (a copy of the Makefile and tools/release/), so
no tag is ever created in this checkout.
"""
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from versions import channel, next_test, test_base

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


class TestReleaseTargetTest(unittest.TestCase):
    def setUp(self):
        self.repo = Path(tempfile.mkdtemp(prefix="soul-test-release-"))
        shutil.copy(ROOT / "Makefile", self.repo / "Makefile")
        shutil.copytree(HERE, self.repo / "tools" / "release", ignore=shutil.ignore_patterns("__pycache__"))
        self.git("init", "-q")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "test")
        self.git("config", "tag.gpgSign", "false")
        self.git("config", "commit.gpgSign", "false")
        self.release("0.3.5-beta.5")

    def tearDown(self):
        shutil.rmtree(self.repo)

    def git(self, *args) -> str:
        return subprocess.run(["git", *args], cwd=self.repo, check=True, capture_output=True, text=True).stdout

    def make(self, *args, ok=True) -> subprocess.CompletedProcess:
        env = {k: v for k, v in os.environ.items() if k not in ("NOTES", "NOTES_FILE", "MAKEFLAGS", "MAKELEVEL")}
        r = subprocess.run(["make", "--no-print-directory", *args], cwd=self.repo, capture_output=True, text=True, env=env)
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

    def test_bump_refuses_test_versions_and_sign_refuses_github(self):
        r = self.make("bump", "V=0.3.5-beta.5.test.1", ok=False)
        self.assertIn("make test-release", r.stderr)
        r = self.make("sign", "V=0.3.5-beta.5.test.1", "GITHUB=1", ok=False)
        self.assertIn("drop GITHUB=1", r.stderr)


if __name__ == "__main__":
    unittest.main()
