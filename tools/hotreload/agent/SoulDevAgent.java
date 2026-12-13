import java.io.IOException;
import java.io.PrintStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicInterpreter;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.Frame;

/**
 * Dev-only java agent of SoulMod's hot reload (tools/hotreload), shared by the test client (`c up --hot/--window`)
 * and the owner's dev client (tools/devclient, attached by the run-client launcher). Driven by request files in
 * `<ctl>` (`req-<id>`: id, verb, arguments one per line; answer in `res-<id>`: id, `ok`|`FAILED`, result lines).
 *
 * - **Hot reload** (`reload` + internal class names; only with `live`): `live` holds the classes the game runs as far
 *   as they differ from launch (the shared build directories are never read). It joins Knot's classpath so classes
 *   new since launch load. Loaded classes are redefined in one batch (JetBrains Runtime with
 *   -XX:+AllowEnhancedClassRedefinition: structural changes too), the others get the reloaded bytes when they first
 *   load. A failed batch changes nothing. New static fields (Kotlin `object` properties) get their initializer run
 *   once (below); then Soul's dev hook `com.soulreturns.features.dev.HotReload.afterReload` refreshes the open screen.
 * - **Mixins** (`mixins`): sponge-mixin's own hot swap (org.spongepowered.tools.agent.MixinAgent) is switched on at
 *   launch; a reloaded mixin is re-applied to its loaded targets, which are redefined.
 * - **Resources** (`resources`): Minecraft's resource reload (what F3+T does).
 * - **Read-only** (`status`, `size`, `cursor`, `shot`): what the game shows; nothing changes.
 * - **Input** (`move`/`button`/`scroll`/`key`/`char`) through Minecraft's own MouseHandler and KeyboardHandler on the
 *   client thread, only when started with `input` (the test client) and only while the game is the offline test
 *   client (-Dsoul.testclient=true, user SoulTester) on 127.0.0.1:25590 or no server. The dev client is never
 *   started with `input`: every verb that acts as the player is refused there.
 *
 * Argument: comma-separated `ctl=<dir>`, `live=<dir>`, `log=<file>`, `input`, `mixins`.
 */
public final class SoulDevAgent {
    private static final String PREFIX = "com/soulreturns/";
    private static final String TEST_SERVER = "127.0.0.1:25590";
    private static final String HOOK = "com.soulreturns.features.dev.HotReload";
    /** The method a reload adds to a class with new static fields: their initializers, cut out of `<clinit>`. */
    private static final String STATIC_INIT = "soul$hotInit";
    private static final long POLL_MS = 20;

    private static Instrumentation inst;
    private static Path ctl, live;
    private static boolean input, mixins;
    /** classes some reload changed: the ones that load later take the bytes from `live` */
    private static final Set<String> pushed = ConcurrentHashMap.newKeySet();
    /** per class: new static fields made non-final (only `<clinit>` may write a final one); kept so on every reload */
    private static final Map<String, Set<String>> definalized = new HashMap<>();
    private static int reloads, redefinedTotal;
    private static PrintStream log;

    public static void premain(String args, Instrumentation instrumentation) throws IOException {
        inst = instrumentation;
        Path logFile = Path.of("logs/devagent.log");
        for (String arg : args.split(",")) {
            String[] kv = arg.split("=", 2);
            switch (kv[0]) {
                case "ctl" -> ctl = Path.of(kv[1]).toAbsolutePath();
                case "live" -> live = Path.of(kv[1]).toAbsolutePath();
                case "log" -> logFile = Path.of(kv[1]).toAbsolutePath();
                case "input" -> input = true;
                case "mixins" -> mixins = true;
                default -> throw new IllegalArgumentException("unknown agent argument " + arg);
            }
        }
        Files.createDirectories(logFile.getParent());
        log = new PrintStream(Files.newOutputStream(logFile), true);
        log("requests in " + ctl + (live == null ? "" : ", live classes " + live) + ", input " + (input ? "on" : "off")
                + ", mixins " + (mixins ? "on" : "off"));
        if (live != null) inst.addTransformer(new Fresh(), false);
        if (mixins) startMixinHotSwap();
        Thread t = new Thread(SoulDevAgent::serve, "soul-dev-agent");
        t.setDaemon(true);
        t.start();
    }

    /** Before Mixin starts: its transformer then registers with MixinAgent, which re-applies a redefined mixin. */
    private static void startMixinHotSwap() {
        try {
            System.setProperty("mixin.hotSwap", "true");
            Class.forName("org.spongepowered.tools.agent.MixinAgent", true, ClassLoader.getSystemClassLoader())
                    .getMethod("init", Instrumentation.class).invoke(null, inst);
            log("mixin hot swap on");
        } catch (ReflectiveOperationException e) {
            mixins = false;
            log("mixin hot swap unavailable: " + e);
        }
    }

    private static synchronized void log(String msg) {
        log.println(System.currentTimeMillis() + " " + msg);
    }

    private static void serve() {
        boolean onClassPath = live == null;
        while (true) {
            try {
                Thread.sleep(POLL_MS);
                if (!onClassPath) onClassPath = joinKnot();
                List<Path> requests = new ArrayList<>();
                try (DirectoryStream<Path> dir = Files.newDirectoryStream(ctl, "req-*")) {
                    dir.forEach(requests::add);
                }
                requests.sort(null);
                for (Path request : requests) {
                    List<String> lines = Files.readAllLines(request, StandardCharsets.UTF_8);
                    Files.delete(request);
                    if (lines.size() < 2) continue;
                    String body;
                    try {
                        body = handle(lines.get(1), lines.subList(2, lines.size()));
                    } catch (Throwable e) {
                        log(lines.get(1) + " FAILED: " + e);
                        body = "FAILED\n" + e;
                    }
                    answer(lines.get(0), body);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                log("request error: " + t);
            }
        }
    }

    private static void answer(String id, String body) throws IOException {
        Path tmp = ctl.resolve("res-" + id + ".tmp");
        Files.writeString(tmp, id + "\n" + body);
        Files.move(tmp, ctl.resolve("res-" + id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String handle(String verb, List<String> args) throws Exception {
        if (verb.equals("reload")) {
            if (live == null) return "FAILED\nnot started for hot reload";
            return redefine(args);
        }
        if (verb.equals("status")) return "ok\n" + status();
        Game game = Game.get();
        switch (verb) {
            case "refresh":
                return "ok\n" + game.onClient(game::refresh);
            case "resources":
                return "ok\n" + game.reloadResources();
            case "size":
                return "ok\n" + game.width() + " " + game.height();
            case "cursor":
                return "ok\n" + game.onClient(game::cursor);
            case "shot":
                return "ok\n" + game.shot(Path.of(args.get(0)));
            default:
                if (!input) throw new IllegalStateException("refused: this client takes no input from agents");
                game.checkTestClient();
                game.onClient(() -> {
                    game.input(verb, args);
                    return null;
                });
                return "ok";
        }
    }

    private static String status() {
        StringBuilder s = new StringBuilder();
        s.append("java ").append(System.getProperty("java.vm.name")).append(' ').append(System.getProperty("java.runtime.version")).append('\n');
        boolean enhanced = ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-XX:+AllowEnhancedClassRedefinition");
        s.append("hot reload ").append(live == null ? "off" : enhanced ? "on (structural)" : "on (method bodies)").append('\n');
        s.append("mixins ").append(mixins ? "on" : "off").append(", input ").append(input ? "on" : "off").append('\n');
        s.append("reloads ").append(reloads).append(", classes redefined ").append(redefinedTotal).append('\n');
        try {
            Game game = Game.get();
            Object screen = game.call(game.field("gui"), "screen");
            s.append("screen ").append(screen == null ? "none" : screen.getClass().getName()).append('\n');
            s.append("fps ").append(game.call(game.mc, "getFps")).append('\n');
        } catch (Throwable t) {
            s.append("game ").append(t.getMessage()).append('\n');
        }
        return s.toString();
    }

    /** Knot exists once the game's main has started; until then there is nothing to join. */
    private static boolean joinKnot() {
        try {
            Class<?> base = Class.forName("net.fabricmc.loader.impl.launch.FabricLauncherBase", false,
                    ClassLoader.getSystemClassLoader());
            Object launcher = base.getMethod("getLauncher").invoke(null);
            if (launcher == null) return false;
            Class.forName("net.fabricmc.loader.impl.launch.FabricLauncher", false, ClassLoader.getSystemClassLoader())
                    .getMethod("addToClassPath", Path.class, String[].class).invoke(launcher, live, new String[0]);
            log("live classes added to Knot's classpath");
            return true;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Why [bytes] cannot be [name]'s class file (truncated, garbage, another class), or null when it parses. */
    private static String malformed(String name, byte[] bytes) {
        try {
            ClassReader reader = new ClassReader(bytes);
            if (!reader.getClassName().equals(name)) return "class file " + name + " holds " + reader.getClassName();
            reader.accept(new ClassNode(), 0);
            return null;
        } catch (RuntimeException e) {
            return "malformed class file " + name + ": " + e;
        }
    }

    private static boolean isMixin(String name) {
        return name.startsWith("com/soulreturns/mixin/") || name.startsWith("com/soulreturns/soulkit/mixin/");
    }

    private static String redefine(List<String> names) {
        Map<String, Class<?>> loaded = new HashMap<>();
        for (Class<?> c : inst.getAllLoadedClasses()) {
            String n = c.getName();
            if (n.startsWith("com.soulreturns.") && !c.isHidden() && c.getClassLoader() != null) loaded.put(n, c);
        }
        List<ClassDefinition> defs = new ArrayList<>();
        List<String> later = new ArrayList<>(), notes = new ArrayList<>();
        Map<Class<?>, List<String>> inits = new LinkedHashMap<>();
        for (String name : names) {
            if (!name.startsWith(PREFIX)) continue;
            boolean mixin = isMixin(name);
            if (mixin && !mixins) continue;
            byte[] bytes;
            try {
                bytes = Files.readAllBytes(live.resolve(name + ".class"));
            } catch (IOException e) {
                return "FAILED\nunreadable " + name + ": " + e;
            }
            // JetBrains Runtime's enhanced redefinition crashes the JVM on a malformed class file instead of refusing
            // it (a torn or garbage file), and a class loaded later would fail to load: check every one first.
            String malformed = malformed(name, bytes);
            if (malformed != null) {
                log("reload refused: " + malformed);
                return "FAILED\n" + malformed;
            }
            // a mixin is never loaded as itself; with hot swap on, MixinAgent holds a stand-in class of its name
            Class<?> c = loaded.get(name.replace('/', '.'));
            if (c == null) {
                if (!mixin) later.add(name);
                continue;
            }
            if (!mixin) {
                try {
                    Prepared p = StaticInit.prepare(c, bytes);
                    if (p != null) {
                        bytes = p.bytes;
                        if (!p.initialized.isEmpty()) inits.put(c, p.initialized);
                        for (String f : p.skipped) notes.add("note " + c.getName() + "." + f + ": initializer not self-contained, reads 0/null until a restart");
                    }
                } catch (Throwable e) {
                    notes.add("note new static fields of " + c.getName() + " read 0/null: " + e);
                }
            }
            defs.add(new ClassDefinition(c, bytes));
        }
        long t = System.currentTimeMillis();
        try {
            if (!defs.isEmpty()) inst.redefineClasses(defs.toArray(new ClassDefinition[0]));
        } catch (Throwable e) {
            log("redefinition FAILED for " + defs.size() + " classes: " + e);
            return "FAILED\n" + e;
        }
        pushed.addAll(later);
        for (ClassDefinition d : defs) pushed.add(d.getDefinitionClass().getName().replace('.', '/'));
        long ms = System.currentTimeMillis() - t;
        reloads++;
        redefinedTotal += defs.size();
        StringBuilder classes = new StringBuilder();
        for (ClassDefinition d : defs) classes.append("class ").append(d.getDefinitionClass().getName()).append('\n');
        log("redefined " + defs.size() + " classes in " + ms + " ms (" + later.size() + " not loaded yet): "
                + classes.toString().replace("class ", "").replace('\n', ' '));
        String refreshed = "";
        if (!defs.isEmpty()) {
            try {
                Game game = Game.get();
                notes.addAll(game.onClient(() -> runStaticInits(inits)));
                refreshed = game.onClient(game::refresh);
            } catch (Throwable e) {
                refreshed = "not refreshed: " + e;
            }
            log("refresh: " + refreshed);
        }
        for (String n : notes) log(n);
        StringBuilder out = new StringBuilder("ok\n" + defs.size() + "\n" + ms + "\nrefresh " + refreshed + "\n");
        for (String n : notes) out.append(n).append('\n');
        return out + classes.toString();
    }

    /** Runs each class's cut-out initializers once (client thread: they may touch the game). */
    private static List<String> runStaticInits(Map<Class<?>, List<String>> inits) {
        List<String> notes = new ArrayList<>();
        for (Map.Entry<Class<?>, List<String>> e : inits.entrySet()) {
            String fields = String.join(", ", e.getValue());
            try {
                Method m = e.getKey().getDeclaredMethod(STATIC_INIT);
                m.setAccessible(true);
                m.invoke(null);
                notes.add("note initialized " + e.getKey().getName() + ": " + fields);
            } catch (Throwable t) {
                Throwable cause = t instanceof java.lang.reflect.InvocationTargetException ? t.getCause() : t;
                notes.add("note initializer of " + e.getKey().getName() + " (" + fields + ") threw " + cause);
            }
        }
        return notes;
    }

    private record Prepared(byte[] bytes, List<String> initialized, List<String> skipped) {}

    /**
     * New static fields (a Kotlin `object`'s new property, a new companion constant computed at runtime) would read
     * 0/null after a redefinition: the class's `<clinit>` ran once and never runs again. For each of them, the
     * statement of `<clinit>` that computes and stores it (from the last point where the operand stack is empty up to
     * its PUTSTATIC) is copied into a synthetic method run once after the redefinition. Nothing else of `<clinit>`
     * runs again: a statement that jumps outside itself, reads a local set before it or writes another existing field
     * is left out, and its field stays 0/null until a restart. Only `<clinit>` may write a final field, so new static
     * fields lose `final` for the rest of the session.
     */
    private static final class StaticInit {
        static Prepared prepare(Class<?> loadedClass, byte[] bytes) throws ReflectiveOperationException {
            Set<String> old = new HashSet<>();
            for (Field f : loadedClass.getDeclaredFields()) if (Modifier.isStatic(f.getModifiers())) old.add(f.getName());
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            Set<String> fresh = new HashSet<>();
            for (FieldNode f : node.fields) if ((f.access & Opcodes.ACC_STATIC) != 0 && !old.contains(f.name)) fresh.add(f.name);
            Set<String> nonFinal = definalized.computeIfAbsent(node.name, k -> new HashSet<>());
            for (FieldNode f : node.fields) if (fresh.contains(f.name) && (f.access & Opcodes.ACC_FINAL) != 0) nonFinal.add(f.name);
            if (fresh.isEmpty() && nonFinal.isEmpty()) return null;
            for (FieldNode f : node.fields) if (nonFinal.contains(f.name)) f.access &= ~Opcodes.ACC_FINAL;
            List<String> initialized = new ArrayList<>(), skipped = new ArrayList<>();
            MethodNode clinit = node.methods.stream().filter(m -> m.name.equals("<clinit>")).findFirst().orElse(null);
            MethodNode helper = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, STATIC_INIT, "()V", null, null);
            if (clinit != null && !fresh.isEmpty()) {
                Frame<BasicValue>[] frames;
                try {
                    frames = new Analyzer<>(new BasicInterpreter()).analyze(node.name, clinit);
                } catch (Exception e) {
                    throw new IllegalStateException("cannot analyze <clinit>: " + e.getMessage());
                }
                Map<LabelNode, LabelNode> labels = new HashMap<>();
                for (AbstractInsnNode n : clinit.instructions) if (n instanceof LabelNode l) labels.put(l, new LabelNode());
                InsnList insns = clinit.instructions;
                for (int p = 0; p < insns.size(); p++) {
                    if (!(insns.get(p) instanceof FieldInsnNode f) || f.getOpcode() != Opcodes.PUTSTATIC
                            || !f.owner.equals(node.name) || !fresh.contains(f.name)) continue;
                    int b = sliceStart(clinit, frames, p);
                    if (b < 0) {
                        skipped.add(f.name);
                        continue;
                    }
                    copy(clinit, b, p, labels, helper);
                    initialized.add(f.name);
                }
            }
            ClassWriter writer;
            if (initialized.isEmpty()) {
                writer = new ClassWriter(0);
            } else {
                helper.instructions.add(new InsnNode(Opcodes.RETURN));
                node.methods.add(helper);
                ClassLoader loader = loadedClass.getClassLoader();
                writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                    @Override
                    protected ClassLoader getClassLoader() {
                        return loader;
                    }
                };
            }
            node.accept(writer);
            return new Prepared(writer.toByteArray(), initialized, skipped);
        }

        /** The statement that ends with the PUTSTATIC at [p]: from the last empty-stack point before it, if self-contained. */
        private static int sliceStart(MethodNode m, Frame<BasicValue>[] frames, int p) {
            InsnList insns = m.instructions;
            for (int b = p - 1; b >= 0; b--) {
                AbstractInsnNode n = insns.get(b);
                if (n.getOpcode() == Opcodes.PUTSTATIC) return -1;   // the previous statement: never run it again
                if (frames[b] == null || frames[b].getStackSize() != 0) continue;
                if (selfContained(m, b, p)) return b;
            }
            return -1;
        }

        private static boolean selfContained(MethodNode m, int b, int p) {
            InsnList insns = m.instructions;
            Set<LabelNode> inside = new HashSet<>();
            for (int i = b + 1; i <= p; i++) if (insns.get(i) instanceof LabelNode l) inside.add(l);
            for (int i = 0; i < insns.size(); i++) {
                boolean in = i >= b && i <= p;
                for (LabelNode target : targets(insns.get(i))) {
                    int at = insns.indexOf(target);
                    if (in ? at < b || at > p : inside.contains(target)) return false;
                }
            }
            for (TryCatchBlockNode t : m.tryCatchBlocks) {
                int s = insns.indexOf(t.start), e = insns.indexOf(t.end), h = insns.indexOf(t.handler);
                boolean all = s >= b && e <= p && h >= b && h <= p;
                boolean none = (e <= b || s > p) && (h < b || h > p);
                if (!all && !none) return false;
            }
            Set<Integer> stored = new HashSet<>();
            for (int i = b; i <= p; i++) {
                AbstractInsnNode n = insns.get(i);
                int op = n.getOpcode();
                if (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) return false;
                if (n instanceof VarInsnNode v) {
                    if (op >= Opcodes.ISTORE && op <= Opcodes.ASTORE) stored.add(v.var);
                    else if (!stored.contains(v.var)) return false;
                } else if (n instanceof IincInsnNode inc && !stored.contains(inc.var)) {
                    return false;
                }
            }
            return true;
        }

        private static List<LabelNode> targets(AbstractInsnNode n) {
            if (n instanceof JumpInsnNode j) return List.of(j.label);
            List<LabelNode> out = new ArrayList<>();
            if (n instanceof TableSwitchInsnNode s) {
                out.add(s.dflt);
                out.addAll(s.labels);
            } else if (n instanceof LookupSwitchInsnNode s) {
                out.add(s.dflt);
                out.addAll(s.labels);
            }
            return out;
        }

        private static void copy(MethodNode m, int b, int p, Map<LabelNode, LabelNode> labels, MethodNode helper) {
            InsnList insns = m.instructions;
            Set<LabelNode> inside = new HashSet<>();
            for (int i = b; i <= p; i++) if (insns.get(i) instanceof LabelNode l) inside.add(l);
            for (int i = b; i <= p; i++) {
                AbstractInsnNode n = insns.get(i);
                if (n instanceof FrameNode) continue;
                if (n instanceof LineNumberNode line && !inside.contains(line.start)) continue;
                helper.instructions.add(n.clone(labels));
            }
            for (TryCatchBlockNode t : m.tryCatchBlocks) {
                if (inside.contains(t.start) && inside.contains(t.handler)) {
                    helper.tryCatchBlocks.add(new TryCatchBlockNode(labels.get(t.start), labels.get(t.end), labels.get(t.handler), t.type));
                }
            }
        }
    }

    /** Classes first loaded after a reload that changed them get the reloaded bytes, not the launch's. */
    private static final class Fresh implements ClassFileTransformer {
        @Override
        public byte[] transform(Module module, ClassLoader loader, String name, Class<?> redefining,
                                ProtectionDomain pd, byte[] bytes) {
            if (redefining != null || name == null || !pushed.contains(name)) return null;
            try {
                return Files.readAllBytes(live.resolve(name + ".class"));
            } catch (IOException ignored) {
                return null;
            }
        }
    }

    /** Minecraft through reflection (the agent sits on the system class loader, the game in Knot's). */
    private record Game(Object mc, ClassLoader loader) {
        static Game get() throws ReflectiveOperationException {
            ClassLoader app = ClassLoader.getSystemClassLoader();
            Object launcher = Class.forName("net.fabricmc.loader.impl.launch.FabricLauncherBase", false, app)
                    .getMethod("getLauncher").invoke(null);
            if (launcher == null) throw new IllegalStateException("the game has not started yet");
            ClassLoader knot = (ClassLoader) Class.forName("net.fabricmc.loader.impl.launch.FabricLauncher", false, app)
                    .getMethod("getTargetClassLoader").invoke(launcher);
            Object mc = Class.forName("net.minecraft.client.Minecraft", true, knot).getMethod("getInstance").invoke(null);
            if (mc == null) throw new IllegalStateException("the game has not started yet");
            return new Game(mc, knot);
        }

        Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(name, true, loader);
        }

        private static final Map<Class<?>, Class<?>> BOXES = Map.of(int.class, Integer.class, long.class, Long.class,
                double.class, Double.class, boolean.class, Boolean.class, float.class, Float.class);

        /** The first method of that name (any visibility, up the hierarchy) whose parameters take [args]. */
        Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
            for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
                search:
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
                    Class<?>[] types = m.getParameterTypes();
                    for (int i = 0; i < args.length; i++) {
                        Class<?> t = BOXES.getOrDefault(types[i], types[i]);
                        if (args[i] != null && !t.isInstance(args[i])) continue search;
                    }
                    m.setAccessible(true);
                    return m.invoke(target, args);
                }
            }
            throw new NoSuchMethodException(target.getClass().getName() + "." + name);
        }

        Object field(String name) throws ReflectiveOperationException {
            return mc.getClass().getField(name).get(mc);
        }

        Object window() throws ReflectiveOperationException {
            return call(mc, "getWindow");
        }

        int width() throws ReflectiveOperationException {
            return (int) call(window(), "getWidth");
        }

        int height() throws ReflectiveOperationException {
            return (int) call(window(), "getHeight");
        }

        /** Runs on the client thread and waits ≤10 s for it. */
        <T> T onClient(java.util.concurrent.Callable<T> task) throws Exception {
            CompletableFuture<T> done = new CompletableFuture<>();
            call(mc, "execute", (Runnable) () -> {
                try {
                    done.complete(task.call());
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            });
            return done.get(10, TimeUnit.SECONDS);
        }

        /** Soul's dev hook (client thread): the open screen rebuilt in place, recorded draws dropped. */
        String refresh() throws ReflectiveOperationException {
            Class<?> hook;
            try {
                hook = type(HOOK);
            } catch (ClassNotFoundException e) {
                return "no refresh hook in this Soul build";
            }
            return String.valueOf(hook.getMethod("afterReload").invoke(null));
        }

        /** Minecraft's resource reload (F3+T), started on the client thread; waits ≤120 s for it to finish. */
        String reloadResources() throws Exception {
            long t = System.currentTimeMillis();
            CompletableFuture<?> done = onClient(() -> (CompletableFuture<?>) call(mc, "reloadResourcePacks"));
            done.get(120, TimeUnit.SECONDS);
            return "resources reloaded in " + (System.currentTimeMillis() - t) + " ms";
        }

        void checkTestClient() throws ReflectiveOperationException {
            if (!"true".equals(System.getProperty("soul.testclient")))
                throw new IllegalStateException("refused: not the test client");
            if (!"SoulTester".equals(call(call(mc, "getUser"), "getName")))
                throw new IllegalStateException("refused: not the offline test account");
            Object server = call(mc, "getCurrentServer");
            if (server != null && !TEST_SERVER.equals(server.getClass().getField("ip").get(server)))
                throw new IllegalStateException("refused: connected to a server other than " + TEST_SERVER);
        }

        /** Frame pixels -> GLFW window coordinates (equal on X11, differ on scaled Wayland outputs). */
        double[] toWindow(double x, double y) throws ReflectiveOperationException {
            Object w = window();
            return new double[] {x * (int) call(w, "getScreenWidth") / width(), y * (int) call(w, "getScreenHeight") / height()};
        }

        String cursor() throws ReflectiveOperationException {
            Object mouse = field("mouseHandler");
            Object w = window();
            double x = (double) call(mouse, "xpos") * width() / (int) call(w, "getScreenWidth");
            double y = (double) call(mouse, "ypos") * height() / (int) call(w, "getScreenHeight");
            return Math.round(x) + " " + Math.round(y);
        }

        void input(String verb, List<String> a) throws ReflectiveOperationException, ClassNotFoundException {
            long handle = (long) call(window(), "handle");
            Object mouse = field("mouseHandler"), keys = field("keyboardHandler");
            switch (verb) {
                case "move" -> {
                    double[] p = toWindow(Double.parseDouble(a.get(0)), Double.parseDouble(a.get(1)));
                    call(mouse, "onMove", handle, p[0], p[1]);
                }
                case "button" -> call(mouse, "onButton", handle,
                        type("net.minecraft.client.input.MouseButtonInfo").getConstructor(int.class, int.class)
                                .newInstance(Integer.parseInt(a.get(0)), Integer.parseInt(a.get(2))),
                        Integer.parseInt(a.get(1)));
                case "scroll" -> call(mouse, "onScroll", handle, 0.0, Double.parseDouble(a.get(0)));
                case "key" -> call(keys, "keyPress", handle, Integer.parseInt(a.get(1)),
                        type("net.minecraft.client.input.KeyEvent").getConstructor(int.class, int.class, int.class)
                                .newInstance(Integer.parseInt(a.get(0)), 0, Integer.parseInt(a.get(2))));
                case "char" -> call(keys, "charTyped", handle,
                        type("net.minecraft.client.input.CharacterEvent").getConstructor(int.class)
                                .newInstance(Integer.parseInt(a.get(0))));
                default -> throw new IllegalArgumentException("unknown verb " + verb);
            }
        }

        /** The main render target as a PNG, written off the client thread; waits ≤10 s. */
        String shot(Path target) throws Exception {
            CompletableFuture<String> done = new CompletableFuture<>();
            Object renderTarget = call(field("gameRenderer"), "mainRenderTarget");
            Method take = null;
            for (Method m : type("net.minecraft.client.Screenshot").getMethods()) {
                if (m.getName().equals("takeScreenshot") && m.getParameterCount() == 2) take = m;
            }
            Method takeShot = take;
            Consumer<Object> write = image -> new Thread(() -> {
                try {
                    Files.createDirectories(target.getParent());
                    call(image, "writeToFile", target);
                    call(image, "close");
                    done.complete(target.toString());
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            }, "soul-dev-agent-shot").start();
            onClient(() -> takeShot.invoke(null, renderTarget, write));
            return done.get(10, TimeUnit.SECONDS);
        }
    }
}
