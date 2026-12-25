package dev.deritu.blockgine.plugin;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the code of a contained plugin may name, from {@code contained.txt}: whatever is not there is refused. Names are the ones of class files,
 * such as {@code java/lang/String}.
 */
final class Allowed {
    /** The counter that each contained plugin has in its own loader. {@link Rewriter} makes it. */
    static final String GAUGE = "blockgine/Gauge", METER = Meter.class.getName().replace('.', '/');
    /**
     * What Java itself asks for to join a lambda, a text, a record or a switch. The loader gives them, but no code may name them: {@link JarCheck}
     * only takes them where a compiler puts them.
     */
    private static final Set<String> LINKING = Set.of("java/lang/invoke/LambdaMetafactory", "java/lang/invoke/StringConcatFactory", "java/lang/runtime/ObjectMethods",
            "java/lang/runtime/SwitchBootstraps", "java/lang/invoke/ConstantBootstraps", "java/lang/invoke/CallSite", "java/lang/invoke/MethodHandle",
            "java/lang/invoke/MethodHandles", "java/lang/invoke/MethodHandles$Lookup", "java/lang/invoke/MethodType", "java/lang/invoke/TypeDescriptor",
            "java/lang/constant/ClassDesc", "java/lang/Enum$EnumDesc");
    /** No jar may have classes with these names: they would pass for those of Java or of the game. */
    private static final String[] RESERVED = {"java/", "javax/", "jdk/", "sun/", "com/sun/", "blockgine/", "dev/deritu/blockgine/", "dev/deritu/crystaldepths/", "org/joml/",
            "com/google/gson/", "net/minecraft/", "com/mojang/", "net/fabricmc/", "org/spongepowered/", "org/lwjgl/"};

    /** The members of each class, or an empty set for all of them. */
    private static final Map<String, Set<String>> CLASSES = read();
    private static final Set<String> ALL = Set.of();

    private static final Map<Class<?>, Map<String, Integer>> MEMBERS = new ConcurrentHashMap<>();

    private Allowed() {}

    private static Map<String, Set<String>> read() {
        Map<String, Set<String>> read = new HashMap<>();
        try (InputStream in = Allowed.class.getResourceAsStream("/blockgine/contained.txt")) {
            String folder = "";
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                if (line.isBlank() || line.startsWith("#")) continue;
                if (line.startsWith("in ")) {
                    folder = line.substring(3).strip().replace('.', '/') + "/";
                    continue;
                }
                int colon = line.indexOf(':');
                String name = folder + line.substring(0, colon), members = line.substring(colon + 1).strip();
                boolean all = members.equals("*");
                if (all && !name.startsWith("dev/deritu/blockgine/")) throw new IllegalStateException("Its members have to be written one by one: " + name);
                Set<String> names = members.isEmpty() ? Set.of(" ") : Set.of(members.split(" +"));
                if (read.put(name, all ? Set.of() : names) != null) throw new IllegalStateException("Twice in the list: " + name);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Map.copyOf(read);
    }

    static Set<String> classes() {
        return CLASSES.keySet();
    }

    static Set<String> members(String type) {
        return CLASSES.get(type);
    }

    /** Whether every object has this method, so that Java itself may call it. */
    static boolean object(String full) {
        return declared(Object.class).containsKey(full);
    }

    static boolean reserved(String type) {
        for (String start : RESERVED) if (type.startsWith(start)) return true;
        return false;
    }

    /** Whether code may name this class of Java or of the engine. */
    static boolean type(String name) {
        return CLASSES.containsKey(name);
    }

    /** What the loader of a contained plugin gives from outside of its jar. */
    static boolean loads(String name) {
        return type(name) || LINKING.contains(name) || name.equals(METER);
    }

    private static boolean lists(Class<?> type, String member) {
        Set<String> names = CLASSES.get(type.getName().replace('.', '/'));
        return names != null && (names.equals(ALL) || names.contains(member));
    }

    /** What a class itself declares and others may reach, as name and descriptor, with its modifiers. */
    private static Map<String, Integer> declared(Class<?> type) {
        return MEMBERS.computeIfAbsent(type, t -> {
            Map<String, Integer> found = new HashMap<>();
            for (Method method : t.getDeclaredMethods()) found.put(method.getName() + descriptor(method.getReturnType(), method.getParameterTypes()), method.getModifiers());
            for (Constructor<?> maker : t.getDeclaredConstructors()) found.put("<init>" + descriptor(void.class, maker.getParameterTypes()), maker.getModifiers());
            for (Field field : t.getDeclaredFields()) found.put(field.getName() + field.getType().descriptorString(), field.getModifiers());
            found.values().removeIf(modifiers -> !Modifier.isPublic(modifiers) && !Modifier.isProtected(modifiers));
            return found;
        });
    }

    private static String descriptor(Class<?> gives, Class<?>[] takes) {
        StringBuilder text = new StringBuilder("(");
        for (Class<?> type : takes) text.append(type.descriptorString());
        return text.append(')').append(gives.descriptorString()).toString();
    }

    /**
     * Whether code may use this member through a class from outside of the jar. {@code member} is its name and {@code full} the name with the
     * descriptor. The one that Java would find has to be in the list, by itself or because it only does what a listed one of the same shape promises.
     */
    static boolean member(Class<?> owner, String member, String full) {
        Class<?> declares = finds(owner, full);
        if (declares == null) return false;
        if (lists(declares, member)) return true;
        // The list names what StringBuilder takes from a class that nobody sees as its own.
        if (!Modifier.isPublic(declares.getModifiers())) for (Class<?> c = owner; c != null && c != declares; c = c.getSuperclass()) if (lists(c, member)) return true;
        if (member.equals("<init>") || full.indexOf('(') < 0 || Modifier.isStatic(declared(declares).get(full))) return false;
        for (Class<?> above : above(owner, new HashSet<>())) {
            Integer modifiers = lists(above, member) ? declared(above).get(full) : null;
            if (modifiers != null && !Modifier.isStatic(modifiers)) return true;
        }
        return false;
    }

    /** Where Java finds a member: in the class, in those that it extends and then in its interfaces. */
    private static Class<?> finds(Class<?> owner, String full) {
        for (Class<?> c = owner; c != null; c = full.startsWith("<init>") ? null : c.getSuperclass()) if (declared(c).containsKey(full)) return c;
        if (full.startsWith("<init>")) return null;
        for (Class<?> above : above(owner, new HashSet<>())) if (declared(above).containsKey(full)) return above;
        return owner.isInterface() && declared(Object.class).containsKey(full) ? Object.class : null;
    }

    private static Set<Class<?>> above(Class<?> type, Set<Class<?>> found) {
        if (type == null || !found.add(type)) return found;
        above(type.getSuperclass(), found);
        for (Class<?> each : type.getInterfaces()) above(each, found);
        return found;
    }
}
