package dev.spectrecore.runtime.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ItemStackOperationsTest {
    private static final NamespacedId ORE = NamespacedId.parse("demo:ore");
    private static final ItemDefinition DEFINITION = new ItemDefinition(
            ORE, "Ore", Optional.of(NamespacedId.parse("minecraft:raw_iron")),
            64, Set.of(NamespacedId.parse("demo:material")), Map.of());

    @Test
    void splitsAndMergesFungibleStacksWithoutLosingData() {
        ItemStackOperations operations = new ItemStackOperations();
        ItemInstance stack = new ItemInstance(ORE, 20, Optional.empty(), Map.of("quality", "fine"));

        var split = operations.split(stack, 7, DEFINITION);
        assertEquals(13, split.remaining().amount());
        assertEquals(7, split.extracted().amount());
        assertEquals(stack.data(), split.extracted().data());
        assertEquals(20, operations.merge(split.remaining(), split.extracted(), DEFINITION)
                .orElseThrow().amount());
    }

    @Test
    void refusesInvalidOrUniqueStackOperations() {
        ItemStackOperations operations = new ItemStackOperations();
        ItemInstance unique = ItemInstance.unique(ORE, UUID.randomUUID());

        assertThrows(IllegalArgumentException.class,
                () -> operations.split(unique, 1, DEFINITION));
        assertFalse(operations.merge(unique, unique, DEFINITION).isPresent());
        assertThrows(IllegalArgumentException.class,
                () -> operations.validate(ItemInstance.stack(ORE, 65), DEFINITION));
        assertTrue(operations.merge(
                ItemInstance.stack(ORE, 40), ItemInstance.stack(ORE, 30), DEFINITION).isEmpty());
    }
}
