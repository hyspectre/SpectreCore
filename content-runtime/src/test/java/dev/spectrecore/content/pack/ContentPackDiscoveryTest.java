package dev.spectrecore.content.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentPackDiscoveryTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void discoversOnlyDirectoriesWithValidManifestsInStableOrder() throws Exception {
        Path root = temporaryDirectory.resolve("packs");
        Files.createDirectories(root.resolve("z-pack"));
        Files.createDirectories(root.resolve("a-pack"));
        Files.writeString(root.resolve("z-pack/manifest.yml"), manifest("demo:z"));
        Files.writeString(root.resolve("a-pack/manifest.yml"), manifest("demo:a"));
        Files.writeString(root.resolve("ignored.txt"), "not a pack");

        var discovered = new ContentPackDiscovery(new PackManifestLoader()).discover(root);

        assertEquals(2, discovered.size());
        assertEquals("demo:a", discovered.get(0).manifest().id().toString());
        assertEquals("demo:z", discovered.get(1).manifest().id().toString());
    }

    @Test
    void rejectsDirectoriesWithoutManifests() throws Exception {
        Path root = temporaryDirectory.resolve("packs");
        Files.createDirectories(root.resolve("broken"));

        assertThrows(ContentPackException.class,
                () -> new ContentPackDiscovery(new PackManifestLoader()).discover(root));
    }

    private static String manifest(String id) {
        return """
                id: %s
                version: 1.0.0
                minimum-engine-version: 0.1.0
                """.formatted(id);
    }
}
