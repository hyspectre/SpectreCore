package dev.spectrecore.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.cooldown.CooldownService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.resource.ResourceActionStatus;
import dev.spectrecore.api.resource.ResourceKind;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.loot.LootService;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ResourceRuntimeServiceTest {
    @Test
    void loadsTypedResourcesOnlyWhenReferencedItemsExist() {
        NamespacedId oreId = NamespacedId.parse("demo:ore");
        ItemDefinition ore = new ItemDefinition(
                oreId, "Ore", Optional.empty(), 64, java.util.Set.of(), Map.of());
        ItemCatalog items = () -> new ItemCatalogSnapshot(1, Map.of(oreId, ore));
        CooldownService cooldowns = new dev.spectrecore.runtime.cooldown.DefaultCooldownService();
        LootService loot = (table, catalog, random) -> java.util.List.of();
        ResourceRuntimeService service = new ResourceRuntimeService(
                new ResourceDefinitionParser(), items, loot, cooldowns,
                java.util.random.RandomGenerator::getDefault);

        ContentDefinition resource = new ContentDefinition(
                NamespacedId.parse("demo:node"), NamespacedId.parse("spectre:resource"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:node
                type: spectre:resource
                kind: mining
                targets:
                  - minecraft:stone
                loot-table:
                  id: demo:loot
                  entries:
                    - item: demo:ore
                      weight: 1
                      min: 1
                      max: 1
                """);
        var result = service.reload(new ContentSnapshot(1, Map.of(resource.id(), resource)));

        assertTrue(result.successful());
        assertEquals(1, service.snapshot().generation());
        assertTrue(service.snapshot().definitions().containsKey(resource.id()));
        assertTrue(service.hasTarget(
                dev.spectrecore.api.resource.ResourceKind.MINING,
                NamespacedId.parse("minecraft:stone")));
        assertEquals(1, service.forTarget(
                dev.spectrecore.api.resource.ResourceKind.MINING,
                NamespacedId.parse("minecraft:stone")).size());
    }

    @Test
    void invalidResourcePreservesPreviousCatalog() {
        ItemCatalog items = () -> new ItemCatalogSnapshot(1, Map.of());
        ResourceRuntimeService service = new ResourceRuntimeService(
                new ResourceDefinitionParser(), items, (table, catalog, random) -> java.util.List.of(),
                new dev.spectrecore.runtime.cooldown.DefaultCooldownService(),
                java.util.random.RandomGenerator::getDefault);
        ContentDefinition valid = new ContentDefinition(
                NamespacedId.parse("demo:valid"), NamespacedId.parse("spectre:resource"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:valid
                type: spectre:resource
                kind: mining
                loot-table:
                  id: demo:loot
                  entries:
                    - item: demo:ore
                      weight: 1
                      min: 1
                      max: 1
                """);
        var first = service.reload(new ContentSnapshot(1, Map.of(valid.id(), valid)));
        assertFalse(first.successful());

        assertEquals(0, service.snapshot().generation());
    }

    @Test
    void duplicateTargetAssignmentRejectsWholeCandidateAndPreservesPreviousCatalog() {
        NamespacedId oreId = NamespacedId.parse("demo:ore");
        ItemDefinition ore = new ItemDefinition(
                oreId, "Ore", Optional.empty(), 64, java.util.Set.of(), Map.of());
        var itemSnapshot = new java.util.concurrent.atomic.AtomicReference<>(
                new ItemCatalogSnapshot(1, Map.of(oreId, ore)));
        ItemCatalog items = itemSnapshot::get;
        ResourceRuntimeService service = new ResourceRuntimeService(
                new ResourceDefinitionParser(), items,
                (table, catalog, random) -> java.util.List.of(),
                new dev.spectrecore.runtime.cooldown.DefaultCooldownService(),
                java.util.random.RandomGenerator::getDefault);

        ContentDefinition first = resourceDefinition("demo:first", "minecraft:stone");
        var loaded = service.reload(new ContentSnapshot(1, Map.of(first.id(), first)));
        assertTrue(loaded.successful());

        itemSnapshot.set(new ItemCatalogSnapshot(2, Map.of(oreId, ore)));
        ContentDefinition second = resourceDefinition("demo:second", "minecraft:stone");
        var rejected = service.reload(new ContentSnapshot(2, Map.of(
                first.id(), first, second.id(), second)));

        assertFalse(rejected.successful());
        assertTrue(rejected.errors().stream().anyMatch(error -> error.contains("already assigned")));
        assertEquals(1, service.snapshot().generation());
        assertTrue(service.snapshot().definitions().containsKey(first.id()));
        assertFalse(service.snapshot().definitions().containsKey(second.id()));
        assertEquals(1, service.forTarget(
                dev.spectrecore.api.resource.ResourceKind.MINING,
                NamespacedId.parse("minecraft:stone")).size());
    }

    @Test
    void inFlightGatherUsesTheItemSnapshotValidatedDuringReload() {
        NamespacedId oreId = NamespacedId.parse("demo:ore");
        ItemDefinition ore = new ItemDefinition(
                oreId, "Ore", Optional.empty(), 64, java.util.Set.of(), Map.of());
        var itemSnapshot = new java.util.concurrent.atomic.AtomicReference<>(
                new ItemCatalogSnapshot(1, Map.of(oreId, ore)));
        var advanceOnRead = new java.util.concurrent.atomic.AtomicBoolean();
        ItemCatalog items = () -> {
            ItemCatalogSnapshot snapshot = itemSnapshot.get();
            if (advanceOnRead.compareAndSet(true, false)) {
                itemSnapshot.set(new ItemCatalogSnapshot(2, Map.of()));
            }
            return snapshot;
        };
        LootService loot = (table, catalog, random) -> {
            assertTrue(catalog.find(oreId).isPresent(),
                    "resource generation must retain its validated item catalog");
            return java.util.List.of();
        };
        ResourceRuntimeService service = new ResourceRuntimeService(
                new ResourceDefinitionParser(), items, loot,
                new dev.spectrecore.runtime.cooldown.DefaultCooldownService(),
                java.util.random.RandomGenerator::getDefault);
        ContentDefinition resource = resourceDefinition("demo:pinned", "minecraft:stone");
        assertTrue(service.reload(new ContentSnapshot(1, Map.of(resource.id(), resource))).successful());

        advanceOnRead.set(true);
        var result = service.gatherForTarget(
                new PlayerId(java.util.UUID.randomUUID()), ResourceKind.MINING,
                NamespacedId.parse("minecraft:stone"), Optional.empty());

        assertEquals(ResourceActionStatus.SUCCESS, result.status());
        assertEquals(2, itemSnapshot.get().generation());
    }

    private static ContentDefinition resourceDefinition(String id, String target) {
        NamespacedId resourceId = NamespacedId.parse(id);
        return new ContentDefinition(
                resourceId, NamespacedId.parse("spectre:resource"),
                NamespacedId.parse("demo:pack"), 1, """
                id: %s
                type: spectre:resource
                kind: mining
                targets:
                  - %s
                loot-table:
                  id: demo:loot
                  entries:
                    - item: demo:ore
                      weight: 1
                      min: 1
                      max: 1
                """.formatted(id, target));
    }
}
