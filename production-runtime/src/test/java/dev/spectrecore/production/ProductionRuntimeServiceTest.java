package dev.spectrecore.production;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProductionRuntimeServiceTest {
    @Test
    void reloadsRecipeCatalogOnlyWhenAllItemsExist() {
        NamespacedId woodId = NamespacedId.parse("demo:wood");
        NamespacedId plankId = NamespacedId.parse("demo:plank");
        ItemCatalog items = () -> new ItemCatalogSnapshot(1, Map.of(
                woodId, new ItemDefinition(woodId, "Wood", Optional.empty(), 64, Set.of(), Map.of()),
                plankId, new ItemDefinition(plankId, "Plank", Optional.empty(), 16, Set.of(), Map.of())));
        ProductionRuntimeService service = new ProductionRuntimeService(
                new RecipeDefinitionParser(), new DefaultCraftingService(), items);
        ContentDefinition recipe = new ContentDefinition(
                NamespacedId.parse("demo:planks"), NamespacedId.parse("spectre:recipe"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:planks
                type: spectre:recipe
                category: crafting
                ingredients:
                  - item: demo:wood
                    amount: 1
                outputs:
                  - item: demo:plank
                    amount: 4
                """);

        var result = service.reload(new ContentSnapshot(1, Map.of(recipe.id(), recipe)));

        assertTrue(result.successful());
        assertEquals(1, service.snapshot().generation());
        assertTrue(service.find(recipe.id()).isPresent());
    }
}
