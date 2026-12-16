package dev.spectrecore.content;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Immutable, validated content view used by runtime systems. */
public record ContentSnapshot(long generation, Map<NamespacedId, ContentDefinition> definitions) {
    public ContentSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(definitions, "definitions");
        TreeMap<NamespacedId, ContentDefinition> copy = new TreeMap<>();
        definitions.forEach((id, definition) -> {
            Objects.requireNonNull(id, "definition id");
            Objects.requireNonNull(definition, "definition");
            if (!id.equals(definition.id())) {
                throw new IllegalArgumentException("Definition map key does not match definition id: " + id);
            }
            copy.put(id, definition);
        });
        definitions = Collections.unmodifiableMap(copy);
    }

    public static ContentSnapshot empty() {
        return new ContentSnapshot(0, Map.of());
    }
}
