package dev.spectrecore.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContentSnapshotTest {
    @Test
    void snapshotCopiesAndFreezesDefinitions() {
        NamespacedId id = NamespacedId.parse("demo:ore");
        Map<NamespacedId, String> source = new HashMap<>();
        source.put(id, "ore-definition");
        ContentSnapshot snapshot = new ContentSnapshot(4, source);
        source.clear();

        assertEquals("ore-definition", snapshot.definitions().get(id));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.definitions().put(NamespacedId.parse("demo:wood"), "wood-definition"));
    }

    @Test
    void rejectsInvalidDefinitionsAndGenerations() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSnapshot(-1, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ContentSnapshot(0, Map.of(NamespacedId.parse("demo:empty"), "  ")));
        assertThrows(NullPointerException.class,
                () -> new ContentSnapshot(0, Map.of(NamespacedId.parse("demo:null"), null)));
    }
}
