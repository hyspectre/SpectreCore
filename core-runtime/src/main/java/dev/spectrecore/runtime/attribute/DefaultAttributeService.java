package dev.spectrecore.runtime.attribute;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.attribute.AttributeService;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.id.NamespacedId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/** Deterministic attribute aggregation with bounded arithmetic and grouped batch evaluation. */
public final class DefaultAttributeService implements AttributeService {
    private static final double MAX_RESULT = 1_000_000_000_000.0;
    private static final Comparator<AttributeModifier> MODIFIER_ORDER =
            Comparator.comparingInt(AttributeModifier::priority)
                    .thenComparing(AttributeModifier::id);

    @Override
    public double evaluate(AttributeSnapshot snapshot, NamespacedId attributeId) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(attributeId, "attributeId");
        List<AttributeModifier> modifiers = snapshot.modifiers().stream()
                .filter(modifier -> modifier.attributeId().equals(attributeId))
                .sorted(MODIFIER_ORDER)
                .toList();
        return calculate(snapshot.baseValues().getOrDefault(attributeId, 0.0), modifiers, attributeId);
    }

    @Override
    public Map<NamespacedId, Double> evaluateAll(AttributeSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        TreeSet<NamespacedId> ids = new TreeSet<>(snapshot.baseValues().keySet());
        Map<NamespacedId, List<AttributeModifier>> grouped = new HashMap<>();
        for (AttributeModifier modifier : snapshot.modifiers()) {
            ids.add(modifier.attributeId());
            grouped.computeIfAbsent(modifier.attributeId(), ignored -> new ArrayList<>()).add(modifier);
        }

        Map<NamespacedId, Double> result = new LinkedHashMap<>();
        for (NamespacedId id : ids) {
            List<AttributeModifier> modifiers = grouped.getOrDefault(id, List.of()).stream()
                    .sorted(MODIFIER_ORDER)
                    .toList();
            result.put(id, calculate(snapshot.baseValues().getOrDefault(id, 0.0), modifiers, id));
        }
        return Map.copyOf(result);
    }

    @Override
    public Map<NamespacedId, Double> evaluateMany(
            AttributeSnapshot snapshot, java.util.Collection<NamespacedId> attributeIds) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(attributeIds, "attributeIds");
        TreeSet<NamespacedId> ids = new TreeSet<>();
        for (NamespacedId id : attributeIds) {
            ids.add(Objects.requireNonNull(id, "attribute id"));
        }
        Map<NamespacedId, List<AttributeModifier>> grouped = new HashMap<>();
        for (AttributeModifier modifier : snapshot.modifiers()) {
            if (ids.contains(modifier.attributeId())) {
                grouped.computeIfAbsent(modifier.attributeId(), ignored -> new ArrayList<>()).add(modifier);
            }
        }
        Map<NamespacedId, Double> result = new LinkedHashMap<>();
        for (NamespacedId id : ids) {
            List<AttributeModifier> modifiers = grouped.getOrDefault(id, List.of()).stream()
                    .sorted(MODIFIER_ORDER)
                    .toList();
            result.put(id, calculate(snapshot.baseValues().getOrDefault(id, 0.0), modifiers, id));
        }
        return Map.copyOf(result);
    }

    private double calculate(
            double base, List<AttributeModifier> modifiers, NamespacedId attributeId) {
        double additive = 0.0;
        double baseMultiplier = 0.0;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.operation() == AttributeOperation.ADD) {
                additive += modifier.amount();
            } else if (modifier.operation() == AttributeOperation.MULTIPLY_BASE) {
                baseMultiplier += modifier.amount();
            }
        }

        double result = base + additive + base * baseMultiplier;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.operation() == AttributeOperation.MULTIPLY_TOTAL) {
                result *= 1.0 + modifier.amount();
            }
        }
        if (!Double.isFinite(result) || Math.abs(result) > MAX_RESULT) {
            throw new ArithmeticException("Attribute calculation exceeded supported bounds: " + attributeId);
        }
        return result;
    }
}
