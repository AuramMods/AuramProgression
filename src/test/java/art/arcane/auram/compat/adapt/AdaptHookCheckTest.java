package art.arcane.auram.compat.adapt;

import art.arcane.auram.ui.compat.AdaptHookCheck;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.jar.JarFile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AdaptHookCheckTest {
    private static final String PACKAGE = "art/arcane/auramprogression/mixin/";

    @Test
    public void everyAdaptHookMatchesItsTargetVersion() throws IOException {
        List<String> failures = new ArrayList<>();
        try (JarFile packJar = new JarFile(System.getProperty("auram.test.packAdaptJar"))) {
            for (String mixin : configuredMixins()) {
                ClassNode node = load(PACKAGE + mixin.replace('.', '/'));
                Function<String, ClassNode> loadTarget = name -> loadFromJar(packJar, name);
                for (String target : targets(node)) {
                    if (!target.startsWith("art/arcane/adapt/")) continue;
                    ClassNode adapt = loadTarget.apply(target);
                    String mismatch = adapt == null ? "class is gone" : AdaptHookCheck.mismatch(node, adapt, loadTarget);
                    if (mismatch != null) failures.add(mixin + " -> " + target + ": " + mismatch);
                }
            }
        }
        assertEquals(String.join("\n", failures), 0, failures.size());
    }

    @Test
    public void onlyDocumentedMixinsStillTargetAdapt() throws IOException {
        Set<String> actual = new TreeSet<>();
        for (String mixin : configuredMixins()) {
            ClassNode node = load(PACKAGE + mixin.replace('.', '/'));
            assertNotNull(mixin, node);
            for (String target : targets(node)) {
                if (target.startsWith("art/arcane/adapt/")) {
                    actual.add(mixin.replace('.', '/') + " -> " + target.substring(target.lastIndexOf('/') + 1));
                }
            }
        }

        Set<String> kept = new TreeSet<>();
        boolean inKept = false;
        for (String line : Files.readAllLines(Path.of(System.getProperty("auram.test.adaptMigrationDoc")))) {
            if (line.startsWith("## ") || line.startsWith("### ")) inKept = line.equals("### Kept");
            if (!inKept || !line.startsWith("| `")) continue;
            String[] cells = line.split("\\|", 5);
            String mixin = cells[1].strip();
            String target = cells[2].strip();
            assertTrue("Missing reason for " + mixin, !cells[3].isBlank());
            assertTrue(mixin.startsWith("`") && mixin.endsWith("`") && target.startsWith("`") && target.endsWith("`"));
            assertTrue("Duplicate Kept entry for " + mixin,
                    kept.add(mixin.substring(1, mixin.length() - 1) + " -> " + target.substring(1, target.length() - 1)));
        }
        assertEquals(kept, actual);
    }

    @Test
    public void missingShadowsInjectionPointsAndConstantsAreReported() {
        ClassNode target = new ClassNode();
        target.name = "art/arcane/adapt/Target";
        target.superName = null;
        MethodNode paint = new MethodNode(0, "paint", "()V", null, null);
        target.methods.add(paint);

        ClassNode shadow = mixin();
        FieldNode field = new FieldNode(0, "gone", "I", null, null);
        field.visibleAnnotations = List.of(new AnnotationNode("Lorg/spongepowered/asm/mixin/Shadow;"));
        shadow.fields.add(field);
        assertEquals("field gone is gone", AdaptHookCheck.mismatch(shadow, target, name -> null));

        ClassNode point = mixin();
        point.methods.add(handler("Lorg/spongepowered/asm/mixin/injection/Inject;", "paint",
                at("INVOKE", "Lart/arcane/adapt/Target;fill(I)V")));
        assertNotNull(AdaptHookCheck.mismatch(point, target, name -> null));

        ClassNode method = mixin();
        method.methods.add(handler("Lorg/spongepowered/asm/mixin/injection/Inject;", "render", at("HEAD", null)));
        assertEquals("handler: no method render", AdaptHookCheck.mismatch(method, target, name -> null));

        ClassNode head = mixin();
        head.methods.add(handler("Lorg/spongepowered/asm/mixin/injection/Inject;", "paint", at("HEAD", null)));
        assertNull(AdaptHookCheck.mismatch(head, target, name -> null));
    }

    private static ClassNode mixin() {
        ClassNode node = new ClassNode();
        node.name = "art/arcane/auramprogression/mixin/Test";
        return node;
    }

    private static MethodNode handler(String injector, String method, AnnotationNode at) {
        MethodNode handler = new MethodNode(0, "handler", "()V", null, null);
        AnnotationNode annotation = new AnnotationNode(injector);
        annotation.visit("method", List.of(method));
        annotation.values.add("at");
        annotation.values.add(at);
        handler.visibleAnnotations = List.of(annotation);
        return handler;
    }

    private static AnnotationNode at(String point, String target) {
        AnnotationNode at = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
        at.visit("value", point);
        if (target != null) at.visit("target", target);
        return at;
    }

    private static List<String> configuredMixins() throws IOException {
        try (InputStream stream = AdaptHookCheckTest.class.getClassLoader().getResourceAsStream("mixins.auramprogression.json")) {
            assertNotNull(stream);
            JsonObject config;
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                config = JsonParser.parseReader(reader).getAsJsonObject();
            }
            List<String> mixins = new ArrayList<>();
            for (String side : List.of("mixins", "client", "server")) {
                if (!config.has(side)) continue;
                for (JsonElement entry : config.getAsJsonArray(side)) mixins.add(entry.getAsString());
            }
            return mixins;
        }
    }

    private static List<String> targets(ClassNode mixin) {
        List<String> targets = new ArrayList<>();
        List<AnnotationNode> annotations = new ArrayList<>();
        if (mixin.visibleAnnotations != null) annotations.addAll(mixin.visibleAnnotations);
        if (mixin.invisibleAnnotations != null) annotations.addAll(mixin.invisibleAnnotations);
        for (AnnotationNode annotation : annotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || annotation.values == null) continue;
            for (int index = 0; index + 1 < annotation.values.size(); index += 2) {
                Object value = annotation.values.get(index + 1);
                if (!(value instanceof List<?> list)) continue;
                for (Object item : list) {
                    if (item instanceof Type type) targets.add(type.getInternalName());
                    if (item instanceof String name) targets.add(name.replace('.', '/'));
                }
            }
        }
        return targets;
    }

    private static ClassNode load(String internalName) {
        try (InputStream stream = AdaptHookCheckTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            return stream == null ? null : readClass(stream);
        } catch (IOException e) {
            throw new IllegalStateException(internalName, e);
        }
    }

    private static ClassNode loadFromJar(JarFile jar, String internalName) {
        var entry = jar.getJarEntry(internalName + ".class");
        if (entry == null) return null;
        try (InputStream stream = jar.getInputStream(entry)) {
            return readClass(stream);
        } catch (IOException e) {
            throw new IllegalStateException(internalName, e);
        }
    }

    private static ClassNode readClass(InputStream stream) throws IOException {
        ClassNode node = new ClassNode();
        new ClassReader(stream).accept(node, 0);
        return node;
    }
}
