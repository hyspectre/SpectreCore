package dev.spectrecore.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ItemRuntimeServiceTest {
    private static ContentDefinition item(String id, String raw) {
        return new ContentDefinition(NamespacedId.parse(id), NamespacedId.parse("spectre:item"),
                NamespacedId.parse("demo:pack"), 1, raw);
    }

    @Test
    void projectsItemDefinitionsFromContentGeneration() {
        ItemRuntimeService service = new ItemRuntimeService(new ItemDefinitionParser());
        ContentDefinition definition = item("demo:ore", """
                id: demo:ore
                type: spectre:item
                display-name: Copper Ore
                base-material: minecraft:raw_copper
                max-stack-size: 32
                tags:
                  - demo:material
                properties:
                  grade: common
                """);

        ItemReloadResult result = service.reload(new ContentSnapshot(1, Map.of(definition.id(), definition)));

        assertTrue(result.successful());
        assertEquals(1, result.snapshot().generation());
        assertEquals(32, service.find(definition.id()).orElseThrow().maxStackSize());
        assertEquals("common", service.find(definition.id()).orElseThrow().properties().get("grade"));
    }

    @Test
    void invalidItemDoesNotReplacePreviousCatalogAndLaterGenerationCanRecover() {
        ItemRuntimeService service = new ItemRuntimeService(new ItemDefinitionParser());
        ContentDefinition valid = item("demo:ore", """
                id: demo:ore
                type: spectre:item
                display-name: Ore
                """);
        service.reload(new ContentSnapshot(1, Map.of(valid.id(), valid)));
        var before = service.snapshot();

        ContentDefinition invalid = item("demo:bad", """
                id: demo:bad
                type: spectre:item
                display-name: Bad
                max-stack-size: 1000
                """);
        ItemReloadResult rejected = service.reload(new ContentSnapshot(2, Map.of(invalid.id(), invalid)));
        assertFalse(rejected.successful());
        assertEquals(before, service.snapshot());

        ContentDefinition recovered = item("demo:wood", """
                id: demo:wood
                type: spectre:item
                display-name: Wood
                """);
        ItemReloadResult success = service.reload(
                new ContentSnapshot(3, Map.of(recovered.id(), recovered)));

        assertTrue(success.successful());
        assertEquals(3, service.snapshot().generation());
        assertTrue(service.find(recovered.id()).isPresent());
    }
}
