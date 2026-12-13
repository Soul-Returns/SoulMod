#!/usr/bin/env python3
"""The owner's dev client (`runClient`, started by the run-client skill) as far as agents may touch it: hot reload and
read-only status. Nothing here acts as the player. The agent in that game takes no input (no mouse, keys, typing,
commands, chat, no opening or closing screens), so there is no `run` and no `--reopen`: a reload rebuilds the screen
that is already open, and anything that needs a reopen or a restart is the owner's to do.

  d reload             compile this checkout for the client's Minecraft version, push the classes and assets that differ
                       from what the game runs, run new static fields' initializers and refresh the open screen. A compile
                       error or a refused redefinition pushes nothing: the game keeps its previous classes.
  d watch [stop]       reload after every save under src/main and soulkit/src/main (log: <state>/compile.log); stops by
                       itself when the game exits
  d refresh            rebuild the open screen in place (every reload does it itself)
  d status             the game, its Java, hot reload, mixins, reloads so far, the open screen, FPS
  d shot NAME          the game frame -> tools/devclient/shots/NAME.png
  d log [N]            last N (default 40) lines of the agent log

`--isolated DIR` as the first argument targets the offline client an agent started with
`run_client.py --isolated DIR` instead of the owner's.

Whatever compiles at that moment goes live, another agent's half-done edits included; the owner accepts that
(2026-12-13), so there is no review step.
"""
import json
import shutil
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
sys.path.insert(0, str(REPO / "tools/hotreload"))
import hotreload  # noqa: E402

OWNER_STATE = Path.home() / ".cache/soulmod/devclient"
SHOTS = HERE / "shots"


def state_dir(isolated=None):
    return Path(isolated).resolve() / "hot" if isolated else OWNER_STATE


def prepare(state, snapshot, mc, game, hot=True, mixins=False):
    """Launcher side (run_client.py), before `gradlew runClient`: an empty request directory, `live` and dev resource
    pack, the client record, and the environment build.gradle.kts reads: JetBrains Runtime and the agent (hot reload,
    never input). Without `hot` it only takes the dev pack out of options.txt and returns no environment."""
    hotreload.stop_watcher(state / "watcher.pid")
    hotreload.hot_pack(game, Path.home() / ".gradle/caches/fabric-loom" / mc / "minecraft-client.jar", hot)
    if not hot:
        return {}
    java = hotreload.jbr_java()
    ctl, live = state / "ctl", state / "live"
    for d in (ctl, live):
        shutil.rmtree(d, ignore_errors=True)
        d.mkdir(parents=True)
    (state / "client.json").write_text(json.dumps({"mc": mc, "snapshot": str(snapshot), "game": str(game), "mixins": mixins}))
    args = hotreload.jvm_args(ctl, live, state / "agent.log", mixins=mixins)
    return {"SOUL_RUN_JAVA": str(java), "SOUL_RUN_JVM_ARGS": " ".join(args)}


class Client:
    def __init__(self, state):
        self.state, self.ctl, self.live = state, state / "ctl", state / "live"
        try:
            info = json.loads((state / "client.json").read_text())
        except (OSError, ValueError):
            sys.exit("no hot-reload dev client was launched with %s (run-client skill)" % state)
        self.mc, self.snapshot, self.mixins = info["mc"], Path(info["snapshot"]), info.get("mixins", False)
        self.game = Path(info["game"])

    def pid(self):
        """The game's java process: the one whose agent reads this state's request directory."""
        needle = ("ctl=%s" % self.ctl).encode()
        for proc in Path("/proc").iterdir():
            if not proc.name.isdecimal():
                continue
            try:
                if (proc / "comm").read_text().strip() == "java" and needle in (proc / "cmdline").read_bytes():
                    return int(proc.name)
            except OSError:
                continue
        return None

    def running(self):
        if self.pid() is None:
            sys.exit("the dev client (%s) is not running with hot reload" % self.state)

    def request(self, verb, *args, timeout=20):
        try:
            return hotreload.request(self.ctl, verb, *args, timeout=timeout)
        except hotreload.AgentError as e:
            sys.exit("%s: %s" % (verb, e))

    def reloader(self):
        def classes(root):
            return [root / "versions" / self.mc / "build/classes" / lang / "main" for lang in ("kotlin", "java")] + \
                   [root / "soulkit/versions" / self.mc / "build/classes" / lang / "main" for lang in ("kotlin", "java")]

        def resources(root):
            return [root / "versions" / self.mc / "build/resources/main", root / "soulkit/versions" / self.mc / "build/resources/main"]

        launched = classes(self.snapshot)

        def base(rel):
            """What the game loads for a class no reload changed: the snapshot's build, fixed while it runs."""
            for d in launched:
                if (d / rel).exists():
                    return (d / rel).read_bytes()
            return None

        snapshot_resources = resources(self.snapshot)

        def launched_asset(rel):
            """An asset as the game loaded it while the dev pack has no copy: the snapshot's build (SoulKit's jar holds
            the same files)."""
            for d in snapshot_resources:
                if (d / rel).exists():
                    return (d / rel).read_bytes()
            return None

        pack = self.game / "resourcepacks" / hotreload.HOT_PACK
        assets = [(src, pack, launched_asset) for src in resources(REPO)]
        return hotreload.Reloader(self.state, self.ctl, self.live, self.mc, classes(REPO), base, assets, self.mixins)


def main():
    argv = sys.argv[1:]
    isolated = None
    if argv[:1] == ["--isolated"] and len(argv) > 1:
        isolated, argv = argv[1], argv[2:]
    if not argv or argv[0] in ("-h", "--help", "help"):
        sys.exit(__doc__)
    c, args = argv[0], argv[1:]
    client = Client(state_dir(isolated))
    pid_file, compile_log = client.state / "watcher.pid", client.state / "compile.log"
    if c == "reload":
        client.running()
        t0 = time.time()
        try:
            result = client.reloader().reload()
        except hotreload.ReloadError as e:
            sys.exit(str(e))
        print(result.describe(time.time() - t0))
    elif c == "watch":
        if args[:1] == ["stop"]:
            hotreload.stop_watcher(pid_file)
            print("watch stopped")
            return
        client.running()
        command = [sys.executable, str(Path(__file__).resolve()), *(["--isolated", isolated] if isolated else []), "_watch"]
        print("reloading after every save (pid %d, log %s)" % (hotreload.start_watcher(pid_file, command, compile_log), compile_log))
    elif c == "_watch":
        client.reloader().watch(lambda: client.pid() is not None, compile_log)
    elif c == "refresh":
        client.running()
        print(client.request("refresh")[0])
    elif c == "status":
        pid = client.pid()
        print("dev client:", "running (pid %d), Minecraft %s" % (pid, client.mc) if pid else "not running")
        if pid:
            print("\n".join(client.request("status")))
            watcher = hotreload.watcher_pid(pid_file)
            print("watch:", "on (pid %s, log %s)" % (watcher, compile_log) if watcher else "off")
    elif c == "shot":
        if not args:
            sys.exit("usage: d shot NAME")
        client.running()
        out = SHOTS / ("%s.png" % args[0])
        out.unlink(missing_ok=True)
        print(client.request("shot", out)[0])
    elif c == "log":
        n = int(args[0]) if args else 40
        try:
            print("\n".join((client.state / "agent.log").read_text(errors="replace").splitlines()[-n:]))
        except OSError:
            sys.exit("no agent log in %s" % client.state)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
