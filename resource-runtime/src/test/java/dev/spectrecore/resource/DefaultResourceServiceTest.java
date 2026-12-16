package dev.spectrecore.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.spectrecore.api.cooldown.CooldownKey;
import dev.spectrecore.api.cooldown.CooldownResult;
import dev.spectrecore.api.cooldown.CooldownService;
import dev.spectrecore.api.cooldown.CooldownStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.loot.LootEntry;
import dev.spectrecore.api.loot.LootService;
import dev.spectrecore.api.loot.LootTableDefinition;
import dev.spectrecore.api.resource.ResourceActionStatus;
import dev.spectrecore.api.resource.ResourceDefinition;
import dev.spectrecore.api.resource.ResourceKind;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class DefaultResourceServiceTest {
    private static final NamespacedId ORE = NamespacedId.parse("demo:ore");
    private static final NamespacedId PICKAXE = NamespacedId.parse("demo:pickaxe");
    private static final NamespacedId RESOURCE = NamespacedId.parse("demo:copper_vein");

    @Test
    void validatesToolAwardsLootAndAppliesCooldown() {
        ItemDefinition ore = new ItemDefinition(ORE, "Ore", Optional.empty(), 64, Set.of(), Map.of());
        ItemDefinition pickaxe = new ItemDefinition(
                PICKAXE, "Pickaxe", Optional.empty(), 1,
                Set.of(NamespacedId.parse("spectre:tool.pickaxe")), Map.of());
        ItemCatalog items = () -> new ItemCatalogSnapshot(1, Map.of(ORE, ore, PICKAXE, pickaxe));
        LootTableDefinition table = new LootTableDefinition(
                NamespacedId.parse("demo:copper_loot"), 1, List.of(new LootEntry(ORE, 1, 2, 2)));
        ResourceDefinition resource = new ResourceDefinition(
                RESOURCE, ResourceKind.MINING, Duration.ofSeconds(10),
                Set.of(NamespacedId.parse("spectre:tool.pickaxe")), table);
        TestCooldowns cooldowns = new TestCooldowns();
        LootService loot = (ignoredTable, ignoredItems, random) -> List.of(ItemInstance.stack(ORE, 2));
        DefaultResourceService service = new DefaultResourceService(
                Map.of(RESOURCE, resource), items, loot, cooldowns, () -> RandomGenerator.getDefault());
        PlayerId player = new PlayerId(UUID.randomUUID());

        assertEquals(ResourceActionStatus.INVALID_TOOL,
                service.gather(player, RESOURCE, Optional.empty()).status());
        assertEquals(ResourceActionStatus.SUCCESS,
                service.gather(player, RESOURCE,
                        Optional.of(ItemInstance.stack(PICKAXE, 1))).status());
        assertEquals(ResourceActionStatus.COOLDOWN,
                service.gather(player, RESOURCE,
                        Optional.of(ItemInstance.stack(PICKAXE, 1))).status());
    }

    @Test
    void missingResourceIsRejected() {
        ItemCatalog items = () -> new ItemCatalogSnapshot(0, Map.of());
        DefaultResourceService service = new DefaultResourceService(
                Map.of(), items, (table, catalog, random) -> List.of(),
                new TestCooldowns(), RandomGenerator::getDefault);

        assertEquals(ResourceActionStatus.UNKNOWN_RESOURCE,
                service.gather(new PlayerId(UUID.randomUUID()), RESOURCE, Optional.empty()).status());
    }

    private static final class TestCooldowns implements CooldownService {
        private boolean active;

        @Override
        public CooldownResult acquire(CooldownKey key, Duration duration) {
            if (active) {
                return new CooldownResult(CooldownStatus.ACTIVE, Duration.ofSeconds(5));
            }
            active = true;
            return new CooldownResult(CooldownStatus.ACQUIRED, Duration.ZERO);
        }

        @Override
        public Duration remaining(CooldownKey key) {
            return active ? Duration.ofSeconds(5) : Duration.ZERO;
        }

        @Override
        public void clear(CooldownKey key) {
            active = false;
        }

        @Override
        public void clearPlayer(PlayerId playerId) {
            active = false;
        }
    }
}
