package dev.spectrecore.api.combat;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.id.NamespacedId;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record StatusEffectDefinition(
        NamespacedId id,
        Duration duration,
        int maximumStacks,
        StatusEffectStacking stacking,
        List<AttributeModifier> modifiers) {
    public StatusEffectDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(duration, "duration");
        Objects.requireNonNull(stacking, "stacking");
        Objects.requireNonNull(modifiers, "modifiers");
        if (duration.isZero() || duration.isNegative()
                || duration.compareTo(Duration.ofDays(30)) > 0) {
            throw new IllegalArgumentException("Status effect duration must be between 0 and 30 days");
        }
        if (maximumStacks < 1 || maximumStacks > 100) {
            throw new IllegalArgumentException("maximumStacks must be between 1 and 100");
        }
        modifiers = List.copyOf(modifiers);
        if (modifiers.size() > 64) {
            throw new IllegalArgumentException("Status effect has too many attribute modifiers");
        }
        Set<NamespacedId> ids = new HashSet<>();
        for (AttributeModifier modifier : modifiers) {
            Objects.requireNonNull(modifier, "modifier");
            if (!ids.add(modifier.id())) {
                throw new IllegalArgumentException("Duplicate status effect modifier ID: " + modifier.id());
            }
        }
    }
}
