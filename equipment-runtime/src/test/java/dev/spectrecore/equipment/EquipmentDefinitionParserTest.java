package dev.spectrecore.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import org.junit.jupiter.api.Test;

class EquipmentDefinitionParserTest {
    @Test
    void parsesReforgeModifiersAndStoneReferences() {
        EquipmentDefinitionParser parser = new EquipmentDefinitionParser();
        ContentDefinition reforgeDocument = new ContentDefinition(
                NamespacedId.parse("demo:sharp"), NamespacedId.parse("spectre:reforge"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:sharp
                type: spectre:reforge
                required-item-tags:
                  - spectre:equipment.weapon
                modifiers:
                  - id: demo:sharp.attack
                    attribute: spectre:attribute.attack
                    operation: add
                    amount: 5.0
                    priority: 2
                """);
        ContentDefinition stoneDocument = new ContentDefinition(
                NamespacedId.parse("demo:sharp_stone_rule"), NamespacedId.parse("spectre:reforge_stone"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:sharp_stone_rule
                type: spectre:reforge_stone
                item: demo:sharp_stone
                reforge: demo:sharp
                """);

        var reforge = parser.parseReforge(reforgeDocument);
        var stone = parser.parseStone(stoneDocument);

        assertEquals(AttributeOperation.ADD, reforge.modifiers().getFirst().operation());
        assertEquals(NamespacedId.parse("demo:sharp_stone"), stone.itemId());
        assertEquals(reforge.id(), stone.reforgeId());
    }
}
