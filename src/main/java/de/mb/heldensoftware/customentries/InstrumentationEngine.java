package de.mb.heldensoftware.customentries;

import org.objectweb.asm.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Created by Markus on 29.03.2017.
 */
public class InstrumentationEngine {

    private final String classname;
    private final HashMap<String, List<MethodSelector>> methodInstrumentation = new HashMap<>();
    private final HashSet<String> foundMethods = new HashSet<>();

    public InstrumentationEngine(String classname) {
        this.classname = classname;
    }

    /**
     * Add a modifier to all methods with the given name. Multiple modifiers per method are possible, see below.
     */
    public void addMethodInstrumentation(String name, MethodModifierGenerator gen) {
        addMethodInstrumentation(new MethodSelector(name, null, gen));
    }

    /**
     * Add a modifier to all methods matching the selector.
     * Multiple modifiers can be applied to the same method (e.g. modify an argument and the return value).
     * Modifiers are nested in registration order: the first registered modifier is the innermost one.
     * Therefore, argument modifiers run in registration order, and return value modifiers run in reverse registration order
     * (the first registered modifier sees the original value first and returns its result last).
     */
    public void addMethodInstrumentation(MethodSelector selector) {
        methodInstrumentation.computeIfAbsent(selector.name, k -> new ArrayList<>()).add(selector);
    }

    public void patchClass() throws NoSuchMethodException, IOException, InvocationTargetException, IllegalAccessException {
        ClassLoader classloader = ClassLoader.getSystemClassLoader();
        Method defineClass = ClassLoader.class.getDeclaredMethod("defineClass", String.class, byte[].class, int.class, int.class);
        defineClass.setAccessible(true);

        // Rewrite class and load the result using system classloader
        // Tutorial: https://www.javacodegeeks.com/2012/02/manipulating-java-class-files-with-asm.html
        String classfile = classname.replace('.', '/') + ".class";
        try (InputStream in = classloader.getResourceAsStream(classfile)) {
            ClassReader cr = new ClassReader(in);
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            ModifierClassWriter mcw = new ModifierClassWriter(cw);
            cr.accept(mcw, 0);
            byte[] resultingClass = cw.toByteArray();
            defineClass.invoke(classloader, classname, resultingClass, 0, resultingClass.length);
        }

        // Check if everything is actually patched
        for (String name: methodInstrumentation.keySet()) {
            if (!foundMethods.contains(name)) {
                throw new IllegalStateException("Method " + name + " was not patched");
            }
        }
    }


    private class ModifierClassWriter extends ClassVisitor {

        public ModifierClassWriter(ClassWriter cv) {
            super(Opcodes.ASM9, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
            List<MethodSelector> selectors = methodInstrumentation.get(name);
            if (selectors != null) {
                for (MethodSelector selector : selectors) {
                    if (selector.applies(name, desc) && selector.mod != null) {
                        mv = selector.mod.getMethodVisitor(mv, access, name, desc, signature, exceptions);
                        foundMethods.add(name);
                    }
                }
            }
            return mv;
        }
    }

    public static class MethodSelector {
        final String name;
        final Predicate<String> descriptor;
        final MethodModifierGenerator mod;

        /**
         * @param name       method name
         * @param descriptor (optional) predicate on the method descriptor, e.g. "(Lorg/w3c/dom/Document;I)Ljava/lang/Object;"
         * @param mod        the modifier to apply
         */
        public MethodSelector(String name, Predicate<String> descriptor, MethodModifierGenerator mod) {
            this.name = name;
            this.descriptor = descriptor;
            this.mod = mod;
        }

        public boolean applies(String name, String desc) {
            return this.name.equals(name) && (this.descriptor == null || this.descriptor.test(desc));
        }
    }


    public interface MethodModifierGenerator {
        MethodVisitor getMethodVisitor(MethodVisitor parent, int access, String name, String desc, String signature, String[] exceptions);
    }


    /**
     * Wraps every "return X" by a static method call: "return <classname>.<method>(X)". X must be an object type (or boolean).
     */
    public static class MethodResultAModifier implements MethodModifierGenerator {
        private final String wrapperResultType; // can be null
        private final String classname;
        private final String method;
        private final String thisReferenceType;

        public MethodResultAModifier(String classname, String method, String resultType) {
            this.wrapperResultType = resultType;
            this.classname = classname;
            this.method = method;
            this.thisReferenceType = null;
        }

        public MethodResultAModifier(String classname, String method) {
            this(classname, method, null);
        }

        public MethodResultAModifier(Class c, String method, String resultType) {
            this.classname = c.getName().replace('.', '/');
            this.method = method;
            this.wrapperResultType = resultType;
            this.thisReferenceType = null;
        }

        public MethodResultAModifier(Class c, String method) {
            this(c, method, null);
        }

        public MethodResultAModifier(Method m) {
            this.classname = m.getDeclaringClass().getName().replace('.', '/');
            this.method = m.getName();
            this.wrapperResultType = "L" + m.getReturnType().getName().replace('.', '/');
            Class[] params = m.getParameterTypes();
            if (params.length == 2) {
                this.thisReferenceType = "L" + params[1].getName().replace('.', '/');
            } else {
                this.thisReferenceType = null;
            }
        }

        private String extractResultType(String desc) {
            int p = desc.lastIndexOf(')');
            desc = desc.substring(p + 1);
            if (desc.endsWith(";"))
                desc = desc.substring(0, desc.length() - 1);
            return desc;
        }

        @Override
        public MethodVisitor getMethodVisitor(MethodVisitor parent, int access, String name, String desc, String signature, String[] exceptions) {
            final String originalResultType = extractResultType(desc);
            final String methodResultType = wrapperResultType != null ? wrapperResultType : originalResultType;
            final boolean isIntReturn = methodResultType.equals("Z");
            final String callbackType = isIntReturn
                    ? "(" + methodResultType + ")" + methodResultType
                    : "(" + methodResultType + ";" + (thisReferenceType == null ? "" : thisReferenceType + ";") + ")" + methodResultType + ";";

            return new MethodVisitor(Opcodes.ASM9, parent) {
                @Override
                public void visitInsn(int opcode) {
                    // Before "return X", add call to hook
                    if (!isIntReturn && opcode == Opcodes.ARETURN) {
                        if (thisReferenceType != null)
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                        if (!originalResultType.equals(methodResultType)) {
                            super.visitTypeInsn(Opcodes.CHECKCAST, methodResultType.substring(1));
                        }
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, classname, method, callbackType, false);
                        // if return types do not match, we add a cast (just to be sure)
                        if (!originalResultType.equals(methodResultType)) {
                            super.visitTypeInsn(Opcodes.CHECKCAST, originalResultType.substring(1));
                        }
                    } else if (isIntReturn && opcode == Opcodes.IRETURN) {
                        if (thisReferenceType != null)
                            super.visitVarInsn(Opcodes.ILOAD, 0);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, classname, method, callbackType, false);
                    }
                    super.visitInsn(opcode);
                }
            };
        }
    }


    public static class MethodArgumentModifier implements MethodModifierGenerator {

        private final String classname;
        private final String method;
        private final String argumentType;
        private final int argnum;  // 1 = first argument

        public MethodArgumentModifier(Method m, int argnum) {
            this.classname = m.getDeclaringClass().getName().replace('.', '/');
            this.method = m.getName();
            this.argumentType = "L" + m.getReturnType().getName().replace('.', '/');
            this.argnum = argnum;
        }

        @Override
        public MethodVisitor getMethodVisitor(MethodVisitor parent, int access, String name, String desc, String signature, String[] exceptions) {
            final String callbackType = "(" + argumentType + ";)" + argumentType + ";";

            return new MethodVisitor(Opcodes.ASM9, parent) {
                @Override
                public void visitCode() {
                    super.visitCode();
                    super.visitVarInsn(Opcodes.ALOAD, argnum);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, classname, method, callbackType, false);
                    super.visitVarInsn(Opcodes.ASTORE, argnum);
                }
            };
        }
    }
}
