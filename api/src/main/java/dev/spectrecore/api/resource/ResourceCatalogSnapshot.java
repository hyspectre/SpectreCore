package dev.spectrecore.api.resource;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Immutable resource definition catalog for one content generation. */
public record ResourceCatalogSnapshot(long generation, Map<NamespacedId, ResourceDefinition> definitions) {
    public ResourceCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(definitions, "definitions");
        TreeMap<NamespacedId, ResourceDefinition> copy = new TreeMap<>();
        definitions.forEach((id, definition) -> {
            Objects.requireNonNull(id, "resource id");
            Objects.requireNonNull(definition, "resource definition");
            if (!id.equals(definition.id())) {
                throw new IllegalArgumentException("Resource catalog key does not match definition ID");
            }
            copy.put(id, definition);
        });
        definitions = Collections.unmodifiableMap(copy);
    }
}
