package dev.spectrecore.content.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DemoContentPackTest {
    @Test
    void examplePackManifestAndDefinitionsAreLoadable() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && Files.notExists(root.resolve("examples/demo-rpg/manifest.yml"))) {
            root = root.getParent();
        }
        assertTrue(root != null, "Repository root with the example content pack must be discoverable");
        Path packDirectory = root.resolve("examples/demo-rpg");

        PackManifest manifest;
        try (var input = Files.newInputStream(packDirectory.resolve("manifest.yml"))) {
            manifest = new PackManifestLoader().load(input);
        }
        assertEquals(NamespacedId.parse("demo:rpg"), manifest.id());
        assertTrue(new PackDependencyResolver().resolve(
                java.util.List.of(manifest), PackVersion.parse("0.1.0")).successful());

        var definitions = new ContentDefinitionLoader().load(packDirectory, manifest.id());
        assertEquals(13, definitions.size());
        assertEquals(13, definitions.stream().map(definition -> definition.id()).distinct().count());
    }
}
