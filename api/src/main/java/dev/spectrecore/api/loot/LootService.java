package dev.spectrecore.api.loot;

import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemInstance;
import java.util.List;
import java.util.random.RandomGenerator;

public interface LootService {
    List<ItemInstance> roll(
            LootTableDefinition table, ItemCatalog itemCatalog, RandomGenerator random);
}
