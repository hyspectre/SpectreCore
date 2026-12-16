package dev.spectrecore.api.combat;

import dev.spectrecore.api.combat.CombatantId;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

public record ActiveStatusEffect(
        StatusEffectDefinition definition,
        Optional<CombatantId> source,
        int stacks,
        Duration remaining) {
    public ActiveStatusEffect {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(remaining, "remaining");
        if (stacks < 1 || stacks > definition.maximumStacks() || remaining.isNegative()
                || remaining.isZero()) {
            throw new IllegalArgumentException("Invalid active status effect state");
        }
    }
}
