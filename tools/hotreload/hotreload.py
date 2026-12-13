"""SoulMod hot reload, shared by the test client (tools/testclient/c) and the owner's dev client (tools/devclient/d).

The game runs on JetBrains Runtime 25 (fetched once into ~/.cache/soulmod/jbr, sha512-checked; GPLv2 + Classpath
Exception like OpenJDK) with -XX:+AllowEnhancedClassRedefinition and the agent agent/SoulDevAgent.java (built into
~/.cache/soulmod/hotreload). A reload compiles the checkout, copies the Soul and SoulKit classes that differ from what the
game runs into the client's `live` directory and has the agent redefine the loaded ones in one batch (structural changes
too: new methods, fields, lambdas, classes), runs new static fields' initializers and refreshes the open screen. A compile
error or a refused redefinition pushes nothing: the game and `live` keep the previous classes. Changed assets (shaders,
textures, lang, MSDF atlases) go into the dev resource pack resourcepacks/soul-hot, followed by a resource reload: mods'
own resources come from their jars (SoulKit's even in the dev run), which a running game keeps open.
"""
import fcntl
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
import time
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
CACHE = Path.home() / ".cache/soulmod"
JBR_BUILD = "jbrsdk-25.0.5.1-linux-x64-b635.102"
JBR_SHA512 = ("d7e61f7057d4d464a5a8f85c4c830cd7b66e54bbef6080deb0d0b17d817cc0d6"
              "5b0c8b3cf7c89406ad8d2f1be83738497e1535a92c0eeb6f0d203723604b53f6")
JBR_HOME = CACHE / "jbr" / JBR_BUILD
AGENT_SRC = HERE / "agent/SoulDevAgent.java"
AGENT_JAR = CACHE / "hotreload/soul-dev-agent.jar"
JDK = Path(os.environ.get("JAVA25_HOME", "/usr/lib/jvm/java-25-openjdk"))
MIXIN_DIRS = ("com/soulreturns/mixin/", "com/soulreturns/soulkit/mixin/")
HOT_PACK = "soul-hot"


def jbr_java():
    """JetBrains Runtime 25 in ~/.cache/soulmod/jbr (outside the repo), fetched once and sha512-checked."""
    java = JBR_HOME / "bin/java"
    if not java.exists():
        url = "https://cache-redirector.jetbrains.com/intellij-jbr/%s.tar.gz" % JBR_BUILD
        print("downloading", url)
        data = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "soulmod-hotreload"}),
                                      timeout=600).read()
        if hashlib.sha512(data).hexdigest() != JBR_SHA512:
            raise SystemExit("checksum mismatch for %s" % url)
        JBR_HOME.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["tar", "xz", "-C", str(JBR_HOME.parent)], input=data, check=True)
    return java


def asm_jars():
    """ASM (asm, asm-tree, asm-analysis) to compile the agent against; at run time the game's own copy (Fabric
    Loader's) is on the class path."""
    roots = [Path.home() / ".gradle/caches/modules-2/files-2.1/org.ow2.asm",
             Path.home() / ".local/share/PrismLauncher/libraries/org/ow2/asm"]
    jars = []
    for name in ("asm", "asm-tree", "asm-analysis"):
        version = lambda j: [int(x) for x in j.name[len(name) + 1:-len(".jar")].split(".") if x.isdigit()]
        found = sorted((j for r in roots for j in (r / name).glob("*/**/%s-[0-9]*.jar" % name)
                        if not j.name.endswith(("-sources.jar", "-javadoc.jar"))), key=version)
        if not found:
            raise SystemExit("no %s jar in %s: build the mod once (./gradlew compileKotlin)" % (name, roots[0]))
        jars.append(found[-1])
    return jars


def agent_jar():
    """Builds agent/SoulDevAgent.java when it changed. A newer jar replaces the file (never rewrites it), so a running
    game keeps the one it started with."""
    if AGENT_JAR.exists() and AGENT_JAR.stat().st_mtime >= AGENT_SRC.stat().st_mtime:
        return AGENT_JAR
    AGENT_JAR.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=AGENT_JAR.parent) as tmp:
        classes, manifest, jar = Path(tmp, "classes"), Path(tmp, "MANIFEST.MF"), Path(tmp, "agent.jar")
        subprocess.run([str(JDK / "bin/javac"), "--release", "25", "-cp", ":".join(map(str, asm_jars())),
                        "-d", str(classes), str(AGENT_SRC)], check=True)
        # Retransform: sponge-mixin's MixinAgent registers a retransforming transformer through this agent
        manifest.write_text("Premain-Class: SoulDevAgent\nCan-Redefine-Classes: true\nCan-Retransform-Classes: true\n")
        subprocess.run([str(JDK / "bin/jar"), "cfm", str(jar), str(manifest), "-C", str(classes), "."], check=True)
        os.replace(jar, AGENT_JAR)
    return AGENT_JAR


def jvm_args(ctl, live=None, log=None, input=False, mixins=False):
    """JVM options attaching the agent: with `live`, hot reload (enhanced redefinition, needs JetBrains Runtime);
    `input` only for the offline test client; `mixins` switches sponge-mixin's hot swap on."""
    opts = ["ctl=%s" % ctl]
    opts += ["live=%s" % live] if live else []
    opts += ["log=%s" % log] if log else []
    opts += ["input"] if input else []
    opts += ["mixins"] if mixins else []
    args = ["-javaagent:%s=%s" % (agent_jar(), ",".join(opts))]
    return (["-XX:+AllowEnhancedClassRedefinition"] if live else []) + args


class AgentError(Exception):
    pass


def request(ctl, verb, *args, timeout=20):
    """One request to the agent in the game; returns its result lines or raises AgentError."""
    rid = "%d-%d" % (time.time_ns(), os.getpid())
    tmp = ctl / ("req-%s.tmp" % rid)
    tmp.write_text("\n".join([rid, verb, *map(str, args)]) + "\n")
    tmp.replace(ctl / ("req-" + rid))
    response = ctl / ("res-" + rid)
    deadline = time.time() + timeout
    while time.time() < deadline:
        time.sleep(0.01)
        try:
            lines = response.read_text().split("\n")
        except FileNotFoundError:
            continue
        response.unlink()
        if lines[1] == "ok":
            return [l for l in lines[2:] if l]
        raise AgentError("\n".join(lines[2:]).strip())
    (ctl / ("req-" + rid)).unlink(missing_ok=True)
    raise AgentError("the game-side agent did not answer within %d s" % timeout)


def hot_class(rel, mixins=False):
    """Soul and SoulKit classes a reload handles; mixins only with sponge-mixin's hot swap on (otherwise Mixin applied
    them once, when their target loaded)."""
    return (rel.startswith("com/soulreturns/") and rel.endswith(".class")
            and (mixins or not rel.startswith(MIXIN_DIRS)))


def hot_pack(game, client_jar, enabled):
    """<game>/resourcepacks/soul-hot, where a reload puts changed assets: emptied at every launch, enabled above the
    mods' resources in hot mode and dropped from options.txt otherwise. Only the `resourcePacks` line changes."""
    pack = game / "resourcepacks" / HOT_PACK
    shutil.rmtree(pack, ignore_errors=True)
    options = game / "options.txt"
    lines = options.read_text().splitlines() if options.exists() else []
    at = next((i for i, l in enumerate(lines) if l.startswith("resourcePacks:")), None)
    packs = json.loads(lines[at].split(":", 1)[1]) if at is not None else ["vanilla"]
    wanted = [p for p in packs if p != "file/" + HOT_PACK] + (["file/" + HOT_PACK] if enabled else [])
    if enabled:
        with zipfile.ZipFile(client_jar) as z:
            fmt = json.loads(z.read("version.json"))["pack_version"]
        version = [fmt["resource_major"], fmt.get("resource_minor", 0)]
        (pack / "assets").mkdir(parents=True)
        (pack / "pack.mcmeta").write_text(json.dumps({"pack": {
            "description": "SoulMod hot reload", "min_format": version, "max_format": version}}))
    if wanted == packs:
        return pack
    line = "resourcePacks:" + json.dumps(wanted, separators=(",", ":"))
    if at is None:
        lines.append(line)
    else:
        lines[at] = line
    options.write_text("\n".join(lines) + "\n")
    return pack


class ReloadError(Exception):
    pass


class Result:
    def __init__(self):
        self.redefined = self.changed = self.assets = 0
        self.refresh, self.resources, self.notes = "", "", []

    def describe(self, seconds):
        text = "reloaded %d classes in %.1f s" % (self.redefined, seconds)
        if self.changed > self.redefined:
            text += " (%d class files changed; the rest load when first used)" % self.changed
        elif not self.changed:
            text += " (no class changed)"
        if self.refresh:
            text += "\nrefresh: " + self.refresh
        if self.assets:
            text += "\n%d asset(s) pushed, %s" % (self.assets, self.resources)
        return "\n".join([text, *self.notes])


class Reloader:
    """One client's reload. `class_dirs`: the checkout's compiled class directories; `live`: what the game runs as far as
    it differs from launch; `base(rel)`: the launch's bytes of a class not in `live` (None: `live` is a full copy);
    `assets`: [(checkout resource dir, the dev pack (hot_pack), launch bytes of an asset the pack has no copy of)]."""

    def __init__(self, state, ctl, live, mc, class_dirs, base=None, assets=(), mixins=False):
        self.state, self.ctl, self.live, self.mc = state, ctl, live, mc
        self.class_dirs, self.base, self.assets, self.mixins = class_dirs, base, assets, mixins

    def tasks(self):
        tasks = [":%s:compileKotlin" % self.mc, ":%s:compileJava" % self.mc]
        if self.assets:
            tasks += [":%s:processResources" % self.mc, ":soulkit:%s:processResources" % self.mc]
        return tasks

    def reload(self):
        """Compile, push changed classes, then changed assets. Raises ReloadError with the game left as it was."""
        self.state.mkdir(parents=True, exist_ok=True)
        with open(self.state / "reload.lock", "w") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)   # a reload and the watch loop never overlap
            r = subprocess.run(["./gradlew", *self.tasks(), "-q"], cwd=REPO, capture_output=True, text=True)
            if r.returncode:
                raise ReloadError("compile failed, nothing reloaded:\n" + (r.stdout + r.stderr).strip())
            result = Result()
            self.push_classes(result)
            self.push_assets(result)
            return result

    def push_classes(self, result):
        changed, undo = [], {}
        for d in self.class_dirs:
            for root, _, files in os.walk(d):
                for f in files:
                    src = Path(root, f)
                    rel = src.relative_to(d).as_posix()
                    if not hot_class(rel, self.mixins):
                        continue
                    new, dest = src.read_bytes(), self.live / rel
                    old = dest.read_bytes() if dest.exists() else self.base(rel) if self.base else None
                    if new != old:
                        undo[dest] = dest.read_bytes() if dest.exists() else None
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        dest.write_bytes(new)
                        changed.append(rel[:-len(".class")])
        if not changed:
            return
        try:
            lines = request(self.ctl, "reload", *changed, timeout=60)
        except AgentError as e:
            for dest, old in undo.items():   # later class loads keep the previous bytes too
                if old is None:
                    dest.unlink(missing_ok=True)
                else:
                    dest.write_bytes(old)
            raise ReloadError("redefinition failed: %s; the game keeps the previous classes" % e)
        result.redefined, result.changed = int(lines[0]), len(changed)
        result.refresh = next((l[len("refresh "):] for l in lines if l.startswith("refresh ")), "")
        result.notes = [l[len("note "):] for l in lines if l.startswith("note ")]

    def push_assets(self, result):
        pushed = 0
        for src_dir, dest_dir, base in self.assets:
            for root, _, files in os.walk(src_dir / "assets"):
                for f in files:
                    src = Path(root, f)
                    rel = src.relative_to(src_dir).as_posix()
                    dest = dest_dir / rel
                    new = src.read_bytes()
                    old = dest.read_bytes() if dest.exists() else base(rel) if base else None
                    if new != old:
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        tmp = dest.with_name(dest.name + ".hot")
                        tmp.write_bytes(new)
                        tmp.replace(dest)
                        pushed += 1
        if pushed:
            result.assets = pushed
            try:
                result.resources = request(self.ctl, "resources", timeout=150)[0]
            except AgentError as e:
                result.resources = "resource reload failed: %s" % e

    def watch(self, alive, log_path):
        """Reloads after every save under src/main (Soul and SoulKit) until `alive()` turns false."""
        log = open(log_path, "a", buffering=1)
        roots = [REPO / "src/main", REPO / "soulkit/src/main"]
        suffixes = (".kt", ".java") if not self.assets else None
        seen = source_mtimes(roots, suffixes)
        while alive():
            time.sleep(0.2)
            now = source_mtimes(roots, suffixes)
            if now == seen:
                continue
            saved = sorted(p for p in now if now[p] != seen.get(p))
            seen = now
            t0 = time.time()
            try:
                result = self.reload().describe(time.time() - t0).replace("\n", "; ")
            except ReloadError as e:
                result = str(e)
            log.write("%d save %s; %s\n" % (t0 * 1000, " ".join(os.path.relpath(p, REPO) for p in saved), result))


def source_mtimes(roots, suffixes):
    out = {}
    for top in roots:
        for root, _, files in os.walk(top):
            for f in files:
                if suffixes and not f.endswith(suffixes):
                    continue
                p = os.path.join(root, f)
                try:
                    out[p] = os.stat(p).st_mtime_ns
                except OSError:
                    pass
    return out


def start_watcher(pid_file, command, log_path):
    """A detached `command` (the client's own `_watch`), its pid in `pid_file`."""
    stop_watcher(pid_file)
    p = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=open(log_path, "a"),
                         start_new_session=True)
    pid_file.write_text(str(p.pid))
    return p.pid


def stop_watcher(pid_file):
    try:
        os.killpg(int(pid_file.read_text()), 15)
    except (OSError, ValueError):
        pass
    pid_file.unlink(missing_ok=True)


def watcher_pid(pid_file):
    try:
        pid = pid_file.read_text().strip()
    except OSError:
        return None
    return pid if Path("/proc", pid).exists() else None
