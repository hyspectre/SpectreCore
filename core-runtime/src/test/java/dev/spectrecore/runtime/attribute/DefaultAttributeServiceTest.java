package dev.spectrecore.runtime.attribute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.id.NamespacedId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DefaultAttributeServiceTest {
    private static final NamespacedId ATTACK = NamespacedId.parse("spectre:attribute.attack");

    @Test
    void combinesAdditiveBaseAndTotalModifiers() {
        AttributeSnapshot snapshot = new AttributeSnapshot(1, Map.of(ATTACK, 100.0), List.of(
                new AttributeModifier(NamespacedId.parse("demo:add"), ATTACK,
                        AttributeOperation.ADD, 10.0, 0),
                new AttributeModifier(NamespacedId.parse("demo:base"), ATTACK,
                        AttributeOperation.MULTIPLY_BASE, 0.2, 0),
                new AttributeModifier(NamespacedId.parse("demo:total"), ATTACK,
                        AttributeOperation.MULTIPLY_TOTAL, 0.5, 0)));

        assertEquals(195.0, new DefaultAttributeService().evaluate(snapshot, ATTACK));
    }

    @Test
    void evaluatesAbsentAttributesAsZeroAndAllAttributesDeterministically() {
        AttributeSnapshot snapshot = new AttributeSnapshot(1, Map.of(), List.of(
                new AttributeModifier(NamespacedId.parse("demo:speed"), NamespacedId.parse("spectre:attribute.speed"),
                        AttributeOperation.ADD, 0.2, 0)));

        var service = new DefaultAttributeService();
        assertEquals(0.0, service.evaluate(snapshot, ATTACK));
        assertEquals(0.2, service.evaluateAll(snapshot)
                .get(NamespacedId.parse("spectre:attribute.speed")));
    }

    @Test
    void evaluatesOnlyRequestedAttributesInOneBatch() {
        NamespacedId unrelated = NamespacedId.parse("spectre:attribute.unrelated");
        AttributeSnapshot snapshot = new AttributeSnapshot(1, Map.of(ATTACK, 100.0), List.of(
                new AttributeModifier(NamespacedId.parse("demo:add"), ATTACK,
                        AttributeOperation.ADD, 5.0, 0),
                new AttributeModifier(NamespacedId.parse("demo:overflow"), unrelated,
                        AttributeOperation.MULTIPLY_TOTAL, 1_000_000.0, 0)));

        var service = new DefaultAttributeService();
        var values = service.evaluateMany(snapshot, List.of(ATTACK, NamespacedId.parse("spectre:attribute.missing")));

        assertEquals(105.0, values.get(ATTACK));
        assertEquals(0.0, values.get(NamespacedId.parse("spectre:attribute.missing")));
        assertEquals(service.evaluate(snapshot, ATTACK), values.get(ATTACK));
    }

    @Test
    void rejectsDuplicateModifierIdsAndUnboundedResults() {
        var modifier = new AttributeModifier(
                NamespacedId.parse("demo:modifier"), ATTACK, AttributeOperation.MULTIPLY_TOTAL, 1.0, 0);
        assertThrows(IllegalArgumentException.class,
                () -> new AttributeSnapshot(0, Map.of(), List.of(modifier, modifier)));

        AttributeSnapshot huge = new AttributeSnapshot(0, Map.of(ATTACK, 1_000_000_000.0), List.of(
                new AttributeModifier(NamespacedId.parse("demo:huge"), ATTACK,
                        AttributeOperation.MULTIPLY_TOTAL, 1_000_000, 0)));
        assertThrows(ArithmeticException.class, () -> new DefaultAttributeService().evaluate(huge, ATTACK));
    }
}
