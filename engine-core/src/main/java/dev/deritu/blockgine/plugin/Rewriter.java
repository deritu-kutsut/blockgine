package dev.deritu.blockgine.plugin;

import java.lang.classfile.Attributes;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.SwitchCase;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Puts the checks of a {@link Meter} in the classes that {@link JarCheck} let through: at the start of methods, where code goes back, where it catches
 * errors and where it asks for memory. Nothing of what the code does changes until its time is over.
 */
final class Rewriter {
    private static final ClassDesc GAUGE = ClassDesc.ofInternalName(Allowed.GAUGE), METER = ClassDesc.ofInternalName(Allowed.METER), TEXT = ClassDesc.of("java.lang.CharSequence");
    private static final MethodTypeDesc NOTHING = MethodTypeDesc.of(ConstantDescs.CD_void);

    /** Calls to Java that go to a method of {@link Meter} with the same arguments, and what they are called on as the first one. */
    private static final Map<String, String> INSTEAD = Map.ofEntries(
            Map.entry("java/lang/String.split(Ljava/lang/String;)[Ljava/lang/String;", "split"),
            Map.entry("java/lang/String.split(Ljava/lang/String;I)[Ljava/lang/String;", "split"),
            Map.entry("java/lang/String.matches(Ljava/lang/String;)Z", "matches"),
            Map.entry("java/lang/String.replaceAll(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "replaceAll"),
            Map.entry("java/lang/String.replaceFirst(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "replaceFirst"),
            Map.entry("java/lang/String.repeat(I)Ljava/lang/String;", "repeat"),
            Map.entry("java/lang/String.format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;", "format"),
            Map.entry("java/lang/String.format(Ljava/util/Locale;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;", "format"),
            Map.entry("java/lang/String.formatted([Ljava/lang/Object;)Ljava/lang/String;", "format"),
            Map.entry("java/util/regex/Pattern.matcher(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;", "matcher"),
            Map.entry("java/util/regex/Pattern.split(Ljava/lang/CharSequence;)[Ljava/lang/String;", "split"),
            Map.entry("java/util/regex/Pattern.split(Ljava/lang/CharSequence;I)[Ljava/lang/String;", "split"),
            Map.entry("java/util/regex/Pattern.matches(Ljava/lang/String;Ljava/lang/CharSequence;)Z", "matches"),
            Map.entry("java/lang/System.getLogger(Ljava/lang/String;)Ljava/lang/System$Logger;", "logger"));
    /** Those whose whole numbers say how much memory to take. */
    private static final Set<String> SIZED = Set.of("copyOf", "copyOfRange", "setLength", "ensureCapacity", "nCopies", "newHashMap", "newHashSet", "newLinkedHashMap", "newLinkedHashSet");
    /** Those that copy as much as somebody has. */
    private static final Set<String> BULK = Set.of("addAll", "putAll", "toArray", "toList", "copyOf", "collect");
    private static final Set<String> STREAMS = Set.of("java/util/stream/Stream", "java/util/stream/IntStream", "java/util/stream/LongStream", "java/util/stream/DoubleStream");
    private static final Set<String> TEXTS = Set.of("java/lang/String", "java/lang/StringBuilder", "java/lang/StringBuffer");

    private final JarCheck jar;
    private final ClassFile file;

    Rewriter(JarCheck jar) {
        this.jar = jar;
        file = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(this::info), ClassFile.AttributesProcessingOption.DROP_UNKNOWN_ATTRIBUTES);
    }

    private ClassHierarchyInfo info(ClassDesc type) {
        String name = type.descriptorString();
        name = name.substring(1, name.length() - 1);
        return jar.isInterface(name) ? ClassHierarchyInfo.ofInterface() : ClassHierarchyInfo.ofClass(jar.above(name));
    }

    /** All the classes of the jar by name, with points, and the one that counts for them. */
    Map<String, byte[]> all() {
        Map<String, byte[]> made = new HashMap<>();
        jar.classes.forEach((name, type) -> made.put(name.replace('/', '.'), file.transformClass(type, new Checks(type))));
        made.put(Allowed.GAUGE.replace('/', '.'), gauge());
        return made;
    }

    // ---- The class that counts ----

    /** Its methods give what they get to the {@link Meter} of the plugin, which it asks for once. */
    private byte[] gauge() {
        return file.build(GAUGE, type -> {
            type.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SYNTHETIC);
            type.withField("meter", METER, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL);
            type.withMethodBody(ConstantDescs.CLASS_INIT_NAME, NOTHING, ClassFile.ACC_STATIC, code -> code.ldc(GAUGE)
                    .invokestatic(METER, "of", MethodTypeDesc.of(METER, ConstantDescs.CD_Class)).putstatic(GAUGE, "meter", METER).return_());
            type.withMethodBody("tick", NOTHING, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
                Label more = code.newLabel();
                // if (--meter.left < 0) meter.more();
                code.getstatic(GAUGE, "meter", METER).dup().getfield(METER, "left", ConstantDescs.CD_int).iconst_1().isub()
                        .dup_x1().putfield(METER, "left", ConstantDescs.CD_int).iflt(more).return_()
                        .labelBinding(more).getstatic(GAUGE, "meter", METER).invokevirtual(METER, "more", NOTHING).return_();
            });
            for (var method : Meter.class.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(Meter.Called.class)) continue;
                MethodTypeDesc shape = MethodTypeDesc.of(desc(method.getReturnType()), Arrays.stream(method.getParameterTypes()).map(Rewriter::desc).toList());
                type.withMethodBody(method.getName(), shape, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
                    code.getstatic(GAUGE, "meter", METER);
                    for (int i = 0; i < shape.parameterCount(); i++) code.loadLocal(TypeKind.from(shape.parameterType(i)), code.parameterSlot(i));
                    code.invokevirtual(METER, method.getName(), shape).return_(TypeKind.from(shape.returnType()));
                });
            }
        });
    }

    private static ClassDesc desc(Class<?> type) {
        return type.describeConstable().orElseThrow();
    }

    private static void call(CodeBuilder code, String name, ClassDesc gives, ClassDesc... takes) {
        code.invokestatic(GAUGE, name, MethodTypeDesc.of(gives, takes));
    }

    private static void tick(CodeBuilder code) {
        call(code, "tick", ConstantDescs.CD_void);
    }

    /** With how many there will be on the stack, which stays there. */
    private static void room(CodeBuilder code, int bytes) {
        code.dup().loadConstant(bytes);
        call(code, "room", ConstantDescs.CD_void, ConstantDescs.CD_int, ConstantDescs.CD_int);
    }

    // ---- Calls ----

    /** A call to something outside of the jar, and what has to be done around it. */
    private record Outside(String owner, String name, MethodTypeDesc type, boolean fixed) {
        String instead() {
            return INSTEAD.get(owner + "." + name + type.descriptorString());
        }

        private String gives() {
            String text = type.returnType().descriptorString();
            return text.startsWith("L") ? text.substring(1, text.length() - 1) : "";
        }

        /** How many bytes for each one that its whole numbers ask for, or 0. */
        int sized() {
            if (type.parameterList().stream().noneMatch(ConstantDescs.CD_int::equals)) return 0;
            if (owner.equals("java/util/BitSet")) return name.equals("set") || name.equals("flip") || name.equals("<init>") ? 1 : 0;
            if (!owner.startsWith("java/")) return 0;
            boolean text = TEXTS.contains(owner) || owner.equals("java/io/ByteArrayOutputStream");
            if (name.equals("<init>")) return text ? 2 : owner.startsWith("java/util/") && !owner.startsWith("java/util/concurrent/") ? 8 : 0;
            return SIZED.contains(name) ? text ? 2 : 8 : 0;
        }

        boolean bulk() {
            if (!owner.startsWith("java/")) return false;
            return BULK.contains(name) || name.equals("<init>") && owner.startsWith("java/util/") && type.parameterCount() > 0 && !type.parameterType(0).isPrimitive();
        }

        /** Whether it gives a text that may have grown. One number more never matters. */
        boolean grows() {
            return owner.startsWith("java/") && TEXTS.contains(gives()) && !(name.equals("append") && type.parameterType(0).isPrimitive());
        }

        /** Whether a stream begins here, which may have no end. */
        boolean flows() {
            return STREAMS.contains(gives()) && (fixed || !STREAMS.contains(owner));
        }

        boolean plain() {
            return instead() == null && sized() == 0 && !bulk() && !grows() && !flows();
        }
    }

    private Outside outside(String owner, String name, MethodTypeDesc type, boolean fixed) {
        String found = owner.startsWith("[") ? null : jar.from(owner, name, type.descriptorString());
        return found == null ? null : new Outside(found, name, type, fixed);
    }

    /** {@code how} is the call as it was. */
    private static void call(CodeBuilder code, Outside to, Runnable how) {
        if (to.bulk()) {
            boolean alone = to.type.parameterCount() == 0;
            if (alone ? !to.fixed : !to.type.parameterType(to.type.parameterCount() - 1).isPrimitive()) code.dup();
            else code.aconst_null();
            call(code, "heavy", ConstantDescs.CD_void, ConstantDescs.CD_Object);
        }
        int bytes = to.sized();
        if (bytes > 0) {
            int first = to.type.parameterList().indexOf(ConstantDescs.CD_int), count = to.type.parameterCount();
            int[] kept = new int[count];
            for (int i = count - 1; i >= first; i--) {
                TypeKind kind = TypeKind.from(to.type.parameterType(i));
                code.storeLocal(kind, kept[i] = code.allocateLocal(kind));
            }
            for (int i = first; i < count; i++) {
                code.loadLocal(TypeKind.from(to.type.parameterType(i)), kept[i]);
                if (to.type.parameterType(i).equals(ConstantDescs.CD_int)) room(code, bytes);
            }
        }
        String instead = to.instead();
        if (instead != null) {
            MethodTypeDesc type = to.fixed ? to.type : to.type.insertParameterTypes(0, ClassDesc.ofInternalName(to.owner));
            code.invokestatic(GAUGE, instead, type);
        } else {
            how.run();
        }
        if (to.grows()) grew(code);
        if (to.flows()) {
            code.invokestatic(GAUGE, "watch", MethodTypeDesc.of(to.type.returnType(), to.type.returnType()));
        }
    }

    private static void grew(CodeBuilder code) {
        code.dup();
        call(code, "grew", ConstantDescs.CD_void, TEXT);
    }

    // ---- The classes ----

    /** One for each class. */
    private final class Checks implements ClassTransform {
        private final ClassModel type;
        private final boolean closed;
        /** Methods of Java used as a value that need something around them, and the method made for each. */
        private final Map<DirectMethodHandleDesc, DirectMethodHandleDesc> bridges = new HashMap<>();

        Checks(ClassModel type) {
            this.type = type;
            String above = type.superclass().orElseThrow().asInternalName();
            closed = type.flags().has(AccessFlag.FINAL) && type.interfaces().isEmpty() && (above.equals("java/lang/Object") || above.equals("java/lang/Record"));
        }

        @Override
        public void accept(ClassBuilder out, ClassElement element) {
            if (!(element instanceof MethodModel method) || method.code().isEmpty()) {
                out.with(element);
                return;
            }
            out.transformMethod(method, (made, part) -> {
                if (part instanceof CodeModel code) made.transformCode(code, new Code(method, method.findAttribute(Attributes.code()).orElseThrow()));
                else made.with((MethodElement) part);
            });
        }

        @Override
        public void atEnd(ClassBuilder out) {
            bridges.forEach((from, to) -> {
                MethodTypeDesc shape = to.invocationType();
                out.withMethodBody(to.methodName(), shape, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC, code -> {
                    tick(code);
                    boolean made = from.kind() == DirectMethodHandleDesc.Kind.CONSTRUCTOR;
                    if (made) code.new_(from.owner()).dup();
                    for (int i = 0; i < shape.parameterCount(); i++) code.loadLocal(TypeKind.from(shape.parameterType(i)), code.parameterSlot(i));
                    MethodTypeDesc type = MethodTypeDesc.ofDescriptor(from.lookupDescriptor());
                    call(code, outside(from), () -> {
                        switch (from.kind()) {
                            case CONSTRUCTOR -> code.invokespecial(from.owner(), "<init>", type);
                            case STATIC, INTERFACE_STATIC -> code.invokestatic(from.owner(), from.methodName(), type, from.isOwnerInterface());
                            case INTERFACE_VIRTUAL -> code.invokeinterface(from.owner(), from.methodName(), type);
                            default -> code.invokevirtual(from.owner(), from.methodName(), type);
                        }
                    });
                    code.return_(TypeKind.from(shape.returnType()));
                });
            });
        }

        private Outside outside(DirectMethodHandleDesc handle) {
            boolean made = handle.kind() == DirectMethodHandleDesc.Kind.CONSTRUCTOR;
            String owner = handle.owner().descriptorString();
            if (owner.startsWith("[") || handle.lookupDescriptor().indexOf('(') < 0) return null;
            boolean fixed = handle.kind() == DirectMethodHandleDesc.Kind.STATIC || handle.kind() == DirectMethodHandleDesc.Kind.INTERFACE_STATIC;
            return Rewriter.this.outside(owner.substring(1, owner.length() - 1), made ? "<init>" : handle.methodName(), MethodTypeDesc.ofDescriptor(handle.lookupDescriptor()), fixed);
        }

        private ConstantDesc bridged(ConstantDesc value) {
            if (!(value instanceof DirectMethodHandleDesc handle)) return value;
            Outside to = outside(handle);
            if (to == null || to.plain()) return value;
            boolean inside = type.flags().has(AccessFlag.INTERFACE);
            return bridges.computeIfAbsent(handle, h -> MethodHandleDesc.ofMethod(inside ? DirectMethodHandleDesc.Kind.INTERFACE_STATIC : DirectMethodHandleDesc.Kind.STATIC,
                    type.thisClass().asSymbol(), "blockgine$" + bridges.size(), h.invocationType()));
        }

        /** Whether nobody but the code of the plugin can call a method again and again. */
        private boolean called(MethodModel method) {
            String name = method.methodName().stringValue(), shape = method.methodType().stringValue();
            if (jar.handles.contains(type.thisClass().asInternalName() + "." + name + shape)) return false;
            if (method.flags().has(AccessFlag.PRIVATE) || method.flags().has(AccessFlag.STATIC) || name.equals("<init>")) return true;
            return closed && !Allowed.object(name + shape);
        }

        private final class Code implements CodeTransform {
            private final CodeAttribute code;
            private final boolean enters;
            private final List<ExceptionCatch> catches = new ArrayList<>();
            /** Where each handler begins, with the marks before and after the check there. */
            private final TreeMap<Integer, Label[]> holes = new TreeMap<>();
            private int at;

            Code(MethodModel method, CodeAttribute code) {
                this.code = code;
                boolean calls = false;
                for (CodeElement each : code) {
                    if (each instanceof ExceptionCatch caught) holes.put(code.labelToBci(caught.handler()), null);
                    if (each instanceof InvokeInstruction call) calls |= !(call.name().equalsString("<init>") && (call.owner().name().equalsString("java/lang/Object") || call.owner().name().equalsString("java/lang/Record")));
                }
                enters = calls || !called(method);
            }

            @Override
            public void atStart(CodeBuilder out) {
                if (enters) tick(out);
            }

            @Override
            public void accept(CodeBuilder out, CodeElement element) {
                if (element instanceof ExceptionCatch caught) {
                    catches.add(caught);
                    return;
                }
                if (!(element instanceof Instruction instruction)) {
                    out.with(element);
                    return;
                }
                if (holes.containsKey(at) && holes.get(at) == null) {
                    Label[] marks = {out.newLabel(), out.newLabel()};
                    holes.put(at, marks);
                    out.labelBinding(marks[0]).dup();
                    call(out, "caught", ConstantDescs.CD_void, ConstantDescs.CD_Throwable);
                    out.labelBinding(marks[1]);
                }
                instruction(out, instruction);
                at += instruction.sizeInBytes();
            }

            private boolean back(Label to) {
                return code.labelToBci(to) <= at;
            }

            private boolean back(Label rest, List<SwitchCase> cases) {
                return back(rest) || cases.stream().anyMatch(each -> back(each.target()));
            }

            private void instruction(CodeBuilder out, Instruction instruction) {
                switch (instruction) {
                    case BranchInstruction branch when back(branch.target()) -> {
                        tick(out);
                        out.with(instruction);
                    }
                    case TableSwitchInstruction choice when back(choice.defaultTarget(), choice.cases()) -> {
                        tick(out);
                        out.with(instruction);
                    }
                    case LookupSwitchInstruction choice when back(choice.defaultTarget(), choice.cases()) -> {
                        tick(out);
                        out.with(instruction);
                    }
                    case NewPrimitiveArrayInstruction made -> {
                        room(out, made.typeKind().slotSize() == 2 ? 8 : made.typeKind() == TypeKind.BYTE || made.typeKind() == TypeKind.BOOLEAN ? 1 : 4);
                        out.with(instruction);
                    }
                    case NewReferenceArrayInstruction made -> {
                        room(out, 8);
                        out.with(instruction);
                    }
                    case NewMultiArrayInstruction made -> {
                        int[] sizes = new int[made.dimensions()];
                        for (int i = sizes.length - 1; i >= 0; i--) out.istore(sizes[i] = out.allocateLocal(TypeKind.INT));
                        out.iload(sizes[0]);
                        for (int i = 1; i < sizes.length; i++) {
                            out.iload(sizes[i]);
                            call(out, "times", ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int);
                        }
                        room(out, 8);
                        out.pop();
                        for (int size : sizes) out.iload(size);
                        out.with(instruction);
                    }
                    case InvokeInstruction call -> {
                        Outside to = Rewriter.this.outside(call.owner().asInternalName(), call.name().stringValue(), call.typeSymbol(), call.opcode() == Opcode.INVOKESTATIC);
                        if (to == null || to.plain()) out.with(instruction);
                        else call(out, to, () -> out.with(instruction));
                    }
                    case InvokeDynamicInstruction dynamic -> {
                        DirectMethodHandleDesc maker = dynamic.bootstrapMethod();
                        if (maker.owner().displayName().equals("LambdaMetafactory")) {
                            ConstantDesc[] values = dynamic.bootstrapArgs().stream().map(Checks.this::bridged).toArray(ConstantDesc[]::new);
                            out.invokedynamic(DynamicCallSiteDesc.of(maker, dynamic.name().stringValue(), dynamic.typeSymbol(), values));
                        } else {
                            out.with(instruction);
                            if (maker.owner().displayName().equals("StringConcatFactory")) grew(out);
                        }
                    }
                    default -> out.with(instruction);
                }
            }

            /** The checks where something was caught are out of every "try", or the code could catch what they throw, again and again. */
            @Override
            public void atEnd(CodeBuilder out) {
                for (ExceptionCatch caught : catches) {
                    Label from = caught.tryStart();
                    int start = code.labelToBci(from), end = code.labelToBci(caught.tryEnd());
                    for (var hole : holes.subMap(start, true, end, false).entrySet()) {
                        if (hole.getValue() == null) continue;
                        if (hole.getKey() > start) add(out, from, hole.getValue()[0], caught);
                        from = hole.getValue()[1];
                    }
                    add(out, from, caught.tryEnd(), caught);
                }
            }

            private void add(CodeBuilder out, Label from, Label to, ExceptionCatch caught) {
                if (caught.catchType().isPresent()) out.exceptionCatch(from, to, caught.handler(), caught.catchType().get());
                else out.exceptionCatchAll(from, to, caught.handler());
            }
        }
    }
}
