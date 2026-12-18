package dev.spectrecore.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.combat.CombatDamageType;
import dev.spectrecore.api.combat.CombatRuleSet;
import dev.spectrecore.api.combat.CombatantId;
import dev.spectrecore.api.combat.CombatantSnapshot;
import dev.spectrecore.api.combat.DamageRequest;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.runtime.attribute.DefaultAttributeService;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DefaultCombatServiceTest {
    private static final NamespacedId ATTACK = NamespacedId.parse("spectre:attribute.attack_power");
    private static final NamespacedId ARMOR = NamespacedId.parse("spectre:attribute.armor");
    private static final NamespacedId RESISTANCE =
            NamespacedId.parse("spectre:attribute.damage_resistance");
    private static final NamespacedId CRIT = NamespacedId.parse("spectre:attribute.critical_chance");
    private static final NamespacedId CRIT_MULTIPLIER =
            NamespacedId.parse("spectre:attribute.critical_multiplier");

    @Test
    void appliesAttackPowerArmorAndResistance() {
        var attacker = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ATTACK, 2.0), List.of()));
        var target = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ARMOR, 100.0, RESISTANCE, 0.2), List.of()));
        var request = new DamageRequest(attacker, target, 10.0, CombatDamageType.PHYSICAL);

        var result = new DefaultCombatService(
                new DefaultAttributeService(), CombatRuleSet.defaults()).resolve(request, new Random(1));

        assertEquals(20.0, result.modifiedDamage());
        assertEquals(8.0, result.finalDamage());
        assertFalse(result.critical());
    }

    @Test
    void supportsCriticalHitsAndTrueDamageBypassesDefense() {
        var attacker = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(
                        ATTACK, 1.0, CRIT, 1.0, CRIT_MULTIPLIER, 2.0), List.of()));
        var target = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ARMOR, 10_000.0, RESISTANCE, 0.9), List.of()));
        var request = new DamageRequest(attacker, target, 10.0, CombatDamageType.TRUE);

        var result = new DefaultCombatService(
                new DefaultAttributeService(), CombatRuleSet.defaults()).resolve(request, new Random(1));

        assertTrue(result.critical());
        assertEquals(20.0, result.modifiedDamage());
        assertEquals(20.0, result.finalDamage());
    }

    @Test
    void ignoresUnrelatedAttributesWhenResolvingDamage() {
        NamespacedId unrelated = NamespacedId.parse("spectre:attribute.unrelated");
        var attacker = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ATTACK, 1.0), List.of(
                        new AttributeModifier(NamespacedId.parse("demo:overflow"), unrelated,
                                AttributeOperation.MULTIPLY_TOTAL, 1_000_000.0, 0))));
        var target = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(), List.of()));
        var request = new DamageRequest(attacker, target, 7.0, CombatDamageType.TRUE);

        var result = new DefaultCombatService(
                new DefaultAttributeService(), CombatRuleSet.defaults()).resolve(request, new Random(1));

        assertEquals(7.0, result.finalDamage());
    }

    @Test
    void boundsDefenseAndCriticalChance() {
        var attacker = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ATTACK, 1.0, CRIT, 5.0), List.of()));
        var target = new CombatantSnapshot(CombatantId.create(),
                new AttributeSnapshot(1, Map.of(ARMOR, 1_000_000.0), List.of()));
        var request = new DamageRequest(attacker, target, 10.0, CombatDamageType.PHYSICAL);

        var result = new DefaultCombatService(
                new DefaultAttributeService(), CombatRuleSet.defaults()).resolve(request, new Random(1));

        assertTrue(result.critical());
        assertEquals(15.0, result.modifiedDamage());
        assertTrue(result.finalDamage() >= 0);
    }
}
