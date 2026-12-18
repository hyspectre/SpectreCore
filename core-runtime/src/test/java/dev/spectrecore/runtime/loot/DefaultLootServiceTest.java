package dev.spectrecore.runtime.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.loot.LootEntry;
import dev.spectrecore.api.loot.LootTableDefinition;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DefaultLootServiceTest {
    private static final NamespacedId ORE = NamespacedId.parse("demo:ore");
    private static final ItemDefinition DEFINITION = new ItemDefinition(
            ORE, "Ore", Optional.empty(), 16, Set.of(), Map.of());

    private static ItemCatalog catalog() {
        ItemCatalogSnapshot snapshot = new ItemCatalogSnapshot(1, Map.of(ORE, DEFINITION));
        return () -> snapshot;
    }

    @Test
    void rollsWeightedEntriesAndSplitsByMaximumStackSize() {
        LootTableDefinition table = new LootTableDefinition(
                NamespacedId.parse("demo:ore_vein"), 1,
                java.util.List.of(new LootEntry(ORE, 1, 35, 35)));

        var result = new DefaultLootService().roll(table, catalog(), new Random(4));

        assertEquals(3, result.size());
        assertEquals(16, result.get(0).amount());
        assertEquals(16, result.get(1).amount());
        assertEquals(3, result.get(2).amount());
    }

    @Test
    void rejectsUnknownItemsAndInvalidTables() {
        LootTableDefinition unknown = new LootTableDefinition(
                NamespacedId.parse("demo:unknown"), 1,
                java.util.List.of(new LootEntry(
                        NamespacedId.parse("demo:missing"), 1, 1, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> new DefaultLootService().roll(unknown, catalog(), new Random(1)));
        assertThrows(IllegalArgumentException.class,
                () -> new LootTableDefinition(NamespacedId.parse("demo:bad"), 0,
                        java.util.List.of(new LootEntry(ORE, 1, 1, 1))));
    }

    @Test
    void seededRandomGeneratorProducesStableResults() {
        LootTableDefinition table = new LootTableDefinition(
                NamespacedId.parse("demo:ore_vein"), 4,
                java.util.List.of(new LootEntry(ORE, 1, 1, 10)));

        var service = new DefaultLootService();
        var first = service.roll(table, catalog(), new Random(1234));
        var second = service.roll(table, catalog(), new Random(1234));

        assertEquals(first, second);
    }
}
