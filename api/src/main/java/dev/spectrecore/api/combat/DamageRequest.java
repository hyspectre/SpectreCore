package dev.spectrecore.api.combat;

import java.util.Objects;

public record DamageRequest(
        CombatantSnapshot attacker,
        CombatantSnapshot target,
        double baseDamage,
        CombatDamageType damageType) {
    public DamageRequest {
        Objects.requireNonNull(attacker, "attacker");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(damageType, "damageType");
        if (!Double.isFinite(baseDamage) || baseDamage <= 0 || baseDamage > 1_000_000_000_000.0) {
            throw new IllegalArgumentException("baseDamage must be finite, positive and bounded");
        }
    }
}
