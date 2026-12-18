package dev.spectrecore.content.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PackDependencyResolverTest {
    private static NamespacedId id(String value) {
        return NamespacedId.parse("demo:" + value);
    }

    private static PackManifest pack(
            String name, String version, Map<NamespacedId, VersionRange> dependencies) {
        return new PackManifest(id(name), PackVersion.parse(version), PackVersion.parse("0.1.0"),
                dependencies, Set.of(), Set.of());
    }

    @Test
    void resolvesDependenciesBeforeDependentsDeterministically() {
        PackManifest base = pack("base", "1.0.0", Map.of());
        PackManifest items = pack("items", "1.0.0",
                Map.of(id("base"), VersionRange.exact(PackVersion.parse("1.0.0"))));
        PackManifest quests = pack("quests", "1.0.0",
                Map.of(id("items"), VersionRange.any(), id("base"), VersionRange.any()));

        PackResolution result = new PackDependencyResolver().resolve(
                List.of(quests, items, base), PackVersion.parse("0.1.0"));

        assertTrue(result.successful());
        assertEquals(List.of(base, items, quests), result.loadOrder());
    }

    @Test
    void reportsMissingAndIncompatibleDependencies() {
        PackManifest needsBase = pack("needs", "1.0.0",
                Map.of(id("base"), VersionRange.exact(PackVersion.parse("2.0.0"))));

        PackResolution result = new PackDependencyResolver().resolve(
                List.of(needsBase, pack("base", "1.0.0", Map.of())),
                PackVersion.parse("0.1.0"));

        assertFalse(result.successful());
        assertTrue(result.loadOrder().isEmpty());
        assertTrue(result.errors().getFirst().contains("requires"));
    }

    @Test
    void detectsCyclesAndDuplicateIds() {
        PackManifest first = pack("first", "1.0.0", Map.of(id("second"), VersionRange.any()));
        PackManifest second = pack("second", "1.0.0", Map.of(id("first"), VersionRange.any()));
        PackDependencyResolver resolver = new PackDependencyResolver();

        assertTrue(resolver.resolve(List.of(first, second), PackVersion.parse("0.1.0"))
                .errors().getFirst().contains("cycle"));
        assertTrue(resolver.resolve(List.of(first, first), PackVersion.parse("0.1.0"))
                .errors().getFirst().contains("Duplicate"));
    }

    @Test
    void rejectsEngineVersionAndInvalidManifestDefinitions() {
        PackManifest newer = new PackManifest(id("newer"), PackVersion.parse("1.0.0"),
                PackVersion.parse("2.0.0"), Map.of(), Set.of(), Set.of());
        assertFalse(new PackDependencyResolver().resolve(
                List.of(newer), PackVersion.parse("0.1.0")).successful());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new PackManifest(id("self"), PackVersion.parse("1.0.0"),
                        PackVersion.parse("0.1.0"), Map.of(id("self"), VersionRange.any()),
                        Set.of(), Set.of()));
    }
}
