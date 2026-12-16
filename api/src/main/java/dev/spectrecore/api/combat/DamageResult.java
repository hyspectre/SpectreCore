package dev.spectrecore.api.combat;

import java.util.Objects;

public record DamageResult(
        CombatantId attackerId,
        CombatantId targetId,
        CombatDamageType damageType,
        double modifiedDamage,
        double finalDamage,
        boolean critical) {
    public DamageResult {
        Objects.requireNonNull(attackerId, "attackerId");
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(damageType, "damageType");
        if (!Double.isFinite(modifiedDamage) || modifiedDamage < 0
                || !Double.isFinite(finalDamage) || finalDamage < 0
                || finalDamage > modifiedDamage) {
            throw new IllegalArgumentException("Invalid calculated damage values");
        }
    }
}
