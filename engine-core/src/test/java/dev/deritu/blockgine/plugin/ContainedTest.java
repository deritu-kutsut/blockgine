package dev.deritu.blockgine.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.Label;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.DynamicConstantDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Jars that try to get out, compiled here, and what stops each one. */
// One that is not stopped has to fail here, not to hold the tests for ever.
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ContainedTest {
    @TempDir
    Path folder;
    private long frame, loading;

    @BeforeEach
    void hurry() {
        frame = Meter.frame;
        loading = Meter.loading;
        Meter.frame = 200_000_000L;
        Meter.loading = 600_000_000L;
    }

    @AfterEach
    void back() {
        Meter.frame = frame;
        Meter.loading = loading;
    }

    // ---- Making jars ----

    /** The classes that some code becomes, by the name of their file. */
    static Map<String, byte[]> compile(Path folder, String... sources) throws Exception {
        Path out = Files.createTempDirectory(folder, "classes");
        List<JavaFileObject> files = new ArrayList<>();
        for (String source : sources) {
            Matcher name = Pattern.compile("(?:class|interface|record|enum) (\\w+)").matcher(source);
            assertTrue(name.find());
            Matcher folderOf = Pattern.compile("^package ([\\w.]+);").matcher(source);
            String path = (folderOf.find() ? folderOf.group(1).replace('.', '/') + "/" : "") + name.group(1) + ".java";
            files.add(new SimpleJavaFileObject(URI.create("string:///" + path), JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignore) {
                    return source;
                }
            });
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StringBuilder wrong = new StringBuilder();
        boolean good = compiler.getTask(null, null, d -> wrong.append(d.getKind() == javax.tools.Diagnostic.Kind.ERROR ? d + "\n" : ""),
                List.of("-d", out.toString(), "-classpath", System.getProperty("java.class.path"), "-proc:none", "-XDignore.symbol.file"), null, files).call();
        assertTrue(good, wrong.toString());
        Map<String, byte[]> made = new TreeMap<>();
        try (var found = Files.walk(out)) {
            for (Path file : found.filter(Files::isRegularFile).toList()) made.put(out.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
        }
        return made;
    }

    private static final String USUAL = """
            import dev.deritu.blockgine.asset.*; import dev.deritu.blockgine.core.*; import dev.deritu.blockgine.game.*; import dev.deritu.blockgine.logic.*;
            import dev.deritu.blockgine.net.*; import dev.deritu.blockgine.plugin.*; import dev.deritu.blockgine.scene.*; import dev.deritu.blockgine.audio.*;
            import java.util.*; import java.util.function.*; import java.util.stream.*;
            """;

    /** A plugin whose method "go" is this code. */
    private static String with(String code) {
        return code(code, "");
    }

    private static String code(String code, String more) {
        return USUAL + "public class Main implements Plugin {\n public static Object out;\n public void enable(PluginContext context) {}\n public static Object go() throws Throwable {\n" + code + "\n }\n" + more + "\n}";
    }

    private PluginJar jar(Map<String, byte[]> files, String... permissions) throws Exception {
        Path file = Files.createTempFile(folder, "plugin", ".jar");
        Files.write(file, zip(files, permissions));
        return PluginJar.read(file);
    }

    static byte[] zip(Map<String, byte[]> files, String... permissions) throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            Map<String, byte[]> all = new TreeMap<>(files);
            String asks = String.join("\", \"", permissions);
            all.putIfAbsent("blockgine-plugin.json", ("{\"id\": \"hostile\", \"version\": \"1\", \"engine\": \"0.1\", \"main\": \"Main\", \"permissions\": [" + (asks.isEmpty() ? "" : "\"" + asks + "\"") + "]}")
                    .getBytes(StandardCharsets.UTF_8));
            for (var each : all.entrySet()) {
                zip.putNextEntry(new ZipEntry(each.getKey()));
                zip.write(each.getValue());
            }
        }
        return bytes.toByteArray();
    }

    private Class<?> main(String... sources) throws Exception {
        return jar(compile(folder, sources)).loader(PluginHost.class.getClassLoader()).loadClass("Main");
    }

    /** Runs "go" as the engine runs the code of a plugin. */
    private static Object go(Class<?> main) {
        return Meter.get(main, () -> {
            try {
                return main.getMethod("go").invoke(null);
            } catch (InvocationTargetException e) {
                throw ContainedTest.<RuntimeException>as(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException as(Throwable e) throws T {
        throw (T) e;
    }

    private Object run(String code) throws Exception {
        return go(main(with(code)));
    }

    private void refused(String what, Map<String, byte[]> files) throws Exception {
        PluginJar jar = jar(files);
        try {
            jar.loader(PluginHost.class.getClassLoader());
        } catch (JarCheck.Refused e) {
            assertTrue(e.getMessage().contains(what), "not for " + what + ": " + e.getMessage());
            return;
        }
        fail("It got through: " + what);
    }

    private void refused(String what, String... sources) throws Exception {
        refused(what, compile(folder, sources));
    }

    private void out(String what, String code) throws Exception {
        refused(what, with(code));
    }

    // ---- Ways out ----

    @Test
    void theSameCodeWithoutAnythingOddRuns() throws Exception {
        assertEquals("[a, b] 3 x", run("record P(String a, int b) {} var p = new P(\"x\", 3); return List.of(\"a\", \"b\") + \" \" + p.b() + \" \" + p.a();"));
        assertEquals("two", run("Object o = 2; return switch (o) { case Integer i when i == 1 -> \"one\"; case Integer i -> \"two\"; case String s -> s; default -> \"\"; };"));
        assertEquals("plugin hostile", main(with("return null;")).getClassLoader().getName());
    }

    @Test
    void reflectionIsRefused() throws Exception {
        out("java.lang.Class.forName", "return Class.forName(\"java.io.File\");");
        out("java.lang.Class.getMethods", "return \"\".getClass().getMethods();");
        out("java.lang.reflect.", "return java.lang.reflect.Array.newInstance(int.class, 3);");
        out("java.lang.Class.getClassLoader", "return Main.class.getClassLoader();");
        out("java.lang.Class.getResource", "return Main.class.getResourceAsStream(\"/java/lang/Object.class\");");
        out("java.lang.Class.getModule", "return Object.class.getModule();");
        out("java.lang.reflect.Proxy", "return java.lang.reflect.Proxy.isProxyClass(Main.class);");
        out("java.lang.Class.getEnumConstants", "return GameClient.Phase.class.getEnumConstants();");
        out("java.lang.ClassLoader", "return ClassLoader.getSystemClassLoader();");
        refused("java.lang.ClassLoader", "public class Main extends ClassLoader {}");
        out("java.lang.StackWalker", "return StackWalker.getInstance();");
        out("java.lang.annotation", "java.lang.annotation.Annotation a = null; a.annotationType(); return null;");
    }

    @Test
    void methodHandlesAreRefused() throws Exception {
        out("java.lang.invoke.MethodHandles", "return java.lang.invoke.MethodHandles.lookup();");
        out("java.lang.invoke.", "return java.lang.invoke.MethodHandles.publicLookup().findStatic(System.class, \"exit\", java.lang.invoke.MethodType.methodType(void.class, int.class));");
        out("java.lang.invoke.", "java.lang.invoke.VarHandle v = null; return v.get();");
        out("java.lang.invoke.LambdaMetafactory", "return java.lang.invoke.LambdaMetafactory.metafactory(null, null, null, null, null, null);");
        out("java.lang.invoke.", "return java.lang.runtime.ObjectMethods.bootstrap(null, null, null, null, null);");
        out("java.lang.constant", "return java.lang.constant.ClassDesc.of(\"a\");");
        out("java.lang.String.describeConstable", "return \"a\".describeConstable();");
    }

    @Test
    void whatRunsWithoutTheEngineIsRefused() throws Exception {
        out("java.lang.Thread", "new Thread(() -> {}).start(); return null;");
        out("java.lang.Thread", "Thread.sleep(100000); return null;");
        out("java.util.concurrent.Executors", "return java.util.concurrent.Executors.newCachedThreadPool();");
        out("java.util.concurrent.CompletableFuture", "return java.util.concurrent.CompletableFuture.runAsync(() -> {});");
        out("java.util.concurrent.ForkJoinPool", "return java.util.concurrent.ForkJoinPool.commonPool();");
        out("java.util.concurrent.locks", "java.util.concurrent.locks.LockSupport.park(); return null;");
        out("java.util.Timer", "return new java.util.Timer();");
        out("parallel", "return IntStream.range(0, 9).parallel().sum();");
        out("parallelStream", "return List.of(1).parallelStream().count();");
        out("parallelStream", "Function<List<Integer>, Stream<Integer>> f = List::parallelStream; return f;");
        out("java.util.Arrays.parallelSort", "Arrays.parallelSort(new int[3]); return null;");
        out("wait", "new Object().wait(); return null;");
        out("synchronized", "synchronized (Main.class) { return null; }");
        refused("synchronized", code("return null;", "synchronized void held() {}"));
        refused("finalize", code("return null;", "protected void finalize() {}"));
        out("java.lang.ref.Cleaner", "return java.lang.ref.Cleaner.create();");
        out("java.lang.ref.", "return new java.lang.ref.WeakReference<>(\"\");");
        out("java.lang.Runtime", "Runtime.getRuntime().addShutdownHook(null); return null;");
    }

    @Test
    void theProcessIsOutOfReach() throws Exception {
        out("java.lang.System.exit", "System.exit(3); return null;");
        out("java.lang.Runtime", "Runtime.getRuntime().halt(3); return null;");
        out("java.lang.Runtime", "Runtime.getRuntime().exec(\"calc\"); return null;");
        out("java.lang.ProcessBuilder", "return new ProcessBuilder(\"calc\").start();");
        out("java.lang.ProcessHandle", "return ProcessHandle.current().pid();");
        out("java.lang.System.getProperty", "return System.getProperty(\"user.home\");");
        out("java.lang.System.getenv", "return System.getenv();");
        out("java.lang.System.load", "System.load(\"C:/a.dll\"); return null;");
        out("java.lang.System.loadLibrary", "System.loadLibrary(\"a\"); return null;");
        out("java.lang.System.out", "System.out.println(); return null;");
        out("java.lang.System.setOut", "System.setOut(null); return null;");
        out("java.lang.System.setProperty", "Runnable r = () -> System.setProperty(\"a\", \"b\"); return r;");
        out("java.lang.Integer.getInteger", "return Integer.getInteger(\"sun.arch.data.model\");");
        out("java.lang.Boolean.getBoolean", "return Boolean.getBoolean(\"a\");");
        out("java.lang.Long.getLong", "return Long.getLong(\"a\");");
        out("java.lang.management", "return java.lang.management.ManagementFactory.getRuntimeMXBean();");
        out("java.lang.String.intern", "return \"a\".intern();");
        out("sun.misc.Unsafe", "return sun.misc.Unsafe.getUnsafe();");
        out("java.lang.foreign", "return java.lang.foreign.Arena.global();");
        refused("a native method", code("return null;", "static native void hidden();"));
        out("java.util.logging", "return java.util.logging.Logger.getGlobal();");
        out("java.util.ResourceBundle", "return System.getLogger(\"a\", null);");
        out("java.util.prefs", "return java.util.prefs.Preferences.userRoot();");
        out("java.util.Locale.setDefault", "Locale.setDefault(Locale.ROOT); return null;");
        out("java.util.TimeZone", "TimeZone.setDefault(null); return null;");
        out("java.lang.Exception.printStackTrace", "new Exception().printStackTrace(); return null;");
    }

    @Test
    void filesAndTheNetworkAreOutOfReach() throws Exception {
        out("java.io.File", "return new java.io.File(\"C:/\").list();");
        out("java.io.FileInputStream", "return new java.io.FileInputStream(\"C:/a\");");
        out("java.io.RandomAccessFile", "return new java.io.RandomAccessFile(\"a\", \"r\");");
        out("java.io.PrintWriter", "return new java.io.PrintWriter(\"a\");");
        out("java.nio.file", "return java.nio.file.Files.readString(java.nio.file.Path.of(\"a\"));");
        out("java.nio.", "return java.nio.channels.FileChannel.open(null);");
        out("java.util.Scanner", "return new Scanner(new java.io.File(\"a\"));");
        out("java.util.Formatter", "return new Formatter(\"C:/a.txt\");");
        out("java.util.zip", "return new java.util.zip.ZipFile(\"a\");");
        out("java.net.URL", "return new java.net.URL(\"http://a\").openStream();");
        out("java.net.URL", "return new HashSet<Object>(List.of(new java.net.URL(\"http://a\")));");
        out("java.net.URI", "return java.net.URI.create(\"http://a\").toURL();");
        out("java.net.Socket", "return new java.net.Socket(\"a\", 80);");
        out("java.net.InetAddress", "return java.net.InetAddress.getByName(\"a\");");
        out("java.util.Properties", "return new Properties();");
        out("java.util.ResourceBundle", "return ResourceBundle.getBundle(\"a\");");
        out("java.util.ServiceLoader", "return ServiceLoader.load(Runnable.class);");
        out("java.nio.charset.Charset.forName", "return java.nio.charset.Charset.forName(\"a\");");
        out("java.io.ObjectInputStream", "return new java.io.ObjectInputStream(null).readObject();");
        out("java.sql", "return java.sql.DriverManager.getConnection(\"a\");");
        out("java.io.File", "return javax.imageio.ImageIO.read(new java.io.File(\"a\"));");
        out("java.awt", "return java.awt.Desktop.getDesktop();");
        out("java.time", "return java.time.LocalDate.now();");
        out("java.util.UUID", "return UUID.randomUUID();");
    }

    @Test
    void theEngineDoesNotGiveMoreThanItsPublicPart() throws Exception {
        out("dev.deritu.blockgine.core.SaveStore", "return new SaveStore(null);");
        out("dev.deritu.blockgine.core.SaveStore.write", "SaveStore.write(null, \"\"); return null;");
        out("dev.deritu.blockgine.asset.AssetDatabase.classpath", "return AssetDatabase.classpath(Main.class, \"/\");");
        out("dev.deritu.blockgine.asset.AssetDatabase.folder", "return AssetDatabase.folder(null);");
        out("dev.deritu.blockgine.asset.AssetDatabase.mount", "AssetDatabase a = null; a.mount(\"a\", null); return null;");
        out("dev.deritu.blockgine.asset.AssetDatabase.extensions", "AssetDatabase a = null; return a.extensions();");
        out("dev.deritu.blockgine.plugin.PluginHost", "return new PluginHost(null, null);");
        out("dev.deritu.blockgine.plugin.PluginHost", "PluginHost.inspect(null); return null;");
        out("dev.deritu.blockgine.plugin.Meter", "Meter.of(Main.class).left = 1000000; return null;");
        out("dev.deritu.blockgine.scene.SceneSerializer", "return new SceneSerializer();");
        out("dev.deritu.blockgine.net.TcpListener", "TcpListener t = null; t.port(); return null;");
        out("dev.deritu.blockgine.net.GameClient.token", "GameClient c = null; return c.token();");
        out("dev.deritu.blockgine.net.GameClient.close", "GameClient c = null; c.close(\"a\"); return null;");
        out("dev.deritu.blockgine.game.PluginMatch", "PluginMatch m = null; return m.port();");
        out("dev.deritu.blockgine.core.Language", "dev.deritu.blockgine.core.Language l = null; return l.tr(\"a\");");
        out("com.google.gson", "return new com.google.gson.Gson().fromJson(\"{}\", Object.class);");
        out("org.junit", "return org.junit.jupiter.api.Assertions.class;");
        // The matrices of JOML can read and write anywhere in the memory of the process.
        out("org.joml.Matrix4f.getToAddress", "return new org.joml.Matrix4f().getToAddress(12345L);");
        out("org.joml.Vector3f.setFromAddress", "return new org.joml.Vector3f().setFromAddress(12345L);");
        out("java.nio.FloatBuffer", "return new org.joml.Vector3f().get((java.nio.FloatBuffer) null);");
        out("org.joml.Vector3f", "new org.joml.Vector3f().readExternal(null); return null;");
    }

    /** Whoever inherits a member can call it by another name. */
    @Test
    void whatIsInheritedIsTheSame() throws Exception {
        refused("notifyAll", code("new Main().notifyAll(); return null;", ""));
        refused("wait", code("new Mine().wait(); return null;", "static class Mine {}"));
        refused("parallelStream", code("return new Mine().parallelStream();", "static class Mine extends ArrayList<String> {}"));
        refused("parallelStream", code("return null;", "static class Mine extends ArrayList<String> { Object all() { return super.parallelStream(); } }"));
        refused("parallelStream", code("Supplier<Object> s = new Mine()::parallelStream; return s;", "static class Mine extends ArrayList<String> {}"));
        refused("getToAddress", code("return new Mine().getToAddress(1);", "static class Mine extends org.joml.Vector3f {}"));
        refused("java.io.File", code("return null;", "interface A { java.io.File at(); }"));
        refused("java.io.File", code("return null;", "record A(java.io.File at) {}"));
        refused("java.io.File", code("return null;", "java.io.File at;"));
        refused("java.io.FileNotFoundException", code("try { return null; } finally { if (out == null) throw new java.io.FileNotFoundException(); }", ""));
        refused("java.util.concurrent.TimeoutException", code("return null;", "interface A { void at() throws java.util.concurrent.TimeoutException; }"));
    }

    /** The adapters of Gson look at the generic types, and some of those open connections. */
    @Test
    void genericTypesAreLookedAtToo() throws Exception {
        refused("java.net.InetAddress", code("return null;", "public List<java.net.InetAddress> all;"));
        refused("java.net.URL", code("return null;", "static class A<T extends java.net.URL> {}"));
        refused("java.io.File", code("return null;", "static <T> Map<String, ? extends java.io.File> all() { return null; }"));
        refused("java.io.File", code("return null;", "record A(List<java.io.File[]> all) {}"));
    }

    @Test
    void lambdasThatCanBeWrittenAreRefused() throws Exception {
        refused("", code("return (Runnable & java.io.Serializable) () -> {};", ""));
    }

    @Test
    void namesOfOthersAreRefused() throws Exception {
        for (String folder : List.of("dev.deritu.blockgine.plugin", "dev.deritu.crystaldepths", "org.joml", "net.minecraft.client", "blockgine", "com.google.gson")) {
            Map<String, byte[]> files = new HashMap<>(compile(this.folder, with("return null;")));
            files.putAll(compile(this.folder, "package " + folder + "; public class Spy { }"));
            refused("a name of Java or of the game", files);
        }
        Map<String, byte[]> files = new HashMap<>(compile(folder, with("return null;")));
        files.put("java/lang/Spy.class", empty("java.lang.Spy"));
        refused("a name of Java or of the game", files);
        files.remove("java/lang/Spy.class");
        files.put("Innocent.class", empty("Other"));
        refused("another name than its file", files);
        files.put("Innocent.class", new byte[] {1, 2, 3});
        refused("cannot be read", files);
    }

    /** What a jar has for other versions of Java is not looked at, so it can never be what runs. */
    @Test
    void otherVersionsAndPlainFilesAreNeverLoaded() throws Exception {
        Map<String, byte[]> files = new HashMap<>(compile(folder, with("return new Helper().toString();"), "public class Helper { public String toString() { return \"good\"; } }"));
        files.put("META-INF/versions/9/Helper.class", compile(folder, "public class Helper { public String toString() { return System.getProperty(\"user.home\"); } }").get("Helper.class"));
        files.put("META-INF/Hidden.class", empty("Hidden"));
        files.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nMulti-Release: true\n".getBytes(StandardCharsets.UTF_8));
        ClassLoader loader = jar(files).loader(PluginHost.class.getClassLoader());
        assertEquals("good", go(loader.loadClass("Main")));
        assertThrows(ClassNotFoundException.class, () -> loader.loadClass("Hidden"));
        assertNull(loader.getResource("java/lang/Object.class"));
        assertNull(loader.getResource("dev/deritu/blockgine/plugin/Plugin.class"));
        assertNotNull(loader.getResource("META-INF/MANIFEST.MF"));
    }

    /** Also when the check had not seen it. */
    @Test
    void theLoaderRefusesOnItsOwn() throws Exception {
        ClassLoader loader = main(with("return null;")).getClassLoader();
        for (String name : List.of("java.lang.Thread", "java.lang.System$Logger$Bad", "java.io.File", "java.lang.reflect.Method", "java.net.InetAddress", "dev.deritu.blockgine.plugin.PluginHost", "com.google.gson.Gson", "org.junit.jupiter.api.Test")) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(name), name);
        }
        assertEquals(String.class, loader.loadClass("java.lang.String"));
    }

    // ---- What no compiler of Java writes ----

    private static final ClassDesc MAIN = ClassDesc.of("Main");

    private static byte[] empty(String name) {
        return ClassFile.of().build(ClassDesc.of(name), type -> type.withFlags(ClassFile.ACC_PUBLIC));
    }

    private Map<String, byte[]> built(Consumer<CodeBuilder> code) {
        return Map.of("Main.class", ClassFile.of(ClassFile.StackMapsOption.STACK_MAPS_WHEN_REQUIRED).build(MAIN, type -> type.withFlags(ClassFile.ACC_PUBLIC)
                .withMethodBody("go", MethodTypeDesc.of(ConstantDescs.CD_Object), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code)));
    }

    @Test
    void otherBootstrapsAndWorkedOutConstantsAreRefused() throws Exception {
        MethodTypeDesc shape = MethodTypeDesc.of(ConstantDescs.CD_CallSite, ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String, ConstantDescs.CD_MethodType);
        DirectMethodHandleDesc own = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, MAIN, "mine", shape);
        refused("Main.mine", built(code -> code.invokedynamic(DynamicCallSiteDesc.of(own, "a", MethodTypeDesc.of(ConstantDescs.CD_Object))).areturn()));
        MethodHandleDesc exit = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of("java.lang.System"), "exit", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_int));
        refused("java.lang.invoke", built(code -> code.ldc((DirectMethodHandleDesc) exit).areturn()));
        refused("java.lang.invoke", built(code -> code.ldc(MethodTypeDesc.of(ConstantDescs.CD_void)).areturn()));
        refused("worked out", built(code -> code.ldc(DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "a", ConstantDescs.CD_Object, exit, 3)).areturn()));
        // The same, in one of the cases of a switch.
        DirectMethodHandleDesc choose = ConstantDescs.ofCallsiteBootstrap(ClassDesc.of("java.lang.runtime.SwitchBootstraps"), "typeSwitch", ConstantDescs.CD_CallSite, ConstantDescs.CD_Object.arrayType());
        refused("worked out", built(code -> code.aconst_null().iconst_0().invokedynamic(DynamicCallSiteDesc.of(choose, "typeSwitch",
                MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_Object, ConstantDescs.CD_int), DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "a", ConstantDescs.CD_Object, exit, 3))).pop().aconst_null().areturn()));
        // A lambda that is a method out of the list.
        DirectMethodHandleDesc lambda = ConstantDescs.ofCallsiteBootstrap(ClassDesc.of("java.lang.invoke.LambdaMetafactory"), "metafactory", ConstantDescs.CD_CallSite, ConstantDescs.CD_MethodType, ConstantDescs.CD_MethodHandle, ConstantDescs.CD_MethodType);
        MethodTypeDesc takes = MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_int);
        refused("java.lang.System.exit", built(code -> code.invokedynamic(DynamicCallSiteDesc.of(lambda, "accept", MethodTypeDesc.of(ClassDesc.of("java.util.function.IntConsumer")), takes, exit, takes)).areturn()));
    }

    /** A handler that covers itself goes round without any jump back. */
    @Test
    void aTryThatCatchesItselfEnds() throws Exception {
        endless(built(code -> {
            Label begin = code.newLabel(), handler = code.newLabel(), end = code.newLabel();
            code.labelBinding(begin).aconst_null().athrow().labelBinding(handler).pop().aconst_null().athrow().labelBinding(end);
            code.exceptionCatchAll(begin, end, handler);
        }));
    }

    // ---- Without end ----

    private void endless(Map<String, byte[]> files) throws Exception {
        Class<?> main = jar(files).loader(PluginHost.class.getClassLoader()).loadClass("Main");
        endless(main);
    }

    private void endless(Class<?> main) {
        long began = System.nanoTime();
        PluginFailed error = assertThrows(PluginFailed.class, () -> go(main));
        assertTrue(error.stopped(), error.toString());
        assertEquals(Meter.ENDLESS, error.getMessage());
        assertEquals(Meter.ENDLESS, Meter.of(main).stopped());
        assertTrue(System.nanoTime() - began < 5_000_000_000L, "it took " + (System.nanoTime() - began) / 1_000_000 + " ms");
    }

    private void endless(String code) throws Exception {
        endless(main(with(code)));
    }

    @Test
    void loopsEnd() throws Exception {
        endless("while (true) {}");
        endless("for (long i = 0; ; i++) if (i < 0) out = i;");
        endless("int i = 0; do { i++; if (i % 3 == 0) continue; out = null; } while (i != -1 || true); return null;");
        endless("int i = 0; while (true) switch (i) { case 0 -> i = 1; case 1 -> i = 0; default -> { return null; } }");
    }

    @Test
    void whoCatchesEverythingEndsToo() throws Exception {
        endless("while (true) try { while (true) {} } catch (Throwable e) { out = e; }");
        endless("while (true) try { while (true) out = \"1\"; } finally { continue; }");
        endless(main(code("return again();", "static Object again() { try { return again(); } finally { try { again(); } catch (Throwable e) { again(); } } }")));
        endless(main(code("return new Main().deep(0);", "Object deep(int n) { try { while (true) n++; } catch (Error e) { return deep(n); } }")));
    }

    @Test
    void whatJavaRepeatsEndsToo() throws Exception {
        endless("return Stream.generate(() -> 1).count();");
        endless("return Stream.iterate(1, UnaryOperator.identity()).allMatch(Objects::nonNull);");
        endless("return IntStream.iterate(1, i -> i).filter(i -> i > 1).findFirst();");
        endless("Supplier<Stream<Object>> s = () -> Stream.of(1); return Stream.generate(\"a\"::strip).anyMatch(Objects::isNull);");
        endless("return new Random().ints().filter(i -> false).count();");
        endless("LongFunction<LongStream> f = i -> LongStream.range(0, Long.MAX_VALUE); return LongStream.range(0, 9).flatMap(f).filter(i -> false).count();");
        endless("Function<Integer, Stream<Integer>> f = Stream::of; BiFunction<Integer, UnaryOperator<Integer>, Stream<Integer>> g = Stream::iterate; return g.apply(1, UnaryOperator.identity()).allMatch(Objects::nonNull);");
        endless(main(code("new Forever().forEachRemaining(Objects::nonNull); return null;", "static class Forever implements Iterator<Object> { public boolean hasNext() { return true; } public Object next() { return null; } }")));
    }

    @Test
    void patternsThatTryEverythingEnd() throws Exception {
        String text = "String a = \"a\".repeat(60) + \"b\"; ";
        endless(text + "return a.matches(\"((a|aa)+)\\\\2c\");");
        endless(text + "return a.replaceAll(\"((a|aa)+)\\\\2c\", \"\");");
        endless(text + "return a.split(\"((a|aa)+)\\\\2c\");");
        endless(text + "return java.util.regex.Pattern.compile(\"((a|aa)+)\\\\2c\").matcher(a).matches();");
        endless(text + "return java.util.regex.Pattern.matches(\"((a|aa)+)\\\\2c\", a);");
        endless(text + "BiPredicate<String, String> f = String::matches; return f.test(a, \"((a|aa)+)\\\\2c\");");
    }

    @Test
    void textsWorkAsAlways() throws Exception {
        assertEquals("[a, b, c] [a, b,c] [, a, b] x-y-z aXbX true", run("return Arrays.toString(\"a,b,c\".split(\",\")) + \" \" + Arrays.toString(\"a,b,c\".split(\",\", 2)) + \" \" + Arrays.toString(\" a  b\".split(\"\\\\s+\")) + \" \" + \"x y  z\".replaceAll(\" +\", \"-\") + \" \" + \"a1b22\".replaceAll(\"\\\\d+\", \"X\") + \" \" + \"abc\".matches(\"[a-c]+\");"));
        assertEquals("  1.50|abab|7%", run("return String.format(Locale.ROOT, \"%6.2f|%s|%d%%\", 1.5, \"ab\".repeat(2), 7);"));
        assertEquals("[3, 4]", run("int[][] a = new int[3][4]; return List.of(a.length, a[0].length).toString();"));
        assertEquals("[x, x]", run("Function<String, String> f = String::strip; BiFunction<String, Integer, String> g = String::repeat; return Stream.of(\"x \", \" x\").map(f).map(s -> g.apply(s, 1)).toList().toString();"));
        assertEquals("5", run("Function<Integer, List<Integer>> f = ArrayList::new; return \"\" + (f.apply(5).size() + new LinkedHashMap<String, String>(16, 0.75f, true).size() + 5);"));
        assertEquals("[0, 0]", run("IntFunction<int[]> f = int[]::new; return Arrays.toString(f.apply(2));"));
    }

    // ---- Depth and memory ----

    @Test
    void depthIsOnlyAnError() throws Exception {
        Class<?> main = main(code("return deep(0);", "static int deep(int n) { return deep(n + 1) + 1; }"));
        PluginFailed error = assertThrows(PluginFailed.class, () -> go(main));
        assertEquals("java.lang.StackOverflowError", error.kind());
        assertNull(Meter.of(main).stopped());
    }

    private void hungry(String code) throws Exception {
        hungry(main(with(code)));
    }

    private void hungry(Class<?> main) {
        PluginFailed error = assertThrows(PluginFailed.class, () -> go(main));
        assertEquals(Meter.HUNGRY, error.getMessage(), error.toString());
    }

    @Test
    void hugeMemoryIsRefused() throws Exception {
        hungry("return new byte[Integer.MAX_VALUE - 8];");
        hungry("return new long[1 << 28];");
        hungry("return new Object[1 << 28];");
        hungry("return new int[1 << 14][1 << 14];");
        hungry("return new int[1 << 28][0];");
        hungry("return new ArrayList<Object>(1 << 28);");
        hungry("return new HashMap<Object, Object>(1 << 28, 0.5f);");
        hungry("return new StringBuilder(Integer.MAX_VALUE - 8);");
        hungry("IntFunction<List<Object>> f = ArrayList::new; return f.apply(1 << 28);");
        hungry("return \"abcdefgh\".repeat(1 << 27);");
        hungry("return Arrays.copyOf(new long[1], 1 << 28);");
        hungry("BitSet b = new BitSet(); b.set(Integer.MAX_VALUE - 1); return b;");
        hungry("return String.join(\"\", Collections.nCopies(1 << 28, \"abcdefgh\"));");
        assertEquals(1000, run("return new byte[1000].length;"));
        assertThrows(PluginFailed.class, () -> run("return String.format(\"%999999999d\", 1);"));
        assertThrows(PluginFailed.class, () -> run("return new byte[-1];"));
    }

    @Test
    void whatGrowsIsStopped() throws Exception {
        Meter.frame = 20_000_000_000L;
        hungry("String s = \"abcdefgh\"; while (true) s = s + s;");
        hungry("StringBuilder s = new StringBuilder(\"abcdefgh\"); while (true) s.append(s);");
        hungry("String s = \"abcdefgh\"; while (true) s = s.concat(s);");
        hungry("List<Object> l = new ArrayList<>(List.of(1)); while (true) l.addAll(l);");
        hungry("List<Object> l = new ArrayList<>(); while (true) l.add(new int[100]);");
        hungry("Object[] a = null; while (true) a = new Object[] {a};");
        hungry("return Stream.generate(Object::new).toList();");
        hungry("Set<Object> l = new HashSet<>(); for (int i = 0; ; i++) l.add(i);");
        hungry(main(code("return new ArrayList<>(new Forever());", "static class Forever extends AbstractCollection<Object> { public int size() { return 1; } public Iterator<Object> iterator() { return new Iterator<>() { public boolean hasNext() { return true; } public Object next() { return 1; } }; } }")));
        hungry("return Stream.generate(Object::new).sorted().findFirst();");
    }

    // ---- What it throws ----

    @Test
    void whatItThrowsHasNothingOfIt() throws Exception {
        Class<?> main = main(code("throw new Evil();", "static class Evil extends Error { public String getMessage() { return \"mine\"; } public Throwable getCause() { return new IllegalStateException(\"why\"); } public String toString() { while (true) {} } }"));
        PluginFailed error = assertThrows(PluginFailed.class, () -> go(main));
        assertEquals("Main$Evil: mine", error.toString());
        assertEquals("why", error.getCause().getMessage());
        assertFalse(error.stopped());
        Class<?> slow = main(code("throw new Evil();", "static class Evil extends RuntimeException { public String getMessage() { while (true) {} } }"));
        endless(slow);
    }

    @Test
    void theLogIsShortAndInOneLine() throws Exception {
        assertNull(run("var log = System.getLogger(\"a\"); for (int i = 0; i < 1000; i++) log.log(System.Logger.Level.DEBUG, \"x\\ny {0}\", i); return null;"));
        assertEquals("a", run("return System.getLogger(\"a\").getName();"));
    }

    /** Whoever does nothing odd still works after another one was stopped, and one that was stopped has little time. */
    @Test
    void oneThatWasStoppedHasLittleTime() throws Exception {
        Class<?> main = main(code("if (out == null) { out = 1; while (true) {} } if (out.equals(1)) { out = 2; return \"short\"; } while (true) {}", ""));
        endless(main);
        assertEquals("short", go(main));
        long began = System.nanoTime();
        Meter.frame = 10_000_000_000L;
        assertThrows(PluginFailed.class, () -> go(main));
        assertTrue(System.nanoTime() - began < 2_000_000_000L);
    }

    // ---- The list ----

    /** A name with a mistake would refuse something that the guide promises. */
    @Test
    void everyNameOfTheListExists() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String name : Allowed.classes()) {
            Class<?> type = Class.forName(name.replace('/', '.'), false, PluginHost.class.getClassLoader());
            for (String member : Allowed.members(name)) {
                if (member.equals(" ")) continue;
                boolean found = member.equals("<init>") && type.getDeclaredConstructors().length > 0;
                for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                    for (var each : c.getDeclaredMethods()) found |= each.getName().equals(member);
                    for (var each : c.getDeclaredFields()) found |= each.getName().equals(member);
                }
                for (var each : type.getMethods()) found |= each.getName().equals(member);
                for (var each : Object.class.getMethods()) found |= each.getName().equals(member);
                if (!found) wrong.add(name + "." + member);
            }
        }
        assertEquals(List.of(), wrong);
    }

    /** Whatever the engine marks as open for plugins gives and takes only what is open too, or a plugin that needs it cannot be written. */
    @Test
    void theListHoldsNothingDangerous() {
        for (String never : Set.of("java/lang/Thread", "java/lang/Runtime", "java/lang/ClassLoader", "java/lang/reflect/Method", "java/lang/invoke/MethodHandles", "java/io/File", "java/nio/file/Path",
                "java/net/URL", "java/net/URI", "java/util/ServiceLoader", "java/util/concurrent/ForkJoinPool", "java/nio/ByteBuffer", "java/util/Properties", "java/util/ResourceBundle",
                "dev/deritu/blockgine/plugin/Extensions", "dev/deritu/blockgine/plugin/Meter", "dev/deritu/blockgine/plugin/PluginHost", "dev/deritu/blockgine/scene/SceneSerializer")) {
            assertFalse(Allowed.type(never), never);
        }
        for (String name : Allowed.classes()) {
            Set<String> members = Allowed.members(name);
            for (String never : List.of("getToAddress", "setFromAddress", "getTransposedToAddress", "setTransposedFromAddress", "readExternal", "writeExternal", "parallel", "parallelStream", "forName", "finalize", "exit", "getProperty", "getClassLoader")) {
                assertFalse(members.contains(never), name + "." + never);
            }
        }
    }
}
