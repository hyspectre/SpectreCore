package dev.spectrecore.api.attribute;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

/** Deterministically ordered modifier applied to one namespaced attribute. */
public record AttributeModifier(
        NamespacedId id,
        NamespacedId attributeId,
        AttributeOperation operation,
        double amount,
        int priority) {
    public AttributeModifier {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(attributeId, "attributeId");
        Objects.requireNonNull(operation, "operation");
        if (!Double.isFinite(amount) || Math.abs(amount) > 1_000_000) {
            throw new IllegalArgumentException("Modifier amount must be finite and bounded");
        }
    }
}
