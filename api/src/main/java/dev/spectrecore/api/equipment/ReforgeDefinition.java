package dev.spectrecore.api.equipment;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record ReforgeDefinition(
        NamespacedId id, Set<NamespacedId> requiredItemTags, List<AttributeModifier> modifiers) {
    public ReforgeDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(requiredItemTags, "requiredItemTags");
        Objects.requireNonNull(modifiers, "modifiers");
        requiredItemTags = Set.copyOf(requiredItemTags);
        modifiers = List.copyOf(modifiers);
        if (requiredItemTags.size() > 32 || modifiers.size() > 64) {
            throw new IllegalArgumentException("Reforge definition exceeds supported bounds");
        }
        Set<NamespacedId> modifierIds = new HashSet<>();
        for (AttributeModifier modifier : modifiers) {
            if (!modifierIds.add(modifier.id())) {
                throw new IllegalArgumentException("Duplicate reforge modifier ID: " + modifier.id());
            }
        }
    }
}
