#!/usr/bin/env python3
"""SoulMod test client: Prism instance "soulmod-test" (group "SoulMod Test"; Minecraft 26.2, 26.3 or 26.4, Fabric, the
Soul jar from this checkout), started directly with Prism's libraries as the offline account SoulTester
in a headless gamescope on the desktop GPU, driven with xdotool. It only ever joins the local test
server 127.0.0.1:25590 (tools/testserver/s).

  c install [--mc V]   create/refresh the instance for Minecraft V (default 26.2; builds the Soul + dev bridge jars
                       of that version, downloads Fabric API + FLK). Every other command uses the installed version;
                       `--mc V` there only asserts it. The test server must run the same version (s --mc V up).
  c update             rebuild the Soul + dev bridge jars and replace them in the instance (client must be down)
  c up [--no-join] [--backend local] [--hot[=watch]] [--window]
                       launch, join 127.0.0.1:25590, wait until in the world (--no-join: title screen;
                       --backend local: talk to the local dev SkyBackend with a pre-issued test bearer;
                       --hot: UI hot reload, see below; --window: visible on the desktop, see below; both 26.2 only:
                       the test agent sends GLFW key and button codes)
  c down               quit the client
  c status             running? joined? test server port open? hot reload, window, frame size
  c size               the game frame in pixels (1708 x 960 headless; the window's current size with --window)
  c shot NAME          screenshot of the game frame -> tools/testclient/shots/NAME.png
  c click X Y          left click at frame pixels (see c size)
  c drag X1 Y1 X2 Y2   left button held from one point to the other in small steps (Move GUI, sliders)
  c rclick X Y         right click
  c mclick X Y         middle click
  c move X Y           move the mouse (hover tooltips)
  c cursor             print the pointer position (cursor warps, e.g. menu switches)
  c wheel X Y up|down [N]   mouse wheel over a point
  c key KEY...         xdotool key names (Escape, F3, e, shift+Tab, ...)
  c hold KEY SECS      hold a key down
  c type TEXT          type text into the focused field
  c run "/cmd"         a command as the player: open chat, type, Enter (no screen may be open)
  c reload [--reopen]  hot mode: compile, then swap the changed classes into the running game (--reopen: then
                       close the screen with Escape and repeat the last `c run`, e.g. for new fields)
  c log [N]            last N (default 40) lines of the client's latest.log

SOUL_TEST_JVM_ARGS adds JVM options to `c up`, e.g. SOUL_TEST_JVM_ARGS=-Dmixin.debug.verbose=true logs every
mixin Mixin applies (a Minecraft port's check that each retargeted hook still lands).

Hot reload (`c up --hot`, dev-only): the game runs on JetBrains Runtime 25 (downloaded once into
~/.cache/soulmod/jbr, sha512-checked) with -XX:+AllowEnhancedClassRedefinition and the agent
tools/testclient/agent/SoulTestAgent.java. Nothing changes in the game until `c reload`: it runs
./gradlew compileKotlin compileJava -q (on a compile error it prints the error, exits 1 and pushes
nothing), copies the classes that differ from what the game runs into cache/hotswap/live and has the
agent redefine them, structural changes (new methods, fields, lambdas, classes) included. Other
compiles in the checkout (another agent's build or test) never reach the game by themselves. Classes
the game loads later get the bytes of the last `c reload`, or the installed jar's before the first one
(c update first: the game starts from the jar). `--hot=watch` instead reloads after every save under
src/main. Logs: cache/hotswap/compile.log (watch mode), <game>/logs/testagent.log (redefinitions).

Visible window (`c up --window`, combinable with --hot): the same offline instance as a normal game window on
the desktop (resizable, tiled like any window; GUI scale Auto, Soul's UI scale picked for the monitor),
started as the systemd user unit soulmod-testclient so it never replaces the terminal that ran `c up`. Every
command above works the same and needs no focus, workspace or pointer: input goes through Minecraft's own
mouse/keyboard handlers and `c shot` reads the game's frame, both via the test agent
(tools/testclient/agent/SoulTestAgent.java, attached only by c up --window/--hot, and refusing input unless
the game is the offline SoulTester on 127.0.0.1:25590). The frame follows the window, so check `c size`
before clicking; the owner's own mouse inside the window still moves the same pointer. The window has sound
(master 50 %, music off) so sound features can be heard; headless stays silent on a null audio device.

Wrap a whole session in the lock so agents take turns:
  tools/testclient/lock testclient bash -c 'tools/testclient/c up && ...; tools/testclient/c down'
"""
import fcntl
import hashlib
import io
import json
import os
import re
import shutil
import socket
import struct
import subprocess
import sys
import time
import urllib.request
import uuid
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
PRISM = Path.home() / ".local/share/PrismLauncher"   # the user's Prism: instance, libraries, assets, Java
LIBS, META = PRISM / "libraries", PRISM / "meta"
JAVA = PRISM / "java/java-runtime-epsilon/bin/java"
INSTANCE_ID = "soulmod-test"
GROUP = "SoulMod Test"
INSTANCE = PRISM / "instances" / INSTANCE_ID
GAME = INSTANCE / "minecraft"
ACCOUNT = "SoulTester"
# the offline UUID a server in offline mode derives for this name
ACCOUNT_UUID = uuid.UUID(bytes=hashlib.md5(b"OfflinePlayer:" + ACCOUNT.encode()).digest(), version=3)
TOKEN = "0"   # offline dummy session token; wrap.sh refuses any other
HOST, PORT = "127.0.0.1", 25590
SERVER = "%s:%d" % (HOST, PORT)
# unreachable on purpose: SoulTester has no Mojang session, so backend auth can never succeed
BACKEND = "http://127.0.0.1:9"
# `c up --backend local`: the dev SkyBackend's compose project; its php container issues the test bearer
SKYBACKEND = Path(os.environ.get("SOUL_SKYBACKEND_DIR", Path.home() / "projects/SkyBackend"))
TEST_TOKEN_TTL = 30 * 86400
TEST_TOKEN = HERE / "cache/backend_token.json"
# dev access is per backend: the dev stack may revoke it, and offline mode could never unlock again
DEV_ACCESS = GAME / "config/soul/dev_access.json"
DEV_ACCESS_OFFLINE = HERE / "cache/dev_access.offline.json"
DEV_ACCESS_LOCAL = HERE / "cache/dev_access.local.json"
SOUL_CONFIG = GAME / "config/soul/config.json"
SOULKIT_CONFIG = GAME / "config/soulkit/config.json"   # SoulKit's settings: UI scale, fonts, chroma
# 2/3 of the user's 2560x1440 / GUI scale 3 / Soul scale 2 setup: same proportions in a smaller window, width even so GUI 2 divides it exactly (GUI 2, Soul 2*2/3)
# override per launch, e.g. 1.7787 = a 1080p monitor at Soul 2; "keep" leaves the stored scale alone (upgrade tests)
SOUL_UI_SCALE = os.environ.get("SOUL_TEST_UI_SCALE", "1.3333")
SOUL_UI_SCALE = None if SOUL_UI_SCALE == "keep" else float(SOUL_UI_SCALE)
W, H = 1708, 960
SHOTS = HERE / "shots"
CACHE = HERE / "cache"
DEFAULT_MC = "26.2"
OPTIONS_BASE = PRISM / "instances/26.2 mod testing/minecraft/options.txt"
# `c up --hot`: JetBrains Runtime (GPLv2 + Classpath Exception, like OpenJDK) can redefine classes structurally
JBR_BUILD = "jbrsdk-25.0.5.1-linux-x64-b635.102"
JBR_SHA512 = ("d7e61f7057d4d464a5a8f85c4c830cd7b66e54bbef6080deb0d0b17d817cc0d6"
              "5b0c8b3cf7c89406ad8d2f1be83738497e1535a92c0eeb6f0d203723604b53f6")
JBR_HOME = Path.home() / ".cache/soulmod/jbr" / JBR_BUILD
HOTSWAP = CACHE / "hotswap"
# Set by use_mc() from the installed instance (or `c install --mc`): Stonecutter builds one subproject per
# Minecraft version, and the loader, Fabric API and FLK pins are the build's own. MC names the subproject
# (versions/26.4), MC_GAME the game it pins (26.4-rc-1 before the release).
MC = MC_GAME = LOADER = BUILD = None
MODS = CLASS_DIRS = ()
LIVE = HOTSWAP / "live"   # the Soul classes the game runs: the jar's at launch, then each c reload's
WATCHER_PID = HOTSWAP / "watcher.pid"
LAST_RUN = HOTSWAP / "last_run"   # the last `c run` command, for c reload --reopen
AGENT = CACHE / "agent"    # tools/testclient/agent/SoulTestAgent.java, built here
CTL = AGENT / "ctl"        # req-<id> / res-<id> files between c and the agent in the game
WINDOW_WORKSPACE = "gaming"   # Hyprland workspace a --window client is moved to once it maps
UNIT = "soulmod-testclient"   # systemd user unit of a --window client (outside the caller's process tree)

WRAP = """#!/usr/bin/env bash
# Launch wrapper of the SoulMod test instance (tools/testclient): a headless gamescope, rendered on the GPU
# and silent, or a plain window with sound with c up --window.
set -euo pipefail

# Offline identity guard: start only with exactly one `--username %s` and one `--accessToken %s`
# in argv, as `c up` passes them. Prism's UI is the wrapper of this instance too, but hands the
# account to the game over stdin, so a launch from Prism (with a real Microsoft account) is refused.
refuse() { echo "wrap.sh: refused: $1; this instance only starts as the offline %s via tools/testclient/c up" >&2; exit 64; }
user= token= nuser=0 ntoken=0 prev=
for a in "$@"; do
    case $prev in
        --username) user=$a ;;
        --accessToken) token=$a ;;
    esac
    case $a in
        --username) nuser=$((nuser + 1)) ;;
        --accessToken) ntoken=$((ntoken + 1)) ;;
        --username=* | --accessToken=*) refuse "inline $a" ;;
    esac
    # joptsimple accepts unambiguous abbreviations (--userna X)
    if [ ${#a} -gt 2 ] && { [[ --username == "$a"* && $a != --username ]] || [[ --accessToken == "$a"* && $a != --accessToken ]]; }; then
        refuse "abbreviated $a"
    fi
    prev=$a
done
[ "$nuser" -eq 1 ] && [ "$ntoken" -eq 1 ] || refuse "need exactly one --username and one --accessToken in argv"
[ "$user" = %s ] && [ "$token" = %s ] || refuse "not the offline test identity"

export SOUL_BACKEND_URL=%s
# NVIDIA only: glvnd/Vulkan must never pick Mesa (llvmpipe under the headless Xwayland).
export __GLX_VENDOR_LIBRARY_NAME=nvidia
export __EGL_VENDOR_LIBRARY_FILENAMES=/usr/share/glvnd/egl_vendor.d/10_nvidia.json
export VK_DRIVER_FILES=/usr/share/vulkan/icd.d/nvidia_icd.json
if [ "${SOUL_TEST_WINDOW:-}" = 1 ]; then
    # c up --window: a plain, resizable game window on the desktop (started by systemd-run, outside the
    # caller's process tree); agent input and screenshots go through the in-game test agent, not X
    exec "$@"
fi
export ALSOFT_DRIVERS=null
unset WAYLAND_DISPLAY
exec gamescope --backend headless -W %d -H %d -- "$@"
""" % (ACCOUNT, TOKEN, ACCOUNT, ACCOUNT, TOKEN, BACKEND, W, H)


def refuse_hypixel(text):
    if re.search(r"hypixel\.(?:net|io)|mc\.hypixel", text, re.I) or re.match(r"/?(?:connect|server|transfer)\b", text.strip(), re.I):
        sys.exit("refused: the test client only talks to %s, never Hypixel or another server" % SERVER)


# ---------- Minecraft version ----------

def gradle_props(path):
    return dict(l.split("=", 1) for l in path.read_text().splitlines() if "=" in l and not l.lstrip().startswith("#"))


def installed_mc():
    """The Stonecutter version of the installed instance's Minecraft."""
    try:
        pack = json.loads((INSTANCE / "mmc-pack.json").read_text())
        game = next(c["version"] for c in pack["components"] if c["uid"] == "net.minecraft")
    except (OSError, ValueError, KeyError, StopIteration):
        return None
    return next((p.parent.name for p in (REPO / "versions").glob("*/gradle.properties")
                 if gradle_props(p).get("minecraft_version") == game), game)


def use_mc(mc):
    """Points every path and pin at Minecraft `mc`: versions/<mc>/build and the build's own gradle properties."""
    global MC, MC_GAME, LOADER, BUILD, MODS, CLASS_DIRS
    per_version = REPO / "versions" / mc / "gradle.properties"
    if not per_version.exists():
        sys.exit("no Minecraft %s build: %s missing (versions: %s)" % (mc, per_version, ", ".join(
            sorted(p.name for p in (REPO / "versions").iterdir() if (p / "gradle.properties").exists()))))
    shared, own = gradle_props(REPO / "gradle.properties"), gradle_props(per_version)
    MC, MC_GAME, LOADER = mc, own["minecraft_version"], own.get("loader_version", shared["loader_version"])
    MODS = (("fabric-api", own["fabric_api_version"]), ("fabric-language-kotlin", shared["fabric_kotlin_version"]))
    BUILD = REPO / "versions" / mc / "build"
    # SoulKit (soulkit/, nested in the Soul jar) builds per version too; its classes hot-reload like Soul's.
    kit = REPO / "soulkit" / "versions" / mc / "build"
    CLASS_DIRS = (BUILD / "classes/kotlin/main", BUILD / "classes/java/main", kit / "classes/kotlin/main", kit / "classes/java/main")


def lwjgl_version():
    """The LWJGL Prism pairs with this Minecraft (3.4.1 for 26.2, 3.4.3 for 26.3, 3.4.3-mojang for 26.4)."""
    return next(r["suggests"] for r in prism_meta("net.minecraft", MC_GAME)["requires"] if r["uid"] == "org.lwjgl3")


def fetch(url, sha1=None):
    req = urllib.request.Request(url, headers={"User-Agent": "soulmod-testclient"})
    data = urllib.request.urlopen(req, timeout=60).read()
    if sha1 and hashlib.sha1(data).hexdigest() != sha1:
        sys.exit("checksum mismatch for %s" % url)
    return data


def prism_meta(uid, version):
    """Prism's meta for a component version. One Prism has not fetched yet (a release candidate) comes from
    Prism's meta server, sha256-checked against its index, into this cache; Prism's own meta stays Prism's."""
    cached = CACHE / "meta" / uid / ("%s.json" % version)
    for path in (META / uid / ("%s.json" % version), cached):
        if path.exists():
            return json.loads(path.read_text())
    base = "https://meta.prismlauncher.org/v1/%s/" % uid
    sha256 = next((v["sha256"] for v in json.loads(fetch(base + "index.json"))["versions"] if v["version"] == version), None)
    if sha256 is None:
        sys.exit("Prism's meta has no %s %s" % (uid, version))
    data = fetch(base + "%s.json" % version)
    if hashlib.sha256(data).hexdigest() != sha256:
        sys.exit("checksum mismatch for %s %s" % (uid, version))
    cached.parent.mkdir(parents=True, exist_ok=True)
    cached.write_bytes(data)
    return json.loads(data)


def ensure_assets(index):
    """The asset index and its objects in Prism's shared, content-addressed store, fetched from Mojang
    (sha1-checked) where no Prism instance of this Minecraft has run yet."""
    path = PRISM / "assets/indexes" / ("%s.json" % index["id"])
    if not path.exists():
        path.write_bytes(fetch(index["url"], index["sha1"]))
    for obj in json.loads(path.read_text())["objects"].values():
        h = obj["hash"]
        dest = PRISM / "assets/objects" / h[:2] / h
        if not dest.exists():
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(fetch("https://resources.download.minecraft.net/%s/%s" % (h[:2], h), h))


# ---------- install ----------

def write_cfg(path, values):
    path.write_text("\n".join(["[General]"] + ["%s=%s" % kv for kv in values.items()]) + "\n")


def download(url, dest, sha512):
    if dest.exists() and hashlib.sha512(dest.read_bytes()).hexdigest() == sha512:
        return
    req = urllib.request.Request(url, headers={"User-Agent": "soulmod-testclient"})
    data = urllib.request.urlopen(req, timeout=60).read()
    if hashlib.sha512(data).hexdigest() != sha512:
        sys.exit("checksum mismatch for %s" % url)
    dest.write_bytes(data)


def modrinth_jar(project, version):
    req = urllib.request.Request("https://api.modrinth.com/v2/project/%s/version" % project,
                                 headers={"User-Agent": "soulmod-testclient"})
    for v in json.load(urllib.request.urlopen(req, timeout=60)):
        if v["version_number"] == version:
            f = next(f for f in v["files"] if f["primary"]) if any(f["primary"] for f in v["files"]) else v["files"][0]
            CACHE.mkdir(parents=True, exist_ok=True)
            dest = CACHE / f["filename"]
            download(f["url"], dest, f["hashes"]["sha512"])
            return dest
    sys.exit("%s %s not on Modrinth" % (project, version))


def soul_jar(build=True):
    """The Soul jar plus the dev-only bridge (tools/devbridge) and SoulKit gallery jars, which only this instance gets."""
    if build:
        subprocess.run(["./gradlew", ":%s:build" % MC, ":%s:devbridgeJar" % MC, ":soulkit:%s:galleryJar" % MC, "-q"],
                       cwd=REPO, check=True)
    # The jar names carry the build's version (the next beta.0.dev, not gradle.properties' last
    # release) plus +mc<minecraft>.
    ver = subprocess.run(["./gradlew", "-q", "soulVersion"], cwd=REPO, check=True, capture_output=True, text=True).stdout.strip().splitlines()[-1]
    ver = "%s+mc%s" % (ver, MC)
    galleries = sorted((REPO / "soulkit" / "versions" / MC / "build" / "gallery").glob("soulkit-gallery-*+mc%s.jar" % MC))
    jars = [BUILD / ("libs/soul-%s.jar" % ver), BUILD / ("devbridge/soul-devbridge-%s.jar" % ver)] + galleries[-1:]
    if not galleries:
        sys.exit("missing soulkit-gallery jar for %s" % MC)
    for jar in jars:
        if not jar.exists():
            sys.exit("missing %s" % jar)
    return jars


def install_soul(jars):
    mods = GAME / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    for old in [*mods.glob("soul-*.jar"), *mods.glob("soulkit-gallery-*.jar")]:
        old.unlink()
    for jar in jars:
        shutil.copy(jar, mods / jar.name)
        print("soul jar:", jar.name)


def nbt_servers():
    """servers.dat (uncompressed NBT) with only the test server; Quick Play looks the entry up."""
    def s(name):
        b = name.encode()
        return struct.pack(">H", len(b)) + b

    entry = (b"\x08" + s("name") + s("SoulMod Test Server") + b"\x08" + s("ip") + s(SERVER)
             + b"\x01" + s("acceptTextures") + b"\x01" + b"\x00")
    return b"\x0a" + s("") + b"\x09" + s("servers") + b"\x0a" + struct.pack(">i", 1) + entry + b"\x00"


def sound_options(audible):
    """All categories off for the headless client; in the window everything but music, at half master volume."""
    volume = {"master": "0.5", "music": "0.0"} if audible else {}
    return {"soundCategory_%s" % c: volume.get(c, "1.0" if audible else "0.0") for c in (
        "master", "music", "record", "weather", "block", "hostile", "neutral", "player", "ambient", "voice", "ui")}


def set_options(values):
    opts = GAME / "options.txt"
    cur = dict(l.split(":", 1) for l in opts.read_text().splitlines() if ":" in l) if opts.exists() else {}
    cur.update(values)
    opts.write_text("".join("%s:%s\n" % kv for kv in cur.items()))


def add_group():
    path = PRISM / "instances/instgroups.json"
    data = json.loads(path.read_text())
    group = data.setdefault("groups", {}).setdefault(GROUP, {"hidden": False, "instances": []})
    if INSTANCE_ID in group["instances"]:
        return
    shutil.copy(path, path.with_name("instgroups.json.bak-soulmod-test-%d" % time.time()))
    group["instances"].append(INSTANCE_ID)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, indent=2) + "\n")
    tmp.replace(path)


def maven_path(name):
    g, a, v, *rest = name.split("@")[0].split(":")
    return "%s/%s/%s/%s-%s%s.jar" % (g.replace(".", "/"), a, v, a, v, "-" + rest[0] if rest else "")


def linux_allowed(lib):
    rules = lib.get("rules")
    if not rules:
        return True
    ok = False
    for r in rules:
        if "os" not in r or r["os"].get("name") == "linux":
            ok = r["action"] == "allow"
    return ok


def launch_files():
    """Classpath and asset index from Prism's meta for the same components as mmc-pack.json.
    Prism itself cannot launch an offline account without a Microsoft account that owns Minecraft in
    the same launcher, so the game is started directly; missing libraries are fetched (sha1-checked)."""
    comps = (("org.lwjgl3", lwjgl_version()), ("net.minecraft", MC_GAME), ("net.fabricmc.intermediary", MC_GAME),
             ("net.fabricmc.fabric-loader", LOADER))
    cp, asset_index = {}, None
    for uid, ver in comps:
        meta = prism_meta(uid, ver)
        asset_index = meta.get("assetIndex", asset_index)
        libs = [l for l in meta.get("libraries", []) if linux_allowed(l)]
        if "mainJar" in meta:
            libs.append(meta["mainJar"])
        for lib in libs:
            rel = maven_path(lib["name"])
            path = LIBS / rel
            if not path.exists():
                art = lib.get("downloads", {}).get("artifact", {})
                url = art.get("url") or lib.get("url", "https://libraries.minecraft.net/").rstrip("/") + "/" + rel
                data = fetch(url, art.get("sha1"))
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(data)
            parts = lib["name"].split(":")
            key = (parts[0], parts[1], parts[3] if len(parts) > 3 else "")
            cp.pop(key, None)   # a later component wins (Fabric's ASM over Minecraft's)
            cp[key] = str(path)
    ensure_assets(asset_index)
    return list(cp.values()), asset_index["id"]


def cmd_install(_):
    if java_pid():
        sys.exit("client is running: c down first")
    jars = soul_jar()
    GAME.mkdir(parents=True, exist_ok=True)
    pack = {"formatVersion": 1, "components": [
        {"uid": "org.lwjgl3", "version": lwjgl_version(), "dependencyOnly": True},
        {"uid": "net.minecraft", "version": MC_GAME, "important": True},
        {"uid": "net.fabricmc.intermediary", "version": MC_GAME, "dependencyOnly": True},
        {"uid": "net.fabricmc.fabric-loader", "version": LOADER}]}
    (INSTANCE / "mmc-pack.json").write_text(json.dumps(pack, indent=4))
    (INSTANCE / "wrap.sh").write_text(WRAP)
    os.chmod(INSTANCE / "wrap.sh", 0o755)
    # Prism runs the game through wrap.sh as well, whose identity guard refuses any launch from Prism's UI
    write_cfg(INSTANCE / "instance.cfg", {
        "ConfigVersion": "1.3", "InstanceType": "OneSix", "name": "SoulMod Test",
        "iconKey": "default", "AutomaticJava": "true",
        "OverrideJavaLocation": "true", "JavaPath": str(JAVA),
        "OverrideMemory": "true", "MinMemAlloc": "1024", "MaxMemAlloc": "4096",
        "OverrideJavaArgs": "true", "JvmArgs": "-Dsoul.backendUrl=%s -Dsoul.testclient=true" % BACKEND,
        "OverrideCommands": "true", "WrapperCommand": str(INSTANCE / "wrap.sh"),
        "OverrideWindow": "true", "LaunchMaximized": "false",
        "MinecraftWinWidth": str(W), "MinecraftWinHeight": str(H),
    })
    mods = GAME / "mods"
    mods.mkdir(exist_ok=True)
    keep = set()
    for project, version in MODS:
        src = modrinth_jar(project, version)
        shutil.copy(src, mods / src.name)
        keep.add(src.name)
        print("mod:", src.name)
    for old in mods.glob("*.jar"):
        if old.name not in keep and not old.name.startswith("soul-"):
            old.unlink()
    install_soul(jars)
    opts = GAME / "options.txt"
    if not opts.exists() and OPTIONS_BASE.exists():
        shutil.copy(OPTIONS_BASE, opts)   # options.txt without `version` is read as an old format and dropped
    elif not opts.exists():
        opts.write_text("version:4903\n")
    set_options({**sound_options(False), "guiScale": "2", "fullscreen": "false", "narrator": "0", "narratorHotkey": "false",
                 "pauseOnLostFocus": "false", "onboardAccessibility": "false", "tutorialStep": "none",
                 "skipMultiplayerWarning": "true", "joinedFirstServer": "true", "musicToast": '"never"',
                 "chatVisibility": "0", "chatOpacity": "1.0", "renderDistance": "8", "maxFps": "60",
                 "lang": "en_us", "key_key.screenshot": "key.keyboard.f2", "key_key.command": "key.keyboard.slash",
                 # typed text that misses the chat box must not open screens
                 "key_key.socialInteractions": "key.keyboard.unknown",
                 "key_key.advancements": "key.keyboard.unknown"})
    (GAME / "servers.dat").write_bytes(nbt_servers())
    add_group()
    launch_files()
    print("instance ready:", INSTANCE)


def cmd_update(_):
    if java_pid():
        sys.exit("client is running: c down first")
    if not GAME.exists():
        sys.exit("no instance: c install first")
    install_soul(soul_jar())


# ---------- runtime ----------

def java_pid():
    out = subprocess.run(["pgrep", "-f", "instances/%s" % INSTANCE_ID], capture_output=True, text=True).stdout.split()
    for pid in map(int, out):
        try:
            if Path("/proc/%d/comm" % pid).read_text().strip() == "java":
                return pid
        except OSError:
            pass
    return None


def java_env(pid):
    return Path("/proc/%d/environ" % pid).read_bytes().split(b"\0")


def window_running():
    pid = java_pid()
    return pid is not None and b"SOUL_TEST_WINDOW=1" in java_env(pid)


def display():
    pid = java_pid()
    if not pid:
        sys.exit("client not running (c up)")
    return next(e.split(b"=", 1)[1].decode() for e in java_env(pid) if e.startswith(b"DISPLAY="))


def xdo(*args):
    subprocess.run(["xdotool", *args], env=dict(os.environ, DISPLAY=display()), check=True)


def server_up():
    try:
        with socket.create_connection((HOST, PORT), timeout=1):
            return True
    except OSError:
        return False


def log_text(since=0.0):
    log = GAME / "logs/latest.log"
    try:
        if log.stat().st_mtime < since:
            return None
        return log.read_text(errors="replace")
    except OSError:
        return None


def joined(text):
    i = text.find("Connecting to %s, %d" % (HOST, PORT))
    return i >= 0 and ("joined the game" in text[i:] or "[CHAT]" in text[i:])


# ---------- local backend ----------

def compose(*args):
    if not (SKYBACKEND / "compose.yaml").exists():
        sys.exit("no SkyBackend checkout at %s (set SOUL_SKYBACKEND_DIR)" % SKYBACKEND)
    r = subprocess.run(["docker", "compose", "--project-directory", str(SKYBACKEND), *args], capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("docker compose %s failed (is the dev stack up? `docker compose up -d` in %s):\n%s"
                 % (" ".join(args[:2]), SKYBACKEND, (r.stderr or r.stdout).strip()))
    return r.stdout.strip()


def local_backend_url():
    port = compose("port", "nginx", "80").splitlines()[0].rsplit(":", 1)[1]
    return "http://127.0.0.1:%s" % port


def token_valid(url, token):
    req = urllib.request.Request(url + "/dev/access", headers={"Authorization": token, "X-Intent": "testclient-token-check"})
    try:
        return urllib.request.urlopen(req, timeout=5).status == 200
    except urllib.error.HTTPError as e:
        if e.code == 401:
            return False
        sys.exit("dev backend %s answered HTTP %d to the token check" % (url, e.code))
    except OSError as e:
        sys.exit("dev backend %s unreachable: %s" % (url, e))


def test_token(url):
    """Reuses the cached bearer while the dev stack accepts it, so a fresh one is minted only when
    needed (the backend keeps at most 5 live tokens per player)."""
    try:
        cached = json.loads(TEST_TOKEN.read_text())
        if cached["url"] == url and token_valid(url, cached["token"]):
            return cached["token"]
    except (OSError, ValueError, KeyError):
        pass
    token = compose("exec", "-T", "php", "php", "bin/console", "app:issue-token", ACCOUNT_UUID.hex, ACCOUNT,
                    "--ttl", str(TEST_TOKEN_TTL), "--raw").splitlines()[-1].strip()
    if not token_valid(url, token):
        sys.exit("the freshly issued test bearer is rejected by %s" % url)
    TEST_TOKEN.parent.mkdir(parents=True, exist_ok=True)
    TEST_TOKEN.write_text(json.dumps({"url": url, "token": token}))
    print("issued a test bearer for %s on the dev stack (valid %d days)" % (ACCOUNT, TEST_TOKEN_TTL // 86400))
    return token


def set_soul_scale(scale):
    """Pins the UI scale in SoulKit's settings (None: unset, so SoulKit picks it for the monitor on start, as on a
    player's first launch). A missing file is created holding only the scale; SoulKit fills in the rest."""
    try:
        conf = json.loads(SOULKIT_CONFIG.read_text())
    except OSError:
        conf = None
    except ValueError:
        return
    if conf is None:
        if scale is None:
            return
        conf = {"version": 1}
    if conf.get("uiScale") != scale or not SOULKIT_CONFIG.exists():
        conf["uiScale"] = scale
        SOULKIT_CONFIG.parent.mkdir(parents=True, exist_ok=True)
        SOULKIT_CONFIG.write_text(json.dumps(conf, indent=2))


def swap_dev_access(local):
    """Keeps config/soul/dev_access.json per backend mode (client must be down): the dev stack can
    revoke developer access, and offline mode has no backend to unlock against again."""
    stashed = DEV_ACCESS_OFFLINE.exists()
    if local == stashed:
        return
    leave, enter = (DEV_ACCESS_OFFLINE, DEV_ACCESS_LOCAL) if local else (DEV_ACCESS_LOCAL, DEV_ACCESS_OFFLINE)
    leave.parent.mkdir(parents=True, exist_ok=True)
    leave.write_text(DEV_ACCESS.read_text() if DEV_ACCESS.exists() else "")
    if enter.exists() and enter.read_text():
        DEV_ACCESS.parent.mkdir(parents=True, exist_ok=True)
        DEV_ACCESS.write_text(enter.read_text())
    else:
        DEV_ACCESS.unlink(missing_ok=True)
    if not local:
        DEV_ACCESS_OFFLINE.unlink()


def running_backend():
    pid = java_pid()
    if not pid:
        return None
    args = Path("/proc/%d/cmdline" % pid).read_bytes().split(b"\0")
    url = next((a.split(b"=", 1)[1].decode() for a in args if a.startswith(b"-Dsoul.backendUrl=")), BACKEND)
    return None if url == BACKEND else url


# ---------- hot reload (c up --hot) ----------

def jbr_java():
    """JetBrains Runtime 25 in ~/.cache/soulmod/jbr (outside the repo), fetched once and sha512-checked."""
    java = JBR_HOME / "bin/java"
    if not java.exists():
        url = "https://cache-redirector.jetbrains.com/intellij-jbr/%s.tar.gz" % JBR_BUILD
        print("downloading", url)
        data = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "soulmod-testclient"}),
                                      timeout=600).read()
        if hashlib.sha512(data).hexdigest() != JBR_SHA512:
            sys.exit("checksum mismatch for %s" % url)
        JBR_HOME.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["tar", "xz", "-C", str(JBR_HOME.parent)], input=data, check=True)
    return java


def test_agent():
    """Builds tools/testclient/agent/SoulTestAgent.java into cache/agent/soul-test-agent.jar when it changed
    (with the JDK 25 every build here needs) and empties the request directory."""
    src, jar = HERE / "agent/SoulTestAgent.java", AGENT / "soul-test-agent.jar"
    shutil.rmtree(CTL, ignore_errors=True)
    CTL.mkdir(parents=True)
    if jar.exists() and jar.stat().st_mtime >= src.stat().st_mtime:
        return jar
    jdk = Path(os.environ.get("JAVA25_HOME", "/usr/lib/jvm/java-25-openjdk"))
    classes = AGENT / "classes"
    shutil.rmtree(classes, ignore_errors=True)
    subprocess.run([str(jdk / "bin/javac"), "--release", "25", "-d", str(classes), str(src)], check=True)
    manifest = AGENT / "MANIFEST.MF"
    manifest.write_text("Premain-Class: SoulTestAgent\nCan-Redefine-Classes: true\n")
    subprocess.run([str(jdk / "bin/jar"), "cfm", str(jar), str(manifest), "-C", str(classes), "."], check=True)
    return jar


class AgentError(Exception):
    pass


def agent_request(verb, *args, timeout=20):
    """One request to the agent in the game; returns its result lines or raises AgentError."""
    rid = "%d-%d" % (time.time_ns(), os.getpid())
    tmp = CTL / ("req-%s.tmp" % rid)
    tmp.write_text("\n".join([rid, verb, *map(str, args)]) + "\n")
    tmp.replace(CTL / ("req-" + rid))
    response = CTL / ("res-" + rid)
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
    (CTL / ("req-" + rid)).unlink(missing_ok=True)
    raise AgentError("the game-side agent did not answer within %d s" % timeout)


def hot_class(rel):
    """Soul and SoulKit classes the reload handles; mixins stay as launched (Mixin applies them once, at target load)."""
    return (rel.startswith("com/soulreturns/") and rel.endswith(".class")
            and not rel.startswith(("com/soulreturns/mixin/", "com/soulreturns/soulkit/mixin/")))


def seed_live():
    """cache/hotswap/live = the installed jar's Soul classes and its nested SoulKit's, what the game runs at launch."""
    jars = [j for j in (GAME / "mods").glob("soul-*.jar") if not j.name.startswith("soul-devbridge")]
    if len(jars) != 1:
        sys.exit("expected one Soul jar in %s: c update first" % (GAME / "mods"))
    shutil.rmtree(LIVE, ignore_errors=True)
    LAST_RUN.unlink(missing_ok=True)
    with zipfile.ZipFile(jars[0]) as z:
        z.extractall(LIVE, [n for n in z.namelist() if hot_class(n)])
        for nested in (n for n in z.namelist() if n.startswith("META-INF/jars/soulkit-") and n.endswith(".jar")):
            with zipfile.ZipFile(io.BytesIO(z.read(nested))) as kit:
                kit.extractall(LIVE, [n for n in kit.namelist() if hot_class(n)])


class ReloadError(Exception):
    pass


def reload_classes():
    """Compiles, copies the classes that differ from what the game runs into LIVE and has the game-side agent
    redefine them. Returns (redefined, changed); raises ReloadError with the game left as it was."""
    with open(HOTSWAP / "reload.lock", "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)   # c reload and the watch loop never overlap
        r = subprocess.run(["./gradlew", ":%s:compileKotlin" % MC, ":%s:compileJava" % MC, "-q"], cwd=REPO, capture_output=True, text=True)
        if r.returncode:
            raise ReloadError("compile failed, nothing reloaded:\n" + (r.stdout + r.stderr).strip())
        changed, undo = [], {}
        for d in CLASS_DIRS:
            for root, _, files in os.walk(d):
                for f in files:
                    src = Path(root, f)
                    rel = src.relative_to(d).as_posix()
                    if not hot_class(rel):
                        continue
                    new, dest = src.read_bytes(), LIVE / rel
                    old = dest.read_bytes() if dest.exists() else None
                    if new != old:
                        undo[dest] = old
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        dest.write_bytes(new)
                        changed.append(rel[:-len(".class")])
        if not changed:
            return 0, 0
        try:
            return int(agent_request("reload", *changed)[0]), len(changed)
        except AgentError as e:
            for dest, old in undo.items():   # later class loads keep the previous bytes too
                if old is None:
                    dest.unlink(missing_ok=True)
                else:
                    dest.write_bytes(old)
            raise ReloadError("redefinition failed: %s; the game keeps the previous classes" % e)


def jvm_args_have(text):
    pid = java_pid()
    return pid is not None and text.encode() in Path("/proc/%d/cmdline" % pid).read_bytes()


def hot_running():
    return jvm_args_have("AllowEnhancedClassRedefinition")


def cmd_reload(args):
    if not hot_running():
        sys.exit("no hot client running: c up --hot")
    t0 = time.time()
    try:
        redefined, changed = reload_classes()
    except ReloadError as e:
        sys.exit(str(e))
    print("reloaded %d classes in %.1f s" % (redefined, time.time() - t0) +
          (" (%d class files changed; the rest load when first used)" % changed if changed > redefined else
           "" if changed else " (nothing changed)"))
    if "--reopen" in args:
        if not LAST_RUN.exists():
            sys.exit("--reopen: no `c run` since c up")
        key("Escape")
        time.sleep(0.5)
        run_command(LAST_RUN.read_text())
        print("reopened: /" + LAST_RUN.read_text())


def source_mtimes():
    out = {}
    for root, _, files in os.walk(REPO / "src/main"):
        for f in files:
            if f.endswith((".kt", ".java")):
                p = os.path.join(root, f)
                try:
                    out[p] = os.stat(p).st_mtime_ns
                except OSError:
                    pass
    return out


def cmd_watch(_):
    """Background loop of `c up --hot=watch`: reloads after every save under src/main."""
    log = open(HOTSWAP / "compile.log", "a", buffering=1)
    seen = source_mtimes()
    started = False
    while True:
        time.sleep(0.2)
        alive = java_pid() is not None
        if started and not alive:
            return   # the game is gone (c down, crash)
        started |= alive
        now = source_mtimes()
        if now == seen:
            continue
        saved = sorted(p for p in now if now[p] != seen.get(p))
        seen = now
        t0 = time.time()
        try:
            redefined, changed = reload_classes()
            result = "reloaded %d classes (%d changed)" % (redefined, changed)
        except ReloadError as e:
            result = str(e)
        log.write("%d save %s; %s in %.1f s\n" % (t0 * 1000, " ".join(os.path.relpath(p, REPO) for p in saved),
                                                 result, time.time() - t0))


def stop_watcher():
    try:
        os.killpg(int(WATCHER_PID.read_text()), 15)
    except (OSError, ValueError):
        pass
    WATCHER_PID.unlink(missing_ok=True)


def start_watcher():
    stop_watcher()
    p = subprocess.Popen([sys.executable, str(HERE / "client.py"), "_watch"], stdin=subprocess.DEVNULL,
                         stdout=subprocess.DEVNULL, stderr=open(HOTSWAP / "compile.log", "a"), start_new_session=True)
    WATCHER_PID.write_text(str(p.pid))


def hypr(what):
    """`hyprctl -j <what>` as JSON, or None without Hyprland."""
    try:
        r = subprocess.run(["hyprctl", "-j", what], capture_output=True, text=True, timeout=5)
        return json.loads(r.stdout) if r.returncode == 0 else None
    except (OSError, ValueError, subprocess.TimeoutExpired):
        return None


def focus_window(address):
    """Hyprland focus dispatch: the Lua config syntax first, then the classic one."""
    for d in ('hl.dsp.focus({ window = "address:%s" })' % address, "focuswindow address:%s" % address):
        r = subprocess.run(["hyprctl", "dispatch", d], capture_output=True, text=True)
        if r.stdout.strip() == "ok":
            return


def launch(join, local, hot=None, window=False):
    """hot: None, "reload" (c reload only) or "watch" (reload after every save)."""
    if join and not server_up():
        sys.exit("test server not reachable on %s: start it with tools/testserver/s up" % SERVER)
    if not GAME.exists():
        sys.exit("no instance: c install first")
    backend, extra = BACKEND, []
    if local:
        backend = local_backend_url()
        if re.search(r"soulreturns\.com", backend, re.I):
            sys.exit("refused: the test bearer only ever goes to the local dev stack")
        extra = ["-Dsoul.testBearerToken=%s" % test_token(backend)]
    if window and not os.environ.get("WAYLAND_DISPLAY"):
        sys.exit("--window needs the desktop session (WAYLAND_DISPLAY is not set)")
    if (INSTANCE / "wrap.sh").read_text() != WRAP:   # instances installed before the wrapper changed
        (INSTANCE / "wrap.sh").write_text(WRAP)
    swap_dev_access(local)
    # headless: a fixed 1708x960 frame at GUI 2 and Soul 2/3 of the owner's setup; window: whatever size the
    # desktop gives it, GUI scale Auto and Soul's own first-start pick for the monitor, like a player's game
    set_options({**sound_options(window), "guiScale": "0" if window else "2"})
    if window:
        set_soul_scale(None)
    elif SOUL_UI_SCALE is not None:
        set_soul_scale(SOUL_UI_SCALE)
    cp, asset_index = launch_files()
    t0 = time.time()
    java, jvm_extra = JAVA, []
    stop_watcher()
    if hot or window:
        live = ""
        if hot:
            java = jbr_java()
            HOTSWAP.mkdir(parents=True, exist_ok=True)
            seed_live()
            jvm_extra = ["-XX:+AllowEnhancedClassRedefinition"]
            live = ":%s" % LIVE
        jvm_extra.append("-javaagent:%s=%s%s" % (test_agent(), CTL, live))
        if hot == "watch":
            start_watcher()
    # authlib's Mojang hosts go to the dead port; Realms still contacts Mojang with the dummy token "0"
    hosts = ["-Dminecraft.api.%s.host=%s" % (h, BACKEND) for h in ("auth", "account", "session", "services", "profiles")]
    args = [str(INSTANCE / "wrap.sh"), str(java), "-Xms1024m", "-Xmx4096m", *jvm_extra, "-Dsoul.backendUrl=%s" % backend,
            "-Dsoul.testclient=true", *extra, *os.environ.get("SOUL_TEST_JVM_ARGS", "").split(), *hosts,
            "-cp", ":".join(cp), "net.fabricmc.loader.impl.launch.knot.KnotClient",
            "--username", ACCOUNT, "--uuid", ACCOUNT_UUID.hex, "--accessToken", TOKEN, "--userType", "legacy",
            "--version", MC_GAME, "--versionType", "release", "--gameDir", str(GAME),
            "--assetsDir", str(PRISM / "assets"), "--assetIndex", asset_index,
            "--width", str(W), "--height", str(H)]
    if join:
        args += ["--quickPlayMultiplayer", SERVER]
    (GAME / "logs").mkdir(exist_ok=True)
    if window:
        # its own user unit, outside the caller's process tree: Hyprland would otherwise swallow the terminal
        # that ran `c up` and put the game in its place
        subprocess.run(["systemctl", "--user", "stop", UNIT], capture_output=True)
        # Opens straight on the owner's game workspace: a runtime Hyprland rule (gone with the next config
        # reload; his own Minecraft rule matches the empty Wayland class, this game runs under XWayland).
        # The move after mapping below stays as the fallback.
        subprocess.run(["hyprctl", "eval", 'hl.window_rule({ match = { class = "^Minecraft\\\\* %s$" }, '
                        'workspace = "name:%s silent" })' % (MC.replace(".", "\\\\."), WINDOW_WORKSPACE)], capture_output=True)
        env = {k: os.environ[k] for k in ("DISPLAY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "XDG_SESSION_TYPE",
                                          "XAUTHORITY", "HOME", "PATH", "LANG") if k in os.environ}
        env["SOUL_TEST_WINDOW"] = "1"
        subprocess.run(["systemd-run", "--user", "--collect", "--quiet", "--property=Type=exec", "--unit=" + UNIT,
                        "--working-directory=%s" % GAME,
                        "--property=StandardOutput=truncate:%s" % (GAME / "logs/stdout.log"),
                        "--property=StandardError=inherit",
                        *("--setenv=%s=%s" % kv for kv in env.items()), *args], check=True)
    else:
        with open(GAME / "logs/stdout.log", "wb") as out:
            subprocess.Popen(args, cwd=GAME, stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                             start_new_session=True)
    # Hyprland focuses a newly mapped window: for 3 s after the game maps, whenever it is the focused window,
    # hand focus back to the window that had it before `c up` (a focus change elsewhere is left alone).
    previous = window and (hypr("activewindow") or {}).get("address")
    mapped_at = None
    while time.time() - t0 < 240:
        if time.time() - t0 > 15 and not java_pid():
            sys.exit("game exited during startup:\n%s" % "\n".join(
                (GAME / "logs/stdout.log").read_text(errors="replace").splitlines()[-25:]))
        time.sleep(0.5)
        if previous:
            pid = java_pid()
            mine = next((c for c in hypr("clients") or [] if c.get("pid") == pid), None)
            if mapped_at is None and mine:
                mapped_at = time.time()
                # the owner's game workspace, not whichever one he is working on
                subprocess.run(["hyprctl", "dispatch", 'hl.dsp.window.move({ workspace = "name:%s", window = "address:%s", '
                                'follow = false })' % (WINDOW_WORKSPACE, mine["address"])], capture_output=True)
            if mapped_at is not None:
                if (hypr("activewindow") or {}).get("pid") == pid:
                    focus_window(previous)
                if time.time() - mapped_at > 3:
                    previous = None
        text = log_text(t0)
        if text is None:
            continue
        if join:
            if joined(text):
                time.sleep(1)
                return
            if re.search(r"Couldn't connect|Disconnected|Connection refused|lost connection", text[text.find("Connecting to"):] if "Connecting to" in text else ""):
                sys.exit("client could not join %s:\n%s" % (SERVER, "\n".join(text.splitlines()[-15:])))
        elif "Sound engine started" in text or "Created: " in text and "minecraft:textures/atlas" in text:
            time.sleep(4)   # title screen fades in
            return
    sys.exit("client did not %s within 240 s (see %s)" % ("join" if join else "start", GAME / "logs/latest.log"))


def stop():
    pid = java_pid()
    if pid:
        subprocess.run(["kill", str(pid)])
        while java_pid():
            time.sleep(0.2)
    stop_watcher()
    subprocess.run(["systemctl", "--user", "stop", UNIT], capture_output=True)
    swap_dev_access(False)


def cmd_up(args):
    join, local, hot, window, rest = True, False, None, False, list(args)
    while rest:
        a = rest.pop(0)
        if a == "--no-join":
            join = False
        elif a in ("--hot", "--hot=watch"):
            hot = "watch" if a == "--hot=watch" else "reload"
        elif a == "--window":
            window = True
        elif a == "--backend" and rest and rest[0] in ("local", "off"):
            local = rest.pop(0) == "local"
        else:
            refuse_hypixel(a)
            sys.exit("unknown argument %s (the server is always %s; --backend local|off, --hot[=watch], --window)" % (a, SERVER))
    if (hot or window) and MC != DEFAULT_MC:
        sys.exit("--hot and --window drive the game through the test agent, which sends GLFW codes: %s only "
                 "(this instance runs %s)" % (DEFAULT_MC, MC))
    if java_pid():
        if join and not joined(log_text() or ""):
            sys.exit("client is running but not joined to %s: c down first" % SERVER)
        if (running_backend() is not None) != local:
            sys.exit("client is running with backend %s: c down first" % (running_backend() or "off"))
        if bool(hot) != hot_running():
            sys.exit("client is running %s hot reload: c down first" % ("with" if hot_running() else "without"))
        print("client already running")
        return
    launch(join, local, hot, window)
    print("client up" + (", joined %s" % SERVER if join else " (title screen)") +
          (", backend %s" % running_backend() if local else "") +
          (", hot reload on (%s)" % ("after every save" if hot == "watch" else "c reload") if hot else "") +
          (", window on the desktop" if window else ""))


def cmd_status(_):
    pid = java_pid()
    text = log_text() or ""
    print("client:", "running (pid %d)" % pid if pid else "down")
    if pid:
        print("joined:", "yes" if joined(text) else "no")
        print("backend:", running_backend() or "off (dead port)")
    print("test server %s:" % SERVER, "up" if server_up() else "down")
    watcher = WATCHER_PID.read_text() if WATCHER_PID.exists() else None
    if watcher and not Path("/proc/%s" % watcher).exists():
        watcher = None
    print("hot reload:", "off" if not (pid and hot_running()) else
          "on, after every save (watcher pid %s)" % watcher if watcher else "on, c reload")
    if pid:
        print("window:", "on the desktop (unit %s)" % UNIT if in_window() else "headless")
        print("frame: %s (c shot and click coordinates are frame pixels)" % " x ".join(frame_size()))


# ---------- input: xdotool into the headless gamescope, or the in-game agent for --window ----------

_window = None


def in_window():
    global _window
    if _window is None:
        _window = window_running()
    return _window


def agent(verb, *args):
    try:
        return agent_request(verb, *args, timeout=15)
    except AgentError as e:
        sys.exit("%s: %s" % (verb, e))


def frame_size():
    return agent("size")[0].split() if in_window() else [str(W), str(H)]


# xdotool key names -> GLFW key codes (the --window path)
GLFW_KEYS = {"space": 32, "apostrophe": 39, "comma": 44, "minus": 45, "period": 46, "slash": 47, "semicolon": 59,
             "equal": 61, "bracketleft": 91, "backslash": 92, "bracketright": 93, "grave": 96,
             "Escape": 256, "Return": 257, "KP_Enter": 335, "Tab": 258, "BackSpace": 259, "Insert": 260,
             "Delete": 261, "Right": 262, "Left": 263, "Down": 264, "Up": 265, "Prior": 266, "Page_Up": 266,
             "Next": 267, "Page_Down": 267, "Home": 268, "End": 269,
             "shift": 340, "Shift_L": 340, "ctrl": 341, "Control_L": 341, "alt": 342, "Alt_L": 342,
             "super": 343, "Super_L": 343, "Shift_R": 344, "Control_R": 345, "Alt_R": 346}
GLFW_KEYS.update({"F%d" % n: 289 + n for n in range(1, 13)})
GLFW_KEYS.update({c: ord(c.upper()) for c in "abcdefghijklmnopqrstuvwxyz0123456789"})
MOD_BITS = {340: 1, 344: 1, 341: 2, 345: 2, 342: 4, 346: 4, 343: 8}
PRINTABLE = {"space": " ", "apostrophe": "'", "comma": ",", "minus": "-", "period": ".", "slash": "/",
             "semicolon": ";", "equal": "=", "bracketleft": "[", "backslash": "\\", "bracketright": "]", "grave": "`"}


def glfw_key(name):
    code = GLFW_KEYS.get(name, GLFW_KEYS.get(name.lower()) if len(name) == 1 else None)
    if code is None:
        sys.exit("key %s: not mapped for the --window client (tools/testclient/client.py GLFW_KEYS)" % name)
    return code


def key(combo, chars=True):
    """One xdotool-style key or combo (shift+Tab, ctrl+a). In the window, a printable key without ctrl/alt also
    types its character, as a real key press does."""
    if not in_window():
        xdo("key", combo)
        return
    *mods, main = combo.split("+")
    codes = [glfw_key(m) for m in mods]
    bits = sum(MOD_BITS.get(c, 0) for c in codes)
    for c in codes:
        agent("key", c, 1, bits)
    agent("key", glfw_key(main), 1, bits)
    agent("key", glfw_key(main), 0, bits)
    for c in reversed(codes):
        agent("key", c, 0, bits)
    char = main if len(main) == 1 else PRINTABLE.get(main)
    if chars and char and not bits & 6:
        agent("char", ord(char.upper() if bits & 1 else char))


def type_text(text, delay):
    if not in_window():
        xdo("type", "--delay", str(delay), text)
        return
    for ch in text:
        agent("char", ord(ch))


def move(x, y):
    if in_window():
        agent("move", x, y)
    else:
        xdo("mousemove", x, y)


def click(button, x, y):
    """button: 1 left, 2 middle, 3 right (xdotool numbers)."""
    move(x, y)
    if in_window():
        b = {"1": 0, "3": 1, "2": 2}[button]
        time.sleep(0.05)
        agent("button", b, 1, 0)
        time.sleep(0.08)
        agent("button", b, 0, 0)
        return
    time.sleep(0.15)
    xdo("mousedown", button)
    time.sleep(0.08)
    xdo("mouseup", button)


def drag(x0, y0, x1, y1):
    x0, y0, x1, y1 = (int(v) for v in (x0, y0, x1, y1))
    window = in_window()
    move(str(x0), str(y0))
    time.sleep(0.1 if window else 1.0)   # the first pointer move reaches the headless game late (see wheel)
    agent("button", 0, 1, 0) if window else xdo("mousedown", "1")
    for i in range(1, 13):
        time.sleep(0.03)
        move(str(x0 + (x1 - x0) * i // 12), str(y0 + (y1 - y0) * i // 12))
    time.sleep(0.1)
    agent("button", 0, 0, 0) if window else xdo("mouseup", "1")


def wheel(x, y, direction, n):
    move(x, y)
    time.sleep(0.1 if in_window() else 1.0)   # gamescope delivers the pointer move late: the first step is lost otherwise
    for _ in range(n):
        if in_window():
            agent("scroll", 1 if direction == "up" else -1)
        else:
            xdo("click", "4" if direction == "up" else "5")
        time.sleep(0.25)


def hold(name, secs):
    if not in_window():
        xdo("keydown", name)
        time.sleep(secs)
        xdo("keyup", name)
        return
    agent("key", glfw_key(name), 1, 0)
    time.sleep(secs)
    agent("key", glfw_key(name), 0, 0)


def cursor():
    if in_window():
        x, y = agent("cursor")[0].split()
        print("x:%s y:%s (frame pixels)" % (x, y))
    else:
        xdo("getmouselocation")


def cmd_shot(args):
    if not args:
        sys.exit("usage: c shot NAME")
    if in_window():
        out = SHOTS / ("%s.png" % args[0])
        out.unlink(missing_ok=True)
        print(agent("shot", out)[0])
        return
    d = GAME / "screenshots"
    d.mkdir(exist_ok=True)
    before = set(d.iterdir())
    xdo("key", "F2")
    for _ in range(50):
        time.sleep(0.1)
        new = [p for p in set(d.iterdir()) - before if p.suffix == ".png"]
        if new:
            for _ in range(100):   # written completely: the PNG end chunk is there
                with open(new[0], "rb") as f:
                    f.seek(max(0, new[0].stat().st_size - 8))
                    if f.read() == b"IEND\xaeB`\x82":
                        break
                time.sleep(0.2)
            SHOTS.mkdir(parents=True, exist_ok=True)
            out = SHOTS / ("%s.png" % args[0])
            shutil.move(str(new[0]), out)
            print(out)
            return
    sys.exit("no screenshot")



def cmd_log(args):
    n = int(args[0]) if args else 40
    text = log_text() or ""
    print("\n".join(text.splitlines()[-n:]))


def run_command(text):
    refuse_hypixel(text)
    key("slash", chars=False)   # the command key opens chat with the "/" already in it
    time.sleep(0.3)
    type_text(text, 15)
    key("Return")
    time.sleep(0.5)


def main():
    argv, wanted = sys.argv[1:], None
    if argv[:1] == ["--mc"] and len(argv) > 1:
        wanted, argv = argv[1], argv[2:]
    if not argv or argv[0] in ("-h", "--help", "help"):
        sys.exit(__doc__)
    c, args = argv[0], argv[1:]
    if c in ("install", "update", "up") and "--mc" in args[:-1]:
        i = args.index("--mc")
        wanted, args = args[i + 1], args[:i] + args[i + 2:]
    have = installed_mc()
    if c != "install" and wanted and have and wanted != have:
        sys.exit("the instance runs Minecraft %s: c install --mc %s first" % (have, wanted))
    use_mc((wanted or DEFAULT_MC) if c == "install" else (have or wanted or DEFAULT_MC))
    t0 = time.time()
    if c == "install":
        cmd_install(args)
    elif c == "update":
        cmd_update(args)
    elif c == "up":
        cmd_up(args)
    elif c == "down":
        stop()
    elif c == "status":
        cmd_status(args)
    elif c == "shot":
        cmd_shot(args)
    elif c == "click":
        click("1", args[0], args[1])
    elif c == "drag":
        drag(*args[:4])
    elif c == "rclick":
        click("3", args[0], args[1])
    elif c == "mclick":
        click("2", args[0], args[1])
    elif c == "move":
        move(args[0], args[1])
    elif c == "cursor":
        cursor()
    elif c == "size":
        print(" ".join(frame_size()))
    elif c == "wheel":
        wheel(args[0], args[1], args[2], int(args[3]) if len(args) > 3 else 1)
    elif c == "key":
        for k in args:
            key(k)
    elif c == "hold":
        hold(args[0], float(args[1]))
    elif c == "type":
        text = " ".join(args)
        refuse_hypixel(text)
        type_text(text, 30)
    elif c == "run":
        text = " ".join(args).removeprefix("/")
        run_command(text)
        if hot_running():
            LAST_RUN.write_text(text)
    elif c == "reload":
        cmd_reload(args)
    elif c == "_watch":
        cmd_watch(args)
    elif c == "log":
        cmd_log(args)
    else:
        sys.exit(__doc__)
    if c in ("install", "update", "up", "down", "shot"):
        print("(%s: %.1f s)" % (c, time.time() - t0))


if __name__ == "__main__":
    main()
