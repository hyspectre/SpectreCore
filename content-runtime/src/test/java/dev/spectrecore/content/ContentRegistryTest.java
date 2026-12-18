package dev.spectrecore.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContentRegistryTest {
    private static ContentDefinition definition(String id) {
        NamespacedId definitionId = NamespacedId.parse(id);
        return new ContentDefinition(definitionId, NamespacedId.parse("spectre:item"),
                NamespacedId.parse("demo:pack"), 1, "id: " + id);
    }

    @Test
    void installsOnlyTheNextGeneration() {
        ContentRegistry registry = new ContentRegistry();
        NamespacedId id = NamespacedId.parse("demo:ore");
        ContentSnapshot candidate = new ContentSnapshot(1, Map.of(id, definition("demo:ore")));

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
