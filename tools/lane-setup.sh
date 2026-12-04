#!/usr/bin/env bash
# Prepares a fresh git worktree (Clyde lane): links the main checkout's local-only agent files, which .gitignore
# keeps out of the repository, and creates run/ (Fabric Loader cannot create it recursively).
set -euo pipefail
main="$(cd "$(git rev-parse --path-format=absolute --git-common-dir)/.." && pwd)"
here="$(pwd)"
[ "$main" = "$here" ] && exit 0

for entry in "$main"/.agents/* AGENTS.local.md mocks local.properties; do
  src="$entry"
  [ "${entry#/}" = "$entry" ] && src="$main/$entry"
  [ -e "$src" ] || continue
  rel="${src#"$main"/}"
  [ "$rel" = ".agents/workflow.json" ] && continue
  [ -e "$here/$rel" ] || { mkdir -p "$(dirname "$here/$rel")"; ln -s "$src" "$here/$rel"; }
done
mkdir -p run
