package dev.spectrecore.runtime.loot;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.loot.LootEntry;
import dev.spectrecore.api.loot.LootService;
import dev.spectrecore.api.loot.LootTableDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** Bounded weighted loot roller that resolves all results through the shared item catalog. */
public final class DefaultLootService implements LootService {
    private static final int MAX_TOTAL_QUANTITY = 10_000;

    @Override
    public List<ItemInstance> roll(
            LootTableDefinition table, ItemCatalog itemCatalog, RandomGenerator random) {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(itemCatalog, "itemCatalog");
        Objects.requireNonNull(random, "random");

        List<ResolvedEntry> entries = new ArrayList<>(table.entries().size());
        for (LootEntry entry : table.entries()) {
            ItemDefinition definition = itemCatalog.find(entry.itemId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Loot table references unknown item: " + entry.itemId()));
            entries.add(new ResolvedEntry(entry, definition));
        }

        long totalWeight = table.totalWeight();
        List<ItemInstance> result = new ArrayList<>();
        int totalQuantity = 0;
        for (int roll = 0; roll < table.rolls(); roll++) {
            long ticket = random.nextLong(totalWeight);
            ResolvedEntry selected = select(entries, ticket);
            int amount = random.nextInt(
                    selected.entry().minimumAmount(), selected.entry().maximumAmount() + 1);
            totalQuantity = Math.addExact(totalQuantity, amount);
            if (totalQuantity > MAX_TOTAL_QUANTITY) {
                throw new IllegalArgumentException("Loot table exceeded maximum generated quantity");
            }
            int remaining = amount;
            while (remaining > 0) {
                int stackAmount = Math.min(remaining, selected.definition().maxStackSize());
                result.add(ItemInstance.stack(selected.definition().id(), stackAmount));
                remaining -= stackAmount;
            }
        }
        return List.copyOf(result);
    }

    private ResolvedEntry select(List<ResolvedEntry> entries, long ticket) {
        long cumulative = 0;
        for (ResolvedEntry entry : entries) {
            cumulative = Math.addExact(cumulative, entry.entry().weight());
            if (ticket < cumulative) {
                return entry;
            }
        }
        throw new IllegalStateException("Weighted loot selection exceeded total weight");
    }

    private record ResolvedEntry(LootEntry entry, ItemDefinition definition) {
    }
}
