package dev.spectrecore.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.capability.CapabilitySnapshot;
import dev.spectrecore.content.ContentRegistry;
import dev.spectrecore.content.pack.ContentDefinitionLoader;
import dev.spectrecore.content.pack.ContentPackDiscovery;
import dev.spectrecore.content.pack.ContentRuntimeService;
import dev.spectrecore.content.pack.PackDependencyResolver;
import dev.spectrecore.content.pack.PackManifestLoader;
import dev.spectrecore.content.pack.PackVersion;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentToItemIntegrationTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void loadsPackManifestDefinitionAndBuildsItemCatalog() throws Exception {
        Path pack = temporaryDirectory.resolve("packs/demo");
        Files.createDirectories(pack.resolve("definitions/items"));
        Files.writeString(pack.resolve("manifest.yml"), """
                id: demo:starter
                version: 1.0.0
                minimum-engine-version: 0.1.0
                """);
        Files.writeString(pack.resolve("definitions/items/wood.yml"), """
                id: demo:wood
                type: spectre:item
                schema-version: 1
                display-name: Oak Wood
                base-material: minecraft:oak_log
                max-stack-size: 64
                tags:
                  - demo:building_material
                """);

        ContentRegistry contentRegistry = new ContentRegistry();
        ContentRuntimeService contentRuntime = new ContentRuntimeService(
                new ContentPackDiscovery(new PackManifestLoader()),
                new PackDependencyResolver(),
                new ContentDefinitionLoader(),
                contentRegistry);
        var contentResult = contentRuntime.reload(
                temporaryDirectory.resolve("packs"),
                PackVersion.parse("0.1.0"),
                CapabilitySnapshot.empty());
        assertTrue(contentResult.successful());

        ItemRuntimeService itemRuntime = new ItemRuntimeService(new ItemDefinitionParser());
        var itemResult = itemRuntime.reload(contentResult.snapshot());

        assertTrue(itemResult.successful());
        assertEquals(1, itemRuntime.snapshot().generation());
        assertEquals("Oak Wood", itemRuntime.find(
                dev.spectrecore.api.id.NamespacedId.parse("demo:wood")).orElseThrow().displayName());
    }
}
