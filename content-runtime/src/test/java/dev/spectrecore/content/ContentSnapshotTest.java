package dev.spectrecore.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContentSnapshotTest {
    private static ContentDefinition definition(NamespacedId id) {
        return new ContentDefinition(id, NamespacedId.parse("spectre:item"),
                NamespacedId.parse("demo:pack"), 1, "id: " + id + "\ntype: spectre:item\n");
    }

    @Test
    void snapshotCopiesAndFreezesDefinitions() {
        NamespacedId id = NamespacedId.parse("demo:ore");
        Map<NamespacedId, ContentDefinition> source = new HashMap<>();
        source.put(id, definition(id));
        ContentSnapshot snapshot = new ContentSnapshot(4, source);
        source.clear();

        assertEquals(definition(id), snapshot.definitions().get(id));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.definitions().put(
                        NamespacedId.parse("demo:wood"), definition(NamespacedId.parse("demo:wood"))));
    }

    @Test
    void rejectsInvalidDefinitionsAndGenerations() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSnapshot(-1, Map.of()));
        NamespacedId id = NamespacedId.parse("demo:ore");
        ContentDefinition other = definition(NamespacedId.parse("demo:other"));
        assertThrows(IllegalArgumentException.class, () -> new ContentSnapshot(0, Map.of(id, other)));
        assertThrows(IllegalArgumentException.class, () -> new ContentDefinition(
                id, NamespacedId.parse("spectre:item"), NamespacedId.parse("demo:pack"), 0, "raw"));
    }
}
