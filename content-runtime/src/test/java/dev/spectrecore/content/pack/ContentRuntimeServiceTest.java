package dev.spectrecore.content.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.capability.CapabilitySnapshot;
import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentRuntimeServiceTest {
    @TempDir
    Path temporaryDirectory;

    private ContentRuntimeService service(ContentRegistry registry) {
        return new ContentRuntimeService(
                new ContentPackDiscovery(new PackManifestLoader()),
                new PackDependencyResolver(),
                new ContentDefinitionLoader(),
                registry);
    }

    @Test
    void loadsDefinitionsAndPublishesOneAtomicGeneration() throws Exception {
        Path pack = temporaryDirectory.resolve("packs/demo");
        Files.createDirectories(pack.resolve("definitions/items"));
        Files.writeString(pack.resolve("manifest.yml"), """
                id: demo:base
                version: 1.0.0
                minimum-engine-version: 0.1.0
                """);
        Files.writeString(pack.resolve("definitions/items/ore.yml"), """
                id: demo:ore
                type: spectre:item
                schema-version: 1
                display-name: Ore
                """);
        ContentRegistry registry = new ContentRegistry();

        ContentReloadResult result = service(registry).reload(
                temporaryDirectory.resolve("packs"), PackVersion.parse("0.1.0"),
                CapabilitySnapshot.empty());

        assertTrue(result.successful());
        assertEquals(1, result.snapshot().generation());
        assertEquals("spectre:item",
                result.snapshot().definitions().get(NamespacedId.parse("demo:ore")).type().toString());
        assertEquals(1, registry.current().definitions().size());
    }

    @Test
    void missingRequiredCapabilityKeepsPreviousGeneration() throws Exception {
        Path pack = temporaryDirectory.resolve("packs/demo");
        Files.createDirectories(pack);
        Files.writeString(pack.resolve("manifest.yml"), """
                id: demo:requires-mining
                version: 1.0.0
                minimum-engine-version: 0.1.0
                required-capabilities:
                  - spectre:resource.mining
                """);
        ContentRegistry registry = new ContentRegistry();
        var before = registry.current();

        ContentReloadResult result = service(registry).reload(
                temporaryDirectory.resolve("packs"), PackVersion.parse("0.1.0"),
                CapabilitySnapshot.empty());

        assertFalse(result.successful());
        assertEquals(before, registry.current());
        assertTrue(result.errors().getFirst().contains("spectre:resource.mining"));
    }

    @Test
    void duplicateDefinitionsAcrossPacksAreRejected() throws Exception {
        Path root = temporaryDirectory.resolve("packs");
        for (String packName : Set.of("one", "two")) {
            Path pack = root.resolve(packName);
            Files.createDirectories(pack.resolve("definitions"));
            Files.writeString(pack.resolve("manifest.yml"), """
                    id: demo:%s
                    version: 1.0.0
                    minimum-engine-version: 0.1.0
                    """.formatted(packName));
            Files.writeString(pack.resolve("definitions/item.yml"), """
                    id: demo:shared
                    type: spectre:item
                    """);
        }
        ContentRegistry registry = new ContentRegistry();

        ContentReloadResult result = service(registry).reload(
                root, PackVersion.parse("0.1.0"), CapabilitySnapshot.empty());

        assertFalse(result.successful());
        assertTrue(registry.current().definitions().isEmpty());
        assertTrue(result.errors().getFirst().contains("Duplicate"));
    }
}
