package dev.spectrecore.api.combat;

import java.util.Objects;
import java.util.Optional;

public record StatusEffectApplyResult(
        StatusEffectApplyStatus status, Optional<ActiveStatusEffect> effect) {
    public StatusEffectApplyResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(effect, "effect");
        if (status == StatusEffectApplyStatus.APPLIED && effect.isEmpty()) {
            throw new IllegalArgumentException("Applied result requires an active effect");
        }
        if (status == StatusEffectApplyStatus.CAPACITY_REACHED && effect.isPresent()) {
            throw new IllegalArgumentException("Capacity result cannot contain an effect");
        }
    }
}
