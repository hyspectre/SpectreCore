package dev.spectrecore.production;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.production.RecipeCategory;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import org.junit.jupiter.api.Test;

class RecipeDefinitionParserTest {
    @Test
    void parsesRecipeIngredientsCatalystsAndOutputs() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:planks"), NamespacedId.parse("spectre:recipe"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:planks
                type: spectre:recipe
                category: crafting
                maximum-crafts: 8
                ingredients:
                  - item: demo:wood
                    amount: 2
                    consumed: true
                  - item: demo:hammer
                    amount: 1
                    consumed: false
                outputs:
                  - item: demo:plank
                    amount: 4
                """);

        var recipe = new RecipeDefinitionParser().parse(definition);

        assertEquals(RecipeCategory.CRAFTING, recipe.category());
        assertEquals(8, recipe.maximumCrafts());
        assertEquals(2, recipe.ingredients().size());
        assertEquals(false, recipe.ingredients().get(1).consumed());
        assertEquals(4, recipe.outputs().getFirst().amount());
    }

    @Test
    void rejectsUnknownRecipeFields() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:recipe"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:recipe
                category: crafting
                ingredients:
                  - item: demo:wood
                    amount: 1
                outputs:
                  - item: demo:plank
                    amount: 1
                unsafe: true
                """);
        assertThrows(ContentPackException.class, () -> new RecipeDefinitionParser().parse(definition));
    }
}
