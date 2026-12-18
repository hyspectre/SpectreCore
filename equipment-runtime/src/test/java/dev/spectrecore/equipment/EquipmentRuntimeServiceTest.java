package dev.spectrecore.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EquipmentRuntimeServiceTest {
    @Test
    void loadsReforgeStoneOnlyWhenItsItemAndReforgeExist() {
        NamespacedId sword = NamespacedId.parse("demo:sword");
        NamespacedId stone = NamespacedId.parse("demo:sharp_stone");
        ItemCatalog items = () -> new ItemCatalogSnapshot(1, Map.of(
                sword, new ItemDefinition(sword, "Sword", Optional.empty(), 1,
                        Set.of(NamespacedId.parse("spectre:equipment.weapon")), Map.of()),
                stone, new ItemDefinition(stone, "Stone", Optional.empty(), 1, Set.of(), Map.of())));
        EquipmentRuntimeService service = new EquipmentRuntimeService(
                new EquipmentDefinitionParser(), new DefaultEquipmentService(), items);
        ContentDefinition reforge = new ContentDefinition(
                NamespacedId.parse("demo:sharp"), NamespacedId.parse("spectre:reforge"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:sharp
                type: spectre:reforge
                required-item-tags: [spectre:equipment.weapon]
                modifiers:
                  - id: demo:sharp.attack
                    attribute: spectre:attribute.attack
                    operation: add
                    amount: 5.0
                """);
        ContentDefinition stoneRule = new ContentDefinition(
                NamespacedId.parse("demo:sharp_stone_rule"), NamespacedId.parse("spectre:reforge_stone"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:sharp_stone_rule
                type: spectre:reforge_stone
                item: demo:sharp_stone
                reforge: demo:sharp
                """);

        var result = service.reload(new ContentSnapshot(1,
                Map.of(reforge.id(), reforge, stoneRule.id(), stoneRule)));

        assertTrue(result.successful());
        assertEquals(1, service.snapshot().reforges().size());
        assertEquals(1, service.snapshot().stonesByItem().size());

        var reforged = service.applyReforge(
                ItemInstance.stack(sword, 1), ItemInstance.stack(stone, 1));
        assertTrue(reforged.equipment().isPresent());
        var combined = service.withEquipmentModifiers(
                new AttributeSnapshot(1, Map.of(), java.util.List.of()),
                java.util.List.of(reforged.equipment().orElseThrow()));
        assertEquals(1, combined.modifiers().size());
        assertEquals(5.0, combined.modifiers().getFirst().amount());
    }
}
