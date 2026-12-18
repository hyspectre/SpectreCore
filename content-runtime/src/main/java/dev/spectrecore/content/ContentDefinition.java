package dev.spectrecore.content;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

/** Immutable raw content definition. Engines interpret its type-specific YAML payload. */
public record ContentDefinition(
        NamespacedId id,
        NamespacedId type,
        NamespacedId sourcePack,
        int schemaVersion,
        String rawDocument) {
    public ContentDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(sourcePack, "sourcePack");
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        Objects.requireNonNull(rawDocument, "rawDocument");
        if (rawDocument.isBlank()) {
            throw new IllegalArgumentException("rawDocument must not be blank");
        }
    }
}
