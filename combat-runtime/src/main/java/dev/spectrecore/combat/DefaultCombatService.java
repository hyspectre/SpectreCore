package dev.spectrecore.combat;

import dev.spectrecore.api.attribute.AttributeService;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.combat.CombatDamageType;
import dev.spectrecore.api.combat.CombatRuleSet;
import dev.spectrecore.api.combat.CombatService;
import dev.spectrecore.api.combat.DamageRequest;
import dev.spectrecore.api.combat.DamageResult;
import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Deterministic combat formula with bounded crit, armor and resistance handling. */
public final class DefaultCombatService implements CombatService {
    private static final NamespacedId ATTACK_POWER =
            NamespacedId.parse("spectre:attribute.attack_power");
    private static final NamespacedId CRITICAL_CHANCE =
            NamespacedId.parse("spectre:attribute.critical_chance");
    private static final NamespacedId CRITICAL_MULTIPLIER =
            NamespacedId.parse("spectre:attribute.critical_multiplier");
    private static final NamespacedId ARMOR =
            NamespacedId.parse("spectre:attribute.armor");
    private static final NamespacedId MAGIC_RESISTANCE =
            NamespacedId.parse("spectre:attribute.magic_resistance");
    private static final NamespacedId DAMAGE_RESISTANCE =
            NamespacedId.parse("spectre:attribute.damage_resistance");
    private static final List<NamespacedId> ATTACKER_ATTRIBUTES =
            List.of(ATTACK_POWER, CRITICAL_CHANCE, CRITICAL_MULTIPLIER);
    private static final List<NamespacedId> TARGET_ATTRIBUTES =
            List.of(ARMOR, MAGIC_RESISTANCE, DAMAGE_RESISTANCE);

    private final AttributeService attributes;
    private final CombatRuleSet rules;

    public DefaultCombatService(AttributeService attributes, CombatRuleSet rules) {
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    @Override
    public DamageResult resolve(DamageRequest request, RandomGenerator random) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(random, "random");

        // Group and sort modifiers once per combatant instead of rescanning and sorting
        // the full modifier list separately for every attribute in the damage formula.
        Set<NamespacedId> attackerDefined = definedAttributes(request.attacker().attributes());
        Map<NamespacedId, Double> attackerAttributes =
                attributes.evaluateMany(request.attacker().attributes(), ATTACKER_ATTRIBUTES);
        double attackPower = Math.max(
                0.0, value(attackerAttributes, attackerDefined, ATTACK_POWER, 1.0));
        double modifiedDamage = Math.min(rules.maximumDamage(), request.baseDamage() * attackPower);
        double criticalChance = clamp(
                value(attackerAttributes, attackerDefined, CRITICAL_CHANCE, 0.0), 0.0, 1.0);
        boolean critical = criticalChance > 0.0 && random.nextDouble() < criticalChance;
        if (critical) {
            double criticalMultiplier = clamp(
                    value(attackerAttributes, attackerDefined, CRITICAL_MULTIPLIER, 1.5), 1.0, 10.0);
            modifiedDamage = Math.min(rules.maximumDamage(), modifiedDamage * criticalMultiplier);
        }

        double finalDamage = modifiedDamage;
        if (request.damageType() != CombatDamageType.TRUE) {
            Set<NamespacedId> targetDefined = definedAttributes(request.target().attributes());
            Map<NamespacedId, Double> targetAttributes =
                    attributes.evaluateMany(request.target().attributes(), TARGET_ATTRIBUTES);
            NamespacedId defenseAttribute = request.damageType() == CombatDamageType.PHYSICAL
                    ? ARMOR : MAGIC_RESISTANCE;
            double defense = Math.max(
                    0.0, value(targetAttributes, targetDefined, defenseAttribute, 0.0));
            double armorReduction = Math.min(
                    rules.maximumArmorReduction(), defense / (defense + rules.armorConstant()));
            finalDamage *= 1.0 - armorReduction;

            double resistance = clamp(
                    value(targetAttributes, targetDefined, DAMAGE_RESISTANCE, 0.0),
                    0.0, rules.maximumResistance());
            finalDamage *= 1.0 - resistance;
        }

        finalDamage = Math.min(modifiedDamage, Math.max(0.0, finalDamage));
        return new DamageResult(
                request.attacker().id(), request.target().id(), request.damageType(),
                modifiedDamage, finalDamage, critical);
    }

    private Set<NamespacedId> definedAttributes(
            AttributeSnapshot snapshot) {
        Set<NamespacedId> defined = new HashSet<>(snapshot.baseValues().keySet());
        snapshot.modifiers().forEach(modifier -> defined.add(modifier.attributeId()));
        return defined;
    }

    private double value(
            Map<NamespacedId, Double> evaluated,
            Set<NamespacedId> defined,
            NamespacedId id,
            double fallback) {
        return defined.contains(id) ? evaluated.getOrDefault(id, fallback) : fallback;
    }

    private double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
