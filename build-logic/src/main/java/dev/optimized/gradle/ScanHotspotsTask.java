package dev.optimized.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Read-only audit of the client jar: lists candidate hot-path patterns per method so that Stage 2 work is
 * driven by evidence (combined with JFR profiles), not by guesswork. Nothing is modified.
 */
@CacheableTask
public abstract class ScanHotspotsTask extends DefaultTask {
    private static final Set<String> MATH_METHODS = Set.of("sin", "cos", "tan", "asin", "acos", "atan", "atan2",
            "pow", "exp", "log", "log10", "cbrt", "hypot");
    private static final Set<String> TRACKED_ALLOCATIONS = Set.of(
            "net/minecraft/core/BlockPos", "net/minecraft/world/phys/Vec3", "net/minecraft/world/phys/AABB",
            "org/joml/Matrix4f", "org/joml/Matrix3f", "org/joml/Vector3f", "org/joml/Vector4f",
            "org/joml/Quaternionf", "java/util/ArrayList", "java/util/HashMap", "java/util/HashSet");
    private static final Set<String> BOXING_OWNERS = Set.of("java/lang/Integer", "java/lang/Long",
            "java/lang/Float", "java/lang/Double", "java/lang/Short", "java/lang/Byte", "java/lang/Character");

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getClientJar();

    @OutputFile
    public abstract RegularFileProperty getReport();

    @TaskAction
    public void scan() throws IOException {
        Map<String, Map<String, Integer>> findings = new TreeMap<>();
        Set<String> enums = new java.util.HashSet<>();
        List<ClassNode> classes = new ArrayList<>();
        try (ZipFile zip = new ZipFile(getClientJar().get().getAsFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    classes.add(node);
                    if ((node.access & Opcodes.ACC_ENUM) != 0) {
                        enums.add(node.name);
                    }
                }
            }
        }
        for (ClassNode node : classes) {
            for (MethodNode method : node.methods) {
                scanMethod(node, method, enums, findings);
            }
        }

        Path report = getReport().get().getAsFile().toPath();
        Files.createDirectories(report.getParent());
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(report, StandardCharsets.UTF_8))) {
            for (Map.Entry<String, Map<String, Integer>> category : findings.entrySet()) {
                out.println("## " + category.getKey() + " (" + category.getValue().size() + " methods)");
                category.getValue().forEach((site, count) -> out.println(count + "\t" + site));
                out.println();
            }
        }
        getLogger().lifecycle("Hotspot report: {}", report);
    }

    private static void scanMethod(ClassNode owner, MethodNode method, Set<String> enums,
                                   Map<String, Map<String, Integer>> findings) {
        BitSet inLoop = loopBodies(method);
        String site = owner.name.replace('/', '.') + "#" + method.name + method.desc;
        AbstractInsnNode[] insns = method.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            AbstractInsnNode insn = insns[i];
            boolean loop = inLoop.get(i);
            if (insn instanceof MethodInsnNode call) {
                if (call.getOpcode() == Opcodes.INVOKESTATIC && call.name.equals("values")
                        && enums.contains(call.owner) && call.desc.equals("()[L" + call.owner + ";")
                        && !call.owner.equals(owner.name)) {
                    record(findings, "enum-values (" + call.owner.substring(call.owner.lastIndexOf('/') + 1) + ")", site);
                }
                if (call.getOpcode() == Opcodes.INVOKESTATIC && MATH_METHODS.contains(call.name)
                        && (call.owner.equals("java/lang/Math") || call.owner.equals("java/lang/StrictMath"))) {
                    record(findings, "math-" + call.name + (owner.name.startsWith("net/minecraft/client/") ? " [client]" : " [common]"), site);
                }
                if ((call.name.equals("stream") && call.owner.startsWith("java/util/")) || call.owner.startsWith("java/util/stream/")) {
                    record(findings, "stream-api", site);
                }
                if (loop && call.getOpcode() == Opcodes.INVOKESTATIC && call.name.equals("valueOf")
                        && BOXING_OWNERS.contains(call.owner)) {
                    record(findings, "boxing-in-loop", site);
                }
            } else if (insn instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW && loop
                    && TRACKED_ALLOCATIONS.contains(type.desc)) {
                record(findings, "alloc-in-loop (" + type.desc.substring(type.desc.lastIndexOf('/') + 1) + ")", site);
            }
        }
    }

    /** Marks instructions between the target and the source of every backward jump (natural loop bodies). */
    private static BitSet loopBodies(MethodNode method) {
        BitSet bits = new BitSet();
        for (int i = 0; i < method.instructions.size(); i++) {
            AbstractInsnNode insn = method.instructions.get(i);
            List<LabelNode> targets = new ArrayList<>();
            if (insn instanceof JumpInsnNode jump) {
                targets.add(jump.label);
            } else if (insn instanceof TableSwitchInsnNode table) {
                targets.addAll(table.labels);
            } else if (insn instanceof LookupSwitchInsnNode lookup) {
                targets.addAll(lookup.labels);
            }
            for (LabelNode target : targets) {
                int t = method.instructions.indexOf(target);
                if (t < i) {
                    bits.set(t, i + 1);
                }
            }
        }
        return bits;
    }

    private static void record(Map<String, Map<String, Integer>> findings, String category, String site) {
        findings.computeIfAbsent(category, k -> new TreeMap<>()).merge(site, 1, Integer::sum);
    }
}
