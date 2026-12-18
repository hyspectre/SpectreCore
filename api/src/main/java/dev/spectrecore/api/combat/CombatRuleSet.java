package dev.spectrecore.api.combat;

/** Bounded shared damage formula parameters. */
public record CombatRuleSet(
        double armorConstant,
        double maximumArmorReduction,
        double maximumResistance,
        double maximumDamage) {
    public CombatRuleSet {
        if (!Double.isFinite(armorConstant) || armorConstant <= 0
                || !Double.isFinite(maximumArmorReduction)
                || maximumArmorReduction < 0 || maximumArmorReduction > 0.95
                || !Double.isFinite(maximumResistance)
                || maximumResistance < 0 || maximumResistance > 0.95
                || !Double.isFinite(maximumDamage)
                || maximumDamage <= 0 || maximumDamage > 1_000_000_000_000.0) {
            throw new IllegalArgumentException("Invalid combat rule set bounds");
        }
    }

    public static CombatRuleSet defaults() {
        return new CombatRuleSet(100.0, 0.85, 0.95, 1_000_000_000.0);
    }
}
