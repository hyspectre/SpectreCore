package dev.spectrecore.api.item;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Platform-neutral item definition referenced by every item-producing engine. */
public record ItemDefinition(
        NamespacedId id,
        String displayName,
        Optional<NamespacedId> baseMaterial,
        int maxStackSize,
        Set<NamespacedId> tags,
        Map<String, String> properties) {
    public ItemDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(baseMaterial, "baseMaterial");
        Objects.requireNonNull(tags, "tags");
        Objects.requireNonNull(properties, "properties");
        displayName = displayName.strip();
        if (displayName.isEmpty() || displayName.length() > 128) {
            throw new IllegalArgumentException("displayName must contain 1 to 128 characters");
        }
        if (maxStackSize < 1 || maxStackSize > 99) {
            throw new IllegalArgumentException("maxStackSize must be between 1 and 99");
        }
        TreeSet<NamespacedId> tagCopy = new TreeSet<>();
        for (NamespacedId tag : tags) {
            tagCopy.add(Objects.requireNonNull(tag, "tag"));
        }
        tags = Collections.unmodifiableSet(tagCopy);
        TreeMap<String, String> propertyCopy = new TreeMap<>();
        properties.forEach((key, value) -> propertyCopy.put(
                Objects.requireNonNull(key, "property key"),
                Objects.requireNonNull(value, "property value")));
        properties = Collections.unmodifiableMap(propertyCopy);
    }
}
