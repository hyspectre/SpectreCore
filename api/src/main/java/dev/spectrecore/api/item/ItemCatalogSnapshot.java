package dev.spectrecore.api.item;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Immutable item-definition catalog for one content generation. */
public record ItemCatalogSnapshot(long generation, Map<NamespacedId, ItemDefinition> definitions) {
    public ItemCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(definitions, "definitions");
        TreeMap<NamespacedId, ItemDefinition> copy = new TreeMap<>();
        definitions.forEach((id, definition) -> {
            Objects.requireNonNull(id, "item id");
            Objects.requireNonNull(definition, "item definition");
            if (!id.equals(definition.id())) {
                throw new IllegalArgumentException("Item catalog key does not match definition ID");
            }
            copy.put(id, definition);
        });
        definitions = Collections.unmodifiableMap(copy);
    }
}
