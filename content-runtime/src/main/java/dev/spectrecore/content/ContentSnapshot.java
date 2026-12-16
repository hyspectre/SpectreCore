package dev.spectrecore.content;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Immutable, validated content view used by runtime systems. */
public record ContentSnapshot(long generation, Map<NamespacedId, String> definitions) {
    public ContentSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(definitions, "definitions");
        TreeMap<NamespacedId, String> copy = new TreeMap<>();
        definitions.forEach((id, payload) -> {
            Objects.requireNonNull(id, "definition id");
            Objects.requireNonNull(payload, "definition payload");
            if (payload.isBlank()) {
                throw new IllegalArgumentException("definition payload must not be blank: " + id);
            }
            copy.put(id, payload);
        });
        definitions = Collections.unmodifiableMap(copy);
    }

    public static ContentSnapshot empty() {
        return new ContentSnapshot(0, Map.of());
    }
}
