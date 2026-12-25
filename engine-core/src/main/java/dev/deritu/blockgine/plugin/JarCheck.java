package dev.deritu.blockgine.plugin;

import java.lang.classfile.Attribute;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RecordComponentInfo;
import java.lang.classfile.attribute.SignatureAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ConvertInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.MonitorInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.NopInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.classfile.instruction.ThrowInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicConstantDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads every class of a jar, without running any, and refuses the first thing that {@link Allowed} does not have. It goes by what the code uses and
 * not by what it might do, and whatever it does not know it refuses too.
 */
final class JarCheck {
    private static final int OLDEST = ClassFile.JAVA_8_VERSION, MAX_CLASSES = 5000, MAX_BYTES = 16 << 20;
    private static final Pattern NAMED = Pattern.compile("L([^;]+);"), GENERIC = Pattern.compile("(?<![\\w/$.])L([\\w/$]+)(?=[;<])");

    /** Why a jar is not taken. The text says what and where. */
    static final class Refused extends IllegalArgumentException {
        private Refused(String text) {
            super(text);
        }
    }

    final Map<String, ClassModel> classes = new HashMap<>();
    /** The methods that the code gives as a value, as class.name with the descriptor. */
    final Set<String> handles = new HashSet<>();
    private final ClassLoader outside;
    private final Map<String, String> known = new HashMap<>();
    private String where = "";

    /** {@code outside} is where the classes of Java and of the engine come from. */
    private JarCheck(ClassLoader outside) {
        this.outside = outside;
    }

    /** Throws {@link Refused}. The files are those of the jar by name. */
    static JarCheck of(Map<String, byte[]> files, ClassLoader outside) {
        JarCheck check = new JarCheck(outside);
        try {
            check.read(files);
            for (ClassModel each : check.classes.values()) check.type(each);
        } catch (Refused e) {
            throw e;
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            throw new Refused("a class that cannot be read, in " + check.where);
        }
        return check;
    }

    private void read(Map<String, byte[]> files) {
        long total = 0;
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            String name = file.getKey();
            // Nothing of the versions for other Javas is ever loaded, nor does a module mean anything here.
            if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) continue;
            where = name.substring(0, name.length() - 6);
            total += file.getValue().length;
            if (total > MAX_BYTES || classes.size() >= MAX_CLASSES) throw new Refused("too many classes");
            ClassModel read = ClassFile.of().parse(file.getValue());
            if (!read.thisClass().asInternalName().equals(where)) throw new Refused("a class with another name than its file, in " + where);
            if (Allowed.reserved(where)) throw new Refused("a class with a name of Java or of the game: " + where.replace('/', '.'));
            classes.put(where, read);
        }
    }

    private Refused refuse(String what) {
        return new Refused(what + " in " + where.replace('/', '.'));
    }

    // ---- Names ----

    private void name(String internal) {
        if (internal.startsWith("[")) descriptor(internal);
        else if (!classes.containsKey(internal) && !Allowed.type(internal)) throw refuse(internal.replace('/', '.'));
    }

    private void type(ClassEntry entry) {
        name(entry.asInternalName());
    }

    private void type(ClassDesc desc) {
        descriptor(desc.descriptorString());
    }

    /** Every class of a descriptor. */
    private void descriptor(String text) {
        Matcher names = NAMED.matcher(text);
        for (int at = 0; at < text.length(); ) {
            char c = text.charAt(at);
            if (c != 'L') {
                at++;
                continue;
            }
            if (!names.find(at) || names.start() != at) throw refuse("a type that cannot be read");
            name(names.group(1));
            at = names.end();
        }
    }

    /**
     * The same for a signature, where a letter alone may be the name of a type variable. What is missing here the loader refuses when somebody
     * reads the signature.
     */
    private void signature(String text) {
        Matcher names = GENERIC.matcher(text);
        while (names.find()) name(names.group(1));
    }

    private void member(String owner, String member, String descriptor) {
        String key = owner + "." + member + descriptor;
        String wrong = known.get(key);
        if (wrong == null) known.put(key, wrong = wrong(owner, member, descriptor) ? owner.replace('/', '.') + (member.equals("<init>") ? "" : "." + member) : "");
        if (!wrong.isEmpty()) throw refuse(wrong);
        descriptor(descriptor);
    }

    private boolean wrong(String owner, String member, String descriptor) {
        if (owner.startsWith("[")) {
            descriptor(owner);
            return descriptor.indexOf('(') < 0 || !Allowed.member(Object.class, member, member + descriptor);
        }
        ClassModel own = classes.get(owner);
        if (own == null) {
            name(owner);
            return !Allowed.member(outside(owner), member, member + descriptor);
        }
        return !own(owner, member, descriptor, 0);
    }

    /** Whether a class of the jar has it, or takes from outside something allowed. */
    private boolean own(String owner, String member, String descriptor, int depth) {
        // A circle of classes is an error that Java finds later.
        if (depth > 100) return false;
        ClassModel type = classes.get(owner);
        if (type == null) return Allowed.type(owner) && Allowed.member(outside(owner), member, member + descriptor);
        boolean field = descriptor.indexOf('(') < 0;
        if (field) for (FieldModel each : type.fields()) if (each.fieldName().equalsString(member) && each.fieldType().equalsString(descriptor)) return true;
        if (!field) for (MethodModel each : type.methods()) if (each.methodName().equalsString(member) && each.methodType().equalsString(descriptor)) return true;
        if (member.equals("<init>")) return false;
        if (type.superclass().isPresent() && own(type.superclass().get().asInternalName(), member, descriptor, depth + 1)) return true;
        for (ClassEntry each : type.interfaces()) if (own(each.asInternalName(), member, descriptor, depth + 1)) return true;
        return false;
    }

    private Class<?> outside(String name) {
        try {
            return Class.forName(name.replace('/', '.'), false, outside);
        } catch (ClassNotFoundException e) {
            throw refuse(name.replace('/', '.'));
        }
    }

    // ---- What a class has ----

    private void type(ClassModel type) {
        where = type.thisClass().asInternalName();
        if (type.majorVersion() < OLDEST || type.majorVersion() > ClassFile.latestMajorVersion() || type.minorVersion() != 0) throw refuse("a version of Java that is not from 8 to " + (ClassFile.latestMajorVersion() - 44) + ",");
        if (type.superclass().isEmpty()) throw refuse("no class above");
        type(type.superclass().get());
        type.interfaces().forEach(this::type);
        signatures(type.attributes());
        type.findAttribute(Attributes.record()).ifPresent(record -> {
            for (RecordComponentInfo part : record.components()) {
                descriptor(part.descriptor().stringValue());
                signatures(part.attributes());
            }
        });
        for (FieldModel field : type.fields()) {
            descriptor(field.fieldType().stringValue());
            signatures(field.attributes());
        }
        for (MethodModel method : type.methods()) {
            int flags = method.flags().flagsMask();
            if ((flags & ClassFile.ACC_NATIVE) != 0) throw refuse("a native method");
            if ((flags & ClassFile.ACC_SYNCHRONIZED) != 0) throw refuse("synchronized");
            if (method.methodName().equalsString("finalize") && method.methodType().equalsString("()V")) throw refuse("finalize");
            descriptor(method.methodType().stringValue());
            signatures(method.attributes());
            method.findAttribute(Attributes.exceptions()).ifPresent(thrown -> thrown.exceptions().forEach(this::type));
            method.code().ifPresent(this::code);
        }
    }

    private void signatures(List<Attribute<?>> attributes) {
        for (Attribute<?> each : attributes) if (each instanceof SignatureAttribute found) signature(found.signature().stringValue());
    }

    private void code(CodeModel code) {
        for (CodeElement element : code) {
            if (element instanceof ExceptionCatch caught) caught.catchType().ifPresent(this::type);
            else if (element instanceof Instruction instruction) instruction(instruction);
        }
    }

    private void instruction(Instruction instruction) {
        switch (instruction) {
            case InvokeInstruction call -> member(call.method());
            case FieldInstruction field -> member(field.field());
            case InvokeDynamicInstruction dynamic -> dynamic(dynamic);
            case NewObjectInstruction made -> type(made.className());
            case NewReferenceArrayInstruction made -> type(made.componentType());
            case NewMultiArrayInstruction made -> type(made.arrayType());
            case TypeCheckInstruction check -> type(check.type());
            case ConstantInstruction.LoadConstantInstruction constant -> constant(constant.constantValue());
            // A small number, or null.
            case ConstantInstruction i -> { }
            case ArrayLoadInstruction i -> { }
            case ArrayStoreInstruction i -> { }
            case BranchInstruction i -> { }
            case ConvertInstruction i -> { }
            case IncrementInstruction i -> { }
            case LoadInstruction i -> { }
            case LookupSwitchInstruction i -> { }
            case NewPrimitiveArrayInstruction i -> { }
            case NopInstruction i -> { }
            case OperatorInstruction i -> { }
            case ReturnInstruction i -> { }
            case StackInstruction i -> { }
            case StoreInstruction i -> { }
            case TableSwitchInstruction i -> { }
            case ThrowInstruction i -> { }
            // Everything has to come back in the thread that called it, and a lock may never open.
            case MonitorInstruction i -> throw refuse("synchronized");
            default -> throw refuse("an instruction that is not used any more");
        }
    }

    private void member(MemberRefEntry entry) {
        member(entry.owner().asInternalName(), entry.name().stringValue(), entry.type().stringValue());
    }

    private void constant(ConstantDesc value) {
        switch (value) {
            case String s -> { }
            case Integer i -> { }
            case Long l -> { }
            case Float f -> { }
            case Double d -> { }
            case ClassDesc type -> type(type);
            // A method as a value could be called by its name, and one worked out by code could be anything.
            default -> throw refuse(value instanceof DynamicConstantDesc<?> ? "a constant that is worked out" : "java.lang.invoke");
        }
    }

    // ---- What Java joins while it runs ----

    private void dynamic(InvokeDynamicInstruction call) {
        DirectMethodHandleDesc maker = call.bootstrapMethod();
        String who = maker.owner().descriptorString() + maker.methodName();
        type(call.typeSymbol());
        List<ConstantDesc> values = call.bootstrapArgs();
        switch (who) {
            case "Ljava/lang/invoke/LambdaMetafactory;metafactory", "Ljava/lang/invoke/LambdaMetafactory;altMetafactory" -> {
                for (ConstantDesc value : values) {
                    switch (value) {
                        case MethodTypeDesc type -> type(type);
                        case DirectMethodHandleDesc handle -> handle(handle);
                        case ClassDesc type -> type(type);
                        // The flags. The first one is for lambdas that can be written to a file, which would need the classes that do it.
                        case Integer flags when (flags & java.lang.invoke.LambdaMetafactory.FLAG_SERIALIZABLE) == 0 || !who.endsWith("altMetafactory") -> { }
                        default -> throw refuse("a lambda of another kind");
                    }
                }
            }
            case "Ljava/lang/invoke/StringConcatFactory;makeConcat", "Ljava/lang/invoke/StringConcatFactory;makeConcatWithConstants" -> values.forEach(this::constant);
            case "Ljava/lang/runtime/ObjectMethods;bootstrap" -> {
                for (ConstantDesc value : values) {
                    if (value instanceof DirectMethodHandleDesc handle) handle(handle);
                    else constant(value);
                }
            }
            case "Ljava/lang/runtime/SwitchBootstraps;typeSwitch", "Ljava/lang/runtime/SwitchBootstraps;enumSwitch" -> values.forEach(this::label);
            default -> throw refuse(maker.owner().packageName() + "." + maker.owner().displayName() + "." + maker.methodName());
        }
    }

    /** One case of a switch. That of a value of an enum comes as calls to describe it, with nothing but names inside. */
    private void label(ConstantDesc value) {
        if (value instanceof Enum.EnumDesc<?> each) {
            type(each.constantType());
            return;
        }
        if (!(value instanceof DynamicConstantDesc<?> made)) {
            constant(value);
            return;
        }
        List<ConstantDesc> parts = made.bootstrapArgsList();
        boolean right = made.bootstrapMethod().equals(ConstantDescs.BSM_INVOKE) && !parts.isEmpty() && parts.getFirst() instanceof DirectMethodHandleDesc handle
                && handle.methodName().equals("of") && (handle.owner().descriptorString().equals("Ljava/lang/constant/ClassDesc;") || handle.owner().descriptorString().equals("Ljava/lang/Enum$EnumDesc;"));
        if (!right) throw refuse("a constant that is worked out");
        for (ConstantDesc part : parts.subList(1, parts.size())) label(part);
    }

    private void type(MethodTypeDesc type) {
        descriptor(type.descriptorString());
    }

    private void handle(DirectMethodHandleDesc handle) {
        String descriptor = handle.lookupDescriptor();
        String owner = handle.owner().descriptorString(), name = handle.kind() == DirectMethodHandleDesc.Kind.CONSTRUCTOR ? "<init>" : handle.methodName();
        if (!owner.startsWith("[")) owner = owner.substring(1, owner.length() - 1);
        member(owner, name, descriptor);
        handles.add(owner + "." + name + descriptor);
    }

    /** What {@link Rewriter} needs to join two types: the class above, or null for an interface. */
    ClassDesc above(String name) {
        ClassModel own = classes.get(name);
        if (own != null) return (own.flags().flagsMask() & ClassFile.ACC_INTERFACE) != 0 ? null : own.superclass().orElseThrow().asSymbol();
        Class<?> type = outside(name);
        return type.isInterface() ? null : type == Object.class ? null : type.getSuperclass().describeConstable().orElseThrow();
    }

    /** The class from outside that a method called on {@code owner} belongs to, or null if the jar has it. */
    String from(String owner, String name, String descriptor) {
        ClassModel own = classes.get(owner);
        if (own == null) return owner;
        for (MethodModel each : own.methods()) if (each.methodName().equalsString(name) && each.methodType().equalsString(descriptor)) return null;
        if (name.equals("<init>")) return null;
        String above = own.superclass().orElseThrow().asInternalName(), found = has(above, name, descriptor) ? from(above, name, descriptor) : null;
        for (ClassEntry each : own.interfaces()) if (found == null && has(each.asInternalName(), name, descriptor)) found = from(each.asInternalName(), name, descriptor);
        return found;
    }

    private boolean has(String owner, String name, String descriptor) {
        return classes.containsKey(owner) || Allowed.member(outside(owner), name, name + descriptor);
    }

    boolean isInterface(String name) {
        ClassModel own = classes.get(name);
        return own != null ? (own.flags().flagsMask() & ClassFile.ACC_INTERFACE) != 0 : outside(name).isInterface();
    }
}
