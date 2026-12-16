package dev.spectrecore.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContentRegistryTest {
    @Test
    void installsOnlyTheNextGeneration() {
        ContentRegistry registry = new ContentRegistry();
        ContentSnapshot candidate = new ContentSnapshot(
                1, Map.of(NamespacedId.parse("demo:ore"), "definition"));

        assertTrue(registry.install(0, candidate));
        assertEquals(1, registry.current().generation());
        assertFalse(registry.install(0, new ContentSnapshot(1, Map.of())));
    }

    @Test
    void rejectsGenerationGapsAndKeepsCurrentSnapshot() {
        ContentRegistry registry = new ContentRegistry();
        ContentSnapshot candidate = new ContentSnapshot(2, Map.of());

        assertFalse(registry.install(0, candidate));
        assertEquals(0, registry.current().generation());
    }
}
