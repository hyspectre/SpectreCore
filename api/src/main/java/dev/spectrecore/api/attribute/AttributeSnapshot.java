package dev.spectrecore.api.attribute;

import dev.spectrecore.api.id.NamespacedId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** Immutable base attributes and modifiers for one calculation generation. */
public record AttributeSnapshot(
        long generation,
        Map<NamespacedId, Double> baseValues,
        java.util.List<AttributeModifier> modifiers) {
    public AttributeSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(baseValues, "baseValues");
        Objects.requireNonNull(modifiers, "modifiers");
        if (baseValues.size() > 1_024 || modifiers.size() > 10_000) {
            throw new IllegalArgumentException("Attribute snapshot exceeds supported size limits");
        }
        TreeMap<NamespacedId, Double> bases = new TreeMap<>();
        baseValues.forEach((id, value) -> {
            Objects.requireNonNull(id, "attribute id");
            Objects.requireNonNull(value, "base value");
            if (!Double.isFinite(value) || Math.abs(value) > 1_000_000_000) {
                throw new IllegalArgumentException("Base attribute value must be finite and bounded");
            }
            bases.put(id, value);
        });
        Set<NamespacedId> modifierIds = new HashSet<>();
        ArrayList<AttributeModifier> modifierCopy = new ArrayList<>(modifiers.size());
        for (AttributeModifier modifier : modifiers) {
            Objects.requireNonNull(modifier, "modifier");
            if (!modifierIds.add(modifier.id())) {
                throw new IllegalArgumentException("Duplicate attribute modifier ID: " + modifier.id());
            }
            modifierCopy.add(modifier);
        }
        baseValues = Collections.unmodifiableMap(bases);
        modifiers = java.util.List.copyOf(modifierCopy);
    }
}
